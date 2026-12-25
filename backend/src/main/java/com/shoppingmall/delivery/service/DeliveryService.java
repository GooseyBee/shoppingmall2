package com.shoppingmall.delivery.service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.LongConsumer;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shoppingmall.common.code.CodeService;
import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.member.service.Rules;

import lombok.RequiredArgsConstructor;

/**
 * 배송(송장) 업무. 배송_테이블 delivery·delivery_item, 재고 조건 243, 주문상품 상태 조건 168.
 *
 * 송장 출력·취소·인계·배송완료는 관리자 업무다(5-8, AdminDeliveryController). 작업자번호(workerId)는 로그인한 관리자 번호.
 * 처음 보내는 송장(FIRST)만 다룬다. 다시 보냄·회수·교환품·반송은 다음 단계(5-8 ★4, 반품 업무).
 * 택배 조회로 자동 배송완료(DLV-07 SYSTEM)는 조회 서비스가 설계에 없어 만들지 않는다(5-5 ★2).
 *
 * 잠그는 순서는 결제 뒤 취소(PaymentService.cancelPaid)와 같다: 주문 → 주문상품 → 단품.
 * 그래서 인계와 고객 취소가 동시에 오면 먼저 잠근 쪽을 따른다(조건 166).
 */
@Service
@RequiredArgsConstructor
public class DeliveryService {

    private final JdbcTemplate jdbc;
    private final CodeService codes;

    /** 송장에 담을 주문상품과 수량 */
    public record Line(Long orderItemId, Integer quantity) {
    }

    /** 송장에 담긴 상품 한 줄(주문상품 번호·상품명·색상·사이즈·수량) */
    public record DeliveryItemView(long orderItemId, String productName, String colorName, String sizeName, int quantity) {
    }

    /** 고객이 보는 송장 1장(DLV-06). 조회주소는 택배사 조회 주소의 {tracking_number}를 송장번호로 바꾼 것 */
    public record DeliveryView(long deliveryId, String deliveryReasonCode, String deliveryReasonName, String carrierName,
                               String trackingNumber, String lookupUrl, String statusCode, String statusName,
                               LocalDateTime printedAt, LocalDateTime handedOverAt, LocalDateTime completedAt,
                               String receivePlace, List<DeliveryItemView> items) {
    }

    // ───────── 송장 출력 ─────────

    /**
     * 처음 보냄(FIRST) 송장 출력.
     * - 결제 완료(PREPARING, 나눠 보내는 중이면 SHIPPING)이고 결제보류가 아닌 주문상품만(조건 165, 결제 조건 120)
     * - 처음·다시 보냄 수량 합 ≤ 주문 수량(조건 174)
     * - 보낸 단품 = 주문상품의 단품(조건 175), 받는 곳은 주문배송지에서 복사(조건 167)
     * - 단품의 잡아 둔 개수와 창고 개수를 함께 빼고 재고변동 OUT(조건 243)
     * - 주문상품 상태는 그대로(인계 때 바뀜, 조건 168)
     */
    @Transactional
    public long print(long orderId, long carrierId, String trackingNumber, List<Line> lines, Long workerId) {
        String tracking = normalizeTracking(trackingNumber);
        lockOrder(orderId);
        var carrier = jdbc.queryForList("SELECT is_used FROM carrier WHERE carrier_id = ?", carrierId);
        Rules.check(!carrier.isEmpty() && Boolean.TRUE.equals(asBool(carrier.get(0).get("is_used"))), "INVALID_CARRIER", "쓸 수 있는 택배사를 골라 주세요");
        Rules.check(lines != null && !lines.isEmpty() && lines.stream().noneMatch(java.util.Objects::isNull), "NO_DELIVERY_ITEM", "송장에 담을 상품을 골라 주세요");

        Map<Long, Map<String, Object>> items = new LinkedHashMap<>();
        for (var i : jdbc.queryForList("SELECT * FROM order_item WHERE order_id = ? ORDER BY order_item_id FOR UPDATE", orderId))
            items.put(num(i, "order_item_id"), i);
        Set<Long> seen = new HashSet<>();
        for (Line l : lines) {
            Rules.check(l.orderItemId() != null && items.containsKey(l.orderItemId()) && seen.add(l.orderItemId()),
                    "INVALID_DELIVERY_ITEM", "송장에 담을 상품을 확인해 주세요");
            Rules.check(l.quantity() != null && l.quantity() >= 1, "INVALID_QUANTITY", "송장에 담을 수량을 확인해 주세요");
            var it = items.get(l.orderItemId());
            // 결제 완료 뒤 아직 다 보내지 않은 상품: 배송준비중, 또는 나눠 보내는 중이라 배송중(조건 165·168, DLV-02)
            String st = (String) it.get("order_item_status_code");
            if (!"PREPARING".equals(st) && !"SHIPPING".equals(st))
                throw ApiException.conflict("NOT_SHIPPABLE", "결제를 마치고 아직 다 보내지 않은 상품만 송장을 뽑을 수 있습니다");
            int sent = sentQuantity(l.orderItemId());
            if (sent + l.quantity() > num(it, "order_quantity"))
                throw ApiException.conflict("OVER_ORDER_QUANTITY", "주문 수량보다 많이 보낼 수 없습니다");
        }
        Integer held = jdbc.queryForObject("SELECT COUNT(*) FROM payment_hold h JOIN payment p ON p.payment_id = h.payment_id "
                + "JOIN payment_collection pc ON pc.payment_collection_id = p.payment_collection_id "
                + "WHERE pc.order_id = ? AND h.hold_released_at IS NULL", Integer.class, orderId);
        if (held != null && held > 0) throw ApiException.conflict("PAYMENT_HELD", "결제보류 중인 주문은 출고할 수 없습니다");

        var addr = jdbc.queryForList("SELECT * FROM order_address WHERE order_id = ?", orderId);
        if (addr.isEmpty()) throw ApiException.conflict("NO_ADDRESS", "주문배송지가 없습니다");
        var a = addr.get(0);

        long deliveryId;
        try {
            var key = new GeneratedKeyHolder();
            jdbc.update(con -> {
                var ps = con.prepareStatement("INSERT INTO delivery (order_id, carrier_id, tracking_number, delivery_reason_code, "
                        + "recipient_name, recipient_mobile_phone_number, recipient_phone_number, postal_code, base_address, "
                        + "detail_address, delivery_message, delivery_status_code, tracking_printed_at, worker_id, "
                        + "created_at, created_by, updated_at, updated_by) "
                        + "VALUES (?,?,?,'FIRST',?,?,?,?,?,?,?,'PRINTED',NOW(),?,NOW(),?,NOW(),?)", new String[]{"delivery_id"});
                int k = 1;
                ps.setLong(k++, orderId);
                ps.setLong(k++, carrierId);
                ps.setString(k++, tracking);
                for (String c : List.of("recipient_name", "recipient_mobile_phone_number", "recipient_phone_number", "postal_code",
                        "base_address", "detail_address", "delivery_message"))
                    ps.setString(k++, (String) a.get(c));   // 암호문 그대로 복사
                ps.setObject(k++, workerId);
                ps.setObject(k++, workerId);
                ps.setObject(k, workerId);
                return ps;
            }, key);
            deliveryId = key.getKey().longValue();
        } catch (DuplicateKeyException e) {
            throw ApiException.conflict("DUPLICATE_TRACKING_NUMBER", "이 택배사에 이미 있는 송장번호입니다");
        }

        for (Line l : lines) {
            var it = items.get(l.orderItemId());
            long variantId = num(it, "product_variant_id");
            jdbc.update("INSERT INTO delivery_item (delivery_id, order_item_id, sent_product_variant_id, delivery_quantity, "
                    + "created_at, created_by, updated_at, updated_by) VALUES (?,?,?,?,NOW(),?,NOW(),?)",
                    deliveryId, l.orderItemId(), variantId, l.quantity(), workerId, workerId);
            var v = jdbc.queryForMap("SELECT stock_quantity, reserved_quantity FROM product_variant WHERE product_variant_id = ? FOR UPDATE", variantId);
            String what = it.get("product_name") + " " + it.get("color_name") + "/" + it.get("size_name") + ": ";
            if (num(v, "stock_quantity") < l.quantity())   // 실사로 줄어든 경우(D254)
                throw ApiException.conflict("OUT_OF_STOCK", what + "창고 개수가 모자라 보낼 수 없습니다(창고 " + v.get("stock_quantity") + "개)");
            if (num(v, "reserved_quantity") < l.quantity())   // 주문할 때 잡아 두므로 평소에는 생기지 않음. 재고 숫자가 어긋난 것
                throw ApiException.conflict("RESERVED_MISMATCH", what + "주문에 잡아 둔 개수(" + v.get("reserved_quantity") + "개)가 보낼 수량과 맞지 않습니다. 재고를 먼저 확인해 주세요");
            jdbc.update("UPDATE product_variant SET stock_quantity = stock_quantity - ?, reserved_quantity = reserved_quantity - ?, "
                    + "updated_at = NOW(), updated_by = ? WHERE product_variant_id = ?", l.quantity(), l.quantity(), workerId, variantId);
            stockChange(variantId, -l.quantity(), "OUT", orderId, workerId);
        }
        return deliveryId;
    }

    // ───────── 송장 취소 ─────────

    /** 송장취소사유 길이. ◆ 설계에 길이 없음(결제보류 사유와 같게) */
    static final int CANCEL_REASON_MAX = 1000;

    /** 잘못 뽑은 송장 취소(PRINTED → CANCELED, 조건 164). 사유 필수(조건 160, D299). 창고·잡아 둔 개수를 되돌리고 재고변동 OUT_CNCL(조건 243) */
    @Transactional
    public void cancel(long deliveryId, String reasonContent, Long workerId) {
        String reason = reasonContent == null ? null : reasonContent.strip();
        if (reason == null || reason.isEmpty() || reason.length() > CANCEL_REASON_MAX)
            throw ApiException.badRequest("CANCEL_REASON_REQUIRED", "송장을 취소하는 사유를 " + CANCEL_REASON_MAX + "자 안으로 적어 주세요");
        var d = lockFirst(deliveryId);
        if (!"PRINTED".equals(d.get("delivery_status_code")))
            throw ApiException.conflict("NOT_CANCELABLE", "택배사에 넘기기 전 송장만 취소할 수 있습니다. 넘긴 뒤에는 반품으로 처리합니다");
        long orderId = num(d, "order_id");
        // 다시 보냄은 잡아 둔 개수를 쓰지 않고 창고만 뺐으므로(D298) 창고만 되돌림
        int reservedBack = "RESEND".equals(d.get("delivery_reason_code")) ? 0 : 1;
        jdbc.update("UPDATE delivery SET delivery_status_code = 'CANCELED', delivery_canceled_at = NOW(), delivery_cancel_reason_content = ?, worker_id = ?, "
                + "updated_at = NOW(), updated_by = ? WHERE delivery_id = ?", reason, workerId, workerId, deliveryId);
        for (var di : jdbc.queryForList("SELECT * FROM delivery_item WHERE delivery_id = ?", deliveryId)) {
            long variantId = num(di, "sent_product_variant_id");
            int q = (int) num(di, "delivery_quantity");
            jdbc.queryForList("SELECT product_variant_id FROM product_variant WHERE product_variant_id = ? FOR UPDATE", variantId);
            jdbc.update("UPDATE product_variant SET stock_quantity = stock_quantity + ?, reserved_quantity = reserved_quantity + ?, "
                    + "updated_at = NOW(), updated_by = ? WHERE product_variant_id = ?", q, q * reservedBack, workerId, variantId);
            stockChange(variantId, q, "OUT_CNCL", orderId, workerId);
        }
    }

    // ───────── 택배사 인계 ─────────

    /**
     * 택배사에 넘김(PRINTED → IN_TRANSIT, 조건 160·164). 이때부터 바로 취소할 수 없다(조건 170).
     * 담긴 주문상품이 하나라도 넘겨지면 SHIPPING(조건 168), 상태이력에 ADMIN으로 남김.
     */
    @Transactional
    public void handOver(long deliveryId, Long workerId) {
        var d = lockFirst(deliveryId);
        if (!"PRINTED".equals(d.get("delivery_status_code")))
            throw ApiException.conflict("INVALID_DELIVERY_STATUS", "송장출력 상태에서만 택배사에 넘길 수 있습니다");
        jdbc.update("UPDATE delivery SET delivery_status_code = 'IN_TRANSIT', carrier_handover_at = NOW(), worker_id = ?, "
                + "updated_at = NOW(), updated_by = ? WHERE delivery_id = ?", workerId, workerId, deliveryId);
        for (var it : deliveryItems(deliveryId)) {
            String s = (String) it.get("order_item_status_code");
            if ("PREPARING".equals(s)) setItemStatus(num(it, "order_item_id"), s, "SHIPPING", "ADMIN", workerId);
            else if (!"SHIPPING".equals(s))
                throw new IllegalStateException("송장에 담긴 주문상품 상태가 맞지 않습니다: " + it.get("order_item_id") + " " + s);
        }
    }

    // ───────── 배송완료 ─────────

    /**
     * 배송완료(IN_TRANSIT → DELIVERED, 조건 160·164). 관리자가 정하므로 배송완료주체 ADMIN(DLV-07).
     * 부재로 합의한 곳에 맡겼으면 수령장소(DLV-19). 주문상품은 모든 수량이 도착해야 DELIVERED(조건 168).
     * completedAt은 실제 도착한 일시(5-8 ★2). 비우면 지금. 자동 구매확정은 처리한 때(상태이력 일시)부터 센다(5-5 ★5).
     */
    @Transactional
    public void complete(long deliveryId, LocalDateTime completedAt, String receivePlace, Long workerId) {
        String place = Rules.trimToNull(receivePlace);
        Rules.check(place == null || place.length() <= 100, "INVALID_RECEIVE_PLACE", "수령장소는 100자까지입니다");
        var d = lockFirst(deliveryId);
        if (!"IN_TRANSIT".equals(d.get("delivery_status_code")))
            throw ApiException.conflict("INVALID_DELIVERY_STATUS", "배송중인 송장만 배송완료로 바꿀 수 있습니다");
        arrive(d, completedAt, place, workerId);
    }

    /** 고객이 받음: 배송완료 일시를 적고, 모든 수량이 도착한 주문상품을 DELIVERED로. 상태 검사는 부른 쪽(배송중, 또는 분실한 상자를 그냥 드림) */
    void arrive(Map<String, Object> d, LocalDateTime completedAt, String place, Long workerId) {
        long deliveryId = num(d, "delivery_id");
        LocalDateTime handedOver = (LocalDateTime) d.get("carrier_handover_at"), now = LocalDateTime.now().withNano(0);
        LocalDateTime at = completedAt == null ? now : completedAt.withNano(0);
        if (at.equals(handedOver.truncatedTo(ChronoUnit.MINUTES))) at = handedOver;   // 화면은 분까지만 적음(넘긴 바로 그 분)
        Rules.check(!at.isAfter(now), "INVALID_COMPLETED_AT", "도착한 일시가 지금보다 뒤입니다");
        Rules.check(!at.isBefore(handedOver), "INVALID_COMPLETED_AT", "도착한 일시가 택배사에 넘긴 일시("
                + handedOver.format(DateTimeFormatter.ofPattern("MM-dd HH:mm")) + ")보다 앞입니다");
        jdbc.update("UPDATE delivery SET delivery_status_code = 'DELIVERED', delivery_completed_at = ?, "
                + "delivery_completed_actor_code = 'ADMIN', receive_place = ?, worker_id = ?, updated_at = NOW(), updated_by = ? "
                + "WHERE delivery_id = ?", at, place, workerId, workerId, deliveryId);
        for (var it : deliveryItems(deliveryId)) {
            long itemId = num(it, "order_item_id");
            Integer arrived = jdbc.queryForObject("SELECT COALESCE(SUM(di.delivery_quantity),0) FROM delivery_item di "
                    + "JOIN delivery d ON d.delivery_id = di.delivery_id WHERE di.order_item_id = ? "
                    + "AND d.delivery_reason_code IN ('FIRST','RESEND') AND d.delivery_status_code = 'DELIVERED' "
                    // 같은 물건을 다시 보낸 것까지 도착했으면 한 번만 셈(분실한 상자가 뒤늦게 온 경우 D308·D309)
                    + "AND NOT EXISTS (SELECT 1 FROM delivery r WHERE r.origin_delivery_id = d.delivery_id AND r.delivery_status_code = 'DELIVERED')", Integer.class, itemId);
            if ("SHIPPING".equals(it.get("order_item_status_code")) && arrived != null && arrived >= num(it, "order_quantity"))
                setItemStatus(itemId, "SHIPPING", "DELIVERED", "ADMIN", workerId);
        }
    }

    // ───────── 여러 장 한꺼번에(5-8 ★1) ─────────

    static final int BULK_MAX = 50;

    /** 여러 장을 택배사에 넘김. 하나라도 안 되면 모두 되돌린다 */
    @Transactional
    public void handOverAll(List<Long> ids, Long workerId) {
        each(ids, id -> handOver(id, workerId));
    }

    /** 여러 장을 한꺼번에 배송완료로 바꿈. 수령장소는 한 장일 때만 적을 수 있고, 하나라도 안 되면 모두 되돌린다 */
    @Transactional
    public void completeAll(List<Long> ids, LocalDateTime completedAt, String receivePlace, Long workerId) {
        Rules.check(Rules.trimToNull(receivePlace) == null || ids != null && ids.size() == 1, "RECEIVE_PLACE_ONE", "수령장소는 송장 하나를 처리할 때만 적을 수 있습니다");
        each(ids, id -> complete(id, completedAt, receivePlace, workerId));
    }

    /** 주문번호 순서로 처리해서, 두 사람이 겹치는 송장을 동시에 처리해도 서로 기다리다 멈추지 않게 한다 */
    private void each(List<Long> ids, LongConsumer work) {
        Rules.check(ids != null && !ids.isEmpty() && ids.stream().noneMatch(java.util.Objects::isNull), "NO_DELIVERY", "송장을 골라 주세요");
        List<Long> list = ids.stream().distinct().toList();
        Rules.check(list.size() <= BULK_MAX, "TOO_MANY", "한 번에 " + BULK_MAX + "장까지 처리할 수 있습니다");
        var rows = jdbc.queryForList("SELECT delivery_id, tracking_number FROM delivery WHERE delivery_id IN ("
                + String.join(",", java.util.Collections.nCopies(list.size(), "?")) + ") ORDER BY order_id, delivery_id", list.toArray());
        if (rows.size() != list.size()) throw ApiException.notFound("DELIVERY_NOT_FOUND", "송장을 찾을 수 없습니다");
        for (var r : rows) {
            try {
                work.accept(num(r, "delivery_id"));
            } catch (ApiException e) {
                if (list.size() == 1) throw e;
                throw new ApiException(e.getStatus(), e.getCode(), "송장번호 " + r.get("tracking_number") + ": " + e.getMessage() + ". 모두 처리하지 않았습니다");
            }
        }
    }

    // ───────── 고객: 배송 조회 ─────────

    /** 주문의 송장 목록(DLV-06). 취소한 송장은 보이지 않는다(◆) */
    @Transactional(readOnly = true)
    public List<DeliveryView> forOrder(long orderId) {
        Map<String, String> statusN = codes.names("DELIVERY_STATUS"), reasonN = codes.names("DELIVERY_RSN");
        var rows = jdbc.queryForList("SELECT d.*, c.carrier_name, c.delivery_lookup_url FROM delivery d "
                + "JOIN carrier c ON c.carrier_id = d.carrier_id WHERE d.order_id = ? AND d.delivery_status_code <> 'CANCELED' "
                + "ORDER BY d.tracking_printed_at, d.delivery_id", orderId);
        List<DeliveryView> out = new ArrayList<>();
        for (var r : rows) {
            long id = num(r, "delivery_id");
            String tracking = (String) r.get("tracking_number");
            String url = (String) r.get("delivery_lookup_url");
            var items = jdbc.query("SELECT di.order_item_id, oi.product_name, oi.color_name, oi.size_name, di.delivery_quantity "
                            + "FROM delivery_item di JOIN order_item oi ON oi.order_item_id = di.order_item_id "
                            + "WHERE di.delivery_id = ? ORDER BY di.order_item_id",
                    (rs, i) -> new DeliveryItemView(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getInt(5)), id);
            String status = (String) r.get("delivery_status_code"), reason = (String) r.get("delivery_reason_code");
            out.add(new DeliveryView(id, reason, reasonN.get(reason), (String) r.get("carrier_name"), tracking,
                    url == null ? null : url.replace("{tracking_number}", tracking), status, statusN.get(status),
                    (LocalDateTime) r.get("tracking_printed_at"), (LocalDateTime) r.get("carrier_handover_at"),
                    (LocalDateTime) r.get("delivery_completed_at"), (String) r.get("receive_place"), items));
        }
        return out;
    }

    /**
     * 송장출력 상태(아직 택배사에 넘기지 않은) 송장에 담긴 주문상품 번호.
     * 이 상품은 고객 취소·배송지 변경을 막는다(5-5 ★3: 송장을 뽑은 뒤·인계 전의 처리는 설계 필요).
     */
    public Set<Long> printedItemIds(long orderId) {
        return new HashSet<>(jdbc.queryForList("SELECT DISTINCT di.order_item_id FROM delivery_item di "
                + "JOIN delivery d ON d.delivery_id = di.delivery_id WHERE d.order_id = ? AND d.delivery_status_code = 'PRINTED'",
                Long.class, orderId));
    }

    // ───────── 도움 ─────────

    /** 송장번호는 숫자만 저장(DLV-03). 하이픈·빈칸은 지우고(◆), 그 밖의 글자가 있으면 막음 */
    static String normalizeTracking(String s) {
        String t = s == null ? "" : s.replaceAll("[\\s-]", "");
        Rules.check(t.matches("\\d{1,200}"), "INVALID_TRACKING_NUMBER", "송장번호는 숫자로 적어 주세요");
        return t;
    }

    /** 이미 보낸 수량: 처음·다시 보냄 송장 중 취소되지 않았고 다시 보낸 원래 송장이 아닌 것(조건 174) */
    private int sentQuantity(long orderItemId) {
        Integer n = jdbc.queryForObject("SELECT COALESCE(SUM(di.delivery_quantity),0) FROM delivery_item di "
                + "JOIN delivery d ON d.delivery_id = di.delivery_id WHERE di.order_item_id = ? "
                + "AND d.delivery_reason_code IN ('FIRST','RESEND') AND d.delivery_status_code <> 'CANCELED' "
                + "AND NOT EXISTS (SELECT 1 FROM delivery r WHERE r.origin_delivery_id = d.delivery_id AND r.delivery_status_code <> 'CANCELED')",
                Integer.class, orderItemId);
        return n == null ? 0 : n;
    }

    /** 주문 → 주문상품 → 송장 순서로 잠금(조건 166) */
    Map<String, Object> lockDelivery(long deliveryId) {
        var found = jdbc.queryForList("SELECT order_id FROM delivery WHERE delivery_id = ?", deliveryId);
        if (found.isEmpty()) throw ApiException.notFound("DELIVERY_NOT_FOUND", "송장을 찾을 수 없습니다");
        long orderId = num(found.get(0), "order_id");
        lockOrder(orderId);
        jdbc.queryForList("SELECT order_item_id FROM order_item WHERE order_id = ? ORDER BY order_item_id FOR UPDATE", orderId);
        return jdbc.queryForMap("SELECT * FROM delivery WHERE delivery_id = ? FOR UPDATE", deliveryId);
    }

    /** 손님에게 보내는 송장(처음·다시 보냄)만. 회수·교환품·반송은 반품 영역(설계 보류) */
    Map<String, Object> lockFirst(long deliveryId) {
        var d = lockDelivery(deliveryId);
        if (!"FIRST".equals(d.get("delivery_reason_code")) && !"RESEND".equals(d.get("delivery_reason_code")))
            throw ApiException.conflict("NOT_FIRST_DELIVERY", "처음 보냄·다시 보냄 송장만 처리할 수 있습니다(회수·교환품·반송은 반품 영역)");
        return d;
    }

    /** 주문 줄을 FOR UPDATE로 잠금. 주문이 없으면 ORDER_NOT_FOUND 오류 */
    void lockOrder(long orderId) {
        if (jdbc.queryForList("SELECT order_id FROM orders WHERE order_id = ? FOR UPDATE", orderId).isEmpty())
            throw ApiException.notFound("ORDER_NOT_FOUND", "주문을 찾을 수 없습니다");
    }

    /** 송장에 담긴 주문상품 줄들을 주문상품 번호 순으로 읽음 */
    private List<Map<String, Object>> deliveryItems(long deliveryId) {
        return jdbc.queryForList("SELECT oi.* FROM delivery_item di JOIN order_item oi ON oi.order_item_id = di.order_item_id "
                + "WHERE di.delivery_id = ? ORDER BY oi.order_item_id", deliveryId);
    }

    /** 주문상품 상태를 바꾸고 주문상품상태이력에 1줄(이전·바뀐 상태, 변경주체, 작업자)을 남김 */
    private void setItemStatus(long itemId, String from, String to, String actor, Long workerId) {
        jdbc.update("UPDATE order_item SET order_item_status_code = ?, updated_at = NOW(), updated_by = ? WHERE order_item_id = ?",
                to, workerId, itemId);
        jdbc.update("INSERT INTO order_item_status_history (order_item_id, previous_status_code, changed_status_code, "
                + "status_changed_at, change_actor_code, worker_id, created_at, created_by, updated_at, updated_by) "
                + "VALUES (?,?,?,NOW(6),?,?,NOW(),?,NOW(),?)", itemId, from, to, actor, workerId, workerId, workerId);
    }

    /** 재고변동이력에 1줄을 남김(변동 수량·사유코드·주문·작업자). 잡아 둔 개수 변동은 0 */
    void stockChange(long variantId, int qty, String reason, long orderId, Long workerId) {
        jdbc.update("INSERT INTO stock_change_history (product_variant_id, stock_change_quantity, held_change_quantity, "
                + "stock_change_reason_code, stock_changed_at, order_id, worker_id, created_at, created_by, updated_at, updated_by) "
                + "VALUES (?,?,0,?,NOW(),?,?,NOW(),?,NOW(),?)", variantId, qty, reason, orderId, workerId, workerId, workerId);
    }

    /** DB 값(true/false 또는 1/0 숫자)을 Boolean으로 바꿈. 알 수 없으면 null */
    private static Boolean asBool(Object o) {
        return o instanceof Boolean b ? b : o instanceof Number n ? n.intValue() != 0 : null;
    }

    /** DB 조회 결과 Map에서 k 칸의 숫자를 long으로 읽음 */
    private static long num(Map<String, Object> m, String k) {
        return ((Number) m.get(k)).longValue();
    }
}
