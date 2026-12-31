package com.shoppingmall.payment.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.*;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shoppingmall.common.code.CodeService;
import com.shoppingmall.common.crypto.CryptoService;
import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.delivery.service.DeliveryService;
import com.shoppingmall.member.service.Rules;
import com.shoppingmall.order.service.OrderPolicies;
import com.shoppingmall.order.service.OrderService;
import com.shoppingmall.common.ops.ShopMetrics;
import com.shoppingmall.payment.gateway.GatewayResponse;
import com.shoppingmall.payment.gateway.PaymentGateway;
import com.shoppingmall.payment.gateway.PaymentGateway.RefundAccount;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * 결제하기·승인·가상계좌·대행사 통지·결제 뒤 취소(환불). 규칙 번호는 결제 설계의 무결성 조건.
 * 대조표: docs/implementation/checks/설계_구현_대조_5-4_결제.md
 *
 * 한 결제 처리는 한 트랜잭션이며 주문 줄을 먼저 잠근다(조건 96: 기한·결제가 겹치면 먼저 잠근 쪽).
 * 대행사 요청은 성공·실패·응답 없음 모두 결제대행사요청에 남기고, 오류여도 되돌리지 않는다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentService {

    static final ZoneId KST = ZoneId.of("Asia/Seoul");
    /** 결제대행사요청·통지 원문을 비우는 때 = 받은 일시 + 90일(D148, D242. 90일은 설계의 제안값) */
    static final int RAW_TEXT_KEEP_DAYS = 90;
    /** 환불기한 = 취소한 날 + 3영업일(조건 150) */
    static final int REFUND_BUSINESS_DAYS = 3;
    /** 토스 취소 사유 최대 200자(조건 143) */
    static final int CANCEL_REASON_MAX = 200;
    static final Set<String> ACTIVE = Set.of("IN_PROGRESS", "WAITING_DEPOSIT", "PAID", "PARTIAL_CANCELED");
    /** 결제 뒤 배송지 변경의 추가배송비는 카드·간편결제만(결제 조건 273, 가상계좌·계좌이체 제외) */
    static final Set<String> EXTRA_METHODS = Set.of("CARD", "KAKAOPAY", "TOSSPAY", "PAYCO", "NAVERPAY");
    /** 승인 요청을 보낸 브라우저 세션에 있던 새 주소(결제 조건 273). 승인 한 번 동안만 */
    private static final ThreadLocal<com.shoppingmall.order.service.OrderService.Recipient> PENDING_ADDRESS = new ThreadLocal<>();

    private final JdbcTemplate jdbc;
    private final CryptoService crypto;
    private final CodeService codes;
    private final DeliveryService deliveries;
    private final PaymentGateway gateway;
    private final OrderPolicies policies;
    private final OrderService orders;
    private final BusinessDays businessDays;
    private final ShopMetrics metrics;   // 운영 지표(관측·경보 1단계)
    private final JsonMapper json = JsonMapper.builder().build();

    // ───────── 응답 모양 ─────────

    /** 결제창을 띄울 값. paymentRequestKey를 토스 orderId로 보낸다(결제 시도마다 다름) */
    public record Started(long orderId, String paymentRequestKey, int amount, String orderName, String paymentMethod,
                          String customerName, Integer virtualAccountValidHours, LocalDateTime paymentExpiresAt) {
    }

    /** 가상계좌 정보 응답 모양: 은행코드·은행이름·계좌번호(복호화한 값)·입금기한·입금일시 */
    public record VirtualAccountView(String bankCode, String bankName, String accountNumber, LocalDateTime depositExpiresAt,
                                     LocalDateTime depositedAt) {
    }

    /** 결제 1건을 화면에 보여 줄 응답 모양: 수단·상태·요청/승인/취소 금액·실패 사유·매출전표 주소·가상계좌 정보 */
    public record PaymentView(long paymentId, String paymentMethodCode, String paymentStatusCode, String paymentStatusName,
                              int requestedAmount, Integer approvedAmount, int canceledTotalAmount, LocalDateTime approvedAt,
                              String failureCode, String failureContent, String salesSlipUrl, VirtualAccountView virtualAccount) {
    }

    /** 결제 뒤 일부 취소할 때 받는 값: 취소할 주문상품 번호와 수량 */
    public record CancelPart(Long orderItemId, Integer quantity) {
    }

    /** 결제 뒤 취소(환불) 결과 응답 모양: 환불 번호·상품 몫·배송비 환불·처음 배송비 차감·환불금액·상태·환불기한·취소된 주문상품 번호들 */
    public record RefundView(long refundId, int refundItemTotalAmount, int deliveryFeeRefundAmount,
                             int initialDeliveryFeeDeductionAmount, int refundAmount, String refundStatusCode,
                             LocalDateTime refundDueAt, List<Long> canceledOrderItemIds) {
    }

    // ───────── 결제하기 ─────────

    /**
     * 결제하기를 누를 때마다 결제 1줄(준비). 주문 결제 수납이 대기이고 기한 전이며 진행 중·성공한 결제가 없을 때만(조건 87·95).
     * 상점은 지금 사용 기간 안인 상점(조건 236).
     */
    @Transactional
    public Started start(long orderId, String method, String ipAddress) {
        LocalDateTime now = now();
        var o = lockOrder(orderId);
        Rules.check(method != null && codes.exists("PAY_METHOD", method), "INVALID_PAYMENT_METHOD", "결제수단을 확인해 주세요");
        if (!allItems(orderId, "PENDING")) throw ApiException.conflict("NOT_PAYABLE", "결제할 수 없는 주문입니다");
        LocalDateTime expires = (LocalDateTime) o.get("payment_expires_at");
        if (expires == null || !expires.isAfter(now)) throw ApiException.conflict("PAYMENT_EXPIRED", "결제기한이 지났습니다");
        var c = orderCollection(orderId, true);
        if (!"PENDING".equals(c.get("collection_status_code"))) throw ApiException.conflict("NOT_PAYABLE", "결제할 수 없는 주문입니다");
        long collectionId = num(c, "payment_collection_id");
        Integer active = jdbc.queryForObject("SELECT COUNT(*) FROM payment WHERE payment_collection_id = ? "
                + "AND payment_status_code IN ('IN_PROGRESS','WAITING_DEPOSIT','PAID','PARTIAL_CANCELED')", Integer.class, collectionId);
        if (active != null && active > 0) throw ApiException.conflict("PAYMENT_IN_PROGRESS", "이미 진행 중인 결제가 있습니다");

        long merchantId = activeMerchant(now);
        String key = UUID.randomUUID().toString().replace("-", "");
        int amount = (int) num(c, "collection_amount");
        jdbc.update("INSERT INTO payment (payment_collection_id, payment_request_key, payment_provider_merchant_id, "
                        + "payment_method_code, payment_status_code, requested_payment_amount, payment_requested_at, "
                        + "payment_ip_address, created_at, updated_at) VALUES (?,?,?,?, 'READY', ?,?,?,?,?)",
                collectionId, key, merchantId, method, amount, now, Rules.trimToNull(ipAddress), now, now);

        Integer validHours = null;
        if ("VIRTUAL_ACCOUNT".equals(method)) validHours = Math.max(1, depositMinutes(now) / 60);
        return new Started(orderId, key, amount, orderName(orderId), method, ordererName(orderId), validHours, expires);
    }

    /** 결제 요청키로 주문번호 찾기(컨트롤러가 내 주문인지 확인할 때) */
    @Transactional(readOnly = true)
    public long orderIdOfRequestKey(String requestKey) {
        return jdbc.query("SELECT pc.order_id FROM payment p JOIN payment_collection pc ON pc.payment_collection_id = p.payment_collection_id "
                        + "WHERE p.payment_request_key = ?", (rs, i) -> rs.getLong(1), requestKey == null ? "" : requestKey)
                .stream().findFirst().orElseThrow(() -> ApiException.notFound("PAYMENT_NOT_FOUND", "결제를 찾을 수 없습니다"));
    }

    // ───────── 승인 ─────────

    /**
     * 결제창 인증이 끝나 돌아오면 승인. 승인 전에 금액(요청금액 = 수납금액 = 돌아온 금액)과 기한을 확인(조건 95).
     * 응답이 끊기면 새로 승인하지 않고 재조회(조건 97·233). guestCartTokenHash는 비회원 장바구니를 지울 때만.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public PaymentView confirm(String requestKey, String paymentKey, Integer amount, String guestCartTokenHash) {
        return confirm(requestKey, paymentKey, amount, guestCartTokenHash, null);
    }

    /** pendingAddress: 결제 뒤 배송지 변경의 새 주소(세션에 둔 것). 추가배송비 결제가 완료되면 같은 트랜잭션에서 바꿈(결제 조건 273) */
    @Transactional(noRollbackFor = ApiException.class)
    public PaymentView confirm(String requestKey, String paymentKey, Integer amount, String guestCartTokenHash,
                               com.shoppingmall.order.service.OrderService.Recipient pendingAddress) {
        PENDING_ADDRESS.set(pendingAddress);
        String status = "ERROR";
        try {
            PaymentView v = confirmNow(requestKey, paymentKey, amount, guestCartTokenHash);
            status = v.paymentStatusCode();
            return v;
        } finally {
            metrics.paymentConfirm(status);
            PENDING_ADDRESS.remove();
        }
    }

    /**
     * confirm의 실제 승인 처리: 주문을 잠그고 금액·기한을 확인한 뒤 대행사에 승인을 요청하고,
     * 응답(성공·실패·응답 없음)에 따라 반영·실패 처리·재조회를 한 다음 결제 화면 값을 돌려줌
     */
    private PaymentView confirmNow(String requestKey, String paymentKey, Integer amount, String guestCartTokenHash) {
        long orderId = orderIdOfRequestKey(requestKey);
        lockOrder(orderId);
        var p = jdbc.queryForMap("SELECT * FROM payment WHERE payment_request_key = ? FOR UPDATE", requestKey);
        long payId = num(p, "payment_id");
        Rules.check(paymentKey != null && !paymentKey.isBlank() && paymentKey.length() <= 200, "INVALID_PAYMENT_KEY", "결제 정보가 올바르지 않습니다");
        if (!"READY".equals(p.get("payment_status_code"))) {
            // 같은 결제를 다시 승인하려 하면 지금 상태를 돌려줌(새로고침 등)
            if (!paymentKey.equals(p.get("provider_payment_key"))) throw ApiException.conflict("PAYMENT_ALREADY_HANDLED", "이미 처리된 결제입니다");
            return view(payId);
        }
        LocalDateTime now = now();
        var c = jdbc.queryForMap("SELECT * FROM payment_collection WHERE payment_collection_id = ? FOR UPDATE", p.get("payment_collection_id"));
        int requested = (int) num(p, "requested_payment_amount");
        if (amount == null || amount != requested || requested != num(c, "collection_amount")) {
            fail(payId, "AMOUNT_MISMATCH", "결제 금액이 주문 금액과 다릅니다", now);
            return view(payId);
        }
        if (Set.of("EXTRA_DELIVERY", "EXCHANGE_DELIVERY", "RESEND_DELIVERY").contains(c.get("collection_reason_code"))) {
            // 추가배송비·교환 왕복 배송비·되돌아온 물건 왕복 배송비: 수납이 대기이고 납부기한 전(결제 조건 273, 216, 조건 182)
            LocalDateTime due = (LocalDateTime) c.get("collection_due_at");
            if (!"PENDING".equals(c.get("collection_status_code")) || due == null || !due.isAfter(now)) {
                fail(payId, "NOT_PAYABLE", "납부기한이 지났거나 취소된 추가 결제입니다", now);
                return view(payId);
            }
        } else {
            LocalDateTime expires = (LocalDateTime) jdbc.queryForMap("SELECT payment_expires_at FROM orders WHERE order_id = ?", orderId)
                    .get("payment_expires_at");
            if (!payable(orderId) || expires == null || !expires.isAfter(now)) {
                fail(payId, "NOT_PAYABLE", "결제기한이 지났거나 취소된 주문입니다", now);
                return view(payId);
            }
        }
        jdbc.update("UPDATE payment SET payment_status_code = 'IN_PROGRESS', provider_payment_key = ?, updated_at = ? WHERE payment_id = ?",
                paymentKey, now, payId);

        GatewayResponse r = metrics.gateway("APPROVE", () -> gateway.confirm(paymentKey, requestKey, amount));
        logRequest(payId, null, "APPROVE", r);
        if (!r.responded()) {
            lookupAndApply(payId, guestCartTokenHash);
        } else if (r.ok()) {
            apply(payId, parse(r.responseText()), guestCartTokenHash);
        } else {
            Map<String, Object> err = parse(r.responseText());
            String code = str(err, "code");
            // 이미 처리된 결제라고 하면 재조회로 결과를 맞춤
            if ("ALREADY_PROCESSED_PAYMENT".equals(code)) lookupAndApply(payId, guestCartTokenHash);
            else fail(payId, code == null ? "HTTP_" + r.httpStatus() : code, str(err, "message"), now());
        }
        return view(payId);
    }

    /** 주문의 진행 중 결제를 대행사에 다시 조회해 맞춤(개발 PC에서 가상계좌 입금 확인, 5-4 ★3) */
    @Transactional(noRollbackFor = ApiException.class)
    public PaymentView refresh(long orderId) {
        lockOrder(orderId);
        var list = jdbc.queryForList("SELECT p.payment_id FROM payment p JOIN payment_collection pc "
                + "ON pc.payment_collection_id = p.payment_collection_id WHERE pc.order_id = ? AND pc.collection_reason_code = 'ORDER' "
                + "AND p.payment_status_code IN ('IN_PROGRESS','WAITING_DEPOSIT') ORDER BY p.payment_id DESC LIMIT 1", Long.class, orderId);
        if (list.isEmpty()) throw ApiException.notFound("PAYMENT_NOT_FOUND", "확인할 결제가 없습니다");
        lookupAndApply(list.get(0), null);
        return view(list.get(0));
    }

    /** 응답이 끊긴 승인중 결제를 다시 조회(자동 작업). 이미 잠긴 주문 아래에서 부른다 */
    void lookupAndApply(long payId, String guestCartTokenHash) {
        String key = (String) jdbc.queryForMap("SELECT provider_payment_key FROM payment WHERE payment_id = ?", payId).get("provider_payment_key");
        if (key == null) return;
        GatewayResponse r = metrics.gateway("LOOKUP", () -> gateway.lookup(key));
        logRequest(payId, null, "LOOKUP", r);
        if (r.ok()) apply(payId, parse(r.responseText()), guestCartTokenHash);
        else if ("NOT_FOUND_PAYMENT".equals(errorCode(r))) {
            // 대행사에 그런 결제가 없음: 승인중이면 실패로(다시 묻지 않음). ★ 설계 필요(설계에_알릴것 29)
            jdbc.update("UPDATE payment SET payment_status_code = 'FAILED', payment_failed_at = ?, payment_failure_code = 'NOT_FOUND_PAYMENT', "
                    + "payment_failure_content = '대행사에 없는 결제', updated_at = ? WHERE payment_id = ? AND payment_status_code = 'IN_PROGRESS'",
                    now(), now(), payId);
        }
    }

    /** 대행사가 알려 준 결제 상태를 우리 결제에 반영(승인 응답·재조회·통지 모두 여기로) */
    String apply(long payId, Map<String, Object> t, String guestCartTokenHash) {
        var p = jdbc.queryForMap("SELECT * FROM payment WHERE payment_id = ? FOR UPDATE", payId);
        String ours = (String) p.get("payment_status_code");
        String theirs = str(t, "status");
        LocalDateTime now = now();
        switch (theirs == null ? "" : theirs) {
            case "DONE" -> {
                if (Set.of("PAID", "PARTIAL_CANCELED", "CANCELED").contains(ours)) return "이미 완료";
                paid(p, t, guestCartTokenHash, now);
                return "완료";
            }
            case "WAITING_FOR_DEPOSIT" -> {
                if (Set.of("READY", "IN_PROGRESS").contains(ours)) {
                    issueVirtualAccount(p, t, guestCartTokenHash, now);
                    return "가상계좌 발급";
                }
                // 입금 오류(완료 → 입금대기, 조건 100·155)는 아직 만들지 않음
                return "WAITING_DEPOSIT".equals(ours) ? "입금 대기" : "처리 안 함: 입금 오류";
            }
            case "ABORTED" -> {
                if (Set.of("READY", "IN_PROGRESS").contains(ours)) {
                    var f = map(t, "failure");
                    fail(payId, f == null || str(f, "code") == null ? "ABORTED" : str(f, "code"), f == null ? null : str(f, "message"), now);
                }
                return "실패";
            }
            case "EXPIRED" -> {
                if (Set.of("READY", "IN_PROGRESS").contains(ours)) expire(payId, now);
                return "기한만료";
            }
            default -> {
                return "처리 안 함: " + theirs;
            }
        }
    }

    /**
     * 승인(또는 가상계좌 입금) 완료: 결제 완료 + 수단별 상세 + 수납 완료 + 주문상품 PENDING → PREPARING(조건 89·108·215, 주문 조건 34).
     * 승인금액이 요청금액과 다르면 바로 전액 취소(조건 95), 이미 취소·기한만료된 주문에 돈이 들어오면 전액 취소(조건 96·100).
     */
    private void paid(Map<String, Object> p, Map<String, Object> t, String guestCartTokenHash, LocalDateTime now) {
        long payId = num(p, "payment_id");
        String before = (String) p.get("payment_status_code");
        int approved = intOr(t, "totalAmount", 0);
        LocalDateTime approvedAt = time(str(t, "approvedAt"), now);
        String method = methodCode(t, (String) p.get("payment_method_code"));
        var discount = map(t, "discount");
        var transfer = map(t, "transfer");
        var receipt = map(t, "receipt");
        Boolean partial = t.get("isPartialCancelable") instanceof Boolean b ? b : Boolean.TRUE;
        jdbc.update("UPDATE payment SET payment_status_code = 'PAID', payment_method_code = ?, approved_payment_amount = ?, "
                        + "payment_approved_at = ?, instant_discount_amount = ?, is_partial_cancelable = ?, payment_bank_code = ?, "
                        + "sales_slip_url = ?, payment_failed_at = NULL, payment_expired_at = NULL, payment_failure_code = NULL, "
                        + "payment_failure_content = NULL, updated_at = ? WHERE payment_id = ?",
                method, approved, approvedAt, discount == null ? 0 : intOr(discount, "amount", 0), partial,
                "TRANSFER".equals(method) && transfer != null ? str(transfer, "bankCode") : null,
                receipt == null ? null : str(receipt, "url"), now, payId);

        // 수단별 상세(조건 108)
        var card = map(t, "card");
        if (card != null) {
            int months = intOr(card, "installmentPlanMonths", 0);
            jdbc.update("INSERT INTO payment_card (payment_id, card_company_code, card_type_code, card_paid_amount, masked_card_number, "
                            + "installment_month_count, is_interest_free, card_approval_number, created_at, updated_at) VALUES (?,?,?,?,?,?,?,?,?,?)",
                    payId, str(card, "issuerCode"), cardType(str(card, "cardType")), intOr(card, "amount", approved), str(card, "number"),
                    months, Boolean.TRUE.equals(card.get("isInterestFree")), str(card, "approveNo"), now, now);
        }
        var easy = map(t, "easyPay");
        if (easy != null)
            jdbc.update("INSERT INTO payment_easy (payment_id, easy_payment_paid_amount, easy_payment_discount_amount, created_at, updated_at) "
                    + "VALUES (?,?,?,?,?)", payId, intOr(easy, "amount", 0), intOr(easy, "discountAmount", 0), now, now);
        var va = map(t, "virtualAccount");
        if ("VIRTUAL_ACCOUNT".equals(method) && va != null)
            jdbc.update("UPDATE payment_virtual_account SET deposited_at = ?, depositor_name = ?, updated_at = ? WHERE payment_id = ?",
                    approvedAt, enc(Rules.trimToNull(str(va, "depositorName"))), now, payId);

        long collectionId = num(p, "payment_collection_id");
        long orderId = jdbc.queryForObject("SELECT order_id FROM payment_collection WHERE payment_collection_id = ?", Long.class, collectionId);
        if (approved != num(p, "requested_payment_amount")) {
            systemCancel(payId, "AMOUNT_MISMATCH", "승인금액 " + approved + "원이 요청금액과 다름");
            return;
        }
        String collectReason = jdbc.queryForObject("SELECT collection_reason_code FROM payment_collection WHERE payment_collection_id = ?",
                String.class, collectionId);
        if ("EXTRA_DELIVERY".equals(collectReason)) {
            extraDeliveryPaid(payId, collectionId, orderId, now);
            return;
        }
        if ("EXCHANGE_DELIVERY".equals(collectReason) || "RESEND_DELIVERY".equals(collectReason)) {
            exchangeFeePaid(payId, collectionId, now);   // 되돌아온 물건 왕복 배송비도 같음: 대기면 완료, 아니면 전액 취소
            return;
        }
        if (Set.of("EXPIRED", "VOIDED", "FAILED").contains(before) || !payable(orderId)) {
            systemCancel(payId, "LATE_PAYMENT", null);
            return;
        }
        jdbc.update("UPDATE payment_collection SET collection_status_code = 'PAID', collection_completed_at = ?, updated_at = ? "
                + "WHERE payment_collection_id = ?", now, now, collectionId);
        for (Long itemId : jdbc.queryForList("SELECT order_item_id FROM order_item WHERE order_id = ? AND order_item_status_code = 'PENDING'",
                Long.class, orderId)) {
            jdbc.update("UPDATE order_item SET order_item_status_code = 'PREPARING', updated_at = ? WHERE order_item_id = ?", now, itemId);
            orders.history(itemId, "PENDING", "PREPARING", "SYSTEM", null, null);
        }
        jdbc.update("UPDATE orders SET updated_at = ? WHERE order_id = ?", now, orderId);
        // 가상계좌는 발급할 때 이미 지웠다(조건 10)
        if (!"WAITING_DEPOSIT".equals(before)) deleteOrderedCartLines(orderId, guestCartTokenHash);
    }

    /**
     * 가상계좌 발급: 계좌번호 암호화, 입금기한 = 대행사가 준 입금기한(정책 입금기한분수로 요청), 주문 결제기한도 입금기한으로(조건 106, D142). 장바구니를 지움(조건 10)
     */
    private void issueVirtualAccount(Map<String, Object> p, Map<String, Object> t, String guestCartTokenHash, LocalDateTime now) {
        long payId = num(p, "payment_id");
        var va = map(t, "virtualAccount");
        if (va == null || str(va, "accountNumber") == null) {
            fail(payId, "NO_VIRTUAL_ACCOUNT", "가상계좌 정보가 없습니다", now);
            return;
        }
        // 입금기한은 대행사가 실제로 정한 시각(토스 virtualAccount.dueDate). 그 값은 우리가 보낸 정책 시간(validHours)으로 정해진다.
        // 응답에 없을 때만 직접 계산(실제 토스 시험 2026-12-14: 직접 계산하면 47초 어긋남)
        LocalDateTime due = time(str(va, "dueDate"), now.plusMinutes(depositMinutes(now)));
        jdbc.update("UPDATE payment SET payment_status_code = 'WAITING_DEPOSIT', payment_method_code = 'VIRTUAL_ACCOUNT', updated_at = ? "
                + "WHERE payment_id = ?", now, payId);
        jdbc.update("INSERT INTO payment_virtual_account (payment_id, virtual_account_bank_code, virtual_account_number, "
                        + "deposit_expires_at, created_at, updated_at) VALUES (?,?,?,?,?,?)",
                payId, str(va, "bankCode"), crypto.encrypt(str(va, "accountNumber")), due, now, now);
        long orderId = jdbc.queryForObject("SELECT order_id FROM payment_collection WHERE payment_collection_id = ?", Long.class,
                num(p, "payment_collection_id"));
        jdbc.update("UPDATE orders SET payment_expires_at = ?, updated_at = ? WHERE order_id = ?", due, now, orderId);
        deleteOrderedCartLines(orderId, guestCartTokenHash);
    }

    /**
     * 주문출처가 CART인 주문만, 그 주문의 단품과 같은 장바구니 줄을 지움(조건 10, D260).
     * 회원은 회원 장바구니, 비회원은 결제한 브라우저의 장바구니(토큰이 있을 때만).
     */
    private void deleteOrderedCartLines(long orderId, String guestCartTokenHash) {
        var o = jdbc.queryForMap("SELECT member_id, order_source_code FROM orders WHERE order_id = ?", orderId);
        if (!"CART".equals(o.get("order_source_code"))) return;
        String where = o.get("member_id") != null ? "c.member_id = ?" : "c.guest_token_hash = ?";
        Object owner = o.get("member_id") != null ? o.get("member_id") : guestCartTokenHash;
        if (owner == null) return;
        jdbc.update("DELETE ci FROM cart_item ci JOIN cart c ON c.cart_id = ci.cart_id WHERE " + where
                + " AND ci.product_variant_id IN (SELECT product_variant_id FROM order_item WHERE order_id = ?)", owner, orderId);
    }

    /** 결제를 실패(FAILED)로 바꾸고 실패 일시·코드(200자까지)·내용을 적음 */
    private void fail(long payId, String code, String content, LocalDateTime now) {
        jdbc.update("UPDATE payment SET payment_status_code = 'FAILED', payment_failed_at = ?, payment_failure_code = ?, "
                        + "payment_failure_content = ?, updated_at = ? WHERE payment_id = ?",
                now, cut(code, 200), Rules.trimToNull(content), now, payId);
    }

    /** 결제를 기한만료(EXPIRED)로 바꾸고 만료 일시를 적음 */
    private void expire(long payId, LocalDateTime now) {
        jdbc.update("UPDATE payment SET payment_status_code = 'EXPIRED', payment_expired_at = ?, updated_at = ? WHERE payment_id = ?",
                now, now, payId);
    }

    // ───────── 대행사 통지 ─────────

    /**
     * 통지 받기: 원문(암호화)을 남기고, 같은 통지면 받은 횟수만 늘림(조건 121·122). 맞는 결제가 없어도 남김.
     * 통지를 그대로 믿지 않고 대행사에 다시 조회한 결과로 처리(조건 123).
     */
    @Transactional
    public String receiveNotification(String raw) {
        LocalDateTime now = now();
        Map<String, Object> body;
        try {
            body = parse(raw);
        } catch (RuntimeException e) {
            body = Map.of();
        }
        String eventType = str(body, "eventType");
        Map<String, Object> data = map(body, "data");
        String type = "PAYMENT_STATUS_CHANGED".equals(eventType) ? "PAYMENT"
                : "DEPOSIT_CALLBACK".equals(eventType) || (eventType == null && body.containsKey("secret")) ? "DEPOSIT" : "ETC";
        String requestKey = data != null ? str(data, "orderId") : str(body, "orderId");
        String eventId = str(body, "eventId");
        String key = eventId != null ? eventId : sha256(raw);

        Long payId = requestKey == null ? null : jdbc.query("SELECT payment_id FROM payment WHERE payment_request_key = ?",
                (rs, i) -> rs.getLong(1), requestKey).stream().findFirst().orElse(null);
        String mid = data == null ? null : str(data, "mId");
        Long merchantId = mid == null ? null : jdbc.query("SELECT payment_provider_merchant_id FROM payment_provider_merchant "
                + "WHERE payment_provider_code = 'TOSS_PAYMENTS' AND provider_merchant_code = ?", (rs, i) -> rs.getLong(1), mid)
                .stream().findFirst().orElse(null);
        if (merchantId == null && payId != null)
            merchantId = jdbc.queryForObject("SELECT payment_provider_merchant_id FROM payment WHERE payment_id = ?", Long.class, payId);
        if (merchantId == null) merchantId = activeMerchant(now);

        var existing = jdbc.queryForList("SELECT payment_provider_notification_id, notification_status_code FROM payment_provider_notification "
                + "WHERE payment_provider_merchant_id = ? AND notification_key = ? FOR UPDATE", merchantId, key);
        long notiId;
        if (!existing.isEmpty()) {
            notiId = num(existing.get(0), "payment_provider_notification_id");
            jdbc.update("UPDATE payment_provider_notification SET notification_received_count = notification_received_count + 1, "
                    + "updated_at = ? WHERE payment_provider_notification_id = ?", now, notiId);
            if ("DONE".equals(existing.get(0).get("notification_status_code"))) return "DONE";
        } else {
            try {
                jdbc.update("INSERT INTO payment_provider_notification (payment_id, payment_provider_merchant_id, notification_key, "
                                + "notification_type_code, notification_raw_text, notification_received_at, notification_status_code, "
                                + "raw_text_destroy_due_at, created_at, updated_at) VALUES (?,?,?,?,?,?, 'RECEIVED', ?,?,?)",
                        payId, merchantId, key, type, raw == null || raw.isBlank() ? null : crypto.encrypt(raw), now,
                        now.plusDays(RAW_TEXT_KEEP_DAYS), now, now);
            } catch (DuplicateKeyException e) {
                return receiveNotification(raw);
            }
            notiId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        }
        if (payId == null) {
            jdbc.update("UPDATE payment_provider_notification SET notification_status_code = 'UNMATCHED', updated_at = ? "
                    + "WHERE payment_provider_notification_id = ?", now, notiId);
            return "UNMATCHED";
        }
        long orderId = orderIdOfRequestKey(requestKey);
        lockOrder(orderId);
        String paymentKey = (String) jdbc.queryForMap("SELECT provider_payment_key FROM payment WHERE payment_id = ?", payId)
                .get("provider_payment_key");
        if (paymentKey == null) paymentKey = data != null ? str(data, "paymentKey") : null;
        String result;
        if (paymentKey == null) result = null;
        else {
            String lookupKey = paymentKey;
            GatewayResponse r = metrics.gateway("LOOKUP", () -> gateway.lookup(lookupKey));
            logRequest(payId, null, "LOOKUP", r);
            result = r.ok() ? apply(payId, parse(r.responseText()), null) : null;
        }
        if (result == null)
            jdbc.update("UPDATE payment_provider_notification SET payment_id = ?, notification_status_code = 'FAILED', "
                    + "process_failure_content = ?, updated_at = ? WHERE payment_provider_notification_id = ?",
                    payId, "대행사 재조회에 실패함", now, notiId);
        else
            jdbc.update("UPDATE payment_provider_notification SET payment_id = ?, notification_status_code = 'DONE', "
                    + "notification_processed_at = ?, updated_at = ? WHERE payment_provider_notification_id = ?", payId, now, now, notiId);
        return result == null ? "FAILED" : "DONE";
    }

    // ───────── 결제 뒤 취소(환불) ─────────

    /**
     * 결제 뒤(PREPARING·BACKORDERED) 고객 취소: 전체(parts 없음) 또는 일부 수량(주문 조건 35·37·58·59, 환불 조건 146~153).
     * 일부 수량이면 주문상품 줄을 나눠 취소할 몫을 새 줄로 만든다(남는 금액은 원래 줄에).
     * 환불 1건 + 환불상품 + 결제취소 1건. 가상계좌 결제면 고객 환불 계좌 필수(조건 148).
     */
    @Transactional(noRollbackFor = ApiException.class)
    public RefundView cancelPaid(long orderId, List<CancelPart> parts, String orderReasonCode, String reasonContent,
                                 RefundAccount account) {
        // 품절(OUT_OF_STOCK)은 재고가 모자란 상품을 손님이 취소로 고를 때만(조건 241, 5-13): OrderController가 StockService.checkOutOfStockCancel로 확인
        Rules.check(Set.of("CHANGE_OF_MIND", "ETC", "OUT_OF_STOCK").contains(orderReasonCode), "INVALID_CANCEL_REASON", "취소 사유를 골라 주세요");
        String content = Rules.trimToNull(reasonContent);
        Rules.check(!"ETC".equals(orderReasonCode) || content != null, "CANCEL_REASON_REQUIRED", "취소 사유를 적어 주세요");
        return cancelPaidBy(orderId, parts, orderReasonCode, content, account, "CUSTOMER", null);
    }

    /**
     * 관리자가 결제 뒤 출고 전 상품을 취소(5-11). 사유 단순변심·품절·기타(★2), 변경주체·취소주체 ADMIN + 작업자.
     * 가상계좌면 관리자가 손님에게 들은 계좌를 입력(★4)
     */
    @Transactional(noRollbackFor = ApiException.class)
    public RefundView adminCancelPaid(long orderId, List<CancelPart> parts, String orderReasonCode, String reasonContent,
                                      RefundAccount account, long workerId) {
        String content = com.shoppingmall.order.service.OrderService.checkAdminReason(orderReasonCode, reasonContent);
        return cancelPaidBy(orderId, parts, orderReasonCode, content, account, "ADMIN", workerId);
    }

    /**
     * cancelPaid·adminCancelPaid가 함께 쓰는 결제 뒤 취소 본체: 취소할 줄·수량 확인 → 줄 나누기·취소·예약수량 되돌림 →
     * 돌려줄 금액 계산 → 환불·환불상품 저장 → 대행사에 결제취소 요청. actor는 취소주체(CUSTOMER·ADMIN), workerId는 관리자 번호
     */
    private RefundView cancelPaidBy(long orderId, List<CancelPart> parts, String orderReasonCode, String content,
                                    RefundAccount account, String actor, Long workerId) {
        LocalDateTime now = now();
        var o = lockOrder(orderId);
        var items = jdbc.queryForList("SELECT * FROM order_item WHERE order_id = ? ORDER BY order_item_id FOR UPDATE", orderId);
        Map<Long, Map<String, Object>> byId = new LinkedHashMap<>();
        for (var i : items) byId.put(num(i, "order_item_id"), i);

        // 취소할 줄과 수량
        Map<Long, Integer> targets = new LinkedHashMap<>();
        if (parts == null || parts.isEmpty()) {
            for (var i : items)
                if (!"CANCELED".equals(i.get("order_item_status_code"))) targets.put(num(i, "order_item_id"), (int) num(i, "order_quantity"));
        } else {
            for (CancelPart part : parts) {
                Rules.check(part.orderItemId() != null && byId.containsKey(part.orderItemId()) && !targets.containsKey(part.orderItemId()),
                        "INVALID_CANCEL_ITEM", "취소할 상품을 확인해 주세요");
                int max = (int) num(byId.get(part.orderItemId()), "order_quantity");
                Rules.check(part.quantity() != null && part.quantity() >= 1 && part.quantity() <= max, "INVALID_QUANTITY", "취소할 수량을 확인해 주세요");
                targets.put(part.orderItemId(), part.quantity());
            }
        }
        if (targets.isEmpty()) throw ApiException.conflict("NOT_CANCELABLE", "취소할 상품이 없습니다");
        for (long id : targets.keySet()) {
            String s = (String) byId.get(id).get("order_item_status_code");
            if (!"PREPARING".equals(s) && !"BACKORDERED".equals(s))
                throw ApiException.conflict("NOT_CANCELABLE", "배송준비중·재고대기 상품만 취소할 수 있습니다. 출고된 상품은 반품으로 신청해 주세요");
        }
        // 송장을 뽑은 상품은 취소하지 않음(주문 조건 35·36, 배송 170, D290)
        Set<Long> printed = deliveries.printedItemIds(orderId);
        for (long id : targets.keySet())
            if (printed.contains(id))
                throw ApiException.conflict("INVOICE_PRINTED", "송장을 뽑은 상품은 취소할 수 없습니다. 받으신 뒤 반품으로 신청해 주세요");

        var pay = jdbc.queryForList("SELECT p.* FROM payment p JOIN payment_collection pc ON pc.payment_collection_id = p.payment_collection_id "
                + "WHERE pc.order_id = ? AND pc.collection_reason_code = 'ORDER' AND p.payment_status_code IN ('PAID','PARTIAL_CANCELED') "
                + "FOR UPDATE", orderId);
        if (pay.isEmpty()) throw new IllegalStateException("결제 완료된 결제가 없습니다: 주문 " + orderId);
        var p = pay.get(0);
        long payId = num(p, "payment_id");
        // 모두 취소하면 따로 낸 추가배송비 결제도 돌려줌(결제 조건 218, D222): 같은 환불의 배송비환불 + 그 결제의 결제취소
        boolean all = items.stream().filter(i -> !"CANCELED".equals(i.get("order_item_status_code")))
                .allMatch(i -> targets.getOrDefault(num(i, "order_item_id"), 0) == num(i, "order_quantity"));
        var extras = !all ? List.<Map<String, Object>>of() : jdbc.queryForList("SELECT p.*, p.approved_payment_amount - p.canceled_total_amount "
                + "- (SELECT COALESCE(SUM(x.cancel_amount),0) FROM payment_cancel x WHERE x.payment_id = p.payment_id AND x.cancel_status_code = 'REQUESTED') "
                + "AS balance FROM payment p JOIN payment_collection pc ON pc.payment_collection_id = p.payment_collection_id "
                + "WHERE pc.order_id = ? AND pc.collection_reason_code = 'EXTRA_DELIVERY' AND pc.collection_status_code = 'PAID' "
                + "AND p.payment_status_code IN ('PAID','PARTIAL_CANCELED') ORDER BY p.payment_id FOR UPDATE", orderId)
                .stream().filter(x -> num(x, "balance") > 0).toList();
        boolean va = "VIRTUAL_ACCOUNT".equals(p.get("payment_method_code"))
                || extras.stream().anyMatch(x -> "VIRTUAL_ACCOUNT".equals(x.get("payment_method_code")));
        RefundAccount acc = va ? checkAccount(account) : null;

        // 줄 나누기(주문 조건 37·59) 후 취소(조건 35·58)
        String history = orderReasonCode;
        List<Long> canceled = new ArrayList<>();
        int itemTotal = 0;
        for (var e : targets.entrySet()) {
            var line = byId.get(e.getKey());
            long lineId = e.getKey();
            if (e.getValue() < num(line, "order_quantity")) {
                if (line.get("origin_order_item_id") != null)
                    throw ApiException.conflict("NOT_SPLITTABLE", "이미 나눈 상품은 다시 나눠 취소할 수 없습니다");
                lineId = split(line, e.getValue(), now);
            }
            String from = (String) line.get("order_item_status_code");
            jdbc.update("UPDATE order_item SET order_item_status_code = 'CANCELED', updated_at = ? WHERE order_item_id = ?", now, lineId);
            orders.history(lineId, from, "CANCELED", actor, history, content, workerId);
            jdbc.update("UPDATE product_variant SET reserved_quantity = reserved_quantity - ?, updated_at = ? WHERE product_variant_id = ?",
                    e.getValue(), now, line.get("product_variant_id"));
            itemTotal += jdbc.queryForObject("SELECT order_item_payment_amount FROM order_item WHERE order_item_id = ?", Integer.class, lineId);
            canceled.add(lineId);
        }
        jdbc.update("UPDATE orders SET updated_at = ? WHERE order_id = ?", now, orderId);

        // 돌려줄 금액(환불 조건 147, D177·D185)
        int approved = (int) num(p, "approved_payment_amount");
        Integer pending = jdbc.queryForObject("SELECT COALESCE(SUM(cancel_amount),0) FROM payment_cancel WHERE payment_id = ? "
                + "AND cancel_status_code = 'REQUESTED'", Integer.class, payId);
        int balance = approved - (int) num(p, "canceled_total_amount") - (pending == null ? 0 : pending);   // 조건 117
        var remaining = jdbc.queryForList("SELECT sale_unit_price, order_quantity, coupon_discount_amount FROM order_item "
                + "WHERE order_id = ? AND order_item_status_code <> 'CANCELED'", orderId);
        int deliveryRefund = 0, deduction = 0, refundAmount;
        if (remaining.isEmpty()) {
            // 모두 취소: 낸 배송비까지 남은 결제 금액을 모두 돌려줌
            refundAmount = balance;
            deliveryRefund = balance - itemTotal;
        } else {
            // 남은 상품이 무료 배송 기준 아래로 내려가면 처음 면제한 배송비를 뺌(이미 뺀 만큼은 다시 빼지 않음)
            int remainingTotal = remaining.stream().mapToInt(r -> (int) (num(r, "sale_unit_price") * num(r, "order_quantity")
                    - num(r, "coupon_discount_amount"))).sum();
            // 품절로 취소하면 손님 잘못이 아니므로 빼지 않음(5-11 ★3, 설계에 알릴 것 56)
            int should = num(o, "delivery_fee_amount") == 0 && !"OUT_OF_STOCK".equals(orderReasonCode)
                    ? policies.deliveryFee(remainingTotal, (LocalDateTime) o.get("ordered_at")) : 0;
            Integer prior = jdbc.queryForObject("SELECT COALESCE(SUM(initial_delivery_fee_deduction_amount),0) FROM refund "
                    + "WHERE order_id = ? AND refund_status_code <> 'FAILED'", Integer.class, orderId);
            deduction = Math.max(0, should - (prior == null ? 0 : prior));
            refundAmount = itemTotal - deduction;
        }
        if (refundAmount < 0) {
            log.warn("환불금액이 0보다 작아 만들지 않음(관리자 확인 필요): 주문 {}, {}원", orderId, refundAmount);
            throw ApiException.conflict("REFUND_NEGATIVE", "온라인으로 취소할 수 없는 주문입니다. 고객센터로 문의해 주세요");
        }
        if (refundAmount > balance) throw new IllegalStateException("환불금액이 남은 결제 금액보다 큽니다: 주문 " + orderId);
        if (refundAmount > 0 && refundAmount < balance && Boolean.FALSE.equals(p.get("is_partial_cancelable")))
            throw ApiException.conflict("PARTIAL_CANCEL_NOT_ALLOWED", "이 결제는 전체 취소만 할 수 있습니다");

        int orderPart = refundAmount;
        int extraTotal = extras.stream().mapToInt(x -> (int) num(x, "balance")).sum();
        deliveryRefund += extraTotal;
        refundAmount += extraTotal;

        String payReason = switch (orderReasonCode) {
            case "CHANGE_OF_MIND" -> "CUSTOMER";
            case "OUT_OF_STOCK" -> "OUT_OF_STOCK";
            default -> "ETC";
        };
        LocalDateTime due = businessDays.plus(now, REFUND_BUSINESS_DAYS);
        jdbc.update("INSERT INTO refund (order_id, refund_reason_code, refund_item_total_amount, delivery_fee_refund_amount, "
                        + "initial_delivery_fee_deduction_amount, refund_amount, refund_due_at, refund_status_code, refund_bank_code, "
                        + "refund_account_number, refund_account_holder_name, refund_requested_at, worker_id, created_at, created_by, updated_at, updated_by) "
                        + "VALUES (?,?,?,?,?,?,?, 'REQUESTED', ?,?,?,?,?,?,?,?,?)",
                orderId, payReason, itemTotal, deliveryRefund, deduction, refundAmount, due,
                acc == null ? null : acc.bankCode(), acc == null ? null : crypto.encrypt(acc.accountNumber()),
                acc == null ? null : crypto.encrypt(acc.holderName()), now, workerId, now, workerId, now, workerId);
        long refundId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        for (long lineId : canceled)
            jdbc.update("INSERT INTO refund_item (refund_id, order_item_id, refund_quantity, refund_item_amount, created_at, updated_at) "
                    + "SELECT ?, order_item_id, order_quantity, order_item_payment_amount, ?, ? FROM order_item WHERE order_item_id = ?",
                    refundId, now, now, lineId);

        if (refundAmount == 0) {
            jdbc.update("UPDATE refund SET refund_status_code = 'DONE', refund_completed_at = ?, updated_at = ? WHERE refund_id = ?", now, now, refundId);
        } else {
            jdbc.update("UPDATE refund SET refund_status_code = 'IN_PROGRESS', updated_at = ? WHERE refund_id = ?", now, refundId);
            if (orderPart > 0) requestCancel(payId, refundId, orderPart, payReason, content, actor, acc, workerId);
            for (var x : extras)
                requestCancel(num(x, "payment_id"), refundId, (int) num(x, "balance"), payReason, content, actor,
                        "VIRTUAL_ACCOUNT".equals(x.get("payment_method_code")) ? acc : null, workerId);
        }
        var rf = jdbc.queryForMap("SELECT * FROM refund WHERE refund_id = ?", refundId);
        return new RefundView(refundId, itemTotal, deliveryRefund, deduction, refundAmount, (String) rf.get("refund_status_code"), due, canceled);
    }

    /** 환불 계좌 확인: 은행코드는 코드표에, 계좌번호 숫자만 20자, 예금주 60자(토스 결제 취소 refundReceiveAccount) */
    private RefundAccount checkAccount(RefundAccount a) {
        Rules.check(a != null, "REFUND_ACCOUNT_REQUIRED", "가상계좌로 낸 돈을 돌려받을 계좌를 입력해 주세요");
        Rules.check(a.bankCode() != null && codes.exists("BANK", a.bankCode()), "INVALID_BANK", "은행을 골라 주세요");
        Rules.check(a.accountNumber() != null && a.accountNumber().matches("\\d{1,20}"), "INVALID_ACCOUNT_NUMBER", "계좌번호를 숫자만 입력해 주세요");
        String holder = Rules.trimToNull(a.holderName());
        Rules.check(holder != null && holder.length() <= 60, "INVALID_HOLDER_NAME", "예금주를 입력해 주세요");
        return new RefundAccount(a.bankCode(), a.accountNumber(), holder);
    }

    /**
     * 주문상품 줄 나누기(주문 조건 37·59): 취소할 수량 q를 새 줄로. 쿠폰·적립금 몫은 수량 비율로 내림, 남는 금액은 원래 줄에.
     * 새 줄의 원주문상품번호 = 원래 줄. 새 줄의 상태이력 첫 줄을 남긴다. 재고대기(5-13)도 씀.
     */
    public long split(Map<String, Object> line, int q, LocalDateTime now) {
        long id = num(line, "order_item_id");
        int n = (int) num(line, "order_quantity");
        int normal = (int) num(line, "normal_unit_price"), sale = (int) num(line, "sale_unit_price");
        int coupon = (int) ((long) num(line, "coupon_discount_amount") * q / n);
        int point = (int) ((long) num(line, "point_discount_amount") * q / n);
        int ep = (int) ((long) num(line, "expected_product_point_amount") * q / n);
        int em = (int) ((long) num(line, "expected_member_point_amount") * q / n);
        int ec = (int) ((long) num(line, "expected_coupon_point_amount") * q / n);
        int pay = sale * q - coupon - point;
        String status = (String) line.get("order_item_status_code");
        jdbc.update("INSERT INTO order_item (order_id, product_variant_id, origin_order_item_id, product_name, color_name, size_name, "
                        + "product_variant_code, order_quantity, normal_unit_price, sale_unit_price, product_discount_amount, "
                        + "coupon_discount_amount, point_discount_amount, order_item_payment_amount, expected_product_point_amount, "
                        + "expected_member_point_amount, expected_coupon_point_amount, order_item_status_code, created_at, updated_at) "
                        + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                line.get("order_id"), line.get("product_variant_id"), id, line.get("product_name"), line.get("color_name"),
                line.get("size_name"), line.get("product_variant_code"), q, normal, sale, (normal - sale) * q, coupon, point, pay,
                ep, em, ec, status, now, now);
        long newId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        orders.history(newId, null, status, "CUSTOMER", null, null);
        int left = n - q;
        jdbc.update("UPDATE order_item SET order_quantity = ?, product_discount_amount = ?, coupon_discount_amount = coupon_discount_amount - ?, "
                        + "point_discount_amount = point_discount_amount - ?, order_item_payment_amount = order_item_payment_amount - ?, "
                        + "expected_product_point_amount = expected_product_point_amount - ?, expected_member_point_amount = expected_member_point_amount - ?, "
                        + "expected_coupon_point_amount = expected_coupon_point_amount - ?, updated_at = ? WHERE order_item_id = ?",
                left, (normal - sale) * left, coupon, point, pay, ep, em, ec, now, id);
        return newId;
    }

    /**
     * 시스템이 남은 금액을 모두 취소(금액 불일치·기한 뒤 입금, 조건 95·100). 환불 없이 결제취소만(refund_id 빈칸, D185).
     * 가상계좌는 고객 환불 계좌가 있어야 토스가 돌려주므로 자동으로 하지 못하고 기록만 남긴다(◆, 설계에 알릴 것).
     */
    private void systemCancel(long payId, String reasonCode, String content) {
        var p = jdbc.queryForMap("SELECT * FROM payment WHERE payment_id = ?", payId);
        int balance = (int) (num(p, "approved_payment_amount") - num(p, "canceled_total_amount"));
        if (balance <= 0) return;
        if ("VIRTUAL_ACCOUNT".equals(p.get("payment_method_code"))) {
            // 토스는 입금된 가상계좌를 취소할 때 고객 환불 계좌가 필수: 늦은 입금이면 환불을 요청 상태로 두고 손님에게 계좌를 받음(조건 272)
            if ("LATE_PAYMENT".equals(reasonCode)) lateRefund(p, balance);
            else log.warn("가상계좌 결제 {}를 자동 취소해야 하나 고객 환불 계좌가 없어 관리자 처리 필요({})", payId, reasonCode);
            return;
        }
        requestCancel(payId, null, balance, reasonCode, content, "SYSTEM", null);
    }

    /**
     * 결제취소 1줄(요청)을 만들고 대행사에 보냄. 멱등키 = 취소요청키(조건 111). 응답이 끊기면 재조회로 정함(조건 233).
     */
    private long requestCancel(long payId, Long refundId, int amount, String reasonCode, String content, String actor, RefundAccount acc) {
        return requestCancel(payId, refundId, amount, reasonCode, content, actor, acc, null);
    }

    /** 결제취소 1줄(요청)을 저장하고 sendCancel로 대행사에 보냄. workerId가 있으면 작업자로 함께 적음. 새 결제취소 번호를 돌려줌 */
    private long requestCancel(long payId, Long refundId, int amount, String reasonCode, String content, String actor, RefundAccount acc,
                               Long workerId) {
        LocalDateTime now = now();
        String key = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO payment_cancel (payment_id, refund_id, cancel_request_key, cancel_amount, cancel_status_code, "
                        + "cancel_reason_code, cancel_reason_content, cancel_actor_code, worker_id, cancel_requested_at, cancel_attempt_count, "
                        + "created_at, created_by, updated_at, updated_by) VALUES (?,?,?,?, 'REQUESTED', ?,?,?,?,?, 1, ?,?,?,?)",
                payId, refundId, key, amount, reasonCode, content, actor, workerId, now, now, workerId, now, workerId);
        long cancelId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        sendCancel(cancelId, acc);
        return cancelId;
    }

    /** 요청 상태 결제취소 1줄을 대행사에 보내고 응답대로 완료·실패·재조회(조건 111·143·233) */
    private void sendCancel(long cancelId, RefundAccount acc) {
        var c = jdbc.queryForMap("SELECT * FROM payment_cancel WHERE payment_cancel_id = ?", cancelId);
        long payId = num(c, "payment_id");
        String content = (String) c.get("cancel_reason_content");
        String paymentKey = (String) jdbc.queryForMap("SELECT provider_payment_key FROM payment WHERE payment_id = ?", payId).get("provider_payment_key");
        String reason = cut(content != null ? content : codes.names("PAY_CANCEL_RSN").get((String) c.get("cancel_reason_code")), CANCEL_REASON_MAX);   // 조건 143
        GatewayResponse r = metrics.gateway("CANCEL", () -> gateway.cancel(paymentKey, reason, (int) num(c, "cancel_amount"), (String) c.get("cancel_request_key"), acc));
        logRequest(payId, cancelId, "CANCEL", r);
        if (!r.responded()) resolveCancel(cancelId);
        else if (r.ok()) completeCancel(cancelId, parse(r.responseText()));
        else {
            Map<String, Object> err = parse(r.responseText());
            failCancel(cancelId, str(err, "code") == null ? "HTTP_" + r.httpStatus() : str(err, "code"), str(err, "message"));
        }
    }

    /**
     * 실패한 결제취소 다시 시도(5-12 ★1 A): 같은 줄을 요청으로 되돌리고 시도횟수 + 1, 새 취소요청키로 다시 보냄.
     * 토스는 같은 멱등키면 첫 실패 응답만 돌려주고, 키를 바꿔 다시 보낼 때는 원인을 먼저 확인하라고 함(멱등키 문서) → 확인 내용 필수.
     * 같은 환불에 가상계좌 환불 실패가 있으면 다시 시도하지 않음(★2 A: 관리자 확인 필요, 설계에 알릴 것 58)
     */
    @Transactional(noRollbackFor = ApiException.class)
    public String retryCancel(long refundId, long cancelId, String checkContent, long workerId) {
        var rfs = jdbc.queryForList("SELECT order_id FROM refund WHERE refund_id = ?", Long.class, refundId);
        if (rfs.isEmpty()) throw ApiException.notFound("REFUND_NOT_FOUND", "환불을 찾을 수 없습니다");
        lockOrder(rfs.get(0));
        var rf = jdbc.queryForMap("SELECT * FROM refund WHERE refund_id = ? FOR UPDATE", refundId);
        var cs = jdbc.queryForList("SELECT * FROM payment_cancel WHERE payment_cancel_id = ? AND refund_id = ? FOR UPDATE", cancelId, refundId);
        if (cs.isEmpty()) throw ApiException.notFound("CANCEL_NOT_FOUND", "결제취소를 찾을 수 없습니다");
        var c = cs.get(0);
        String check = Rules.trimToNull(checkContent);
        Rules.check(check != null && check.length() <= 500, "CHECK_CONTENT_REQUIRED", "실패 원인을 확인한 내용을 500자 안으로 적어 주세요");
        if (!"FAILED".equals(rf.get("refund_status_code")) || !"FAILED".equals(c.get("cancel_status_code")))
            throw ApiException.conflict("NOT_RETRYABLE", "실패한 환불의 실패한 결제취소만 다시 보낼 수 있습니다");
        Integer vaFailed = jdbc.queryForObject("SELECT COUNT(*) FROM payment_cancel WHERE refund_id = ? "
                + "AND virtual_account_refund_status_code IN ('FAILED','PARTIAL_FAILED')", Integer.class, refundId);
        if (vaFailed != null && vaFailed > 0)
            throw ApiException.conflict("VA_REFUND_FAILED", "가상계좌 환불이 실패한 환불은 다시 보낼 수 없습니다. 관리자 확인이 필요합니다");
        long payId = num(c, "payment_id");
        var p = jdbc.queryForMap("SELECT * FROM payment WHERE payment_id = ? FOR UPDATE", payId);
        Integer pending = jdbc.queryForObject("SELECT COALESCE(SUM(cancel_amount),0) FROM payment_cancel WHERE payment_id = ? "
                + "AND cancel_status_code = 'REQUESTED'", Integer.class, payId);
        int balance = (int) (num(p, "approved_payment_amount") - num(p, "canceled_total_amount")) - (pending == null ? 0 : pending);   // 조건 117
        if (num(c, "cancel_amount") > balance)
            throw ApiException.conflict("NOT_ENOUGH_BALANCE", "결제의 남은 금액이 모자라 다시 보낼 수 없습니다. 대행사에서 확인해 주세요");
        RefundAccount acc = null;
        if ("VIRTUAL_ACCOUNT".equals(p.get("payment_method_code"))) {
            Rules.check(rf.get("refund_account_number") != null, "REFUND_ACCOUNT_REQUIRED", "환불 계좌가 없어 다시 보낼 수 없습니다");
            acc = new RefundAccount((String) rf.get("refund_bank_code"), crypto.decrypt((String) rf.get("refund_account_number")),
                    crypto.decrypt((String) rf.get("refund_account_holder_name")));
        }
        LocalDateTime now = now();
        jdbc.update("UPDATE payment_cancel SET cancel_status_code = 'REQUESTED', cancel_request_key = ?, cancel_attempt_count = cancel_attempt_count + 1, "
                + "updated_at = ?, updated_by = ? WHERE payment_cancel_id = ?", UUID.randomUUID().toString(), now, workerId, cancelId);   // 취소요청일시는 처음 요청 그대로 ◆
        jdbc.update("UPDATE refund SET refund_status_code = 'IN_PROGRESS', updated_at = ?, updated_by = ? WHERE refund_id = ?", now, workerId, refundId);
        sendCancel(cancelId, acc);
        return jdbc.queryForObject("SELECT refund_status_code FROM refund WHERE refund_id = ?", String.class, refundId);
    }

    /** 응답이 끊긴 취소를 재조회: 남은 금액이 이 취소만큼 줄었으면 완료로(조건 233). 아니면 요청 상태로 두고 다시 조회 */
    void resolveCancel(long cancelId) {
        var c = jdbc.queryForMap("SELECT * FROM payment_cancel WHERE payment_cancel_id = ?", cancelId);
        long payId = num(c, "payment_id");
        var p = jdbc.queryForMap("SELECT * FROM payment WHERE payment_id = ? FOR UPDATE", payId);
        GatewayResponse r = metrics.gateway("LOOKUP", () -> gateway.lookup((String) p.get("provider_payment_key")));
        logRequest(payId, null, "LOOKUP", r);   // 결제취소번호는 CANCEL 요청에만(ck_payment_provider_request_cancel)
        if (!r.ok()) {
            // 대행사에 그런 결제가 없으면 1분마다 다시 묻지 않고 실패로 → 관리자 재시도 대상. ★ 설계 필요(설계에_알릴것 29)
            if ("NOT_FOUND_PAYMENT".equals(errorCode(r))) failCancel(cancelId, "NOT_FOUND_PAYMENT", "대행사에 없는 결제");
            return;
        }
        Map<String, Object> t = parse(r.responseText());
        int expectedBalance = (int) (num(p, "approved_payment_amount") - num(p, "canceled_total_amount") - num(c, "cancel_amount"));
        if (intOr(t, "balanceAmount", -1) == expectedBalance) completeCancel(cancelId, t);
    }

    /** 취소 완료: 결제취소 완료 칸, 결제의 취소합계·상태(일부취소·전체취소), 환불 완료를 한 트랜잭션에서(조건 114·117·149) */
    private void completeCancel(long cancelId, Map<String, Object> t) {
        LocalDateTime now = now();
        var c = jdbc.queryForMap("SELECT * FROM payment_cancel WHERE payment_cancel_id = ?", cancelId);
        long payId = num(c, "payment_id");
        int amount = (int) num(c, "cancel_amount");
        Map<String, Object> last = null;
        if (t.get("cancels") instanceof List<?> list && !list.isEmpty() && list.get(list.size() - 1) instanceof Map<?, ?> m)
            last = castMap(m);
        LocalDateTime at = last == null ? now : time(str(last, "canceledAt"), now);
        if (at.isBefore((LocalDateTime) c.get("cancel_requested_at"))) at = (LocalDateTime) c.get("cancel_requested_at");
        int instant = last == null ? 0 : intOr(last, "cardDiscountAmount", 0) + intOr(last, "transferDiscountAmount", 0);
        int easy = last == null ? 0 : intOr(last, "easyPayDiscountAmount", 0);
        var va = map(t, "virtualAccount");
        String vaStatus = va == null ? null : str(va, "refundStatus");
        if (vaStatus != null && !Set.of("PENDING", "FAILED", "PARTIAL_FAILED", "COMPLETED").contains(vaStatus)) vaStatus = null;   // NONE은 빈칸
        jdbc.update("UPDATE payment_cancel SET cancel_status_code = 'DONE', provider_cancel_key = ?, remaining_amount = ?, "
                        + "canceled_instant_discount_amount = ?, canceled_easy_payment_discount_amount = ?, virtual_account_refund_status_code = ?, "
                        + "cancel_completed_at = ?, updated_at = ? WHERE payment_cancel_id = ?",
                last == null ? null : str(last, "transactionKey"), intOr(t, "balanceAmount", 0), instant, easy, vaStatus, at, now, cancelId);
        jdbc.update("UPDATE payment SET canceled_total_amount = canceled_total_amount + ?, payment_status_code = "
                        + "IF(canceled_total_amount = approved_payment_amount, 'CANCELED', 'PARTIAL_CANCELED'), updated_at = ? WHERE payment_id = ?",
                amount, now, payId);
        // 전액 취소하면 결제보류도 함께 해제(조건 120). 시스템이 풀었으므로 해제작업자는 빈칸(release_worker_id 설명)
        jdbc.update("UPDATE payment_hold h JOIN payment p ON p.payment_id = h.payment_id SET h.hold_released_at = ?, "
                + "h.release_reason_content = '전액 취소', h.updated_at = ? WHERE h.payment_id = ? AND h.hold_released_at IS NULL "
                + "AND p.payment_status_code = 'CANCELED'", now, now, payId);
        Object refundId = c.get("refund_id");
        if (refundId != null && ("FAILED".equals(vaStatus) || "PARTIAL_FAILED".equals(vaStatus))) {
            // 취소 응답에서 바로 가상계좌 환불 실패가 오면 재조회 결과와 같게 환불 실패(관리자가 다시 처리, 결제 조건 271, D292)
            jdbc.update("UPDATE refund SET refund_status_code = 'FAILED', updated_at = ? WHERE refund_id = ?", now, refundId);
            log.warn("가상계좌 환불 {}(취소 응답): 결제취소 {}, 환불 {} (관리자가 다시 처리)", vaStatus, cancelId, refundId);
        } else if (refundId != null) {
            Integer done = jdbc.queryForObject("SELECT COALESCE(SUM(cancel_amount),0) FROM payment_cancel WHERE refund_id = ? "
                    + "AND cancel_status_code = 'DONE'", Integer.class, refundId);
            // 바로 완료(COMPLETED)면 환불 완료(D292). 가상계좌 환불이 처리중이면 환불도 처리중으로 둠. 1시간마다 재조회로 맞춤(결제 조건 271, D287)
            // 같은 환불의 다른 결제취소가 이미 환불을 실패로 만들었으면 완료로 덮지 않음(관리자가 다시 처리)
            jdbc.update("UPDATE refund SET refund_status_code = 'DONE', refund_completed_at = ?, updated_at = ? "
                    + "WHERE refund_id = ? AND refund_status_code <> 'FAILED' AND refund_amount = ? AND NOT EXISTS (SELECT 1 FROM payment_cancel x "
                    + "WHERE x.refund_id = ? AND x.virtual_account_refund_status_code = 'PENDING')", at, now, refundId, done, refundId);
        }
    }

    /**
     * 가상계좌 환불 처리중(PENDING)인 결제를 대행사에 재조회해 refundStatus를 맞춤(결제 조건 271, D287).
     * 토스는 국내 가상계좌 환불 결과를 웹훅으로 알리지 않음. 완료면 환불 완료, 실패·일부실패면 환불 실패(관리자가 다시 처리).
     * refundStatus는 결제 하나에 하나라서 그 결제의 처리중 결제취소를 모두 같은 값으로 바꾼다.
     * 조회가 안 되면(응답 없음·오류) 그대로 두고 다음 번에 다시 묻는다.
     */
    void syncVirtualAccountRefund(long payId) {
        LocalDateTime now = now();
        var p = jdbc.queryForMap("SELECT provider_payment_key FROM payment WHERE payment_id = ? FOR UPDATE", payId);
        GatewayResponse r = metrics.gateway("LOOKUP", () -> gateway.lookup((String) p.get("provider_payment_key")));
        logRequest(payId, null, "LOOKUP", r);
        if (!r.ok()) {
            log.warn("가상계좌 환불 결과 재조회 실패: 결제 {} ({}), 다음 번에 다시 조회", payId, errorCode(r));
            return;
        }
        var va = map(parse(r.responseText()), "virtualAccount");
        String st = va == null ? null : str(va, "refundStatus");
        if (!Set.of("COMPLETED", "FAILED", "PARTIAL_FAILED").contains(st)) return;   // 아직 처리중
        List<Long> cancelIds = jdbc.queryForList("SELECT payment_cancel_id FROM payment_cancel WHERE payment_id = ? "
                + "AND virtual_account_refund_status_code = 'PENDING' FOR UPDATE", Long.class, payId);
        for (long cancelId : cancelIds) {
            jdbc.update("UPDATE payment_cancel SET virtual_account_refund_status_code = ?, updated_at = ? WHERE payment_cancel_id = ?",
                    st, now, cancelId);
            Object refundId = jdbc.queryForMap("SELECT refund_id FROM payment_cancel WHERE payment_cancel_id = ?", cancelId).get("refund_id");
            if (refundId == null) continue;
            if ("COMPLETED".equals(st)) {
                // 대행사가 완료 일시를 주지 않으므로 완료를 알게 된 때를 적음(◆)
                Integer done = jdbc.queryForObject("SELECT COALESCE(SUM(cancel_amount),0) FROM payment_cancel WHERE refund_id = ? "
                        + "AND cancel_status_code = 'DONE'", Integer.class, refundId);
                jdbc.update("UPDATE refund SET refund_status_code = 'DONE', refund_completed_at = ?, updated_at = ? "
                        + "WHERE refund_id = ? AND refund_status_code = 'IN_PROGRESS' AND refund_amount = ? AND NOT EXISTS ("
                        + "SELECT 1 FROM payment_cancel x WHERE x.refund_id = ? AND x.virtual_account_refund_status_code = 'PENDING')",
                        now, now, refundId, done, refundId);
            } else {
                jdbc.update("UPDATE refund SET refund_status_code = 'FAILED', updated_at = ? WHERE refund_id = ?", now, refundId);
                log.warn("가상계좌 환불 {}: 결제취소 {}, 환불 {} (관리자가 다시 처리)", st, cancelId, refundId);
            }
        }
    }

    /** 결제취소를 실패로 바꾸고, 연결된 환불도 실패로 바꾼 뒤 관리자 확인용 경고 로그를 남김 */
    private void failCancel(long cancelId, String code, String content) {
        LocalDateTime now = now();
        jdbc.update("UPDATE payment_cancel SET cancel_status_code = 'FAILED', cancel_failure_code = ?, cancel_failure_content = ?, "
                + "updated_at = ? WHERE payment_cancel_id = ?", cut(code, 200), Rules.trimToNull(content), now, cancelId);
        jdbc.update("UPDATE refund r JOIN payment_cancel c ON c.refund_id = r.refund_id SET r.refund_status_code = 'FAILED', "
                + "r.updated_at = ? WHERE c.payment_cancel_id = ?", now, cancelId);
        log.warn("결제취소 {} 실패: {} {} (관리자 확인 필요)", cancelId, code, content);
    }

    // ───────── 늦은 가상계좌 입금(D288, 조건 99·100·272) ─────────

    /**
     * 입금 전 취소한 가상계좌를 대행사에서도 닫음(조건 99): 계좌 정보 없이 전체 취소(VOID 요청, 결제취소 줄은 만들지 않음).
     * 고객 취소가 끝난 뒤 부른다. 실패·응답 없음이면 기록과 로그만 남기고 다시 보내지 않음. 그래도 입금되면 조건 272(D288 ★5)
     */
    @Transactional
    public void voidVirtualAccounts(long orderId) {
        List<Map<String, Object>> list = jdbc.queryForList("SELECT p.payment_id, p.provider_payment_key, p.requested_payment_amount FROM payment p "
                + "JOIN payment_collection pc ON pc.payment_collection_id = p.payment_collection_id WHERE pc.order_id = ? "
                + "AND p.payment_status_code = 'VOIDED' AND p.payment_method_code = 'VIRTUAL_ACCOUNT' AND p.provider_payment_key IS NOT NULL "
                + "AND NOT EXISTS (SELECT 1 FROM payment_provider_request r WHERE r.payment_id = p.payment_id AND r.provider_request_type_code = 'VOID')", orderId);
        for (var p : list) {
            long payId = num(p, "payment_id");
            GatewayResponse r = metrics.gateway("VOID", () -> gateway.cancel((String) p.get("provider_payment_key"), "입금 전 주문 취소", null, UUID.randomUUID().toString(), null));
            logRequest(payId, null, "VOID", r);
            if (!r.ok()) log.warn("입금 전 취소한 가상계좌 {}를 대행사에서 닫지 못함({}). 입금되면 늦은 입금으로 돌려줌", payId, r.responded() ? errorCode(r) : "응답 없음");
        }
    }

    /**
     * 늦은 입금의 환불을 요청 상태로 만듦(조건 272). 금액은 취소된 주문상품을 환불상품으로, 나머지(낸 배송비)를 배송비환불로(D288 ★1, 조건 147).
     * 환불기한 = 입금된 때 + 3영업일(◆, 조건 150). 손님에게 알리는 수단이 없어 로그로 관리자에게 알림
     */
    private void lateRefund(Map<String, Object> p, int balance) {
        long payId = num(p, "payment_id");
        long orderId = jdbc.queryForObject("SELECT pc.order_id FROM payment_collection pc JOIN payment p ON p.payment_collection_id = pc.payment_collection_id "
                + "WHERE p.payment_id = ?", Long.class, payId);
        LocalDateTime now = now();
        var items = jdbc.queryForList("SELECT order_item_id, order_quantity, order_item_payment_amount FROM order_item oi WHERE oi.order_id = ? "
                + "AND oi.order_item_status_code = 'CANCELED' AND NOT EXISTS (SELECT 1 FROM refund_item ri JOIN refund rf ON rf.refund_id = ri.refund_id "
                + "WHERE ri.order_item_id = oi.order_item_id AND rf.refund_status_code <> 'FAILED') ORDER BY order_item_id", orderId);
        int itemTotal = items.stream().mapToInt(i -> (int) num(i, "order_item_payment_amount")).sum();
        if (itemTotal > balance) {
            log.warn("늦은 가상계좌 입금 {}원이 취소된 상품 금액 {}원보다 작아 환불을 만들지 못함(관리자 처리 필요): 주문 {}, 결제 {}", balance, itemTotal, orderId, payId);
            return;
        }
        LocalDateTime paidAt = p.get("payment_approved_at") instanceof LocalDateTime t ? t : now;
        jdbc.update("INSERT INTO refund (order_id, refund_reason_code, refund_item_total_amount, delivery_fee_refund_amount, refund_amount, "
                        + "refund_due_at, refund_status_code, refund_requested_at, created_at, updated_at) VALUES (?, 'LATE_PAYMENT', ?,?,?,?, 'REQUESTED', ?,?,?)",
                orderId, itemTotal, balance - itemTotal, balance, businessDays.plus(paidAt, REFUND_BUSINESS_DAYS), now, now, now);
        long refundId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        for (var i : items)
            jdbc.update("INSERT INTO refund_item (refund_id, order_item_id, refund_quantity, refund_item_amount, created_at, updated_at) VALUES (?,?,?,?,?,?)",
                    refundId, i.get("order_item_id"), i.get("order_quantity"), i.get("order_item_payment_amount"), now, now);
        log.warn("늦은 가상계좌 입금: 주문 {} 결제 {} {}원. 손님에게 환불 계좌를 받아야 함(환불 {}, 관리자 연락 필요)", orderId, payId, balance, refundId);
    }

    /** 손님 주문 화면용 환불 한 줄 요약. accountNeeded면 환불 계좌를 받아야 함 */
    public record RefundSummary(long refundId, String refundReasonCode, int refundAmount, String refundStatusCode, LocalDateTime refundDueAt,
                                boolean accountNeeded) {
    }

    /** 주문의 환불 목록. accountNeeded면 손님 주문 화면에 환불 계좌 칸을 엶(조건 272) */
    @Transactional(readOnly = true)
    public List<RefundSummary> refunds(long orderId) {
        return jdbc.query("SELECT refund_id, refund_reason_code, refund_amount, refund_status_code, refund_due_at, refund_account_number FROM refund "
                        + "WHERE order_id = ? ORDER BY refund_id", (rs, i) -> new RefundSummary(rs.getLong(1), rs.getString(2), rs.getInt(3), rs.getString(4),
                        rs.getObject(5, LocalDateTime.class), "REQUESTED".equals(rs.getString(4)) && Set.of("LATE_PAYMENT", "RETURN").contains(rs.getString(2)) && rs.getString(6) == null),
                orderId);
    }

    /** 손님이 적은 환불 계좌를 받아 늦게 들어온 돈 전액 취소를 요청(조건 272) */
    @Transactional(noRollbackFor = ApiException.class)
    public RefundSummary submitRefundAccount(long orderId, long refundId, RefundAccount account) {
        return submitRefundAccount(orderId, refundId, account, null);
    }

    /** workerId가 있으면 관리자가 고객에게 물어 대신 적은 것(분리보관한 주문은 고객이 로그인할 수 없음 D315 ◆) */
    @Transactional(noRollbackFor = ApiException.class)
    public RefundSummary submitRefundAccount(long orderId, long refundId, RefundAccount account, Long workerId) {
        lockOrder(orderId);
        var list = jdbc.queryForList("SELECT * FROM refund WHERE refund_id = ? AND order_id = ? FOR UPDATE", refundId, orderId);
        if (list.isEmpty()) throw ApiException.notFound("REFUND_NOT_FOUND", "환불을 찾을 수 없습니다");
        var rf = list.get(0);
        Rules.check("REQUESTED".equals(rf.get("refund_status_code")) && Set.of("LATE_PAYMENT", "RETURN").contains(rf.get("refund_reason_code"))
                && rf.get("refund_account_number") == null, "ACCOUNT_NOT_NEEDED", "계좌를 받을 환불이 아닙니다");
        RefundAccount a = checkAccount(account);
        int amount = (int) num(rf, "refund_amount");
        if ("RETURN".equals(rf.get("refund_reason_code"))) {
            // 반품 환불(가상계좌 결제): 주문 결제에서 돌려줌(◆ 반품을 마칠 때 계좌가 없어 요청 상태로 둔 것)
            var pay = orderPayment(orderId);
            LocalDateTime now = now();
            jdbc.update("UPDATE refund SET refund_bank_code = ?, refund_account_number = ?, refund_account_holder_name = ?, refund_status_code = 'IN_PROGRESS', "
                    + "updated_at = ? WHERE refund_id = ?", a.bankCode(), crypto.encrypt(a.accountNumber()), crypto.encrypt(a.holderName()), now, refundId);
            requestCancel(num(pay, "payment_id"), refundId, Math.min(amount, (int) num(pay, "balance")), "RETURN", null, workerId == null ? "CUSTOMER" : "ADMIN", a, workerId);
            return refunds(orderId).stream().filter(x -> x.refundId() == refundId).findFirst().orElseThrow();
        }
        // 늦게 들어온 돈 = 수납이 완료되지 않은(기한만료·취소) 주문의 완료된 가상계좌 결제
        var pays = jdbc.queryForList("SELECT p.payment_id, p.approved_payment_amount - p.canceled_total_amount AS balance FROM payment p "
                + "JOIN payment_collection pc ON pc.payment_collection_id = p.payment_collection_id WHERE pc.order_id = ? "
                + "AND p.payment_method_code = 'VIRTUAL_ACCOUNT' AND p.payment_status_code IN ('PAID','PARTIAL_CANCELED') "
                + "AND pc.collection_status_code <> 'PAID' ORDER BY p.payment_id DESC FOR UPDATE", orderId);
        var pay = pays.stream().filter(x -> num(x, "balance") >= amount).findFirst()
                .orElseThrow(() -> ApiException.conflict("NO_LATE_PAYMENT", "돌려줄 결제를 찾지 못했습니다. 고객센터로 문의해 주세요"));
        LocalDateTime now = now();
        jdbc.update("UPDATE refund SET refund_bank_code = ?, refund_account_number = ?, refund_account_holder_name = ?, refund_status_code = 'IN_PROGRESS', "
                + "updated_at = ? WHERE refund_id = ?", a.bankCode(), crypto.encrypt(a.accountNumber()), crypto.encrypt(a.holderName()), now, refundId);
        requestCancel(num(pay, "payment_id"), refundId, amount, "LATE_PAYMENT", null, "SYSTEM", a);
        return refunds(orderId).stream().filter(x -> x.refundId() == refundId).findFirst().orElseThrow();
    }

    // ───────── 반품·교환(5-20) ─────────

    /** 주문 결제(ORDER) 가운데 돈이 남은 것. 남은 금액 = 승인 − 취소 − 요청 중인 취소 */
    private Map<String, Object> orderPayment(long orderId) {
        var pay = jdbc.queryForList("SELECT p.*, p.approved_payment_amount - p.canceled_total_amount "
                + "- (SELECT COALESCE(SUM(x.cancel_amount),0) FROM payment_cancel x WHERE x.payment_id = p.payment_id AND x.cancel_status_code = 'REQUESTED') "
                + "AS balance FROM payment p JOIN payment_collection pc ON pc.payment_collection_id = p.payment_collection_id "
                + "WHERE pc.order_id = ? AND pc.collection_reason_code = 'ORDER' AND p.payment_status_code IN ('PAID','PARTIAL_CANCELED') FOR UPDATE", orderId);
        if (pay.isEmpty()) throw ApiException.conflict("NOT_REFUNDABLE", "돌려줄 결제를 찾지 못했습니다");
        return pay.get(0);
    }

    /**
     * 반품을 마칠 때 환불(환불 조건 146~153, RFD-07~10, 반품 조건 192). 줄은 반품 쪽에서 이미 나누고 RETURNED로 바꿈.
     * 환불금액 = 상품 몫 + 배송비환불 − 반품배송비 − 처음배송비 + 지연배상금. 0보다 작으면 만들지 않음(조건 147).
     * 카드·간편결제는 바로 결제취소, 가상계좌는 손님이 환불 계좌를 적으면 취소(◆ 요청 상태로 둠)
     */
    public RefundView refundForReturn(long orderId, long returnRequestId, List<Long> lineIds, int deliveryRefund, int returnFeeDeduction,
                                      int initialDeduction, LocalDateTime due, int delay, long workerId) {
        LocalDateTime now = now();
        int itemTotal = 0;
        for (long id : lineIds)
            itemTotal += jdbc.queryForObject("SELECT order_item_payment_amount FROM order_item WHERE order_item_id = ?", Integer.class, id);
        int amount = itemTotal + deliveryRefund - returnFeeDeduction - initialDeduction + delay;
        if (amount < 0) {
            log.warn("반품 환불금액이 0보다 작아 만들지 않음(관리자 확인 필요): 주문 {}, 반품 {}, {}원", orderId, returnRequestId, amount);
            throw ApiException.conflict("REFUND_NEGATIVE", "돌려줄 금액이 0원보다 작습니다(" + amount + "원). 배송비를 손님에게 따로 받아야 합니다");
        }
        var pay = amount > 0 ? orderPayment(orderId) : null;
        boolean va = pay != null && "VIRTUAL_ACCOUNT".equals(pay.get("payment_method_code"));
        int cancel = pay == null ? 0 : Math.min(amount, (int) num(pay, "balance"));
        if (pay != null && cancel < amount) log.warn("반품 환불 {}원이 남은 결제 {}원보다 큼(지연배상금 등은 관리자가 따로 보냄): 주문 {}", amount, cancel, orderId);
        if (pay != null && cancel > 0 && cancel < num(pay, "balance") && Boolean.FALSE.equals(pay.get("is_partial_cancelable")))
            throw ApiException.conflict("PARTIAL_CANCEL_NOT_ALLOWED", "이 결제는 전체 취소만 할 수 있어 일부를 돌려줄 수 없습니다");
        jdbc.update("INSERT INTO refund (order_id, return_request_id, refund_reason_code, refund_item_total_amount, delivery_fee_refund_amount, "
                        + "return_delivery_fee_deduction_amount, initial_delivery_fee_deduction_amount, delay_compensation_amount, refund_amount, refund_due_at, "
                        + "refund_status_code, refund_requested_at, worker_id, created_at, created_by, updated_at, updated_by) "
                        + "VALUES (?,?, 'RETURN', ?,?,?,?,?,?,?, 'REQUESTED', ?,?,?,?,?,?)",
                orderId, returnRequestId, itemTotal, deliveryRefund, returnFeeDeduction, initialDeduction, delay, amount, due, now, workerId, now, workerId, now, workerId);
        long refundId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        for (long id : lineIds)
            jdbc.update("INSERT INTO refund_item (refund_id, order_item_id, refund_quantity, refund_item_amount, created_at, created_by, updated_at, updated_by) "
                    + "SELECT ?, order_item_id, order_quantity, order_item_payment_amount, ?, ?, ?, ? FROM order_item WHERE order_item_id = ?",
                    refundId, now, workerId, now, workerId, id);
        if (amount == 0) {
            jdbc.update("UPDATE refund SET refund_status_code = 'DONE', refund_completed_at = ?, updated_at = ? WHERE refund_id = ?", now, now, refundId);
        } else if (!va) {
            jdbc.update("UPDATE refund SET refund_status_code = 'IN_PROGRESS', updated_at = ? WHERE refund_id = ?", now, refundId);
            requestCancel(num(pay, "payment_id"), refundId, cancel, "RETURN", null, "ADMIN", null, workerId);
        }
        var rf = jdbc.queryForMap("SELECT refund_status_code FROM refund WHERE refund_id = ?", refundId);
        return new RefundView(refundId, itemTotal, deliveryRefund, initialDeduction, amount, (String) rf.get("refund_status_code"), due, lineIds);
    }

    /**
     * 손님 사유로 되돌아온 물건을 환불로 끝냄(조건 182 나머지, 2026-12-23 사용자 "ㅇ"): 되돌아온 줄을 취소하고,
     * 남은 결제 금액에서 왕복 배송비를 빼고 돌려줌(D187 "돌려줄 돈에서 빼기"). 주문이 모두 취소되면 낸 배송비도 돌려줌(모두 취소와 같게).
     * 일부 수량만 송장에 있었으면 줄을 나눔. 쓴 적립금은 취소 이력에서 돌려줌(OrderService.history).
     * 카드·간편결제는 바로 결제취소, 가상계좌는 손님이 환불 계좌를 적으면 취소(반품 환불과 같게)
     */
    @Transactional
    public RefundView refundReturnedDelivery(long orderId, Map<Long, Integer> lines, int feeDeduction, String content, long workerId) {
        LocalDateTime now = now();
        lockOrder(orderId);
        List<Long> canceled = new ArrayList<>();
        int itemTotal = 0;
        for (var e : lines.entrySet()) {
            var line = jdbc.queryForMap("SELECT * FROM order_item WHERE order_item_id = ? FOR UPDATE", e.getKey());
            if (!"SHIPPING".equals(line.get("order_item_status_code")))
                throw ApiException.conflict("NOT_REFUNDABLE", line.get("product_name") + ": 배송중인(되돌아온) 상품만 환불로 끝낼 수 있습니다");
            long lineId = e.getKey();
            if (e.getValue() < num(line, "order_quantity")) {
                if (line.get("origin_order_item_id") != null)
                    throw ApiException.conflict("NOT_SPLITTABLE", "이미 나눈 상품은 다시 나눠 환불할 수 없습니다");
                lineId = split(line, e.getValue(), now);
            }
            jdbc.update("UPDATE order_item SET order_item_status_code = 'CANCELED', updated_at = ? WHERE order_item_id = ?", now, lineId);
            orders.history(lineId, "SHIPPING", "CANCELED", "ADMIN", "ETC", content, workerId);
            itemTotal += jdbc.queryForObject("SELECT order_item_payment_amount FROM order_item WHERE order_item_id = ?", Integer.class, lineId);
            canceled.add(lineId);
        }
        jdbc.update("UPDATE orders SET updated_at = ? WHERE order_id = ?", now, orderId);
        Integer left = jdbc.queryForObject("SELECT COUNT(*) FROM order_item WHERE order_id = ? AND order_item_status_code <> 'CANCELED'", Integer.class, orderId);
        var payRows = jdbc.queryForList("SELECT p.*, p.approved_payment_amount - p.canceled_total_amount "
                + "- (SELECT COALESCE(SUM(x.cancel_amount),0) FROM payment_cancel x WHERE x.payment_id = p.payment_id AND x.cancel_status_code = 'REQUESTED') "
                + "AS balance FROM payment p JOIN payment_collection pc ON pc.payment_collection_id = p.payment_collection_id "
                + "WHERE pc.order_id = ? AND pc.collection_reason_code = 'ORDER' AND p.payment_status_code IN ('PAID','PARTIAL_CANCELED') FOR UPDATE", orderId);
        var pay = payRows.isEmpty() ? null : payRows.get(0);
        int balance = pay == null ? 0 : (int) num(pay, "balance");
        // 모두 취소: 남은 결제 금액(낸 배송비 포함)을 모두 돌려줌. 일부면 상품 몫만(◆ 무료배송 기준 아래로 내려가도 처음 배송비는 더 빼지 않음: 왕복 배송비를 이미 뺌)
        int deliveryRefund = left != null && left == 0 ? Math.max(0, balance - itemTotal) : 0;
        int amount = itemTotal + deliveryRefund - feeDeduction;
        if (amount < 0) {
            log.warn("되돌아온 물건 환불금액이 0보다 작아 만들지 않음(관리자 확인 필요): 주문 {}, {}원", orderId, amount);
            throw ApiException.conflict("REFUND_NEGATIVE", "돌려줄 금액이 왕복 배송비보다 적습니다(" + amount + "원). 적립금으로 낸 주문처럼 돈으로 뺄 수 없으면 손님과 따로 정해야 합니다");
        }
        if (amount > balance) throw new IllegalStateException("환불금액이 남은 결제 금액보다 큽니다: 주문 " + orderId);
        if (amount > 0 && amount < balance && Boolean.FALSE.equals(pay.get("is_partial_cancelable")))
            throw ApiException.conflict("PARTIAL_CANCEL_NOT_ALLOWED", "이 결제는 전체 취소만 할 수 있어 일부를 돌려줄 수 없습니다");
        LocalDateTime due = businessDays.plus(now, REFUND_BUSINESS_DAYS);
        jdbc.update("INSERT INTO refund (order_id, refund_reason_code, refund_item_total_amount, delivery_fee_refund_amount, "
                        + "return_delivery_fee_deduction_amount, refund_amount, refund_due_at, refund_status_code, refund_requested_at, "
                        + "worker_id, created_at, created_by, updated_at, updated_by) VALUES (?, 'CUSTOMER', ?,?,?,?,?, 'REQUESTED', ?,?,?,?,?,?)",
                orderId, itemTotal, deliveryRefund, feeDeduction, amount, due, now, workerId, now, workerId, now, workerId);
        long refundId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        for (long id : canceled)
            jdbc.update("INSERT INTO refund_item (refund_id, order_item_id, refund_quantity, refund_item_amount, created_at, created_by, updated_at, updated_by) "
                    + "SELECT ?, order_item_id, order_quantity, order_item_payment_amount, ?, ?, ?, ? FROM order_item WHERE order_item_id = ?",
                    refundId, now, workerId, now, workerId, id);
        if (amount == 0) {
            jdbc.update("UPDATE refund SET refund_status_code = 'DONE', refund_completed_at = ?, updated_at = ? WHERE refund_id = ?", now, now, refundId);
        } else if (!"VIRTUAL_ACCOUNT".equals(pay.get("payment_method_code"))) {
            jdbc.update("UPDATE refund SET refund_status_code = 'IN_PROGRESS', updated_at = ? WHERE refund_id = ?", now, refundId);
            requestCancel(num(pay, "payment_id"), refundId, amount, "CUSTOMER", content, "ADMIN", null, workerId);
        }
        var rf = jdbc.queryForMap("SELECT refund_status_code FROM refund WHERE refund_id = ?", refundId);
        return new RefundView(refundId, itemTotal, deliveryRefund, 0, amount, (String) rf.get("refund_status_code"), due, canceled);
    }

    /** 교환 왕복 배송비 결제 시작(수납 조건 212·216): 대기 수납에 결제 1줄(준비). 카드·간편결제만(◆ 추가배송비와 같게) */
    @Transactional
    public Started startExchangeFee(long orderId, long returnRequestId, String method, String ipAddress) {
        LocalDateTime now = now();
        lockOrder(orderId);
        Rules.check(method != null && EXTRA_METHODS.contains(method) && codes.exists("PAY_METHOD", method), "INVALID_PAYMENT_METHOD",
                "교환 배송비는 카드·간편결제로 낼 수 있습니다");
        var cs = jdbc.queryForList("SELECT * FROM payment_collection WHERE order_id = ? AND return_request_id = ? AND collection_reason_code = 'EXCHANGE_DELIVERY' "
                + "AND collection_status_code = 'PENDING' FOR UPDATE", orderId, returnRequestId);
        if (cs.isEmpty()) throw ApiException.conflict("NO_EXCHANGE_FEE", "낼 교환 배송비가 없습니다");
        var c = cs.get(0);
        LocalDateTime due = (LocalDateTime) c.get("collection_due_at");
        if (due == null || !due.isAfter(now)) throw ApiException.conflict("COLLECTION_EXPIRED", "교환 배송비를 낼 기한이 지났습니다");
        Integer busy = jdbc.queryForObject("SELECT COUNT(*) FROM payment WHERE payment_collection_id = ? AND payment_status_code = 'IN_PROGRESS'",
                Integer.class, c.get("payment_collection_id"));
        if (busy != null && busy > 0) throw ApiException.conflict("PAYMENT_IN_PROGRESS", "결제를 승인하는 중입니다. 잠시 뒤에 다시 시도해 주세요");
        jdbc.update("UPDATE payment SET payment_status_code = 'FAILED', payment_failed_at = ?, payment_failure_code = 'RETRIED', "
                + "payment_failure_content = '새 결제로 바뀜', updated_at = ? WHERE payment_collection_id = ? AND payment_status_code = 'READY'", now, now, c.get("payment_collection_id"));
        int amount = (int) num(c, "collection_amount");
        String key = UUID.randomUUID().toString().replace("-", "");
        jdbc.update("INSERT INTO payment (payment_collection_id, payment_request_key, payment_provider_merchant_id, payment_method_code, "
                        + "payment_status_code, requested_payment_amount, payment_requested_at, payment_ip_address, created_at, updated_at) "
                        + "VALUES (?,?,?,?, 'READY', ?,?,?,?,?)",
                c.get("payment_collection_id"), key, activeMerchant(now), method, amount, now, Rules.trimToNull(ipAddress), now, now);
        return new Started(orderId, key, amount, cut("교환 왕복 배송비 - " + orderName(orderId), 100), method, ordererName(orderId), null, due);
    }

    /** 되돌아온 물건 왕복 배송비 결제 시작(조건 182): 기한 안의 대기 수납에 결제 1줄(준비). 카드·간편결제만(추가배송비와 같게) */
    @Transactional
    public Started startResendFee(long orderId, String method, String ipAddress) {
        LocalDateTime now = now();
        lockOrder(orderId);
        Rules.check(method != null && EXTRA_METHODS.contains(method) && codes.exists("PAY_METHOD", method), "INVALID_PAYMENT_METHOD",
                "왕복 배송비는 카드·간편결제로 낼 수 있습니다");
        var cs = jdbc.queryForList("SELECT * FROM payment_collection WHERE order_id = ? AND collection_reason_code = 'RESEND_DELIVERY' "
                + "AND collection_status_code = 'PENDING' AND collection_due_at > ? ORDER BY payment_collection_id DESC LIMIT 1 FOR UPDATE", orderId, now);
        if (cs.isEmpty()) throw ApiException.conflict("NO_RESEND_FEE", "낼 왕복 배송비가 없거나 기한이 지났습니다");
        var c = cs.get(0);
        Integer busy = jdbc.queryForObject("SELECT COUNT(*) FROM payment WHERE payment_collection_id = ? AND payment_status_code = 'IN_PROGRESS'",
                Integer.class, c.get("payment_collection_id"));
        if (busy != null && busy > 0) throw ApiException.conflict("PAYMENT_IN_PROGRESS", "결제를 승인하는 중입니다. 잠시 뒤에 다시 시도해 주세요");
        jdbc.update("UPDATE payment SET payment_status_code = 'FAILED', payment_failed_at = ?, payment_failure_code = 'RETRIED', "
                + "payment_failure_content = '새 결제로 바뀜', updated_at = ? WHERE payment_collection_id = ? AND payment_status_code = 'READY'", now, now, c.get("payment_collection_id"));
        int amount = (int) num(c, "collection_amount");
        String key = UUID.randomUUID().toString().replace("-", "");
        jdbc.update("INSERT INTO payment (payment_collection_id, payment_request_key, payment_provider_merchant_id, payment_method_code, "
                        + "payment_status_code, requested_payment_amount, payment_requested_at, payment_ip_address, created_at, updated_at) "
                        + "VALUES (?,?,?,?, 'READY', ?,?,?,?,?)",
                c.get("payment_collection_id"), key, activeMerchant(now), method, amount, now, Rules.trimToNull(ipAddress), now, now);
        return new Started(orderId, key, amount, cut("왕복 배송비 - " + orderName(orderId), 100), method, ordererName(orderId), null,
                (LocalDateTime) c.get("collection_due_at"));
    }

    /** 손님 화면: 낼 왕복 배송비(기한 안의 대기 수납). 없으면 null */
    @Transactional(readOnly = true)
    public Map<String, Object> pendingResendFee(long orderId) {
        var cs = jdbc.queryForList("SELECT collection_amount AS amount, collection_due_at AS dueAt FROM payment_collection WHERE order_id = ? "
                + "AND collection_reason_code = 'RESEND_DELIVERY' AND collection_status_code = 'PENDING' AND collection_due_at > NOW() "
                + "ORDER BY payment_collection_id DESC LIMIT 1", orderId);
        return cs.isEmpty() ? null : cs.get(0);
    }

    /** 교환 왕복 배송비 결제 완료: 수납이 대기면 완료, 아니면(철회·기한만료) 그 결제를 전액 취소 */
    private void exchangeFeePaid(long payId, long collectionId, LocalDateTime now) {
        var c = jdbc.queryForMap("SELECT * FROM payment_collection WHERE payment_collection_id = ? FOR UPDATE", collectionId);
        if (!"PENDING".equals(c.get("collection_status_code"))) {
            systemCancel(payId, "LATE_PAYMENT", "교환 배송비 수납이 이미 " + c.get("collection_status_code"));
            return;
        }
        jdbc.update("UPDATE payment_collection SET collection_status_code = 'PAID', collection_completed_at = ?, updated_at = ? WHERE payment_collection_id = ?",
                now, now, collectionId);
    }

    /**
     * 교환을 철회·거절·기한만료로 끝낼 때 교환 왕복 배송비 수납 정리(수납 조건 216, ◆): 대기면 취소(준비 결제는 실패),
     * 이미 냈으면 환불(배송비환불 = 낸 돈) + 결제취소. 손님 탓이 아닌 거절도 같음
     */
    public void dropExchangeFee(long orderId, long returnRequestId, String status, Long workerId) {
        LocalDateTime now = now();
        for (var c : jdbc.queryForList("SELECT * FROM payment_collection WHERE order_id = ? AND return_request_id = ? AND collection_reason_code = 'EXCHANGE_DELIVERY' "
                + "AND collection_status_code IN ('PENDING','PAID') FOR UPDATE", orderId, returnRequestId)) {
            long cid = num(c, "payment_collection_id");
            if ("PENDING".equals(c.get("collection_status_code"))) {
                jdbc.update("UPDATE payment SET payment_status_code = 'FAILED', payment_failed_at = ?, payment_failure_code = 'COLLECTION_CANCELED', "
                        + "payment_failure_content = '교환을 끝내 결제하지 않음', updated_at = ? WHERE payment_collection_id = ? AND payment_status_code = 'READY'", now, now, cid);
                jdbc.update("UPDATE payment_collection SET collection_status_code = ?, collection_canceled_at = ?, updated_at = ? WHERE payment_collection_id = ?",
                        status, "CANCELED".equals(status) ? now : null, now, cid);
                continue;
            }
            var pays = jdbc.queryForList("SELECT p.*, p.approved_payment_amount - p.canceled_total_amount AS balance FROM payment p WHERE p.payment_collection_id = ? "
                    + "AND p.payment_status_code IN ('PAID','PARTIAL_CANCELED') FOR UPDATE", cid);
            for (var p : pays) {
                int bal = (int) num(p, "balance");
                if (bal <= 0) continue;
                jdbc.update("INSERT INTO refund (order_id, return_request_id, refund_reason_code, refund_item_total_amount, delivery_fee_refund_amount, refund_amount, "
                                + "refund_due_at, refund_status_code, refund_requested_at, worker_id, created_at, created_by, updated_at, updated_by) "
                                + "VALUES (?,?, 'RETURN', 0, ?, ?, ?, 'IN_PROGRESS', ?,?,?,?,?,?)",
                        orderId, returnRequestId, bal, bal, businessDays.plus(now, REFUND_BUSINESS_DAYS), now, workerId, now, workerId, now, workerId);
                long refundId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
                requestCancel(num(p, "payment_id"), refundId, bal, "RETURN", "교환을 끝내 왕복 배송비를 돌려줌", workerId == null ? "CUSTOMER" : "ADMIN", null, workerId);
            }
        }
    }

    // ───────── 결제 뒤 배송지 변경(D289, 결제 조건 273) ─────────

    /**
     * 늘어난 추가배송비를 그 자리에서 냄: EXTRA_DELIVERY 수납(납부기한 = 지금 + 고른 결제수단의 결제기한분수) + 결제 1줄(준비).
     * 금액은 새 주소로 서버가 다시 계산. 앞서 만든 대기 수납은 취소(◆). 카드·간편결제만
     */
    @Transactional
    public Started startExtraDelivery(long orderId, com.shoppingmall.order.service.OrderService.Recipient rc, String method, String ipAddress) {
        LocalDateTime now = now();
        lockOrder(orderId);
        Rules.check(method != null && EXTRA_METHODS.contains(method) && codes.exists("PAY_METHOD", method), "INVALID_PAYMENT_METHOD",
                "추가배송비는 카드·간편결제로 낼 수 있습니다");
        orders.checkAddressChangeable(orderId);
        int diff = orders.extraDeliveryDifference(orderId, rc);
        if (diff <= 0) throw ApiException.conflict("NO_EXTRA_PAYMENT", "더 낼 배송비가 없습니다. 배송지를 다시 바꿔 주세요");
        Integer busy = jdbc.queryForObject("SELECT COUNT(*) FROM payment p JOIN payment_collection pc ON pc.payment_collection_id = p.payment_collection_id "
                + "WHERE pc.order_id = ? AND pc.collection_reason_code = 'EXTRA_DELIVERY' AND p.payment_status_code = 'IN_PROGRESS'", Integer.class, orderId);
        if (busy != null && busy > 0) throw ApiException.conflict("PAYMENT_IN_PROGRESS", "추가배송비 결제를 승인하는 중입니다. 잠시 뒤에 다시 시도해 주세요");
        jdbc.update("UPDATE payment p JOIN payment_collection pc ON pc.payment_collection_id = p.payment_collection_id "
                + "SET p.payment_status_code = 'FAILED', p.payment_failed_at = ?, p.payment_failure_code = 'COLLECTION_CANCELED', "
                + "p.payment_failure_content = '새 추가배송비 결제로 바뀜', p.updated_at = ? WHERE pc.order_id = ? AND pc.collection_reason_code = 'EXTRA_DELIVERY' "
                + "AND pc.collection_status_code = 'PENDING' AND p.payment_status_code = 'READY'", now, now, orderId);
        jdbc.update("UPDATE payment_collection SET collection_status_code = 'CANCELED', collection_canceled_at = ?, updated_at = ? "
                + "WHERE order_id = ? AND collection_reason_code = 'EXTRA_DELIVERY' AND collection_status_code = 'PENDING'", now, now, orderId);
        LocalDateTime due = now.plusMinutes(policies.paymentLimitMinutes(method, now));
        jdbc.update("INSERT INTO payment_collection (order_id, collection_reason_code, collection_amount, collection_status_code, collection_due_at, "
                + "created_at, updated_at) VALUES (?, 'EXTRA_DELIVERY', ?, 'PENDING', ?, ?, ?)", orderId, diff, due, now, now);
        long collectionId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        String key = UUID.randomUUID().toString().replace("-", "");
        jdbc.update("INSERT INTO payment (payment_collection_id, payment_request_key, payment_provider_merchant_id, payment_method_code, "
                        + "payment_status_code, requested_payment_amount, payment_requested_at, payment_ip_address, created_at, updated_at) "
                        + "VALUES (?,?,?,?, 'READY', ?,?,?,?,?)",
                collectionId, key, activeMerchant(now), method, diff, now, Rules.trimToNull(ipAddress), now, now);
        return new Started(orderId, key, diff, cut("배송지 변경 추가배송비 - " + orderName(orderId), 100), method, ordererName(orderId), null, due);
    }

    /**
     * 추가배송비 결제 완료: 같은 트랜잭션에서 수납 완료 + 주문배송지 변경(결제 조건 273).
     * 새 주소를 모르면(재조회로 늦게 완료, D289 ★2) 또는 그사이 출고·송장·금액이 바뀌었으면(★3) 그 결제를 전액 취소하고 주소는 그대로
     */
    private void extraDeliveryPaid(long payId, long collectionId, long orderId, LocalDateTime now) {
        var c = jdbc.queryForMap("SELECT * FROM payment_collection WHERE payment_collection_id = ? FOR UPDATE", collectionId);
        if (!"PENDING".equals(c.get("collection_status_code"))) {
            systemCancel(payId, "LATE_PAYMENT", "추가배송비 수납이 이미 " + c.get("collection_status_code"));
            return;
        }
        var rc = PENDING_ADDRESS.get();
        if (rc == null) {
            log.warn("추가배송비 결제 {}가 완료됐으나 새 주소를 알 수 없어 취소함(관리자 연락 필요): 주문 {}", payId, orderId);
            systemCancel(payId, "ETC", "결제 뒤 배송지 변경: 새 주소를 알 수 없어 취소");
            return;
        }
        try {
            orders.checkAddressChangeable(orderId);
            if (orders.extraDeliveryDifference(orderId, rc) != num(c, "collection_amount"))
                throw ApiException.conflict("EXTRA_FEE_CHANGED", "추가배송비가 달라졌습니다");
        } catch (ApiException e) {
            log.warn("추가배송비 결제 {}를 취소함: {} (주문 {})", payId, e.getMessage(), orderId);
            systemCancel(payId, "ETC", "결제 뒤 배송지 변경을 할 수 없어 취소: " + e.getMessage());
            return;
        }
        jdbc.update("UPDATE payment_collection SET collection_status_code = 'PAID', collection_completed_at = ?, updated_at = ? "
                + "WHERE payment_collection_id = ?", now, now, collectionId);
        orders.applyAddress(orderId, rc);
    }

    /**
     * 추가배송비가 줄면 차액을 배송비 환불로(결제 조건 273·218): 환불(상품 몫 0, 배송비환불 = 차액) + 결제취소(부분).
     * 사유 고객취소, 가상계좌로 낸 결제면 환불 계좌 필수(D289 ★4). 돌려줄 결제는 주문 결제 먼저, 남은 금액이 차액 이상인 것
     */
    public long refundDeliveryFee(long orderId, int amount, RefundAccount account) {
        LocalDateTime now = now();
        lockOrder(orderId);
        var pays = jdbc.queryForList("SELECT p.*, p.approved_payment_amount - p.canceled_total_amount AS balance FROM payment p "
                + "JOIN payment_collection pc ON pc.payment_collection_id = p.payment_collection_id WHERE pc.order_id = ? "
                + "AND p.payment_status_code IN ('PAID','PARTIAL_CANCELED') AND pc.collection_status_code = 'PAID' "
                + "ORDER BY pc.collection_reason_code = 'ORDER' DESC, p.payment_id FOR UPDATE", orderId);
        var pay = pays.stream().filter(x -> num(x, "balance") >= amount).findFirst()
                .orElseThrow(() -> ApiException.conflict("NOT_REFUNDABLE", "돌려줄 결제를 찾지 못했습니다. 고객센터로 문의해 주세요"));
        if (num(pay, "balance") != amount && Boolean.FALSE.equals(pay.get("is_partial_cancelable")))
            throw ApiException.conflict("PARTIAL_CANCEL_NOT_ALLOWED", "이 결제는 일부만 돌려줄 수 없어 배송지를 바꿀 수 없습니다. 고객센터로 문의해 주세요");
        RefundAccount a = "VIRTUAL_ACCOUNT".equals(pay.get("payment_method_code")) ? checkAccount(account) : null;
        jdbc.update("INSERT INTO refund (order_id, refund_reason_code, refund_item_total_amount, delivery_fee_refund_amount, refund_amount, refund_due_at, "
                        + "refund_status_code, refund_bank_code, refund_account_number, refund_account_holder_name, refund_requested_at, created_at, updated_at) "
                        + "VALUES (?, 'CUSTOMER', 0, ?, ?, ?, 'IN_PROGRESS', ?,?,?,?,?,?)",
                orderId, amount, amount, businessDays.plus(now, REFUND_BUSINESS_DAYS), a == null ? null : a.bankCode(),
                a == null ? null : crypto.encrypt(a.accountNumber()), a == null ? null : crypto.encrypt(a.holderName()), now, now, now);
        long refundId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        requestCancel(num(pay, "payment_id"), refundId, amount, "CUSTOMER", "배송지 변경으로 줄어든 추가배송비", "CUSTOMER", a);
        return refundId;
    }

    /**
     * 결제 뒤 배송지 변경으로 추가배송비가 줄면: 차액을 배송비 환불로 돌려주고 같은 트랜잭션에서 주소를 바꿈(결제 조건 273).
     * 대행사가 취소를 거절하면 주소는 그대로(환불·결제취소는 실패로 남음)
     */
    @Transactional(noRollbackFor = ApiException.class)
    public void changeAddressWithRefund(long orderId, com.shoppingmall.order.service.OrderService.Recipient rc, RefundAccount account) {
        lockOrder(orderId);
        orders.checkAddressChangeable(orderId);
        int diff = orders.extraDeliveryDifference(orderId, rc);
        if (diff >= 0) throw ApiException.conflict("NO_DELIVERY_FEE_REFUND", "돌려줄 배송비가 없습니다. 배송지를 다시 바꿔 주세요");
        long refundId = refundDeliveryFee(orderId, -diff, account);
        String st = jdbc.queryForObject("SELECT refund_status_code FROM refund WHERE refund_id = ?", String.class, refundId);
        Integer failed = jdbc.queryForObject("SELECT COUNT(*) FROM payment_cancel WHERE refund_id = ? AND cancel_status_code = 'FAILED'", Integer.class, refundId);
        if ("FAILED".equals(st) || (failed != null && failed > 0)) {
            jdbc.update("UPDATE refund SET refund_status_code = 'FAILED', updated_at = NOW() WHERE refund_id = ? AND refund_status_code <> 'DONE'", refundId);
            throw ApiException.conflict("REFUND_FAILED", "배송비를 돌려주지 못해 배송지를 바꾸지 않았습니다. 고객센터로 문의해 주세요");
        }
        orders.applyAddress(orderId, rc);
    }

    /** 납부기한이 지난 추가배송비 수납은 기한만료, 그 준비 결제도 기한만료(조건 215·273). 승인중이면 결과가 정해질 때까지 둠 */
    @Transactional
    public int expireExtraCollections() {
        jdbc.update("UPDATE payment p JOIN payment_collection pc ON pc.payment_collection_id = p.payment_collection_id "
                + "SET p.payment_status_code = 'EXPIRED', p.payment_expired_at = NOW(), p.updated_at = NOW() "
                + "WHERE pc.collection_reason_code = 'EXTRA_DELIVERY' AND pc.collection_status_code = 'PENDING' AND pc.collection_due_at <= NOW() "
                + "AND p.payment_status_code = 'READY'");
        return jdbc.update("UPDATE payment_collection pc SET pc.collection_status_code = 'EXPIRED', pc.updated_at = NOW() "
                + "WHERE pc.collection_reason_code = 'EXTRA_DELIVERY' AND pc.collection_status_code = 'PENDING' AND pc.collection_due_at <= NOW() "
                + "AND NOT EXISTS (SELECT 1 FROM payment p WHERE p.payment_collection_id = pc.payment_collection_id AND p.payment_status_code = 'IN_PROGRESS')");
    }

    // ───────── 조회 ─────────

    /** 주문 결제 수납의 가장 최근 결제(없으면 null) */
    @Transactional(readOnly = true)
    public PaymentView latestOfOrder(long orderId) {
        return jdbc.query("SELECT p.payment_id FROM payment p JOIN payment_collection pc ON pc.payment_collection_id = p.payment_collection_id "
                        + "WHERE pc.order_id = ? AND pc.collection_reason_code = 'ORDER' ORDER BY p.payment_id DESC LIMIT 1",
                (rs, i) -> rs.getLong(1), orderId).stream().findFirst().map(this::view).orElse(null);
    }

    /** 결제 번호로 결제 화면 값(PaymentView)을 만듦. 가상계좌가 있으면 계좌번호를 복호화하고 상태 이름을 코드표에서 붙임 */
    PaymentView view(long payId) {
        var p = jdbc.queryForMap("SELECT * FROM payment WHERE payment_id = ?", payId);
        VirtualAccountView va = jdbc.query("SELECT * FROM payment_virtual_account WHERE payment_id = ?", (rs, i) -> new VirtualAccountView(
                rs.getString("virtual_account_bank_code"), codes.names("BANK").get(rs.getString("virtual_account_bank_code")),
                rs.getString("virtual_account_number") == null ? null : crypto.decrypt(rs.getString("virtual_account_number")),
                rs.getObject("deposit_expires_at", LocalDateTime.class), rs.getObject("deposited_at", LocalDateTime.class)), payId)
                .stream().findFirst().orElse(null);
        String status = (String) p.get("payment_status_code");
        return new PaymentView(payId, (String) p.get("payment_method_code"), status, codes.names("PAY_STATUS").get(status),
                (int) num(p, "requested_payment_amount"), p.get("approved_payment_amount") == null ? null : (int) num(p, "approved_payment_amount"),
                (int) num(p, "canceled_total_amount"), (LocalDateTime) p.get("payment_approved_at"), (String) p.get("payment_failure_code"),
                (String) p.get("payment_failure_content"), (String) p.get("sales_slip_url"), va);
    }

    // ───────── 도움 ─────────

    /** 주문 줄을 FOR UPDATE로 잠그고 그 줄을 돌려줌. 주문이 없으면 ORDER_NOT_FOUND 오류 */
    private Map<String, Object> lockOrder(long orderId) {
        var list = jdbc.queryForList("SELECT * FROM orders WHERE order_id = ? FOR UPDATE", orderId);
        if (list.isEmpty()) throw ApiException.notFound("ORDER_NOT_FOUND", "주문을 찾을 수 없습니다");
        return list.get(0);
    }

    /** 주문 결제 수납(ORDER). 예전에 만든 주문에 없으면 만든다(조건 210·213) */
    private Map<String, Object> orderCollection(long orderId, boolean createIfMissing) {
        var list = jdbc.queryForList("SELECT * FROM payment_collection WHERE order_id = ? AND collection_reason_code = 'ORDER' FOR UPDATE", orderId);
        if (!list.isEmpty()) return list.get(0);
        if (!createIfMissing) throw new IllegalStateException("주문 결제 수납이 없습니다: 주문 " + orderId);
        orders.createOrderCollection(orderId);
        return orderCollection(orderId, false);
    }

    /** 주문의 모든 주문상품이 주어진 상태인지 확인(주문상품이 없으면 false) */
    private boolean allItems(long orderId, String status) {
        var s = jdbc.queryForList("SELECT order_item_status_code FROM order_item WHERE order_id = ?", String.class, orderId);
        return !s.isEmpty() && s.stream().allMatch(status::equals);
    }

    /** 결제를 받을 수 있는 주문 = 모든 상품이 입금 전이고 주문 수납이 대기 */
    private boolean payable(long orderId) {
        var c = jdbc.queryForList("SELECT collection_status_code FROM payment_collection WHERE order_id = ? AND collection_reason_code = 'ORDER'",
                String.class, orderId);
        return allItems(orderId, "PENDING") && !c.isEmpty() && "PENDING".equals(c.get(0));
    }

    /** 새 결제를 받는 상점 = 지금 사용 기간 안인 상점(조건 236, D244) */
    private long activeMerchant(LocalDateTime now) {
        var list = jdbc.queryForList("SELECT payment_provider_merchant_id FROM payment_provider_merchant WHERE merchant_start_at <= ? "
                + "AND (merchant_end_at IS NULL OR merchant_end_at > ?) ORDER BY merchant_start_at DESC LIMIT 1", Long.class, now, now);
        if (list.isEmpty()) throw new IllegalStateException("사용 중인 결제대행사 상점이 없습니다");
        return list.get(0);
    }

    /** 지금 적용되는 가상계좌 결제정책의 입금기한(분)을 읽음. 정책이 없으면 오류 */
    private int depositMinutes(LocalDateTime at) {
        var list = jdbc.queryForList("SELECT deposit_limit_minute_count FROM payment_policy WHERE payment_method_code = 'VIRTUAL_ACCOUNT' "
                + "AND policy_start_at <= ? ORDER BY policy_start_at DESC LIMIT 1", Integer.class, at);
        if (list.isEmpty() || list.get(0) == null) throw new IllegalStateException("가상계좌 결제정책이 없습니다");
        return list.get(0);
    }

    /** 결제창에 보일 상품 이름: 첫 상품 + "외 N건"(◆, 토스 orderName 100자) */
    private String orderName(long orderId) {
        var names = jdbc.queryForList("SELECT product_name FROM order_item WHERE order_id = ? ORDER BY order_item_id", String.class, orderId);
        String s = names.get(0) + (names.size() > 1 ? " 외 " + (names.size() - 1) + "건" : "");
        return cut(s, 100);
    }

    /** 주문자 이름을 읽어 결제창에 보낼 값으로 돌려줌(주문자가 없으면 null) */
    private String ordererName(long orderId) {
        var orderer = orders.view(orderId).orderer();
        return orderer == null ? null : orderer.name();
    }

    /** 결제대행사요청 1줄(조건 231·232): 원문 암호화, 90일 뒤 비움 */
    /** 대행사 오류 응답의 code(없으면 null) */
    private String errorCode(GatewayResponse r) {
        if (!r.responded() || r.ok()) return null;
        try {
            return str(parse(r.responseText()), "code");
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** 대행사 요청·응답을 결제대행사요청 1줄로 남김: 결과(성공·실패·응답 없음)와 오류 코드, 원문은 암호화하고 90일 뒤 비울 날을 적음 */
    private void logRequest(long payId, Long cancelId, String type, GatewayResponse r) {
        LocalDateTime now = now();
        String result = !r.responded() ? "NO_RESPONSE" : r.ok() ? "SUCCESS" : "FAILED";
        String code = null;
        if (r.responded() && !r.ok()) {
            try {
                code = cut(str(parse(r.responseText()), "code"), 30);
            } catch (RuntimeException e) {
                code = "HTTP_" + r.httpStatus();
            }
            if (code == null) code = "HTTP_" + r.httpStatus();
        }
        jdbc.update("INSERT INTO payment_provider_request (payment_id, payment_cancel_id, provider_request_type_code, "
                        + "provider_request_raw_text, provider_response_raw_text, provider_response_code, provider_request_result_code, "
                        + "provider_requested_at, provider_responded_at, raw_text_destroy_due_at, created_at, updated_at) "
                        + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?)",
                payId, cancelId, type, blankToNull(r.requestText()) == null ? null : crypto.encrypt(r.requestText()),
                r.responded() && blankToNull(r.responseText()) != null ? crypto.encrypt(r.responseText()) : null, code, result,
                now, r.responded() ? now : null, now.plusDays(RAW_TEXT_KEEP_DAYS), now, now);
    }

    /** 대행사 결제수단 → 우리 코드. 간편결제는 간편결제사로. 모르는 값이면 결제하기 때 고른 수단 그대로 */
    static String methodCode(Map<String, Object> t, String fallback) {
        String m = str(t, "method");
        if (m == null) return fallback;
        return switch (m) {
            case "카드" -> "CARD";
            case "계좌이체" -> "TRANSFER";
            case "가상계좌" -> "VIRTUAL_ACCOUNT";
            case "간편결제" -> {
                var e = map(t, "easyPay");
                String provider = e == null ? null : str(e, "provider");
                yield provider == null ? fallback : switch (provider) {
                    case "카카오페이" -> "KAKAOPAY";
                    case "토스페이" -> "TOSSPAY";
                    case "페이코" -> "PAYCO";
                    case "네이버페이" -> "NAVERPAY";
                    default -> fallback;
                };
            }
            default -> fallback;
        };
    }

    /** 토스 카드 종류(신용·체크·기프트)를 우리 코드(CREDIT·DEBIT·GIFT)로 바꿈. 모르는 값은 null */
    private static String cardType(String s) {
        if (s == null) return null;
        return switch (s) {
            case "신용" -> "CREDIT";
            case "체크" -> "DEBIT";
            case "기프트" -> "GIFT";
            default -> null;
        };
    }

    /** 토스 시각: "2024-01-01T00:00:00+09:00" 또는 오프셋 없는 "2024-01-01T00:00:00" → 한국 시각 */
    public static LocalDateTime time(String s, LocalDateTime fallback) {
        if (s == null) return fallback;
        try {
            return OffsetDateTime.parse(s).atZoneSameInstant(KST).toLocalDateTime().withNano(0);
        } catch (RuntimeException e) {
            try {
                return LocalDateTime.parse(s).withNano(0);
            } catch (RuntimeException e2) {
                return fallback;
            }
        }
    }

    /** 대행사 응답 JSON 글을 Map으로 읽음. 비었거나 읽지 못하면 빈 Map */
    Map<String, Object> parse(String text) {
        if (text == null || text.isBlank()) return Map.of();
        try {
            Object o = json.readValue(text, Object.class);
            return o instanceof Map<?, ?> m ? castMap(m) : Map.of();
        } catch (JacksonException e) {
            return Map.of();
        }
    }

    /** 읽은 Map을 Map<String, Object>로 바꿔 돌려줌(형 변환 도움) */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Map<?, ?> m) {
        return (Map<String, Object>) m;
    }

    /** Map에서 k 값이 Map이면 그것을, 아니면 null을 돌려줌 */
    static Map<String, Object> map(Map<String, Object> m, String k) {
        return m.get(k) instanceof Map<?, ?> x ? castMap(x) : null;
    }

    /** Map에서 k 값을 글자로 돌려줌(없으면 null) */
    static String str(Map<String, Object> m, String k) {
        Object v = m.get(k);
        return v == null ? null : v.toString();
    }

    /** Map에서 k 값이 숫자면 int로, 아니면 기본값 d를 돌려줌 */
    static int intOr(Map<String, Object> m, String k, int d) {
        return m.get(k) instanceof Number n ? n.intValue() : d;
    }

    /** DB 조회 결과 Map에서 k 칸의 숫자를 long으로 읽음 */
    private static long num(Map<String, Object> m, String k) {
        return ((Number) m.get(k)).longValue();
    }

    /** 값이 있으면 암호화해서, 없으면 null을 돌려줌 */
    private String enc(String s) {
        return s == null ? null : crypto.encrypt(s);
    }

    /** 빈 글자(공백만 있는 것 포함)를 null로 바꿈 */
    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }

    /** 글자를 최대 max자까지 자름(null이면 null) */
    private static String cut(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max);
    }

    /** 글자의 SHA-256 해시를 16진수 글자로 돌려줌(통지 키가 없을 때 원문으로 키를 만듦) */
    private static String sha256(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest((s == null ? "" : s).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(d);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** 지금 시각(나노초를 0으로 맞춤) */
    private static LocalDateTime now() {
        return LocalDateTime.now().withNano(0);
    }
}
