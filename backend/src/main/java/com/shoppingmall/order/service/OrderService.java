package com.shoppingmall.order.service;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shoppingmall.common.code.CodeService;
import com.shoppingmall.common.crypto.CryptoService;
import com.shoppingmall.common.ops.ShopMetrics;
import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.delivery.service.DeliveryService;
import com.shoppingmall.delivery.service.DeliveryService.DeliveryView;
import com.shoppingmall.member.service.Rules;
import com.shoppingmall.privacy.OrderPrivacyService;
import com.shoppingmall.product.service.VariantLookup;
import com.shoppingmall.product.service.VariantLookup.VariantInfo;

import lombok.RequiredArgsConstructor;

/**
 * 주문하기·주문 조회·입금 전 취소·비회원 주문 이어붙이기. 규칙 번호는 주문 설계의 무결성 조건.
 * 대조표: docs/implementation/checks/설계_구현_대조_5-3_주문.md
 */
@Service
@RequiredArgsConstructor
public class OrderService {

    /** 비회원 조회 잠금(조건 40, D230): 5번 연속 틀리면 30분 */
    static final int GUEST_MAX_FAILURES = 5, GUEST_LOCK_MINUTES = 30;
    /** 배송메시지 입력 한도(order_address.delivery_message, D104) */
    static final int DELIVERY_MESSAGE_MAX = 100;
    /** 비회원 주문 필수 약관(조건 31) */
    static final List<String> GUEST_TERMS = List.of("USE", "GUEST_PRIVACY", "AGE14");

    private final JdbcTemplate jdbc;
    private final CryptoService crypto;
    private final CodeService codes;
    private final VariantLookup variants;
    private final OrderPolicies policies;
    private final DeliveryService deliveries;
    private final PasswordEncoder encoder;
    private final OrderPrivacyService privacy;
    private final com.shoppingmall.point.PointService points;
    private final com.shoppingmall.member.service.VerificationService verification;   // 비회원 주문 비밀번호 재설정의 휴대전화 인증
    private final ShopMetrics metrics;   // 주문 성공·거절 지표(관측·경보 1단계)
    private final SecureRandom random = new SecureRandom();

    // ───────── 요청·응답 모양 ─────────

    /** 주문할 상품 한 줄(단품 ID, 수량). */
    public record Item(Long productVariantId, Integer quantity) {
    }

    /** 받는 분과 배송지(이름, 휴대전화, 일반전화, 우편번호, 주소, 나머지 주소, 배송메시지). */
    public record Recipient(String name, String mobilePhone, String phone, String postalCode, String baseAddress,
                            String detailAddress, String deliveryMessage) {
    }

    /** 비회원 주문 정보(이메일, 조회 비밀번호, 동의한 약관 ID들). */
    public record Guest(String email, String password, List<Long> agreedTermsIds) {
    }

    /** 주문하기 요청 본문: 주문요청키, 주문경로·출처, 결제수단, 상품 목록, 받는 분, 비회원 정보, 쓸 적립금. */
    public record PlaceRequest(String orderRequestKey, String orderChannel, String orderSource, String paymentMethod,
                               List<Item> items, Recipient recipient, Guest guest, Integer usedPointAmount) {
    }

    /** 주문하기 결과(주문 ID, 주문번호, 결제예정금액, 결제기한). */
    public record Placed(long orderId, String orderNumber, int expectedPaymentAmount, LocalDateTime paymentExpiresAt) {
    }

    /** 주문 상세의 주문상품 한 줄: 상품·옵션, 수량, 정상가·판매가·할인·결제 금액, 상태, 반품 진행 중 여부. */
    public record ItemView(long orderItemId, long productVariantId, String productName, String colorName, String sizeName,
                           String productVariantCode, int quantity, int normalUnitPrice, int saleUnitPrice,
                           int productDiscountAmount, int paymentAmount, String statusCode, String statusName,
                           boolean returnInProgress) {
    }

    /** 주문 상세의 배송지(복호화한 받는 분·연락처·주소·배송메시지). */
    public record AddressView(String recipientName, String mobilePhone, String phone, String postalCode,
                              String baseAddress, String detailAddress, String deliveryMessage) {
    }

    /** 주문자(이름, 휴대전화, 이메일). */
    public record Orderer(String name, String mobilePhone, String email) {
    }

    /** 주문 상세 화면 전체: 금액들, 주문자, 배송지, 주문상품, 취소·배송지 변경 가능 여부, 결제 정보, 송장 목록. */
    public record OrderView(long orderId, String orderNumber, LocalDateTime orderedAt, String orderChannel,
                            LocalDateTime paymentExpiresAt, int normalTotalAmount, int productDiscountTotalAmount,
                            int couponDiscountTotalAmount, int deliveryFeeAmount, int extraDeliveryFeeAmount,
                            int usedPointAmount, int expectedPaymentAmount, int totalPaymentAmount, boolean guestOrder, Orderer orderer,
                            AddressView address, List<ItemView> items, boolean cancelable, boolean addressChangeable,
                            PaymentInfo payment, List<DeliveryView> deliveries) {
    }

    /** 주문 결제 수납의 가장 최근 결제. 가상계좌면 계좌번호·입금기한(고객이 입금하려면 봐야 함) */
    public record PaymentInfo(String paymentMethodCode, String paymentStatusCode, String paymentStatusName, Integer approvedAmount,
                              int canceledTotalAmount, String virtualAccountBankName, String virtualAccountNumber,
                              LocalDateTime depositExpiresAt) {
    }

    /** 주문 목록 한 줄: 주문번호, 주문일시, 금액, 첫 상품 이름, 상품 줄 수, 상태 코드들과 상태 글. */
    public record Summary(long orderId, String orderNumber, LocalDateTime orderedAt, int expectedPaymentAmount, int totalPaymentAmount,
                          String firstProductName, int itemCount, List<String> statusCodes, String statusLabel) {
    }

    /**
     * 주문 목록에 보일 상태(설계 되짚기 5번, 알릴 것 68): 모두 같은 상태면 상태 이름만, 섞이면 "배송중 3개 · 취소 1개".
     * 손님 목록은 수량을 세어 "개", 관리자 목록은 주문상품 줄 수를 세어 "건". 상태는 주문상품 순서대로 처음 나온 것부터.
     */
    static String statusLabel(LinkedHashMap<String, Integer> counts, Map<String, String> names, String unit) {
        if (counts.size() == 1) return names.getOrDefault(counts.keySet().iterator().next(), counts.keySet().iterator().next());
        return String.join(" · ", counts.entrySet().stream()
                .map(e -> names.getOrDefault(e.getKey(), e.getKey()) + " " + e.getValue() + unit).toList());
    }

    /** 회원이 가져올 수 있는 비회원 주문 후보 한 줄(주문 ID, 주문번호, 주문일시, 결제예정금액). */
    public record Candidate(long orderId, String orderNumber, LocalDateTime orderedAt, int expectedPaymentAmount) {
    }

    // ───────── 주문하기 ─────────

    /** 같은 요청키로 이미 만들어진 이 사람의 주문. 겹쳐 누른 요청이 실패했을 때 앞 주문을 돌려주려고 씀(ORD-13) */
    @Transactional(readOnly = true)
    public Optional<Placed> placedByKey(Long memberId, String key) {
        return jdbc.query("SELECT order_id, order_number, expected_payment_amount, payment_expires_at FROM orders WHERE order_request_key = ? AND member_id <=> ?",
                (rs, i) -> new Placed(rs.getLong(1), rs.getString(2), rs.getInt(3), rs.getObject(4, LocalDateTime.class)),
                Rules.trimToNull(key), memberId).stream().findFirst();
    }

    /**
     * 회원·비회원 주문. memberId가 null이면 비회원.
     * 순서: 같은 요청키면 앞 주문을 돌려줌(ORD-13) → 입력 검사 → 단품마다 살 수 있는지·최대 구매 수량(조건 32, D60)
     * → 재고 잡기(조건 33) → 금액·배송비·결제기한 → 주문·주문상품·상태이력·주문배송지(·비회원주문·약관동의) 저장.
     * 하나라도 실패하면 모두 되돌린다(잡은 재고 포함).
     */
    @Transactional
    public Placed place(Long memberId, PlaceRequest r) {
        try {
            return placeNow(memberId, r);
        } catch (ApiException e) {
            metrics.order(e.getCode());   // 재고 부족·판매 중지 같은 거절 사유별로 셈
            throw e;
        } catch (RuntimeException e) {
            metrics.order("ERROR");
            throw e;
        }
    }

    /** place의 실제 주문 처리. 요청키 중복 확인, 입력 검사, 구매 가능·최대 수량 확인, 재고 잡기, 금액 계산, 주문·주문상품·배송지(비회원이면 비회원주문·약관동의)를 저장하고 결과를 돌려준다. */
    private Placed placeNow(Long memberId, PlaceRequest r) {
        String key = Rules.trimToNull(r.orderRequestKey());
        Rules.check(key != null && key.length() <= 64, "INVALID_REQUEST_KEY", "주문 요청 키가 올바르지 않습니다");
        var existing = jdbc.queryForList("SELECT order_id, order_number, expected_payment_amount, payment_expires_at, member_id "
                + "FROM orders WHERE order_request_key = ?", key);
        if (!existing.isEmpty()) {
            var e = existing.get(0);
            if (!Objects.equals(e.get("member_id") == null ? null : ((Number) e.get("member_id")).longValue(), memberId))
                throw ApiException.conflict("DUPLICATE_REQUEST_KEY", "이미 사용한 주문 요청 키입니다");
            metrics.order("REPLAYED");
            return new Placed(((Number) e.get("order_id")).longValue(), (String) e.get("order_number"),
                    ((Number) e.get("expected_payment_amount")).intValue(), (LocalDateTime) e.get("payment_expires_at"));
        }

        Rules.check(r.orderChannel() != null && codes.exists("ORDER_CHANNEL", r.orderChannel()), "INVALID_CHANNEL", "주문경로를 확인해 주세요");
        Rules.check(r.orderSource() != null && codes.exists("ORDER_SOURCE", r.orderSource()), "INVALID_ORDER_SOURCE", "주문출처를 확인해 주세요");
        Rules.check(r.paymentMethod() != null && codes.exists("PAY_METHOD", r.paymentMethod()), "INVALID_PAYMENT_METHOD", "결제수단을 확인해 주세요");
        Recipient rc = checkRecipient(r.recipient());
        boolean guest = memberId == null;
        Guest g = guest ? checkGuest(r.guest()) : null;
        Map<String, Long> guestTerms = guest ? guestTerms(g.agreedTermsIds()) : Map.of();

        // 같은 단품은 한 줄(조건 56)
        Rules.check(r.items() != null && !r.items().isEmpty(), "EMPTY_ORDER", "주문할 상품을 골라 주세요");
        Map<Long, Integer> qty = new LinkedHashMap<>();
        for (Item it : r.items()) {
            Rules.check(it.productVariantId() != null && it.quantity() != null && it.quantity() >= 1, "INVALID_QUANTITY", "수량은 1개 이상이어야 합니다");
            qty.merge(it.productVariantId(), it.quantity(), Integer::sum);
        }

        LocalDateTime now = LocalDateTime.now().withNano(0);
        Map<Long, VariantInfo> info = variants.find(qty.keySet(), now);
        Map<Long, Integer> perProduct = new HashMap<>();
        for (var e : qty.entrySet()) {
            VariantInfo v = info.get(e.getKey());
            if (v == null) throw ApiException.notFound("VARIANT_NOT_FOUND", "옵션을 찾을 수 없습니다");
            if (!v.purchasable()) throw ApiException.conflict("NOT_ON_SALE", v.productName() + "은(는) 지금 구매할 수 없습니다");
            // 판매중지 단품은 주문할 수 없음(이미 장바구니에 담긴 줄도, 조건 274·32, D293)
            if (v.saleStopped()) throw ApiException.conflict("VARIANT_SALE_STOPPED",
                    v.productName() + " " + v.colorName() + " " + v.sizeName() + "은(는) 판매를 멈춘 옵션입니다");
            perProduct.merge(v.productId(), e.getValue(), Integer::sum);
        }
        // 최대 구매 수량: 회원은 누적(취소·반품 제외), 비회원은 이 주문만(D60)
        Map<Long, Integer> bought = guest ? Map.of() : variants.memberBought(memberId, perProduct.keySet());
        for (VariantInfo v : info.values())
            if (CartService.overMax(v, perProduct.get(v.productId()), bought))
                throw ApiException.conflict("OVER_MAX_PURCHASE", v.productName() + "은(는) 1인 " + v.maxPurchaseQuantity() + "개까지 살 수 있습니다");

        // 재고 잡기: 팔 수 있는 개수가 충분할 때만 잡아 둔 개수를 한 번에 늘림. 동시에 주문해도 0 미만이 되지 않음(조건 33·240)
        for (var e : qty.entrySet()) {
            int n = jdbc.update("UPDATE product_variant SET reserved_quantity = reserved_quantity + ?, updated_at = NOW() "
                    + "WHERE product_variant_id = ? AND stock_quantity - reserved_quantity - held_quantity >= ?",
                    e.getValue(), e.getKey(), e.getValue());
            if (n == 0) {
                VariantInfo v = info.get(e.getKey());
                throw ApiException.conflict("NOT_ENOUGH_STOCK", v.productName() + " " + v.colorName() + "/" + v.sizeName() + "의 남은 수량이 부족합니다");
            }
        }

        // 금액(D88, 조건 18·22·23·29). 쿠폰은 범위 밖이라 0. 적립금은 상품 금액까지만, 비회원은 0(조건 30·52, 5-22 ◆)
        int normalTotal = 0, discountTotal = 0;
        for (var e : qty.entrySet()) {
            var p = info.get(e.getKey()).price();
            normalTotal += p.normalPrice() * e.getValue();
            discountTotal += (p.normalPrice() - p.salePrice()) * e.getValue();
        }
        var pointPolicy = points.policy(now);   // 주문일시의 적립금정책(조건 298·299)
        int used = checkUsedPoint(memberId, r.usedPointAmount(), normalTotal - discountTotal, pointPolicy);
        int fee = policies.deliveryFee(normalTotal - discountTotal, now);
        int extra = policies.extraDeliveryFee(rc.postalCode(), now);
        int expected = normalTotal - discountTotal - used + fee + extra;
        LocalDateTime expiresAt = expected > 0 ? now.plusMinutes(policies.paymentLimitMinutes(r.paymentMethod(), now)) : null;

        String number = newOrderNumber(now);
        jdbc.update("INSERT INTO orders (order_number, order_request_key, ordered_at, order_channel_code, order_source_code, "
                        + "payment_expires_at, member_id, normal_total_amount, product_discount_total_amount, coupon_discount_total_amount, "
                        + "delivery_fee_amount, extra_delivery_fee_amount, used_point_amount, expected_payment_amount, "
                        + "created_at, updated_at) VALUES (?,?,?,?,?,?,?,?,?,0,?,?,?,?,?,?)",
                number, key, now, r.orderChannel(), r.orderSource(), expiresAt, memberId, normalTotal, discountTotal, fee, extra,
                used, expected, now, now);
        long orderId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        if (used > 0) points.use(memberId, orderId, used);   // 모자라면 409, 주문 전체가 되돌아감
        // 받을 돈 1건(결제 조건 210·213·217): 결제예정금액이 있으면 ORDER 수납(대기), 납부기한은 비움(주문 결제기한을 따름)
        if (expected > 0) createOrderCollection(orderId);

        // 적립금을 상품마다 나눔(5-22 ◆). 적립예정(조건 298): 상품 몫 = 결제금액 × 정책 기본적립률, 회원 몫 = 같은 기준 × 등급 추가적립률,
        // 각각 원 미만 버림. 비회원은 둘 다 0(D123). 쿠폰은 범위 밖이라 0
        var lines = new ArrayList<>(qty.entrySet());
        int[] share = com.shoppingmall.point.PointService.allocate(used,
                lines.stream().mapToInt(e -> info.get(e.getKey()).price().salePrice() * e.getValue()).toArray());
        java.math.BigDecimal rate = guest ? null : points.gradeRate(memberId), baseRate = guest ? null : pointPolicy.baseRate();
        for (int k = 0; k < lines.size(); k++) {
            var e = lines.get(k);
            VariantInfo v = info.get(e.getKey());
            int q = e.getValue(), n = v.price().normalPrice(), s = v.price().salePrice();
            int pay = s * q - share[k];
            jdbc.update("INSERT INTO order_item (order_id, product_variant_id, product_name, color_name, size_name, "
                            + "product_variant_code, order_quantity, normal_unit_price, sale_unit_price, product_discount_amount, "
                            + "coupon_discount_amount, point_discount_amount, order_item_payment_amount, expected_product_point_amount, "
                            + "expected_member_point_amount, expected_coupon_point_amount, order_item_status_code, created_at, updated_at) "
                            + "VALUES (?,?,?,?,?,?,?,?,?,?,0,?,?,?,?,0,'PENDING',?,?)",
                    orderId, v.productVariantId(), v.productName(), v.colorName(), v.sizeName(), v.productVariantCode(),
                    q, n, s, (n - s) * q, share[k], pay, com.shoppingmall.point.PointService.memberPoint(pay, baseRate),
                    com.shoppingmall.point.PointService.memberPoint(pay, rate), now, now);
            long itemId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
            history(itemId, null, "PENDING", "CUSTOMER", null, null);
            // 적립금으로 모두 냈으면 낼 돈이 없어 바로 배송준비중(D96: 결제기한 없음, D220: 수납 없음)
            if (expected == 0) {
                jdbc.update("UPDATE order_item SET order_item_status_code = 'PREPARING', updated_at = ? WHERE order_item_id = ?", now, itemId);
                history(itemId, "PENDING", "PREPARING", "SYSTEM", null, null);
            }
        }

        jdbc.update("INSERT INTO order_address (order_id, recipient_name, recipient_mobile_phone_number, recipient_phone_number, "
                        + "postal_code, base_address, detail_address, delivery_message, created_at, updated_at) VALUES (?,?,?,?,?,?,?,?,?,?)",
                orderId, crypto.encrypt(rc.name()), crypto.encrypt(rc.mobilePhone()), enc(rc.phone()), rc.postalCode(),
                crypto.encrypt(rc.baseAddress()), enc(rc.detailAddress()), enc(rc.deliveryMessage()), now, now);

        if (guest) {
            // 비회원은 받는 분의 이름·휴대전화를 주문자로 복사(조건 47)
            jdbc.update("INSERT INTO guest_order (order_id, orderer_name, orderer_mobile_phone_number, orderer_mobile_phone_hash, "
                            + "orderer_email, guest_password_hash, created_at, updated_at) VALUES (?,?,?,?,?,?,?,?)",
                    orderId, crypto.encrypt(rc.name()), crypto.encrypt(rc.mobilePhone()), crypto.phoneHash(rc.mobilePhone()),
                    crypto.encrypt(g.email()), encoder.encode(g.password()), now, now);
            for (Long termsId : guestTerms.values())
                jdbc.update("INSERT INTO order_terms_agreement (order_id, terms_id, agreed_at, created_at, updated_at) VALUES (?,?,?,?,?)",
                        orderId, termsId, now, now, now);
        }
        // 적립금으로 모두 내면 결제가 없어 결제 완료 때 장바구니 줄을 지우는 코드를 타지 않음 → 여기서 같은 규칙으로 지움(조건 10, D260). 비회원은 적립금을 못 씀
        if (expected == 0 && "CART".equals(r.orderSource()) && memberId != null)
            jdbc.update("DELETE ci FROM cart_item ci JOIN cart c ON c.cart_id = ci.cart_id WHERE c.member_id = ? "
                    + "AND ci.product_variant_id IN (SELECT product_variant_id FROM order_item WHERE order_id = ?)", memberId, orderId);
        metrics.order("PLACED");
        return new Placed(orderId, number, expected, expiresAt);
    }

    /**
     * 쓸 적립금 검사: 비회원은 0만, 0 이상, 상품 금액(할인 뒤)까지(조건 30·52).
     * 사용 한도(조건 299): 0원(쓰지 않음)은 늘 되고, 쓰면 정책의 최소 사용 금액 이상, 상품 금액 × 최대 사용 비율 이하. 잔액은 쓸 때 다시 막음
     */
    private int checkUsedPoint(Long memberId, Integer used, int productAmount, com.shoppingmall.point.PointService.Policy policy) {
        int u = used == null ? 0 : used;
        if (u == 0) return 0;
        Rules.check(memberId != null, "GUEST_CANNOT_USE_POINT", "적립금은 회원만 쓸 수 있습니다");
        Rules.check(u > 0, "INVALID_POINT_AMOUNT", "쓸 적립금을 확인해 주세요");
        Rules.check(u <= productAmount, "POINT_OVER_PRODUCT_AMOUNT", "적립금은 상품 금액(" + productAmount + "원)까지만 쓸 수 있습니다(배송비 제외)");
        Rules.check(u >= policy.minUseAmount(), "POINT_UNDER_MIN", "적립금은 " + policy.minUseAmount() + "원 이상부터 쓸 수 있습니다");
        Rules.check(u <= policy.maxUse(productAmount), "POINT_OVER_MAX_RATE",
                "적립금은 상품 금액의 " + policy.maxUseRate() + "%(" + policy.maxUse(productAmount) + "원)까지만 쓸 수 있습니다");
        int b = points.balance(memberId);
        if (u > b) throw ApiException.conflict("NOT_ENOUGH_POINT", "적립금이 모자랍니다(지금 " + b + "원)");
        return u;
    }

    /** 주문서 금액 미리 보기 결과: 정상가·할인·상품 금액, 배송비·추가배송비, 결제예정금액, 쓸 적립금, 적립금 잔액·적립 예정, 최소·최대 사용 금액. */
    public record Quote(int normalTotalAmount, int productDiscountTotalAmount, int productAmount, int deliveryFeeAmount,
                        int extraDeliveryFeeAmount, int expectedPaymentAmount, int usedPointAmount, Integer pointBalance, int expectedPointAmount,
                        Integer minUsePointAmount, Integer maxUsePointAmount) {
    }

    /**
     * 주문서에 보일 금액 미리 계산(5-15 ◆ 화면용). place와 같은 규칙(구매 가능·판매중지·최대 구매 수량, 배송비·추가배송비, 조건 18·22·23·29)으로 셈하고
     * 재고는 잡지 않음. 우편번호가 없으면 추가배송비 0
     */
    @Transactional(readOnly = true)
    public Quote quote(Long memberId, List<Item> items, String postalCode) {
        return quote(memberId, items, postalCode, 0);
    }

    /** 주문서 금액을 미리 계산한다(재고는 잡지 않음). 구매 가능·재고·최대 수량을 확인하고 배송비·추가배송비·적립금 사용·적립 예정을 셈해 돌려준다. */
    @Transactional(readOnly = true)
    public Quote quote(Long memberId, List<Item> items, String postalCode, Integer usedPointAmount) {
        Rules.check(items != null && !items.isEmpty(), "EMPTY_ORDER", "주문할 상품을 골라 주세요");
        Map<Long, Integer> qty = new LinkedHashMap<>();
        for (Item it : items) {
            Rules.check(it.productVariantId() != null && it.quantity() != null && it.quantity() >= 1, "INVALID_QUANTITY", "수량은 1개 이상이어야 합니다");
            qty.merge(it.productVariantId(), it.quantity(), Integer::sum);
        }
        LocalDateTime now = LocalDateTime.now().withNano(0);
        Map<Long, VariantInfo> info = variants.find(qty.keySet(), now);
        Map<Long, Integer> perProduct = new HashMap<>();
        int normalTotal = 0, discountTotal = 0;
        for (var e : qty.entrySet()) {
            VariantInfo v = info.get(e.getKey());
            if (v == null) throw ApiException.notFound("VARIANT_NOT_FOUND", "옵션을 찾을 수 없습니다");
            if (!v.purchasable()) throw ApiException.conflict("NOT_ON_SALE", v.productName() + "은(는) 지금 구매할 수 없습니다");
            if (v.saleStopped()) throw ApiException.conflict("VARIANT_SALE_STOPPED", v.productName() + " " + v.colorName() + " " + v.sizeName() + "은(는) 판매를 멈춘 옵션입니다");
            if (e.getValue() > v.sellable()) throw ApiException.conflict("NOT_ENOUGH_STOCK", v.productName() + " " + v.colorName() + "/" + v.sizeName() + "의 남은 수량이 부족합니다");
            perProduct.merge(v.productId(), e.getValue(), Integer::sum);
            normalTotal += v.price().normalPrice() * e.getValue();
            discountTotal += (v.price().normalPrice() - v.price().salePrice()) * e.getValue();
        }
        Map<Long, Integer> bought = memberId == null ? Map.of() : variants.memberBought(memberId, perProduct.keySet());
        for (VariantInfo v : info.values())
            if (CartService.overMax(v, perProduct.get(v.productId()), bought))
                throw ApiException.conflict("OVER_MAX_PURCHASE", v.productName() + "은(는) 1인 " + v.maxPurchaseQuantity() + "개까지 살 수 있습니다");
        int fee = policies.deliveryFee(normalTotal - discountTotal, now);
        boolean postal = postalCode != null && Rules.POSTAL.matcher(postalCode).matches();
        int extra = postal ? policies.extraDeliveryFee(postalCode, now) : 0;
        var pointPolicy = points.policy(now);
        int used = checkUsedPoint(memberId, usedPointAmount, normalTotal - discountTotal, pointPolicy);
        // 적립 예정(기본 + 회원 등급, 조건 298): 상품마다 나눈 결제금액으로 셈(place와 같게)
        int earn = 0;
        if (memberId != null) {
            var lines = new ArrayList<>(qty.entrySet());
            int[] share = com.shoppingmall.point.PointService.allocate(used,
                    lines.stream().mapToInt(e -> info.get(e.getKey()).price().salePrice() * e.getValue()).toArray());
            var rate = points.gradeRate(memberId);
            for (int k = 0; k < lines.size(); k++) {
                int pay = info.get(lines.get(k).getKey()).price().salePrice() * lines.get(k).getValue() - share[k];
                earn += com.shoppingmall.point.PointService.memberPoint(pay, pointPolicy.baseRate()) + com.shoppingmall.point.PointService.memberPoint(pay, rate);
            }
        }
        return new Quote(normalTotal, discountTotal, normalTotal - discountTotal, fee, extra, normalTotal - discountTotal - used + fee + extra,
                used, memberId == null ? null : points.balance(memberId), earn,
                memberId == null ? null : pointPolicy.minUseAmount(), memberId == null ? null : pointPolicy.maxUse(normalTotal - discountTotal));
    }

    /** 비회원 주문의 필수 약관(지금 시행 중인 버전, 조건 31·69·70). 주문서에 보임 */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> guestTermsView() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (String type : GUEST_TERMS)
            out.addAll(jdbc.queryForList("SELECT terms_id AS termsId, terms_type_code AS type, terms_version AS version, terms_title AS title, "
                    + "terms_content AS content, is_required AS required FROM terms WHERE terms_type_code = ? AND effective_at <= NOW() "
                    + "ORDER BY effective_at DESC, terms_version DESC LIMIT 1", type));
        return out;
    }

    /** 받는 분 정보(이름·휴대전화·일반전화·우편번호·주소·배송메시지 100자)를 확인하고 다듬은 Recipient를 돌려준다. 틀리면 400. */
    private Recipient checkRecipient(Recipient r) {
        Rules.check(r != null, "INVALID_RECIPIENT", "받는 분 정보를 입력해 주세요");
        String name = Rules.requiredEncrypted(r.name(), "INVALID_RECIPIENT_NAME", "받는 분 이름");
        Rules.mobile(r.mobilePhone());
        String phone = Rules.trimToNull(r.phone());
        Rules.check(phone == null || Rules.PHONE.matcher(phone).matches(), "INVALID_PHONE", "일반전화 번호를 숫자만 정확히 입력해 주세요");
        Rules.check(r.postalCode() != null && Rules.POSTAL.matcher(r.postalCode()).matches(), "INVALID_POSTAL_CODE", "우편번호 다섯 자리를 입력해 주세요");
        String base = Rules.requiredEncrypted(r.baseAddress(), "INVALID_ADDRESS", "주소");
        String detail = Rules.trimToNull(r.detailAddress());
        Rules.check(Rules.fitsEncrypted(detail), "INVALID_ADDRESS", "나머지 주소가 너무 깁니다");
        String msg = Rules.trimToNull(r.deliveryMessage());
        // 배송메시지 100자(조건 68)
        Rules.check(msg == null || msg.codePointCount(0, msg.length()) <= DELIVERY_MESSAGE_MAX, "INVALID_DELIVERY_MESSAGE",
                "배송 메시지는 100자까지 쓸 수 있습니다");
        return new Recipient(name, r.mobilePhone(), phone, r.postalCode(), base, detail, msg);
    }

    /** 비회원 조회 비밀번호는 회원 비밀번호와 같은 규칙(5-3 ★4, 사용자 위임 → 실무 방식) */
    private Guest checkGuest(Guest g) {
        Rules.check(g != null, "GUEST_INFO_REQUIRED", "비회원 주문 정보를 입력해 주세요");
        String email = Rules.email(g.email());
        Rules.password(g.password());
        return new Guest(email, g.password(), g.agreedTermsIds() == null ? List.of() : g.agreedTermsIds());
    }

    /** 비회원 필수 약관 3개의 지금 시행 중인 버전에 모두 동의했는지(조건 31·69·70). 유형 → 약관번호 */
    private Map<String, Long> guestTerms(List<Long> agreed) {
        Map<String, Long> current = new LinkedHashMap<>();
        for (String type : GUEST_TERMS) {
            Long id = jdbc.query("SELECT terms_id FROM terms WHERE terms_type_code = ? AND effective_at <= NOW() "
                    + "ORDER BY effective_at DESC, terms_version DESC LIMIT 1", (rs, i) -> rs.getLong(1), type).stream().findFirst()
                    .orElseThrow(() -> new IllegalStateException(type + " 약관이 없습니다"));
            Rules.check(agreed.contains(id), "TERMS_REQUIRED", "필수 약관에 모두 동의해 주세요");
            current.put(type, id);
        }
        return current;
    }

    /** 고객용 주문번호 = 날짜 + 무작위 영문 대문자·숫자 6자(D88, 예 20261125-7K3F9Q). 하루 주문 수를 알 수 없다 */
    private String newOrderNumber(LocalDateTime now) {
        String chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
        for (int attempt = 0; attempt < 10; attempt++) {
            StringBuilder sb = new StringBuilder(now.format(DateTimeFormatter.BASIC_ISO_DATE)).append('-');
            for (int i = 0; i < 6; i++) sb.append(chars.charAt(random.nextInt(chars.length())));
            Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM orders WHERE order_number = ?", Integer.class, sb.toString());
            if (n == null || n == 0) return sb.toString();
        }
        throw new IllegalStateException("주문번호를 만들지 못했습니다");
    }

    /** 글이 null이면 null, 아니면 암호화한 글을 돌려준다. */
    private String enc(String s) {
        return s == null ? null : crypto.encrypt(s);
    }

    /** 주문 결제 수납(ORDER) 1줄. 수납금액 = 결제예정금액(결제 조건 210·211·212·213) */
    public void createOrderCollection(long orderId) {
        jdbc.update("INSERT INTO payment_collection (order_id, collection_reason_code, collection_amount, collection_status_code, "
                + "created_at, updated_at) SELECT order_id, 'ORDER', expected_payment_amount, 'PENDING', NOW(), NOW() FROM orders "
                + "WHERE order_id = ? AND expected_payment_amount > 0", orderId);
    }

    /** 상태이력 한 줄(조건 57·64). 이전 상태는 바로 앞 줄의 이후 상태 */
    public void history(long itemId, String from, String to, String actor, String reasonCode, String reasonContent) {
        history(itemId, from, to, actor, reasonCode, reasonContent, null);
    }

    /** 관리자가 바꾸면 작업자번호도(상태이력 worker_id, D124) */
    public void history(long itemId, String from, String to, String actor, String reasonCode, String reasonContent, Long workerId) {
        jdbc.update("INSERT INTO order_item_status_history (order_item_id, previous_status_code, changed_status_code, "
                        + "status_changed_at, change_actor_code, worker_id, change_reason_code, change_reason_content, created_at, created_by, "
                        + "updated_at, updated_by) VALUES (?,?,?,NOW(6),?,?,?,?,NOW(),?,NOW(),?)",
                itemId, from, to, actor, workerId, reasonCode, reasonContent, workerId, workerId);
        points.afterStatus(itemId, to);   // 구매확정·교환 → 적립, 취소·반품 → 쓴 적립금 돌려줌(5-22 ◆)
    }

    // ───────── 조회 ─────────

    /**
     * 회원의 주문 목록. 결제를 마쳤거나 가상계좌가 발급된 주문만(D107):
     * 승인일시가 있는 결제나 가상계좌 줄이 있는 결제가 하나라도 있는 주문.
     */
    @Transactional(readOnly = true)
    public List<Summary> myOrders(long memberId) {
        var orders = jdbc.queryForList("SELECT o.order_id, o.order_number, o.ordered_at, o.expected_payment_amount, " + TOTAL_PAYMENT
                + " AS total_payment_amount FROM orders o "
                + "WHERE o.member_id = ? AND " + PAID_OR_ISSUED + " ORDER BY o.ordered_at DESC, o.order_id DESC", memberId);
        List<Summary> out = new ArrayList<>();
        Map<String, String> itemN = codes.names("ORDER_ITEM_STATUS");
        for (var o : orders) {
            long id = ((Number) o.get("order_id")).longValue();
            var items = jdbc.queryForList("SELECT product_name, order_item_status_code, order_quantity FROM order_item WHERE order_id = ? "
                    + "ORDER BY order_item_id", id);
            var qty = new LinkedHashMap<String, Integer>();   // 손님은 실제 상품 개수(수량)를 셈
            for (var i : items) qty.merge((String) i.get("order_item_status_code"), ((Number) i.get("order_quantity")).intValue(), Integer::sum);
            out.add(new Summary(id, (String) o.get("order_number"), (LocalDateTime) o.get("ordered_at"),
                    ((Number) o.get("expected_payment_amount")).intValue(), ((Number) o.get("total_payment_amount")).intValue(),
                    (String) items.get(0).get("product_name"),
                    items.size(), List.copyOf(qty.keySet()), statusLabel(qty, itemN, "개")));
        }
        return out;
    }

    // 적립금으로 모두 내서 낼 돈이 0원인 주문도 보임(5-22 ◆)
    static final String PAID_OR_ISSUED = "(o.expected_payment_amount = 0 OR EXISTS (SELECT 1 FROM payment_collection pc JOIN payment p "
            + "ON p.payment_collection_id = pc.payment_collection_id WHERE pc.order_id = o.order_id "
            + "AND (p.payment_approved_at IS NOT NULL OR EXISTS (SELECT 1 FROM payment_virtual_account va WHERE va.payment_id = p.payment_id))))";

    /** 회원 자기 주문 상세. 결제 화면에서도 보므로 결제 전 주문도 본다 */
    @Transactional(readOnly = true)
    public OrderView memberOrder(long memberId, long orderId) {
        // 비회원 주문은 member_id가 NULL이라 findFirst()를 쓰면 NullPointerException(500)이 남 → 목록으로 받아 비교(점검 5단계에서 찾음)
        var owners = jdbc.query("SELECT member_id FROM orders WHERE order_id = ?", (rs, i) -> (Long) rs.getObject(1), orderId);
        Long owner = owners.isEmpty() ? null : owners.get(0);
        if (owner == null || owner != memberId) throw ApiException.notFound("ORDER_NOT_FOUND", "주문을 찾을 수 없습니다");
        return view(orderId);
    }

    /**
     * 비회원 조회 = 주문번호 + 비밀번호(D86). 5번 연속 틀리면 30분 잠금, 잠긴 동안은 맞아도 거부, 맞으면 0(조건 40, D230).
     * 틀린 횟수가 저장되도록 오류여도 트랜잭션을 되돌리지 않는다.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public OrderView guestLookup(String orderNumber, String password) {
        long orderId = checkGuestPassword(orderNumber, password);
        return view(orderId);
    }

    /** 비회원 주문의 비밀번호를 확인하고 주문번호를 돌려줌. 조회와 이어붙이기가 같은 잠금을 쓴다(D229) */
    long checkGuestPassword(String orderNumber, String password) {
        var rows = jdbc.queryForList("SELECT g.order_id, g.guest_password_hash, g.guest_lookup_failure_count, "
                + "g.guest_lookup_locked_until_at FROM guest_order g JOIN orders o ON o.order_id = g.order_id "
                + "WHERE o.order_number = ? FOR UPDATE", orderNumber == null ? "" : orderNumber.trim());
        ApiException notFound = ApiException.notFound("ORDER_NOT_FOUND", "주문번호나 비밀번호가 맞지 않습니다");
        if (rows.isEmpty()) throw notFound;
        var g = rows.get(0);
        long orderId = ((Number) g.get("order_id")).longValue();
        LocalDateTime now = LocalDateTime.now().withNano(0);
        LocalDateTime locked = (LocalDateTime) g.get("guest_lookup_locked_until_at");
        if (locked != null && locked.isAfter(now))
            throw new ApiException(HttpStatus.LOCKED, "GUEST_LOOKUP_LOCKED", "비밀번호를 5번 틀려 30분 동안 조회할 수 없습니다");
        if (password == null || !encoder.matches(password, (String) g.get("guest_password_hash"))) {
            // 잠금이 끝났으면 새로 센다(회원 로그인 잠금과 같은 방식)
            int fails = (locked != null ? 0 : ((Number) g.get("guest_lookup_failure_count")).intValue()) + 1;
            LocalDateTime lockUntil = fails >= GUEST_MAX_FAILURES ? now.plusMinutes(GUEST_LOCK_MINUTES) : null;
            jdbc.update("UPDATE guest_order SET guest_lookup_failure_count = ?, guest_lookup_locked_until_at = ?, updated_at = ? "
                    + "WHERE order_id = ?", fails, lockUntil, now, orderId);
            throw notFound;
        }
        jdbc.update("UPDATE guest_order SET guest_lookup_failure_count = 0, guest_lookup_locked_until_at = NULL, updated_at = ? "
                + "WHERE order_id = ?", now, orderId);
        return orderId;
    }

    /**
     * 비회원 주문 비밀번호 재설정(2026-12-28 사용자 "반영해", ★ 설계 필요 → 방법 ①).
     * 주문번호 + 주문자 휴대전화 인증(GUEST_PASSWORD)이 맞으면 새 비밀번호(회원과 같은 규칙)로 바꾸고 틀린 횟수·잠금을 푼다(회원 재설정과 같게 ◆).
     * 주문자휴대전화해시로 맞춰 봄(D226과 같은 '연락처 소유 확인'). 주문번호와 번호 중 무엇이 틀렸는지는 알려 주지 않는다.
     * 개인정보를 분리보관·파기했거나 회원 주문으로 옮긴 주문은 비회원주문 줄이 없어 찾을 수 없음.
     */
    @Transactional
    public void resetGuestPassword(String orderNumber, String phone, Long verificationId, String next) {
        Rules.mobile(phone);
        Rules.check(verificationId != null, "NOT_VERIFIED", "휴대전화 인증을 먼저 해 주세요");
        verification.requireVerified(verificationId, com.shoppingmall.member.service.VerificationService.GUEST_PASSWORD, phone, null);
        Rules.password(next);
        var ids = jdbc.queryForList("SELECT g.order_id FROM guest_order g JOIN orders o ON o.order_id = g.order_id "
                + "WHERE o.order_number = ? AND g.orderer_mobile_phone_hash = ? AND o.personal_data_removed_at IS NULL FOR UPDATE",
                Long.class, orderNumber == null ? "" : orderNumber.trim(), crypto.phoneHash(phone));
        if (ids.isEmpty()) throw ApiException.notFound("ORDER_NOT_FOUND", "주문번호와 휴대전화가 맞는 비회원 주문이 없습니다");
        LocalDateTime now = LocalDateTime.now().withNano(0);
        jdbc.update("UPDATE guest_order SET guest_password_hash = ?, guest_lookup_failure_count = 0, guest_lookup_locked_until_at = NULL, "
                + "updated_at = ? WHERE order_id = ?", encoder.encode(next), now, ids.get(0));
    }

    /** 주문 상세(OrderView)를 만든다. 주문상품, 복호화한 배송지·주문자, 취소·배송지 변경 가능 여부, 총 결제액, 결제 정보, 송장 목록을 모은다. */
    public OrderView view(long orderId) {
        var o = jdbc.queryForMap("SELECT * FROM orders WHERE order_id = ?", orderId);
        Map<String, String> statusN = codes.names("ORDER_ITEM_STATUS");
        List<ItemView> items = jdbc.query("SELECT oi.*, " + RETURN_IN_PROGRESS + " AS in_return FROM order_item oi WHERE oi.order_id = ? ORDER BY oi.order_item_id",
                (rs, i) -> new ItemView(rs.getLong("order_item_id"), rs.getLong("product_variant_id"), rs.getString("product_name"),
                        rs.getString("color_name"), rs.getString("size_name"), rs.getString("product_variant_code"),
                        rs.getInt("order_quantity"), rs.getInt("normal_unit_price"), rs.getInt("sale_unit_price"),
                        rs.getInt("product_discount_amount"), rs.getInt("order_item_payment_amount"),
                        rs.getString("order_item_status_code"), statusN.get(rs.getString("order_item_status_code")),
                        rs.getBoolean("in_return")), orderId);   // 반품 진행 중이면 화면이 구매확정 단추를 숨김(서버도 막음)
        AddressView addr = jdbc.query("SELECT * FROM order_address WHERE order_id = ?", (rs, i) -> new AddressView(
                dec(rs.getString("recipient_name")), dec(rs.getString("recipient_mobile_phone_number")),
                dec(rs.getString("recipient_phone_number")), rs.getString("postal_code"), dec(rs.getString("base_address")),
                dec(rs.getString("detail_address")), dec(rs.getString("delivery_message"))), orderId).stream().findFirst().orElse(null);
        Long memberId = o.get("member_id") == null ? null : ((Number) o.get("member_id")).longValue();
        Orderer orderer;
        if (memberId == null) {
            orderer = jdbc.query("SELECT orderer_name, orderer_mobile_phone_number, orderer_email FROM guest_order WHERE order_id = ?",
                    (rs, i) -> new Orderer(dec(rs.getString(1)), dec(rs.getString(2)), dec(rs.getString(3))), orderId)
                    .stream().findFirst().orElse(null);
        } else {
            // 회원 주문의 주문자는 회원 표에서 읽음. 이름이 없는 회원은 받는 분 이름(조건 47)
            orderer = jdbc.query("SELECT member_name, mobile_phone_number, email FROM member WHERE member_id = ?",
                    (rs, i) -> new Orderer(dec(rs.getString(1)), dec(rs.getString(2)), dec(rs.getString(3))), memberId)
                    .stream().findFirst().orElse(null);
            if (orderer != null && orderer.name() == null && addr != null)
                orderer = new Orderer(addr.recipientName(), orderer.mobilePhone(), orderer.email());
        }
        // 취소: 입금 전이면 전체, 결제 뒤면 배송준비중·재고대기 상품(조건 35). 배송지 변경: 취소 빼고 모두 출고 전(조건 36)
        // 송장을 뽑은 상품은 둘 다 막음(주문 조건 35·36, 배송 170, D290)
        Set<String> beforeShipping = Set.of("PENDING", "PREPARING", "BACKORDERED");
        Set<Long> printed = deliveries.printedItemIds(orderId);
        List<ItemView> live = items.stream().filter(i -> !i.statusCode().equals("CANCELED")).toList();
        boolean cancelable = live.stream().anyMatch(i -> beforeShipping.contains(i.statusCode()) && !printed.contains(i.orderItemId()));
        boolean addressChangeable = !live.isEmpty() && printed.isEmpty()
                && live.stream().allMatch(i -> beforeShipping.contains(i.statusCode()));
        return new OrderView(orderId, (String) o.get("order_number"), (LocalDateTime) o.get("ordered_at"),
                (String) o.get("order_channel_code"), (LocalDateTime) o.get("payment_expires_at"),
                num(o, "normal_total_amount"), num(o, "product_discount_total_amount"), num(o, "coupon_discount_total_amount"),
                num(o, "delivery_fee_amount"), num(o, "extra_delivery_fee_amount"), num(o, "used_point_amount"),
                num(o, "expected_payment_amount"), totalPayment(orderId), memberId == null || o.get("member_linked_at") != null, orderer, addr, items,
                cancelable, addressChangeable, paymentInfo(orderId), deliveries.forOrder(orderId));
    }

    /** 화면의 총 결제액 = 주문의 결제예정금액 + 완료된 추가 수납의 금액 합(결제 조건 218, D222). o = orders 별칭 */
    public static final String TOTAL_PAYMENT = "(o.expected_payment_amount + (SELECT COALESCE(SUM(t.collection_amount),0) "
            + "FROM payment_collection t WHERE t.order_id = o.order_id AND t.collection_reason_code <> 'ORDER' AND t.collection_status_code = 'PAID'))";

    /** 주문의 총 결제액(결제예정금액 + 완료된 추가 수납 합)을 돌려준다. */
    public int totalPayment(long orderId) {
        return jdbc.queryForObject("SELECT " + TOTAL_PAYMENT + " FROM orders o WHERE o.order_id = ?", Integer.class, orderId);
    }

    /** 주문 결제 수납(ORDER)의 가장 최근 결제 정보를 돌려준다. 가상계좌면 은행·계좌번호·입금기한도 담는다. 없으면 null. */
    private PaymentInfo paymentInfo(long orderId) {
        Map<String, String> statusN = codes.names("PAY_STATUS"), bankN = codes.names("BANK");
        return jdbc.query("SELECT p.payment_method_code, p.payment_status_code, p.approved_payment_amount, p.canceled_total_amount, "
                        + "va.virtual_account_bank_code, va.virtual_account_number, va.deposit_expires_at FROM payment p "
                        + "JOIN payment_collection pc ON pc.payment_collection_id = p.payment_collection_id "
                        + "LEFT JOIN payment_virtual_account va ON va.payment_id = p.payment_id "
                        + "WHERE pc.order_id = ? AND pc.collection_reason_code = 'ORDER' ORDER BY p.payment_id DESC LIMIT 1",
                (rs, i) -> new PaymentInfo(rs.getString(1), rs.getString(2), statusN.get(rs.getString(2)),
                        (Integer) rs.getObject(3), rs.getInt(4), bankN.get(rs.getString(5)), dec(rs.getString(6)),
                        rs.getObject(7, LocalDateTime.class)), orderId).stream().findFirst().orElse(null);
    }

    /** 글이 null이면 null, 아니면 복호화한 글을 돌려준다. */
    private String dec(String s) {
        return s == null ? null : crypto.decrypt(s);
    }

    /** 표 한 줄에서 k 칸 값을 정수로 꺼낸다. */
    private static int num(Map<String, Object> m, String k) {
        return ((Number) m.get(k)).intValue();
    }

    // ───────── 구매확정 ─────────

    /** 반품이 진행 중(REQUESTED~INSPECTED)인 반품상품이 있는 주문상품(반품 조건 191) */
    static final String RETURN_IN_PROGRESS = "EXISTS (SELECT 1 FROM return_item ri JOIN return_request rr "
            + "ON rr.return_request_id = ri.return_request_id WHERE ri.order_item_id = oi.order_item_id "
            + "AND rr.return_request_status_code IN ('REQUESTED','PICKING_UP','ARRIVED','INSPECTED'))";

    /**
     * 구매확정 DELIVERED → CONFIRMED(조건 34, ORD-09). 손님이 직접 하면 actor CUSTOMER(5-5 ★4), 자동이면 SYSTEM(조건 39).
     * 반품이 진행 중이면 막음(자동은 조건 191, 손님 직접은 ◆ 같은 규칙을 씀). 적립은 포인트 영역(D123).
     * 바뀌었으면 true.
     */
    @Transactional
    public boolean confirm(long orderId, long orderItemId, String actor) {
        jdbc.queryForList("SELECT order_id FROM orders WHERE order_id = ? FOR UPDATE", orderId);
        var rows = jdbc.queryForList("SELECT oi.order_item_status_code, " + RETURN_IN_PROGRESS + " AS in_return FROM order_item oi "
                + "WHERE oi.order_item_id = ? AND oi.order_id = ? FOR UPDATE", orderItemId, orderId);
        if (rows.isEmpty()) throw ApiException.notFound("ORDER_ITEM_NOT_FOUND", "주문상품을 찾을 수 없습니다");
        boolean customer = "CUSTOMER".equals(actor);
        if (!"DELIVERED".equals(rows.get(0).get("order_item_status_code"))) {
            if (customer) throw ApiException.conflict("NOT_CONFIRMABLE", "배송완료된 상품만 구매확정할 수 있습니다");
            return false;
        }
        if (((Number) rows.get(0).get("in_return")).intValue() != 0) {
            if (customer) throw ApiException.conflict("RETURN_IN_PROGRESS", "반품을 진행 중인 상품은 구매확정할 수 없습니다");
            return false;
        }
        jdbc.update("UPDATE order_item SET order_item_status_code = 'CONFIRMED', updated_at = NOW() WHERE order_item_id = ?", orderItemId);
        history(orderItemId, "DELIVERED", "CONFIRMED", actor, null, null);
        return true;
    }

    // ───────── 입금 전 취소 ─────────

    /**
     * 입금 전(모든 주문상품이 PENDING) 주문 전체를 고객이 취소(조건 35, 결제 조건 99: 입금 전에는 주문 전체만).
     * 사유는 고객이 단순변심·기타 중 고르고 기타면 내용 필수(5-3 ★6, 조건 62·63). 잡아 둔 개수를 되돌림(조건 58).
     */
    @Transactional
    public void cancelBeforePayment(long orderId, String reasonCode, String reasonContent) {
        Rules.check("CHANGE_OF_MIND".equals(reasonCode) || "ETC".equals(reasonCode), "INVALID_CANCEL_REASON", "취소 사유를 골라 주세요");
        String content = Rules.trimToNull(reasonContent);
        Rules.check(!"ETC".equals(reasonCode) || content != null, "CANCEL_REASON_REQUIRED", "취소 사유를 적어 주세요");
        cancelPending(orderId, "CUSTOMER", reasonCode, content, true);
    }

    /** 관리자가 입금 전 주문 전체를 취소(5-11 ★2: 단순변심·품절·기타, 기타면 내용 필수). 변경주체 ADMIN + 작업자 */
    @Transactional
    public void adminCancelBeforePayment(long orderId, String reasonCode, String reasonContent, long workerId) {
        String content = checkAdminReason(reasonCode, reasonContent);
        cancelPending(orderId, "ADMIN", reasonCode, content, true, workerId);
    }

    /** 관리자 취소 사유(5-11 ★2). 결제기한 지남(PAYMENT_EXPIRED)은 시스템만 씀 */
    public static String checkAdminReason(String reasonCode, String reasonContent) {
        Rules.check(Set.of("CHANGE_OF_MIND", "OUT_OF_STOCK", "ETC").contains(reasonCode), "INVALID_CANCEL_REASON", "취소 사유를 골라 주세요");
        String content = Rules.trimToNull(reasonContent);
        Rules.check(!"ETC".equals(reasonCode) || content != null, "CANCEL_REASON_REQUIRED", "취소 사유를 적어 주세요");
        return content;
    }

    /**
     * 주문 전체가 PENDING이면 CANCELED로 바꾸고 잡아 둔 개수를 한 번만 되돌림. 아니면 고객 취소는 거부, 자동 취소는 건너뜀.
     * 결제 쪽(결제 조건 99·100·215): 고객 취소면 수납 취소·입금대기 결제는 입금전취소(결제취소 줄은 만들지 않음),
     * 기한이 지나 자동 취소면 수납·결제 모두 기한만료. 승인중 결제가 있으면 결과가 정해질 때까지 취소하지 않는다.
     */
    boolean cancelPending(long orderId, String actor, String reasonCode, String content, boolean strict) {
        return cancelPending(orderId, actor, reasonCode, content, strict, null);
    }

    /** cancelPending의 실제 처리. workerId는 관리자가 취소할 때 상태이력에 남길 작업자 번호(없으면 null). */
    boolean cancelPending(long orderId, String actor, String reasonCode, String content, boolean strict, Long workerId) {
        jdbc.queryForList("SELECT order_id FROM orders WHERE order_id = ? FOR UPDATE", orderId);   // 결제와 겹치면 먼저 잠근 쪽(결제 조건 96)
        Integer inProgress = jdbc.queryForObject("SELECT COUNT(*) FROM payment p JOIN payment_collection pc "
                + "ON pc.payment_collection_id = p.payment_collection_id WHERE pc.order_id = ? AND p.payment_status_code = 'IN_PROGRESS'",
                Integer.class, orderId);
        if (inProgress != null && inProgress > 0) {
            if (strict) throw ApiException.conflict("PAYMENT_IN_PROGRESS", "결제 승인 중이라 잠시 뒤에 다시 시도해 주세요");
            return false;
        }
        var items = jdbc.queryForList("SELECT order_item_id, product_variant_id, order_quantity, order_item_status_code "
                + "FROM order_item WHERE order_id = ? FOR UPDATE", orderId);
        boolean allPending = !items.isEmpty() && items.stream().allMatch(i -> "PENDING".equals(i.get("order_item_status_code")));
        if (!allPending) {
            if (strict) throw ApiException.conflict("NOT_CANCELABLE", "입금 전 주문만 여기서 취소할 수 있습니다");
            return false;
        }
        for (var i : items) {
            long itemId = ((Number) i.get("order_item_id")).longValue();
            jdbc.update("UPDATE order_item SET order_item_status_code = 'CANCELED', updated_at = NOW() WHERE order_item_id = ?", itemId);
            history(itemId, "PENDING", "CANCELED", actor, reasonCode, content, workerId);
            jdbc.update("UPDATE product_variant SET reserved_quantity = reserved_quantity - ?, updated_at = NOW() "
                    + "WHERE product_variant_id = ?", i.get("order_quantity"), i.get("product_variant_id"));
        }
        jdbc.update("UPDATE orders SET updated_at = NOW() WHERE order_id = ?", orderId);
        boolean expired = "PAYMENT_EXPIRED".equals(reasonCode);
        jdbc.update(expired
                ? "UPDATE payment_collection SET collection_status_code = 'EXPIRED', updated_at = NOW() WHERE order_id = ? "
                        + "AND collection_reason_code = 'ORDER' AND collection_status_code = 'PENDING'"
                : "UPDATE payment_collection SET collection_status_code = 'CANCELED', collection_canceled_at = NOW(), updated_at = NOW() "
                        + "WHERE order_id = ? AND collection_reason_code = 'ORDER' AND collection_status_code = 'PENDING'", orderId);
        String pays = "SELECT p.payment_id FROM payment p JOIN payment_collection pc ON pc.payment_collection_id = p.payment_collection_id "
                + "WHERE pc.order_id = ? AND p.payment_status_code = ?";
        for (Long payId : jdbc.queryForList(pays, Long.class, orderId, "WAITING_DEPOSIT"))
            jdbc.update(expired
                    ? "UPDATE payment SET payment_status_code = 'EXPIRED', payment_expired_at = NOW(), updated_at = NOW() WHERE payment_id = ?"
                    : "UPDATE payment SET payment_status_code = 'VOIDED', updated_at = NOW() WHERE payment_id = ?", payId);
        // 결제창만 열고 끝내지 않은 결제: 기한이 지났으면 기한만료, 고객이 주문을 취소했으면 실패(◆ 준비 → 실패)
        for (Long payId : jdbc.queryForList(pays, Long.class, orderId, "READY"))
            jdbc.update(expired
                    ? "UPDATE payment SET payment_status_code = 'EXPIRED', payment_expired_at = NOW(), updated_at = NOW() WHERE payment_id = ?"
                    : "UPDATE payment SET payment_status_code = 'FAILED', payment_failed_at = NOW(), payment_failure_code = 'ORDER_CANCELED', "
                            + "payment_failure_content = '주문 취소', updated_at = NOW() WHERE payment_id = ?", payId);
        return true;
    }

    // ───────── 배송지 변경(조건 36, 결제 조건 213·273) ─────────

    /** 배송지 변경 결과. difference: 0이면 바꿨음, 양수면 그만큼 추가배송비를 더 내야 함(결제 조건 273), 음수면 그만큼 돌려줘야 함 */
    public record AddressChange(OrderView order, Recipient recipient, int difference) {
    }

    /**
     * 취소 빼고 모든 상품이 출고 전일 때만. 추가배송비가 바뀌면:
     * - 결제 전: 주문 금액과 ORDER 수납을 함께 고침. 승인중·입금대기 결제가 있으면 금액이 이미 대행사에 가 있어 막음(조건 213)
     * - 결제 뒤: 바꾸지 않고 차액을 돌려줌. 늘면 손님이 그 자리에서 내고(결제 완료 때 주소를 바꿈), 줄면 배송비 환불과 함께 바꿈(결제 조건 273, AddressChangeService)
     */
    @Transactional
    public AddressChange changeAddress(long orderId, Recipient r) {
        Recipient rc = checkRecipient(r);
        var o = jdbc.queryForMap("SELECT * FROM orders WHERE order_id = ? FOR UPDATE", orderId);
        checkAddressChangeable(orderId);
        var statuses = jdbc.queryForList("SELECT order_item_status_code FROM order_item WHERE order_id = ? AND order_item_status_code <> 'CANCELED'",
                String.class, orderId);
        boolean beforePayment = statuses.stream().allMatch("PENDING"::equals);
        // 추가배송비는 주문할 때 기준으로 다시 계산(조건 213)
        int newExtra = policies.extraDeliveryFee(rc.postalCode(), (LocalDateTime) o.get("ordered_at"));
        if (!beforePayment) {
            int diff = newExtra - effectiveExtraDeliveryFee(orderId);
            if (diff != 0) return new AddressChange(null, rc, diff);
            applyAddress(orderId, rc);
            return new AddressChange(view(orderId), rc, 0);
        }
        int oldExtra = num(o, "extra_delivery_fee_amount");
        if (newExtra != oldExtra) {
            Integer busy = jdbc.queryForObject("SELECT COUNT(*) FROM payment p JOIN payment_collection pc ON pc.payment_collection_id = p.payment_collection_id "
                    + "WHERE pc.order_id = ? AND p.payment_status_code IN ('IN_PROGRESS','WAITING_DEPOSIT')", Integer.class, orderId);
            if (busy != null && busy > 0)
                throw ApiException.conflict("PAYMENT_IN_PROGRESS", "결제가 진행 중이라 추가배송비가 달라지는 주소로 바꿀 수 없습니다");
            int expected = num(o, "expected_payment_amount") - oldExtra + newExtra;
            jdbc.update("UPDATE orders SET extra_delivery_fee_amount = ?, expected_payment_amount = ?, updated_at = NOW() WHERE order_id = ?",
                    newExtra, expected, orderId);
            jdbc.update("UPDATE payment_collection SET collection_amount = ?, updated_at = NOW() WHERE order_id = ? "
                    + "AND collection_reason_code = 'ORDER' AND collection_status_code = 'PENDING'", expected, orderId);
        }
        applyAddress(orderId, rc);
        return new AddressChange(view(orderId), rc, 0);
    }

    /** 배송지를 바꿀 수 있는 주문인지: 취소 빼고 모두 출고 전, 뽑아 둔 송장 없음(조건 36, 5-5 ★3). 결제 완료 때 다시 부름(D289 ★3) */
    public void checkAddressChangeable(long orderId) {
        var statuses = jdbc.queryForList("SELECT order_item_status_code FROM order_item WHERE order_id = ? AND order_item_status_code <> 'CANCELED'",
                String.class, orderId);
        Set<String> beforeShipping = Set.of("PENDING", "PREPARING", "BACKORDERED");
        if (statuses.isEmpty() || !beforeShipping.containsAll(statuses))
            throw ApiException.conflict("ADDRESS_NOT_CHANGEABLE", "출고가 시작된 주문은 배송지를 바꿀 수 없습니다");
        // 송장을 뽑은 주문은 배송지를 바꾸지 않음(송장에 뽑을 때 주소가 복사됨. 주문 조건 35·36, 배송 170, D290)
        if (!deliveries.printedItemIds(orderId).isEmpty())
            throw ApiException.conflict("INVOICE_PRINTED", "송장을 뽑은 주문은 배송지를 바꿀 수 없습니다");
    }

    /** 결제 뒤 새 주소의 추가배송비와 지금 추가배송비의 차이(결제 조건 273) */
    public int extraDeliveryDifference(long orderId, Recipient rc) {
        var orderedAt = jdbc.queryForObject("SELECT ordered_at FROM orders WHERE order_id = ?", LocalDateTime.class, orderId);
        return policies.extraDeliveryFee(rc.postalCode(), orderedAt) - effectiveExtraDeliveryFee(orderId);
    }

    /**
     * 지금 추가배송비 = 주문의 추가배송비 + 완료된 추가배송비 수납 − 배송지 변경으로 돌려준 배송비(D289 ★4).
     * 돌려준 배송비 = 환불상품 없이 배송비만 돌려준 고객취소 환불(반품 아님, 실패 아님)
     */
    public int effectiveExtraDeliveryFee(long orderId) {
        Integer v = jdbc.queryForObject("SELECT o.extra_delivery_fee_amount "
                + "+ (SELECT COALESCE(SUM(collection_amount),0) FROM payment_collection WHERE order_id = o.order_id "
                + "   AND collection_reason_code = 'EXTRA_DELIVERY' AND collection_status_code = 'PAID') "
                + "- (SELECT COALESCE(SUM(delivery_fee_refund_amount),0) FROM refund r WHERE r.order_id = o.order_id AND r.refund_reason_code = 'CUSTOMER' "
                + "   AND r.return_request_id IS NULL AND r.refund_status_code <> 'FAILED' AND NOT EXISTS (SELECT 1 FROM refund_item ri WHERE ri.refund_id = r.refund_id)) FROM orders o WHERE o.order_id = ?", Integer.class, orderId);
        return v == null ? 0 : v;
    }

    /** 주문배송지 1줄을 새 주소로(받는 분·연락처·주소는 암호화) */
    public void applyAddress(long orderId, Recipient rc) {
        jdbc.update("UPDATE order_address SET recipient_name = ?, recipient_mobile_phone_number = ?, recipient_phone_number = ?, "
                        + "postal_code = ?, base_address = ?, detail_address = ?, delivery_message = ?, updated_at = NOW() WHERE order_id = ?",
                crypto.encrypt(rc.name()), crypto.encrypt(rc.mobilePhone()), enc(rc.phone()), rc.postalCode(),
                crypto.encrypt(rc.baseAddress()), enc(rc.detailAddress()), enc(rc.deliveryMessage()), orderId);
        jdbc.update("UPDATE orders SET updated_at = NOW() WHERE order_id = ?", orderId);
    }

    /** 손님이 적은 받는 곳 확인(결제 뒤 배송지 변경에서도 씀) */
    public Recipient checkedRecipient(Recipient r) {
        return checkRecipient(r);
    }

    // ───────── 비회원 개인정보 동의 철회(D102·D135, 5-6 ★3) ─────────

    /** 개인정보를 비운 주문인지. 비회원은 비운 뒤 조회할 수 없다 */
    public boolean personalDataRemoved(long orderId) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM orders WHERE order_id = ? AND personal_data_removed_at IS NOT NULL",
                Integer.class, orderId);
        return n != null && n > 0;
    }

    /** 이 주문의 '비회원 개인정보' 약관 동의를 철회했는지 돌려준다. */
    private boolean consentRevoked(long orderId) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM order_terms_agreement a JOIN terms t ON t.terms_id = a.terms_id "
                + "WHERE a.order_id = ? AND t.terms_type_code = 'GUEST_PRIVACY' AND a.revoked_at IS NOT NULL", Integer.class, orderId);
        return n != null && n > 0;
    }

    /**
     * 주문번호 + 조회 비밀번호로 확인하고(잠금도 조회와 같음) '비회원 개인정보' 동의의 철회일시를 한 번만 남김(조건 71). 되돌릴 수 없다.
     * 끝난 주문이면 바로 분리보관, 진행 중이면 끝난 뒤 PrivacyJobs가 한다. 그때까지는 조회·취소할 수 있다.
     *
     * @return 바로 분리보관했으면(이제 조회할 수 없으면) true
     */
    @Transactional(noRollbackFor = ApiException.class)
    public boolean revokeGuestConsent(String orderNumber, String password) {
        long orderId = checkGuestPassword(orderNumber, password);
        // 철회일시는 동의일시보다 뒤(조건 84). 같은 초여도 1초 뒤로
        int n = jdbc.update("UPDATE order_terms_agreement a JOIN terms t ON t.terms_id = a.terms_id "
                + "SET a.revoked_at = GREATEST(NOW(), a.agreed_at + INTERVAL 1 SECOND), a.updated_at = NOW() "
                + "WHERE a.order_id = ? AND t.terms_type_code = 'GUEST_PRIVACY' AND a.revoked_at IS NULL", orderId);
        if (n == 0) throw ApiException.conflict("ALREADY_REVOKED", "이미 동의를 철회한 주문입니다");
        privacy.clearPaymentTraces(orderId);
        return privacy.archive(orderId, OrderPrivacyService.CONSENT_REVOKED);
    }

    // ───────── 비회원 주문 이어붙이기(조건 222, 5-3 ★7) ─────────

    /** ① 후보: 가입 때 인증한 휴대전화 해시와 주문자휴대전화해시가 같은 비회원 주문(D226) */
    @Transactional(readOnly = true)
    public List<Candidate> linkCandidates(long memberId) {
        return jdbc.query("SELECT o.order_id, o.order_number, o.ordered_at, o.expected_payment_amount FROM guest_order g "
                        + "JOIN orders o ON o.order_id = g.order_id JOIN member m ON m.mobile_phone_hash = g.orderer_mobile_phone_hash "
                        + "WHERE m.member_id = ? AND o.member_id IS NULL AND o.personal_data_removed_at IS NULL "
                        + "AND NOT EXISTS (SELECT 1 FROM order_terms_agreement a JOIN terms t ON t.terms_id = a.terms_id "
                        + "  WHERE a.order_id = o.order_id AND t.terms_type_code = 'GUEST_PRIVACY' AND a.revoked_at IS NOT NULL) ORDER BY o.ordered_at DESC",
                (rs, i) -> new Candidate(rs.getLong(1), rs.getString(2), rs.getObject(3, LocalDateTime.class), rs.getInt(4)), memberId);
    }

    /**
     * 후보에서 고르든(①) 주문번호를 직접 넣든(②) 그 주문의 조회 비밀번호를 맞혀야 붙인다.
     * 붙이면 주문의 회원번호·회원연결일시를 채우고 비회원주문 줄을 지운다(조건 222·226). 적립금·쿠폰은 소급하지 않음.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public long link(long memberId, String orderNumber, String password) {
        long orderId = checkGuestPassword(orderNumber, password);
        if (consentRevoked(orderId)) throw ApiException.conflict("CONSENT_REVOKED", "개인정보 동의를 철회한 주문은 가져올 수 없습니다");
        LocalDateTime now = LocalDateTime.now().withNano(0);
        int n = jdbc.update("UPDATE orders SET member_id = ?, member_linked_at = ?, updated_at = ? "
                + "WHERE order_id = ? AND member_id IS NULL AND personal_data_removed_at IS NULL AND ordered_at < ?",
                memberId, now, now, orderId, now);
        if (n == 0) throw ApiException.conflict("NOT_LINKABLE", "이 주문은 가져올 수 없습니다");
        jdbc.update("DELETE FROM guest_order WHERE order_id = ?", orderId);
        return orderId;
    }
}
