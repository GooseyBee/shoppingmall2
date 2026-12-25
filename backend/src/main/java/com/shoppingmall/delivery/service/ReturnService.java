package com.shoppingmall.delivery.service;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shoppingmall.common.code.CodeService;
import com.shoppingmall.common.crypto.CryptoService;
import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.member.service.Rules;
import com.shoppingmall.order.service.OrderPolicies;
import com.shoppingmall.order.service.OrderService;
import com.shoppingmall.payment.service.BusinessDays;
import com.shoppingmall.payment.service.PaymentService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 반품·교환(5-20, RFD-02~18, 반품 조건 185~196·244·245, 수납 조건 212·216). 배송 영역(D182).
 * 상태 순서(조건 189): REQUESTED → PICKING_UP → ARRIVED → INSPECTED → COMPLETED, REQUESTED → REVOKED·REJECTED.
 * ◆ 표시는 설계에 없어 Claude가 정한 것(대조표 5-20에 모아 둠).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReturnService {

    public static final int PAGE_SIZE = 50;
    /** 법 17조 3항: 광고·계약과 다르면 받은 날부터 3개월(조건 187) */
    static final int SELLER_FAULT_MONTHS = 3;
    /** 사진은 몇 장까지(◆ 설계에 수 없음) */
    static final int IMAGE_MAX = 5;
    /** 교환 왕복 배송비 납부기한(수납 칸 설명의 제안값 '만든 일시 + 3일', D220) */
    static final int EXCHANGE_FEE_DAYS = 3;
    /** 지연배상금 연 15%(시행령 21조의3, RFD-09) */
    static final double DELAY_RATE = 0.15;
    static final int REFUND_BUSINESS_DAYS = 3;
    static final int REASON_MAX = 1000;

    /** 손님 탓 사유(◆ 사유로 책임을 정함. 그 밖은 SELLER, 조건 204) */
    static final Set<String> CUSTOMER_REASONS = Set.of("CHANGE_OF_MIND", "SIZE_COLOR", "ETC");
    /** 사진이 필요한 사유(RFD-03 불량·오배송, ◆ 파손도 넣음) */
    static final Set<String> PHOTO_REASONS = Set.of("DEFECT", "WRONG_ITEM", "DAMAGED");
    /** 상한 물건이라 검수에 합격해도 팔지 않고 묶어 두는 사유(◆ D253 불량과 같게) */
    static final Set<String> FAULTY_REASONS = Set.of("DEFECT", "DAMAGED");
    static final List<String> ACTIVE = List.of("REQUESTED", "PICKING_UP", "ARRIVED", "INSPECTED");

    private final JdbcTemplate jdbc;
    private final CodeService codes;
    private final CryptoService crypto;
    private final DeliveryService deliveries;
    private final OrderService orders;
    private final OrderPolicies policies;
    private final PaymentService payments;
    private final BusinessDays businessDays;
    private final com.shoppingmall.member.service.ActivityService activity;
    private final com.shoppingmall.common.JobSteps steps;

    /** 신청할 상품 한 줄(주문상품 ID, 수량, 교환이면 바꿀 단품 ID). */
    public record Line(Long orderItemId, Integer quantity, Long exchangeProductVariantId) {
    }

    /** 회수지(이름, 휴대전화, 전화, 우편번호, 기본주소, 나머지 주소). */
    public record Pickup(String name, String mobilePhone, String phone, String postalCode, String baseAddress, String detailAddress) {
    }

    /** 반품·교환 신청 본문: 종류(RETURN·EXCHANGE), 사유 코드·내용, 상품 목록, 회수지, 사진 주소들. */
    public record Request(String typeCode, String reasonCode, String reasonContent, List<Line> items, Pickup pickup, List<String> imageUrls) {
    }

    /** 상품 하나의 검수 결과(주문상품 ID, 결과 코드, 합격 수량, 불합격 사유). */
    public record Inspect(Long orderItemId, String resultCode, Integer passQuantity, String rejectReason) {
    }

    // ───────── 손님 ─────────

    /** 지금 반품·교환을 신청할 수 있는 상품과 기준(신청 화면) */
    @Transactional(readOnly = true)
    public Map<String, Object> options(long orderId) {
        var policy = policy(LocalDateTime.now());
        var items = jdbc.queryForList("SELECT oi.order_item_id, oi.product_variant_id, oi.product_name, oi.color_name, oi.size_name, oi.order_quantity, oi.order_item_status_code, "
                + "pv.product_id, (SELECT MAX(h.status_changed_at) FROM order_item_status_history h WHERE h.order_item_id = oi.order_item_id "
                + "AND h.changed_status_code = 'DELIVERED') AS delivered_at, " + activeQty("oi.order_item_id") + " AS in_return "
                + "FROM order_item oi JOIN product_variant pv ON pv.product_variant_id = oi.product_variant_id "
                + "WHERE oi.order_id = ? AND oi.order_item_status_code IN ('DELIVERED','CONFIRMED') ORDER BY oi.order_item_id", orderId);
        List<Map<String, Object>> out = new ArrayList<>();
        for (var i : items) {
            int left = num(i, "order_quantity") - num(i, "in_return");
            if (left <= 0) continue;
            // 구매확정 뒤에는 광고와 다름(불량 포함)만, 3개월 안에(조건 34·187, D315)
            boolean confirmed = "CONFIRMED".equals(i.get("order_item_status_code"));
            var delivered = (LocalDateTime) i.get("delivered_at");
            if (confirmed && (delivered == null || LocalDateTime.now().isAfter(delivered.plusMonths(SELLER_FAULT_MONTHS)))) continue;
            var m = new LinkedHashMap<String, Object>();
            m.put("orderItemId", i.get("order_item_id"));
            m.put("productName", i.get("product_name"));
            m.put("option", i.get("color_name") + " / " + i.get("size_name"));
            m.put("quantity", left);
            m.put("confirmed", confirmed);
            m.put("deliveredAt", delivered);
            m.put("changeOfMindUntil", confirmed || delivered == null ? null : delivered.plusDays(num(policy, "change_of_mind_return_day_count")));
            // 교환할 단품: 같은 상품의 다른 단품(조건 194), 팔 수 있는 개수
            m.put("exchangeVariants", jdbc.queryForList("SELECT pv.product_variant_id AS productVariantId, c.code_name AS colorName, s.code_name AS sizeName, "
                    + "GREATEST(pv.stock_quantity - pv.reserved_quantity - pv.held_quantity, 0) AS sellable FROM product_variant pv "
                    + "LEFT JOIN code c ON c.code_group_code = 'COLR' AND c.code = pv.color_code LEFT JOIN code s ON s.code_group_code = 'SIZE' AND s.code = pv.size_code "
                    + "WHERE pv.product_id = ? AND pv.product_variant_id <> ? ORDER BY pv.product_variant_id", i.get("product_id"), i.get("product_variant_id")));
            out.add(m);
        }
        var addr = jdbc.queryForList("SELECT * FROM order_address WHERE order_id = ?", orderId);
        Map<String, Object> pickup = new LinkedHashMap<>();
        if (!addr.isEmpty()) {
            var a = addr.get(0);
            pickup.put("name", crypto.decrypt((String) a.get("recipient_name")));
            pickup.put("mobilePhone", crypto.decrypt((String) a.get("recipient_mobile_phone_number")));
            pickup.put("phone", crypto.decrypt((String) a.get("recipient_phone_number")));
            pickup.put("postalCode", a.get("postal_code"));
            pickup.put("baseAddress", crypto.decrypt((String) a.get("base_address")));
            pickup.put("detailAddress", crypto.decrypt((String) a.get("detail_address")));
        }
        var m = new LinkedHashMap<String, Object>();
        m.put("items", out);
        m.put("reasons", codes.names("RETURN_RSN"));
        m.put("customerReasons", CUSTOMER_REASONS);
        m.put("photoReasons", PHOTO_REASONS);
        m.put("changeOfMindDays", policy.get("change_of_mind_return_day_count"));
        m.put("returnFee", policy.get("return_delivery_fee_amount"));
        m.put("exchangeFee", policy.get("exchange_round_trip_delivery_fee_amount"));
        m.put("pickup", pickup);
        return m;
    }

    /** 반품·교환 신청(RFD-02·03, 조건 186·187·190·194·195·205). actor CUSTOMER 또는 ADMIN(관리자 대신 접수 ◆) */
    @Transactional
    public long request(long orderId, Request r, String actor, Long workerId) {
        LocalDateTime now = LocalDateTime.now().withNano(0);   // DATETIME 칸은 초 아래를 반올림하므로 미리 버림
        deliveries.lockOrder(orderId);
        Rules.check(r != null && Set.of("RETURN", "EXCHANGE").contains(r.typeCode()), "INVALID_RETURN_TYPE", "반품인지 교환인지 골라 주세요");
        Rules.check(r.reasonCode() != null && codes.exists("RETURN_RSN", r.reasonCode()), "INVALID_RETURN_REASON", "사유를 골라 주세요");
        String content = Rules.trimToNull(r.reasonContent());
        Rules.check(!"ETC".equals(r.reasonCode()) || content != null, "RETURN_REASON_REQUIRED", "기타 사유를 적어 주세요");
        Rules.check(content == null || content.length() <= REASON_MAX, "RETURN_REASON_TOO_LONG", "사유는 " + REASON_MAX + "자까지 적을 수 있습니다");
        boolean exchange = "EXCHANGE".equals(r.typeCode());
        // 교환은 같은 상품의 다른 색상·사이즈만(RFD-13, 조건 194). ◆ 그래서 교환 사유는 '사이즈·색상 바꿈'만, 불량·오배송은 반품(환불)으로
        Rules.check(!exchange || "SIZE_COLOR".equals(r.reasonCode()), "INVALID_EXCHANGE_REASON", "교환은 '사이즈·색상 바꿈'으로만 신청할 수 있습니다. 불량·오배송은 반품으로 신청해 주세요");
        Rules.check(r.items() != null && !r.items().isEmpty(), "RETURN_ITEMS_REQUIRED", "반품·교환할 상품을 골라 주세요");

        var policy = policy(now);
        String responsibility = CUSTOMER_REASONS.contains(r.reasonCode()) ? "CUSTOMER" : "SELLER";
        Map<Long, Line> lines = new LinkedHashMap<>();
        for (Line l : r.items()) {
            Rules.check(l != null && l.orderItemId() != null && !lines.containsKey(l.orderItemId()), "INVALID_RETURN_ITEM", "상품을 확인해 주세요");
            lines.put(l.orderItemId(), l);
        }
        boolean anyUnconfirmed = false;
        for (Line l : lines.values()) {
            var found = jdbc.queryForList("SELECT oi.*, pv.product_id, (SELECT MAX(h.status_changed_at) FROM order_item_status_history h "
                    + "WHERE h.order_item_id = oi.order_item_id AND h.changed_status_code = 'DELIVERED') AS delivered_at, " + activeQty("oi.order_item_id") + " AS in_return "
                    + "FROM order_item oi JOIN product_variant pv ON pv.product_variant_id = oi.product_variant_id WHERE oi.order_item_id = ? AND oi.order_id = ? FOR UPDATE",
                    l.orderItemId(), orderId);
            if (found.isEmpty()) throw ApiException.badRequest("INVALID_RETURN_ITEM", "상품을 확인해 주세요");
            var i = found.get(0);
            String name = (String) i.get("product_name");
            boolean confirmed = "CONFIRMED".equals(i.get("order_item_status_code"));
            if (confirmed && CUSTOMER_REASONS.contains(r.reasonCode()))
                throw ApiException.conflict("CONFIRMED_ITEM", name + ": 구매확정한 상품은 불량·파손·오배송·광고와 다름일 때만 신청할 수 있습니다");   // 조건 34·187, D315
            if (!confirmed && !"DELIVERED".equals(i.get("order_item_status_code")))
                throw ApiException.conflict("NOT_RETURNABLE", name + ": 배송완료된 상품만 신청할 수 있습니다");
            anyUnconfirmed |= !confirmed;
            int left = num(i, "order_quantity") - num(i, "in_return");   // 조건 195
            Rules.check(l.quantity() != null && l.quantity() >= 1 && l.quantity() <= left, "INVALID_QUANTITY", name + ": 수량을 확인해 주세요(" + left + "개까지)");
            LocalDateTime delivered = (LocalDateTime) i.get("delivered_at");
            if (delivered == null) throw ApiException.conflict("NOT_RETURNABLE", name + ": 배송완료 일시를 알 수 없습니다");
            // 신청 기한(조건 187): 변심(◆ 기타 포함)은 정책 일수, 그 밖은 3개월. '안 날부터 30일'은 알 수 없어 따지지 않음(◆)
            LocalDateTime until = CUSTOMER_REASONS.contains(r.reasonCode()) ? delivered.plusDays(num(policy, "change_of_mind_return_day_count"))
                    : delivered.plusMonths(SELLER_FAULT_MONTHS);
            if (now.isAfter(until))
                throw ApiException.conflict("RETURN_PERIOD_OVER", name + ": 신청 기한(" + until.toLocalDate() + "까지)이 지났습니다");
            if (exchange) {
                Rules.check(l.exchangeProductVariantId() != null, "EXCHANGE_VARIANT_REQUIRED", name + ": 바꿀 색상·사이즈를 골라 주세요");
                Integer same = jdbc.queryForObject("SELECT COUNT(*) FROM product_variant WHERE product_variant_id = ? AND product_id = ?", Integer.class,
                        l.exchangeProductVariantId(), i.get("product_id"));
                Rules.check(same != null && same > 0 && l.exchangeProductVariantId() != num(i, "product_variant_id"),
                        "INVALID_EXCHANGE_VARIANT", name + ": 같은 상품의 다른 색상·사이즈만 고를 수 있습니다");
            } else Rules.check(l.exchangeProductVariantId() == null, "INVALID_EXCHANGE_VARIANT", "반품은 바꿀 상품을 고르지 않습니다");
        }
        // 에스크로 결제는 구매확정 전에는 주문 전체만 반품(조건 190)
        Integer escrow = jdbc.queryForObject("SELECT COUNT(*) FROM payment p JOIN payment_collection pc ON pc.payment_collection_id = p.payment_collection_id "
                + "WHERE pc.order_id = ? AND pc.collection_reason_code = 'ORDER' AND p.is_escrow = true AND p.payment_status_code IN ('PAID','PARTIAL_CANCELED')", Integer.class, orderId);
        if (escrow != null && escrow > 0 && !exchange && anyUnconfirmed) {
            var live = jdbc.queryForList("SELECT order_item_id, order_quantity FROM order_item WHERE order_id = ? AND order_item_status_code <> 'CANCELED'", orderId);
            boolean whole = live.stream().allMatch(x -> lines.containsKey(((Number) x.get("order_item_id")).longValue())
                    && lines.get(((Number) x.get("order_item_id")).longValue()).quantity() == num(x, "order_quantity"));
            if (!whole) throw ApiException.conflict("ESCROW_WHOLE_ONLY", "에스크로로 결제한 주문은 주문 전체만 반품할 수 있습니다");
        }
        // 사진(RFD-03): 불량·오배송·파손이면 1장 이상(◆). 주소는 http(s)만
        List<String> images = r.imageUrls() == null ? List.of() : r.imageUrls().stream().map(Rules::trimToNull).filter(Objects::nonNull).toList();
        Rules.check(images.size() <= IMAGE_MAX, "TOO_MANY_IMAGES", "사진은 " + IMAGE_MAX + "장까지 올릴 수 있습니다");
        for (String u : images)
            Rules.check(u.length() <= 500 && u.matches("^https?://\\S+$"), "INVALID_IMAGE_URL", "사진 주소를 확인해 주세요");
        Rules.check(!PHOTO_REASONS.contains(r.reasonCode()) || !images.isEmpty(), "RETURN_IMAGE_REQUIRED", "불량·오배송·파손은 사진을 한 장 이상 올려 주세요");
        // 회수지(조건 205): 이름·휴대전화·우편번호·기본주소 필수
        Pickup pk = r.pickup();
        Rules.check(pk != null && Rules.trimToNull(pk.name()) != null && Rules.trimToNull(pk.mobilePhone()) != null && Rules.trimToNull(pk.baseAddress()) != null,
                "PICKUP_REQUIRED", "회수할 곳(이름·휴대전화·주소)을 적어 주세요");
        String mobile = pk.mobilePhone().replaceAll("\\D", "");
        Rules.check(mobile.matches("01\\d{8,9}"), "INVALID_MOBILE_PHONE", "휴대전화 번호를 확인해 주세요");
        String phone = pk.phone() == null ? null : Rules.trimToNull(pk.phone().replaceAll("\\D", ""));
        Rules.check(pk.postalCode() != null && pk.postalCode().matches("\\d{5}"), "INVALID_POSTAL_CODE", "우편번호 다섯 자리를 적어 주세요");

        int returnFee = "CUSTOMER".equals(responsibility) && !exchange ? num(policy, "return_delivery_fee_amount") : 0;     // 조건 186
        int exchangeFee = "CUSTOMER".equals(responsibility) && exchange ? num(policy, "exchange_round_trip_delivery_fee_amount") : 0;
        var key = new GeneratedKeyHolder();
        jdbc.update(con -> {
            var ps = con.prepareStatement("INSERT INTO return_request (order_id, return_request_type_code, return_reason_code, return_reason_content, responsibility_code, "
                    + "request_actor_code, return_requested_at, return_request_status_code, return_delivery_fee_amount, exchange_round_trip_delivery_fee_amount, "
                    + "pickup_recipient_name, pickup_recipient_mobile_phone_number, pickup_recipient_phone_number, pickup_postal_code, pickup_base_address, pickup_detail_address, "
                    + "created_at, created_by, updated_at, updated_by) VALUES (?,?,?,?,?,?,?, 'REQUESTED', ?,?,?,?,?,?,?,?,?,?,?,?)", new String[]{"return_request_id"});
            int k = 1;
            ps.setLong(k++, orderId);
            ps.setString(k++, r.typeCode());
            ps.setString(k++, r.reasonCode());
            ps.setString(k++, content);
            ps.setString(k++, responsibility);
            ps.setString(k++, actor);
            ps.setObject(k++, now);
            ps.setInt(k++, returnFee);
            ps.setInt(k++, exchangeFee);
            ps.setString(k++, crypto.encrypt(pk.name().trim()));
            ps.setString(k++, crypto.encrypt(mobile));
            ps.setString(k++, phone == null ? null : crypto.encrypt(phone));
            ps.setString(k++, pk.postalCode());
            ps.setString(k++, crypto.encrypt(pk.baseAddress().trim()));
            String detail = Rules.trimToNull(pk.detailAddress());
            ps.setString(k++, detail == null ? null : crypto.encrypt(detail));
            ps.setObject(k++, now);
            ps.setObject(k++, workerId);
            ps.setObject(k++, now);
            ps.setObject(k, workerId);
            return ps;
        }, key);
        long id = key.getKey().longValue();
        for (Line l : lines.values())
            jdbc.update("INSERT INTO return_item (return_request_id, order_item_id, return_request_quantity, exchange_product_variant_id, created_at, created_by, updated_at, updated_by) "
                    + "VALUES (?,?,?,?,?,?,?,?)", id, l.orderItemId(), l.quantity(), l.exchangeProductVariantId(), now, workerId, now, workerId);
        int seq = 1;
        for (String u : images)
            jdbc.update("INSERT INTO return_image (return_request_id, return_image_url, return_image_sequence, created_at, created_by, updated_at, updated_by) VALUES (?,?,?,?,?,?,?)",
                    id, u, seq++, now, workerId, now, workerId);
        history(id, null, "REQUESTED", actor, workerId, null, null);
        // 교환 왕복 배송비(수납 조건 212·213): 손님이 낼 돈이면 대기 수납(기한 = 지금 + 3일)
        if (exchangeFee > 0)
            jdbc.update("INSERT INTO payment_collection (order_id, collection_reason_code, collection_amount, return_request_id, collection_status_code, collection_due_at, "
                    + "worker_id, created_at, created_by, updated_at, updated_by) VALUES (?, 'EXCHANGE_DELIVERY', ?, ?, 'PENDING', ?, ?, ?, ?, ?, ?)",
                    orderId, exchangeFee, id, now.plusDays(EXCHANGE_FEE_DAYS), workerId, now, workerId, now, workerId);
        return id;
    }

    /** 손님이 보는 이 주문의 반품·교환 */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> forOrder(long orderId) {
        var names = codes.names("RETURN_STATUS");
        var rsn = codes.names("RETURN_RSN");
        List<Map<String, Object>> out = new ArrayList<>();
        for (var r : jdbc.queryForList("SELECT rr.*, " + EXCHANGE_WAITING + " AS exchange_waiting FROM return_request rr WHERE rr.order_id = ? ORDER BY rr.return_request_id DESC", orderId)) {
            long id = ((Number) r.get("return_request_id")).longValue();
            var m = new LinkedHashMap<String, Object>();
            m.put("returnRequestId", id);
            m.put("typeCode", r.get("return_request_type_code"));
            m.put("reasonName", rsn.getOrDefault((String) r.get("return_reason_code"), (String) r.get("return_reason_code")));
            m.put("statusCode", r.get("return_request_status_code"));
            m.put("statusName", names.get((String) r.get("return_request_status_code")));
            m.put("requestedAt", r.get("return_requested_at"));
            m.put("returnFee", r.get("return_delivery_fee_amount"));
            m.put("exchangeFee", r.get("exchange_round_trip_delivery_fee_amount"));
            m.put("items", items(id));
            var fee = jdbc.queryForList("SELECT collection_status_code, collection_due_at FROM payment_collection WHERE return_request_id = ? "
                    + "AND collection_reason_code = 'EXCHANGE_DELIVERY' ORDER BY payment_collection_id DESC LIMIT 1", id);
            m.put("feeStatus", fee.isEmpty() ? null : fee.get(0).get("collection_status_code"));
            m.put("feeDueAt", fee.isEmpty() ? null : fee.get(0).get("collection_due_at"));
            m.put("revocable", "REQUESTED".equals(r.get("return_request_status_code")));
            m.put("exchangeWaiting", ((Number) r.get("exchange_waiting")).intValue() != 0);
            out.add(m);
        }
        return out;
    }

    /** 손님 철회(조건 188: REQUESTED일 때만, RFD-04) */
    @Transactional
    public void revoke(long orderId, long id) {
        var r = lock(id);
        if (((Number) r.get("order_id")).longValue() != orderId) throw ApiException.notFound("RETURN_NOT_FOUND", "반품 신청을 찾을 수 없습니다");
        if (!"REQUESTED".equals(r.get("return_request_status_code")))
            throw ApiException.conflict("NOT_REVOCABLE", "회수를 시작한 뒤에는 철회할 수 없습니다. 고객센터로 문의해 주세요");
        LocalDateTime now = LocalDateTime.now().withNano(0);   // DATETIME 칸은 초 아래를 반올림하므로 미리 버림
        jdbc.update("UPDATE return_request SET return_request_status_code = 'REVOKED', return_request_revoked_at = ?, updated_at = ? WHERE return_request_id = ?", now, now, id);
        history(id, "REQUESTED", "REVOKED", "CUSTOMER", null, "CUSTOMER_REVOKE", null);
        payments.dropExchangeFee(orderId, id, "CANCELED", null);
    }

    /** 교환 배송비 기한이 지나면 교환을 끝냄(수납 조건 216). 신청 상태에서만 남아 있음(◆ 받아 주기 전에 내야 함). 10분마다 */
    @Scheduled(fixedDelay = 600_000, initialDelay = 60_000)
    public int expireExchangeFees() {
        // 한 건씩 따로(JobSteps ◆): 주문·신청을 잠근 뒤 아직 신청 상태이고 수납이 기한 지난 대기인지 다시 봄
        return steps.each("교환 배송비 기한만료", jdbc.queryForList("SELECT pc.order_id, pc.return_request_id FROM payment_collection pc JOIN return_request rr ON rr.return_request_id = pc.return_request_id "
                + "WHERE pc.collection_reason_code = 'EXCHANGE_DELIVERY' AND pc.collection_status_code = 'PENDING' AND pc.collection_due_at <= NOW() "
                + "AND rr.return_request_status_code = 'REQUESTED' AND NOT EXISTS (SELECT 1 FROM payment p WHERE p.payment_collection_id = pc.payment_collection_id "
                + "AND p.payment_status_code = 'IN_PROGRESS')"), c -> {
            long orderId = ((Number) c.get("order_id")).longValue(), id = ((Number) c.get("return_request_id")).longValue();
            jdbc.queryForList("SELECT order_id FROM orders WHERE order_id = ? FOR UPDATE", orderId);
            var still = jdbc.queryForList("SELECT rr.return_request_id FROM return_request rr JOIN payment_collection pc ON pc.return_request_id = rr.return_request_id "
                    + "WHERE rr.return_request_id = ? AND rr.return_request_status_code = 'REQUESTED' AND pc.collection_reason_code = 'EXCHANGE_DELIVERY' "
                    + "AND pc.collection_status_code = 'PENDING' AND pc.collection_due_at <= NOW() AND NOT EXISTS (SELECT 1 FROM payment p "
                    + "WHERE p.payment_collection_id = pc.payment_collection_id AND p.payment_status_code = 'IN_PROGRESS') FOR UPDATE", id);
            if (still.isEmpty()) return false;
            LocalDateTime now = LocalDateTime.now().withNano(0);   // DATETIME 칸은 초 아래를 반올림하므로 미리 버림
            jdbc.update("UPDATE return_request SET return_request_status_code = 'REVOKED', return_request_revoked_at = ?, updated_at = ? WHERE return_request_id = ?", now, now, id);
            history(id, "REQUESTED", "REVOKED", "SYSTEM", null, "OVERDUE", "교환 왕복 배송비를 기한 안에 내지 않음");
            payments.dropExchangeFee(orderId, id, "EXPIRED", null);
            return true;
        });
    }

    // ───────── 관리자 ─────────

    /** 관리자 반품·교환 목록을 상태로 걸러 쪽 단위로 돌려준다. 환불 기한이 가까운 것이 먼저 오고, EXCHANGE_WAITING이면 교환품 재고를 기다리는 것만 보여 준다. */
    @Transactional(readOnly = true)
    public Map<String, Object> list(String status, int page) {
        // 교환품 재고를 기다리는 것만 보기(5-20 ★ A) ◆
        if ("EXCHANGE_WAITING".equals(status)) return listWaiting(page);
        int p = Math.max(1, page);
        String where = status == null || status.isBlank() ? "" : " WHERE rr.return_request_status_code = ?";
        List<Object> args = new ArrayList<>();
        if (!where.isEmpty()) {
            Rules.check(codes.exists("RETURN_STATUS", status), "INVALID_STATUS", "상태를 확인해 주세요");
            args.add(status);
        }
        Integer total = jdbc.queryForObject("SELECT COUNT(*) FROM return_request rr" + where, Integer.class, args.toArray());
        args.add(PAGE_SIZE);
        args.add((p - 1) * PAGE_SIZE);
        // 환불 기한이 가까운 것 먼저(RFD-08): 도착한 것은 도착일시, 아니면 신청일시 순
        var rows = jdbc.queryForList("SELECT rr.return_request_id, rr.order_id, o.order_number, rr.return_request_type_code, rr.return_reason_code, rr.responsibility_code, "
                + "rr.return_request_status_code, rr.return_requested_at, rr.return_arrived_at, rr.return_completed_at, "
                + "(SELECT GROUP_CONCAT(CONCAT(oi.product_name, ' ', ri.return_request_quantity, '개') SEPARATOR ', ') FROM return_item ri JOIN order_item oi ON oi.order_item_id = ri.order_item_id "
                + " WHERE ri.return_request_id = rr.return_request_id) AS item_summary, " + EXCHANGE_WAITING + " AS exchange_waiting FROM return_request rr JOIN orders o ON o.order_id = rr.order_id" + where
                + " ORDER BY CASE WHEN rr.return_request_status_code IN ('ARRIVED','INSPECTED') THEN 0 WHEN rr.return_request_status_code IN ('REQUESTED','PICKING_UP') THEN 1 ELSE 2 END, "
                + "CASE WHEN rr.return_request_status_code IN ('COMPLETED','REVOKED','REJECTED') THEN NULL ELSE COALESCE(rr.return_arrived_at, rr.return_requested_at) END, "
                + "rr.return_requested_at DESC, rr.return_request_id "
                + "LIMIT ? OFFSET ?", args.toArray());
        return Map.of("rows", rows, "total", total, "page", p, "pageSize", PAGE_SIZE, "codes", allCodes());
    }

    /** 교환품 재고를 기다리는 신청만 신청일시 순으로 쪽 단위로 돌려준다. */
    private Map<String, Object> listWaiting(int page) {
        int p = Math.max(1, page);
        String where = " WHERE " + EXCHANGE_WAITING;
        Integer total = jdbc.queryForObject("SELECT COUNT(*) FROM return_request rr" + where, Integer.class);
        var rows = jdbc.queryForList("SELECT rr.return_request_id, rr.order_id, o.order_number, rr.return_request_type_code, rr.return_reason_code, rr.responsibility_code, "
                + "rr.return_request_status_code, rr.return_requested_at, rr.return_arrived_at, rr.return_completed_at, "
                + "(SELECT GROUP_CONCAT(CONCAT(oi.product_name, ' ', ri.return_request_quantity, '개') SEPARATOR ', ') FROM return_item ri JOIN order_item oi ON oi.order_item_id = ri.order_item_id "
                + " WHERE ri.return_request_id = rr.return_request_id) AS item_summary, TRUE AS exchange_waiting FROM return_request rr JOIN orders o ON o.order_id = rr.order_id" + where
                + " ORDER BY rr.return_requested_at, rr.return_request_id LIMIT ? OFFSET ?", PAGE_SIZE, (p - 1) * PAGE_SIZE);
        return Map.of("rows", rows, "total", total, "page", p, "pageSize", PAGE_SIZE, "codes", allCodes());
    }

    /** 관리자 반품·교환 상세: 신청 정보, 복호화한 회수지, 상품·사진·상태이력·송장·환불·교환 배송비 수납, 환불 기한, 코드 이름, 택배사 목록을 돌려준다. 없으면 404. */
    @Transactional(readOnly = true)
    public Map<String, Object> detail(long id) {
        var list = jdbc.queryForList("SELECT rr.*, o.order_number, " + EXCHANGE_WAITING + " AS exchange_waiting FROM return_request rr JOIN orders o ON o.order_id = rr.order_id WHERE rr.return_request_id = ?", id);
        if (list.isEmpty()) throw ApiException.notFound("RETURN_NOT_FOUND", "반품 신청을 찾을 수 없습니다");
        var r = list.get(0);
        var m = new LinkedHashMap<String, Object>();
        for (var e : r.entrySet())
            if (!e.getKey().startsWith("pickup_")) m.put(e.getKey(), e.getValue());
        m.put("pickup", Map.of("name", nz(crypto.decrypt((String) r.get("pickup_recipient_name"))), "mobilePhone", nz(crypto.decrypt((String) r.get("pickup_recipient_mobile_phone_number"))),
                "phone", nz(crypto.decrypt((String) r.get("pickup_recipient_phone_number"))), "postalCode", nz(r.get("pickup_postal_code")),
                "baseAddress", nz(crypto.decrypt((String) r.get("pickup_base_address"))), "detailAddress", nz(crypto.decrypt((String) r.get("pickup_detail_address")))));
        m.put("items", items(id));
        m.put("images", jdbc.queryForList("SELECT return_image_url, return_image_sequence FROM return_image WHERE return_request_id = ? ORDER BY return_image_sequence", id));
        m.put("history", jdbc.queryForList("SELECT h.*, a.admin_login_identifier FROM return_request_status_history h LEFT JOIN admin a ON a.admin_id = h.worker_id "
                + "WHERE h.return_request_id = ? ORDER BY h.status_changed_at, h.return_request_status_history_id", id));
        m.put("deliveries", jdbc.queryForList("SELECT d.delivery_id, d.delivery_reason_code, d.tracking_number, d.delivery_status_code, c.carrier_name, d.tracking_printed_at, "
                + "d.delivery_completed_at FROM delivery d JOIN carrier c ON c.carrier_id = d.carrier_id WHERE d.return_request_id = ? ORDER BY d.delivery_id", id));
        m.put("refunds", jdbc.queryForList("SELECT refund_id, refund_item_total_amount, delivery_fee_refund_amount, return_delivery_fee_deduction_amount, "
                + "initial_delivery_fee_deduction_amount, delay_compensation_amount, refund_amount, refund_due_at, refund_status_code FROM refund WHERE return_request_id = ? ORDER BY refund_id", id));
        m.put("fee", jdbc.queryForList("SELECT collection_amount, collection_status_code, collection_due_at, collection_completed_at FROM payment_collection "
                + "WHERE return_request_id = ? AND collection_reason_code = 'EXCHANGE_DELIVERY' ORDER BY payment_collection_id", id));
        if (r.get("return_arrived_at") != null)
            m.put("refundDueAt", businessDays.plus((LocalDateTime) r.get("return_arrived_at"), REFUND_BUSINESS_DAYS));   // 조건 192
        m.put("codes", allCodes());
        m.put("carriers", jdbc.queryForList("SELECT carrier_id, carrier_name FROM carrier WHERE is_used = true ORDER BY carrier_id"));
        return m;
    }

    /**
     * 받아 줌(REQUESTED → PICKING_UP, RFD-05): 회수 송장(PICKUP)을 만들고 회수지를 수령인 칸에 복사(조건 205).
     * 교환은 새 단품을 잡아 둠(조건 245, D255). 팔 수 있는 개수가 없으면 받지 못함(◆ RFD-13 기다리기는 손님에게 연락).
     * 손님이 낼 교환 배송비는 다 낸 뒤에만 받음(◆ 수납 조건 216을 앞당김)
     */
    @Transactional
    public void accept(long id, long carrierId, String trackingNumber, long workerId) {
        var r = lock(id);
        expect(r, "REQUESTED", "신청 상태에서만 회수를 시작할 수 있습니다");
        long orderId = ((Number) r.get("order_id")).longValue();
        deliveries.lockOrder(orderId);
        if (num(r, "exchange_round_trip_delivery_fee_amount") > 0) {
            Integer paid = jdbc.queryForObject("SELECT COUNT(*) FROM payment_collection WHERE return_request_id = ? AND collection_reason_code = 'EXCHANGE_DELIVERY' "
                    + "AND collection_status_code = 'PAID'", Integer.class, id);
            if (paid == null || paid == 0) throw ApiException.conflict("EXCHANGE_FEE_UNPAID", "손님이 교환 왕복 배송비를 아직 내지 않았습니다");
        }
        var its = jdbc.queryForList("SELECT ri.*, oi.product_variant_id, oi.product_name FROM return_item ri JOIN order_item oi ON oi.order_item_id = ri.order_item_id "
                + "WHERE ri.return_request_id = ? ORDER BY ri.order_item_id", id);
        if ("EXCHANGE".equals(r.get("return_request_type_code")))
            for (var i : its) {
                long v = ((Number) i.get("exchange_product_variant_id")).longValue();
                int q = num(i, "return_request_quantity");
                var pv = jdbc.queryForMap("SELECT stock_quantity, reserved_quantity, held_quantity FROM product_variant WHERE product_variant_id = ? FOR UPDATE", v);
                int sellable = num(pv, "stock_quantity") - num(pv, "reserved_quantity") - num(pv, "held_quantity");
                if (sellable < q)
                    throw ApiException.conflict("OUT_OF_STOCK", i.get("product_name") + ": 바꿔 줄 단품이 모자랍니다(" + Math.max(sellable, 0) + "개). 손님에게 기다릴지 반품할지 물어봐 주세요. 기다리면 신청을 그대로 두고, 재입고된 뒤 다시 받아 주세요");
                jdbc.update("UPDATE product_variant SET reserved_quantity = reserved_quantity + ?, updated_at = NOW(), updated_by = ? WHERE product_variant_id = ?", q, workerId, v);
            }
        long deliveryId = newDelivery(orderId, carrierId, trackingNumber, "PICKUP", id, pickupAddress(r), "IN_TRANSIT", workerId);
        for (var i : its)
            jdbc.update("INSERT INTO delivery_item (delivery_id, order_item_id, sent_product_variant_id, delivery_quantity, created_by, updated_by) VALUES (?,?,?,?,?,?)",
                    deliveryId, i.get("order_item_id"), i.get("product_variant_id"), i.get("return_request_quantity"), workerId, workerId);
        move(id, "REQUESTED", "PICKING_UP", workerId, null, null);
    }

    /** 거절(REQUESTED → REJECTED, 조건 189). 사유 필수(◆) */
    @Transactional
    public void reject(long id, String reason, long workerId) {
        String why = Rules.trimToNull(reason);
        Rules.check(why != null && why.length() <= REASON_MAX, "REASON_REQUIRED", "거절 사유를 적어 주세요");
        var r = lock(id);
        expect(r, "REQUESTED", "신청 상태에서만 거절할 수 있습니다");
        move(id, "REQUESTED", "REJECTED", workerId, "ETC", why);
        payments.dropExchangeFee(((Number) r.get("order_id")).longValue(), id, "CANCELED", workerId);
    }

    /** 도착(PICKING_UP → ARRIVED, RFD-05, 조건 185·244): 회수 송장 완료, 재고 RTN(창고 +, 묶인 +). 도착일시가 환불 기한의 시작 */
    @Transactional
    public void arrived(long id, LocalDateTime arrivedAt, long workerId) {
        var r = lock(id);
        expect(r, "PICKING_UP", "회수중 상태에서만 도착으로 바꿀 수 있습니다");
        LocalDateTime now = LocalDateTime.now().withNano(0);   // DATETIME 칸은 초 아래를 반올림하므로 미리 버림
        LocalDateTime at = arrivedAt == null ? now : arrivedAt;
        var picked = jdbc.queryForList("SELECT carrier_handover_at FROM delivery WHERE return_request_id = ? AND delivery_reason_code = 'PICKUP' AND delivery_status_code IN ('PRINTED','IN_TRANSIT')", id);
        LocalDateTime handover = picked.isEmpty() ? null : (LocalDateTime) picked.get(0).get("carrier_handover_at");
        // 화면은 분까지만 적음: 신청·회수접수와 같은 분이면 그 일시로 봄(DeliveryService 배송완료와 같게)
        LocalDateTime requested = (LocalDateTime) r.get("return_requested_at");
        LocalDateTime floor = handover != null && handover.isAfter(requested) ? handover : requested;
        if (at.equals(floor.truncatedTo(ChronoUnit.MINUTES))) at = floor;
        Rules.check(!at.isAfter(now) && !at.isBefore(requested), "INVALID_ARRIVED_AT", "도착 일시는 신청 뒤 ~ 지금이어야 합니다");
        Rules.check(handover == null || !at.isBefore(handover), "INVALID_ARRIVED_AT", "도착 일시는 회수를 접수한 일시(" + (handover == null ? "" : handover.toString().replace('T', ' ')) + ") 뒤여야 합니다");
        long orderId = ((Number) r.get("order_id")).longValue();
        jdbc.update("UPDATE return_request SET return_arrived_at = ?, updated_at = ?, updated_by = ? WHERE return_request_id = ?", at, now, workerId, id);
        jdbc.update("UPDATE delivery SET delivery_status_code = 'DELIVERED', delivery_completed_at = ?, delivery_completed_actor_code = 'ADMIN', worker_id = ?, "
                + "updated_at = NOW(), updated_by = ? WHERE return_request_id = ? AND delivery_reason_code = 'PICKUP' AND delivery_status_code IN ('PRINTED','IN_TRANSIT')", at, workerId, workerId, id);
        for (var i : jdbc.queryForList("SELECT ri.return_request_quantity, oi.product_variant_id FROM return_item ri JOIN order_item oi ON oi.order_item_id = ri.order_item_id "
                + "WHERE ri.return_request_id = ?", id)) {
            int q = num(i, "return_request_quantity");
            long v = ((Number) i.get("product_variant_id")).longValue();
            jdbc.update("UPDATE product_variant SET stock_quantity = stock_quantity + ?, held_quantity = held_quantity + ?, updated_at = NOW(), updated_by = ? WHERE product_variant_id = ?",
                    q, q, workerId, v);
            stock(v, q, q, "RTN", orderId, workerId);
        }
        move(id, "PICKING_UP", "ARRIVED", workerId, null, null);
    }

    /**
     * 검수(ARRIVED → INSPECTED, RFD-06·14, 조건 193·245): 상품마다 합격·일부합격·불합격과 합격 수량. 합격 수량은 묶인 개수에서 풂(RTN_OK).
     * 불량·파손 사유면 합격해도 팔지 않으므로 묶어 둔 채로(◆). 불합격 수량은 반송할 때까지 묶어 둠
     */
    @Transactional
    public void inspect(long id, List<Inspect> results, long workerId) {
        var r = lock(id);
        expect(r, "ARRIVED", "도착 상태에서만 검수할 수 있습니다");
        long orderId = ((Number) r.get("order_id")).longValue();
        var its = jdbc.queryForList("SELECT ri.*, oi.product_variant_id, oi.product_name FROM return_item ri JOIN order_item oi ON oi.order_item_id = ri.order_item_id "
                + "WHERE ri.return_request_id = ?", id);
        Map<Long, Inspect> byItem = new HashMap<>();
        if (results != null) for (Inspect x : results) if (x != null && x.orderItemId() != null) byItem.put(x.orderItemId(), x);
        Rules.check(byItem.size() == its.size(), "INSPECTION_REQUIRED", "모든 상품의 검수 결과를 적어 주세요");
        LocalDateTime now = LocalDateTime.now().withNano(0);   // DATETIME 칸은 초 아래를 반올림하므로 미리 버림
        boolean faulty = FAULTY_REASONS.contains(r.get("return_reason_code"));
        for (var i : its) {
            long itemId = ((Number) i.get("order_item_id")).longValue();
            Inspect x = byItem.get(itemId);
            Rules.check(x != null && x.resultCode() != null && codes.exists("INSPECTION_RESULT", x.resultCode()), "INVALID_INSPECTION_RESULT", i.get("product_name") + ": 검수 결과를 골라 주세요");
            int q = num(i, "return_request_quantity");
            int pass = switch (x.resultCode()) {
                case "PASS" -> q;
                case "REJECT" -> 0;
                default -> x.passQuantity() == null ? -1 : x.passQuantity();
            };
            Rules.check(!"PARTIAL".equals(x.resultCode()) || (pass >= 1 && pass < q), "INVALID_PASS_QUANTITY", i.get("product_name") + ": 일부합격 수량은 1~" + (q - 1) + "개");
            String why = Rules.trimToNull(x.rejectReason());
            Rules.check(pass == q || why != null, "REJECT_REASON_REQUIRED", i.get("product_name") + ": 불합격 사유를 적어 주세요");
            Rules.check(why == null || why.length() <= REASON_MAX, "REJECT_REASON_TOO_LONG", "사유는 " + REASON_MAX + "자까지");
            jdbc.update("UPDATE return_item SET inspection_result_code = ?, inspection_pass_quantity = ?, inspection_reject_reason_content = ?, inspected_at = ?, "
                    + "inspection_worker_id = ?, updated_at = ?, updated_by = ? WHERE return_request_id = ? AND order_item_id = ?",
                    x.resultCode(), pass, pass == q ? null : why, now, workerId, now, workerId, id, itemId);
            if (pass > 0 && !faulty) {
                long v = ((Number) i.get("product_variant_id")).longValue();
                jdbc.update("UPDATE product_variant SET held_quantity = held_quantity - ?, updated_at = NOW(), updated_by = ? WHERE product_variant_id = ?", pass, workerId, v);
                stock(v, 0, -pass, "RTN_OK", orderId, workerId);
                activity.notifyRestocked(v);
            }
        }
        move(id, "ARRIVED", "INSPECTED", workerId, null, null);
    }

    /**
     * 마침(INSPECTED → COMPLETED, 조건 185). 불합격 수량은 손님에게 반송(RETURN_BACK 송장, 재고 RTN_BACK, RFD-06).
     * 반품: 합격 수량을 RETURNED로(필요하면 줄을 나눔) 하고 환불(RFD-07~10, 조건 192). 교환: 합격 수량을 EXCHANGED로, 교환품 송장(EXCHANGE)을 만들고
     * 잡아 둔 새 단품을 풀어 창고에서 뺌(D255). 교환의 불합격 수량은 잡아 둔 것을 풂
     */
    @Transactional
    public Map<String, Object> complete(long id, Long carrierId, String exchangeTracking, String backTracking, long workerId) {
        var r = lock(id);
        expect(r, "INSPECTED", "검수완료 상태에서만 마칠 수 있습니다");
        long orderId = ((Number) r.get("order_id")).longValue();
        deliveries.lockOrder(orderId);
        boolean exchange = "EXCHANGE".equals(r.get("return_request_type_code"));
        var its = jdbc.queryForList("SELECT ri.*, oi.* FROM return_item ri JOIN order_item oi ON oi.order_item_id = ri.order_item_id WHERE ri.return_request_id = ? "
                + "ORDER BY ri.order_item_id FOR UPDATE", id);
        int passTotal = its.stream().mapToInt(i -> num(i, "inspection_pass_quantity")).sum();
        int rejectTotal = its.stream().mapToInt(i -> num(i, "return_request_quantity") - num(i, "inspection_pass_quantity")).sum();
        Rules.check(rejectTotal == 0 || (carrierId != null && Rules.trimToNull(backTracking) != null), "BACK_TRACKING_REQUIRED", "불합격 상품을 돌려보낼 송장번호를 적어 주세요");
        Rules.check(!exchange || passTotal == 0 || (carrierId != null && Rules.trimToNull(exchangeTracking) != null), "EXCHANGE_TRACKING_REQUIRED", "교환품을 보낼 송장번호를 적어 주세요");
        LocalDateTime now = LocalDateTime.now().withNano(0);   // DATETIME 칸은 초 아래를 반올림하므로 미리 버림
        String address = pickupAddress(r);

        // 불합격 반송
        if (rejectTotal > 0) {
            long back = newDelivery(orderId, carrierId, backTracking, "RETURN_BACK", id, address, "PRINTED", workerId);
            for (var i : its) {
                int q = num(i, "return_request_quantity") - num(i, "inspection_pass_quantity");
                if (q <= 0) continue;
                long v = ((Number) i.get("product_variant_id")).longValue();
                jdbc.update("INSERT INTO delivery_item (delivery_id, order_item_id, sent_product_variant_id, delivery_quantity, created_by, updated_by) VALUES (?,?,?,?,?,?)",
                        back, i.get("order_item_id"), v, q, workerId, workerId);
                jdbc.update("UPDATE product_variant SET stock_quantity = stock_quantity - ?, held_quantity = held_quantity - ?, updated_at = NOW(), updated_by = ? WHERE product_variant_id = ?",
                        q, q, workerId, v);
                stock(v, -q, -q, "RTN_BACK", orderId, workerId);
                if (exchange) jdbc.update("UPDATE product_variant SET reserved_quantity = reserved_quantity - ?, updated_at = NOW(), updated_by = ? WHERE product_variant_id = ?",
                        q, workerId, i.get("exchange_product_variant_id"));
            }
        }

        // 합격 수량의 주문상품 줄: 나누고(조건 37·59와 같게) 상태를 바꿈
        String to = exchange ? "EXCHANGED" : "RETURNED";
        List<Long> passed = new ArrayList<>();
        Map<Long, Map<String, Object>> passedFrom = new LinkedHashMap<>();
        for (var i : its) {
            int pass = num(i, "inspection_pass_quantity");
            if (pass <= 0) continue;
            long lineId = ((Number) i.get("order_item_id")).longValue();
            var line = jdbc.queryForMap("SELECT * FROM order_item WHERE order_item_id = ? FOR UPDATE", lineId);
            if (pass < num(line, "order_quantity")) {
                if (line.get("origin_order_item_id") != null)
                    throw ApiException.conflict("NOT_SPLITTABLE", line.get("product_name") + ": 이미 나눈 상품은 다시 나눌 수 없습니다(전체 수량으로 처리해 주세요)");
                lineId = payments.split(line, pass, now);
            }
            jdbc.update("UPDATE order_item SET order_item_status_code = ?, updated_at = ? WHERE order_item_id = ?", to, now, lineId);
            orders.history(lineId, (String) line.get("order_item_status_code"), to, "ADMIN", null, (exchange ? "교환 " : "반품 ") + "요청 " + id, workerId);
            passed.add(lineId);
            passedFrom.put(lineId, i);
        }

        Map<String, Object> out = new LinkedHashMap<>();
        if (exchange && !passed.isEmpty()) {
            long send = newDelivery(orderId, carrierId, exchangeTracking, "EXCHANGE", id, address, "PRINTED", workerId);
            for (long lineId : passed) {
                var i = passedFrom.get(lineId);
                int q = num(i, "inspection_pass_quantity");
                long v = ((Number) i.get("exchange_product_variant_id")).longValue();
                jdbc.update("INSERT INTO delivery_item (delivery_id, order_item_id, sent_product_variant_id, delivery_quantity, created_by, updated_by) VALUES (?,?,?,?,?,?)",
                        send, lineId, v, q, workerId, workerId);
                jdbc.update("UPDATE product_variant SET reserved_quantity = reserved_quantity - ?, stock_quantity = stock_quantity - ?, updated_at = NOW(), updated_by = ? "
                        + "WHERE product_variant_id = ?", q, q, workerId, v);
                deliveries.stockChange(v, -q, "OUT", orderId, workerId);
            }
            out.put("exchangeDeliveryId", send);
        }
        if (!exchange && !passed.isEmpty()) {
            var o = jdbc.queryForMap("SELECT * FROM orders WHERE order_id = ?", orderId);
            boolean customer = "CUSTOMER".equals(r.get("responsibility_code"));
            var left = jdbc.queryForList("SELECT sale_unit_price, order_quantity, coupon_discount_amount FROM order_item WHERE order_id = ? "
                    + "AND order_item_status_code NOT IN ('CANCELED','RETURNED')", orderId);
            int deliveryRefund = 0, initial = 0;
            if (left.isEmpty())
                // 남은 상품이 없으면 앞 환불에서 뺀 처음 배송비를 돌려줌(조건 279, D312). 나눠 반품해도 한꺼번에 한 것과 같게
                deliveryRefund = sum("SELECT COALESCE(SUM(initial_delivery_fee_deduction_amount),0) FROM refund WHERE order_id = ? AND refund_status_code <> 'FAILED'", orderId);
            if (left.isEmpty() && !customer) {
                // 우리 탓으로 모두 돌려받으면 낸 배송비도 돌려줌(RFD-07, ◆ 이미 돌려준 배송비는 뺌)
                Integer prior = jdbc.queryForObject("SELECT COALESCE(SUM(delivery_fee_refund_amount),0) FROM refund WHERE order_id = ? AND refund_status_code <> 'FAILED' "
                        + "AND NOT (return_request_id IS NOT NULL AND refund_item_total_amount = 0)", Integer.class, orderId);
                deliveryRefund += Math.max(0, num(o, "delivery_fee_amount") + num(o, "extra_delivery_fee_amount") - (prior == null ? 0 : prior));
            } else if (!left.isEmpty() && customer && num(o, "delivery_fee_amount") == 0) {
                // 변심으로 일부를 돌려받아 무료 배송 기준이 깨지면 처음 배송비를 뺌(D177, RFD-07·18)
                int remain = left.stream().mapToInt(x -> num(x, "sale_unit_price") * num(x, "order_quantity") - num(x, "coupon_discount_amount")).sum();
                int should = policies.deliveryFee(remain, (LocalDateTime) o.get("ordered_at"));
                Integer prior = jdbc.queryForObject("SELECT COALESCE(SUM(initial_delivery_fee_deduction_amount),0) FROM refund WHERE order_id = ? AND refund_status_code <> 'FAILED'",
                        Integer.class, orderId);
                initial = Math.max(0, should - (prior == null ? 0 : prior));
            }
            int fee = num(r, "return_delivery_fee_amount");
            LocalDateTime due = businessDays.plus((LocalDateTime) r.get("return_arrived_at"), REFUND_BUSINESS_DAYS);
            int itemTotal = 0;
            for (long lineId : passed)
                itemTotal += jdbc.queryForObject("SELECT order_item_payment_amount FROM order_item WHERE order_item_id = ?", Integer.class, lineId);
            int base = itemTotal + deliveryRefund - fee - initial;
            // 지연배상금(RFD-09): 기한을 넘긴 날수 × 연 15%(◆ 달력 날수, 원 미만 버림)
            long late = now.isAfter(due) ? Math.max(1, ChronoUnit.DAYS.between(due.toLocalDate(), now.toLocalDate())) : 0;
            int delay = base > 0 && late > 0 ? (int) Math.floor(base * DELAY_RATE * late / 365.0) : 0;
            var refund = payments.refundForReturn(orderId, id, passed, deliveryRefund, fee, initial, due, delay, workerId);
            out.put("refund", refund);
        }
        jdbc.update("UPDATE return_request SET return_completed_at = ? WHERE return_request_id = ?", now, id);
        move(id, "INSPECTED", "COMPLETED", workerId, null, null);
        return out;
    }

    // ───────── 도움 ─────────

    /** sql로 주문의 합계 하나(정수)를 읽어 돌려준다(없으면 0). */
    private int sum(String sql, long orderId) {
        Integer n = jdbc.queryForObject(sql, Integer.class, orderId);
        return n == null ? 0 : n;
    }

    /** 그 시각에 적용 중인 반품정책 한 줄을 돌려준다. 없으면 오류를 던진다. */
    private Map<String, Object> policy(LocalDateTime at) {
        var p = jdbc.queryForList("SELECT * FROM return_policy WHERE policy_start_at <= ? ORDER BY policy_start_at DESC LIMIT 1", at);
        if (p.isEmpty()) throw new IllegalStateException("반품정책이 없습니다");
        return p.get(0);
    }

    /**
     * 교환품 재고를 기다리는 중(5-20 ★, 사용자 "A" 2026-12-20): 받아 주기 전(신청됨)인 교환에서 바꿔 줄 단품의 팔 수 있는 개수가
     * 신청 수량보다 적음. 상태를 새로 두지 않고 그때그때 계산함. 재입고되면 저절로 풀림. rr = return_request 별칭
     */
    static final String EXCHANGE_WAITING = "(rr.return_request_type_code = 'EXCHANGE' AND rr.return_request_status_code = 'REQUESTED' AND EXISTS ("
            + "SELECT 1 FROM return_item wi JOIN product_variant wv ON wv.product_variant_id = wi.exchange_product_variant_id "
            + "WHERE wi.return_request_id = rr.return_request_id AND wv.stock_quantity - wv.reserved_quantity - wv.held_quantity < wi.return_request_quantity))";

    /** 주문상품(col)이 지금 진행 중인 반품·교환 신청에 들어간 수량 합을 구하는 SQL 조각을 돌려준다. */
    private static String activeQty(String col) {
        return "(SELECT COALESCE(SUM(ri.return_request_quantity),0) FROM return_item ri JOIN return_request rr ON rr.return_request_id = ri.return_request_id "
                + "WHERE ri.order_item_id = " + col + " AND rr.return_request_status_code IN ('REQUESTED','PICKING_UP','ARRIVED','INSPECTED'))";
    }

    /** 반품 신청 하나의 상품 목록(상품명·옵션·수량·바꿀 옵션·검수 결과)을 돌려준다. */
    private List<Map<String, Object>> items(long id) {
        return jdbc.queryForList("SELECT ri.order_item_id AS orderItemId, oi.product_name AS productName, CONCAT(oi.color_name, ' / ', oi.size_name) AS optionName, "
                + "ri.return_request_quantity AS quantity, ri.exchange_product_variant_id AS exchangeProductVariantId, "
                + "CONCAT(COALESCE(c.code_name, pv.color_code), ' / ', COALESCE(s.code_name, pv.size_code)) AS exchangeOption, ri.inspection_result_code AS resultCode, "
                + "ri.inspection_pass_quantity AS passQuantity, ri.inspection_reject_reason_content AS rejectReason, ri.inspected_at AS inspectedAt "
                + "FROM return_item ri JOIN order_item oi ON oi.order_item_id = ri.order_item_id LEFT JOIN product_variant pv ON pv.product_variant_id = ri.exchange_product_variant_id "
                + "LEFT JOIN code c ON c.code_group_code = 'COLR' AND c.code = pv.color_code LEFT JOIN code s ON s.code_group_code = 'SIZE' AND s.code = pv.size_code "
                + "WHERE ri.return_request_id = ? ORDER BY ri.order_item_id", id);
    }

    /** 반품 신청 줄을 잠그고(FOR UPDATE) 읽어 돌려준다. 없으면 404. */
    private Map<String, Object> lock(long id) {
        var l = jdbc.queryForList("SELECT * FROM return_request WHERE return_request_id = ? FOR UPDATE", id);
        if (l.isEmpty()) throw ApiException.notFound("RETURN_NOT_FOUND", "반품 신청을 찾을 수 없습니다");
        return l.get(0);
    }

    /** 신청 상태가 status가 아니면 message로 409 오류를 던진다. */
    private static void expect(Map<String, Object> r, String status, String message) {
        if (!status.equals(r.get("return_request_status_code"))) throw ApiException.conflict("INVALID_RETURN_STATUS", message);
    }

    /** 신청 상태를 from에서 to로 바꾸고 상태이력을 남긴다(작업자가 없으면 SYSTEM). */
    private void move(long id, String from, String to, Long workerId, String reasonCode, String reason) {
        jdbc.update("UPDATE return_request SET return_request_status_code = ?, updated_at = NOW(), updated_by = ? WHERE return_request_id = ?", to, workerId, id);
        history(id, from, to, workerId == null ? "SYSTEM" : "ADMIN", workerId, reasonCode, reason);
    }

    /** 반품요청 상태이력(return_request_status_history)에 1줄 남긴다. */
    private void history(long id, String from, String to, String actor, Long workerId, String reasonCode, String reason) {
        jdbc.update("INSERT INTO return_request_status_history (return_request_id, previous_status_code, changed_status_code, status_changed_at, change_actor_code, "
                + "worker_id, change_reason_code, change_reason_content, created_at, created_by, updated_at, updated_by) VALUES (?,?,?,NOW(6),?,?,?,?,NOW(),?,NOW(),?)",
                id, from, to, actor, "ADMIN".equals(actor) ? workerId : null, reasonCode, reason, workerId, workerId);
    }

    /** 회수지 칸(암호화된 그대로)을 송장 칸 순서로: 이름|휴대전화|전화|우편번호|주소|나머지 */
    private static String pickupAddress(Map<String, Object> r) {
        return String.join("\u0001", Arrays.asList(nz(r.get("pickup_recipient_name")), nz(r.get("pickup_recipient_mobile_phone_number")),
                nz(r.get("pickup_recipient_phone_number")), nz(r.get("pickup_postal_code")), nz(r.get("pickup_base_address")), nz(r.get("pickup_detail_address"))));
    }

    /** 반품·교환용 송장(회수·반송·교환품)을 새로 만들고 송장 ID를 돌려준다. 택배사·회수지를 확인하고, 송장번호가 겹치면 409. */
    private long newDelivery(long orderId, long carrierId, String trackingNumber, String reason, long returnRequestId, String address, String status, long workerId) {
        String tracking = DeliveryService.normalizeTracking(trackingNumber);
        Integer ok = jdbc.queryForObject("SELECT COUNT(*) FROM carrier WHERE carrier_id = ? AND is_used = true", Integer.class, carrierId);
        Rules.check(ok != null && ok > 0, "INVALID_CARRIER", "쓸 수 있는 택배사를 골라 주세요");
        String[] a = address.split("\u0001", -1);
        Rules.check(!a[0].isEmpty() && !a[1].isEmpty() && !a[3].isEmpty() && !a[4].isEmpty(), "NO_PICKUP_ADDRESS", "회수지가 비어 있습니다(분리보관된 주문)");
        try {
            var key = new GeneratedKeyHolder();
            jdbc.update(con -> {
                var ps = con.prepareStatement("INSERT INTO delivery (order_id, carrier_id, tracking_number, delivery_reason_code, return_request_id, recipient_name, "
                        + "recipient_mobile_phone_number, recipient_phone_number, postal_code, base_address, detail_address, delivery_status_code, tracking_printed_at, "
                        + "carrier_handover_at, worker_id, created_by, updated_by) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,NOW(),?,?,?,?)", new String[]{"delivery_id"});
                int k = 1;
                ps.setLong(k++, orderId);
                ps.setLong(k++, carrierId);
                ps.setString(k++, tracking);
                ps.setString(k++, reason);
                ps.setLong(k++, returnRequestId);
                for (int j = 0; j < 6; j++) ps.setString(k++, a[j].isEmpty() ? null : a[j]);
                ps.setString(k++, status);
                ps.setObject(k++, "IN_TRANSIT".equals(status) ? LocalDateTime.now().withNano(0) : null);
                ps.setLong(k++, workerId);
                ps.setLong(k++, workerId);
                ps.setLong(k, workerId);
                return ps;
            }, key);
            return key.getKey().longValue();
        } catch (DuplicateKeyException e) {
            throw ApiException.conflict("DUPLICATE_TRACKING_NUMBER", "이 택배사에 이미 있는 송장번호입니다");
        }
    }

    /** 재고변동이력(stock_change_history)에 창고·묶인 개수 변화 1줄을 남긴다. */
    private void stock(long variantId, int stockQty, int heldQty, String reason, long orderId, Long workerId) {
        jdbc.update("INSERT INTO stock_change_history (product_variant_id, stock_change_quantity, held_change_quantity, stock_change_reason_code, stock_changed_at, "
                + "order_id, worker_id, created_at, created_by, updated_at, updated_by) VALUES (?,?,?,?,NOW(),?,?,NOW(),?,NOW(),?)",
                variantId, stockQty, heldQty, reason, orderId, workerId, workerId, workerId);
    }

    /** 반품 화면에 쓸 코드 이름 표들(종류·사유·상태·책임·검수 결과 등)을 돌려준다. */
    private Map<String, Object> allCodes() {
        return Map.of("type", codes.names("RETURN_TYPE"), "reason", codes.names("RETURN_RSN"), "status", codes.names("RETURN_STATUS"),
                "responsibility", codes.names("RESPONSIBILITY"), "inspection", codes.names("INSPECTION_RESULT"), "changeReason", codes.names("RETURN_CHG_RSN"),
                "deliveryReason", codes.names("DELIVERY_RSN"), "deliveryStatus", codes.names("DELIVERY_STATUS"), "refundStatus", codes.names("REFUND_STAT"));
    }

    /** 표 한 줄에서 k 칸 값을 정수로 꺼낸다(없으면 0). */
    private static int num(Map<String, Object> m, String k) {
        Object o = m.get(k);
        return o == null ? 0 : ((Number) o).intValue();
    }

    /** 값이 null이면 빈 글, 아니면 글로 바꿔 돌려준다. */
    private static String nz(Object o) {
        return o == null ? "" : o.toString();
    }
}
