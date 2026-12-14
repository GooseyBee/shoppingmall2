package com.shoppingmall.delivery.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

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
 * 송장 출력·취소·인계·배송완료는 관리자 업무라 HTTP API를 열지 않는다(5-5 ★1: 관리자 영역 설계 뒤에 엶).
 * 작업자번호(workerId)는 관리자 번호이며 지금은 시험에서만 넣는다.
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
        Rules.check(lines != null && !lines.isEmpty(), "NO_DELIVERY_ITEM", "송장에 담을 상품을 골라 주세요");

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
            if (num(v, "reserved_quantity") < l.quantity() || num(v, "stock_quantity") < l.quantity())
                throw new IllegalStateException("잡아 둔 개수나 창고 개수가 모자랍니다: 단품 " + variantId);
            jdbc.update("UPDATE product_variant SET stock_quantity = stock_quantity - ?, reserved_quantity = reserved_quantity - ?, "
                    + "updated_at = NOW(), updated_by = ? WHERE product_variant_id = ?", l.quantity(), l.quantity(), workerId, variantId);
            stockChange(variantId, -l.quantity(), "OUT", orderId, workerId);
        }
        return deliveryId;
    }

    // ───────── 송장 취소 ─────────

    /** 잘못 뽑은 송장 취소(PRINTED → CANCELED, 조건 164). 창고·잡아 둔 개수를 되돌리고 재고변동 OUT_CNCL(조건 243) */
    @Transactional
    public void cancel(long deliveryId, Long workerId) {
        var d = lockDelivery(deliveryId);
        if (!"PRINTED".equals(d.get("delivery_status_code")))
            throw ApiException.conflict("NOT_CANCELABLE", "택배사에 넘기기 전 송장만 취소할 수 있습니다. 넘긴 뒤에는 반품으로 처리합니다");
        long orderId = num(d, "order_id");
        jdbc.update("UPDATE delivery SET delivery_status_code = 'CANCELED', delivery_canceled_at = NOW(), worker_id = ?, "
                + "updated_at = NOW(), updated_by = ? WHERE delivery_id = ?", workerId, workerId, deliveryId);
        for (var di : jdbc.queryForList("SELECT * FROM delivery_item WHERE delivery_id = ?", deliveryId)) {
            long variantId = num(di, "sent_product_variant_id");
            int q = (int) num(di, "delivery_quantity");
            jdbc.queryForList("SELECT product_variant_id FROM product_variant WHERE product_variant_id = ? FOR UPDATE", variantId);
            jdbc.update("UPDATE product_variant SET stock_quantity = stock_quantity + ?, reserved_quantity = reserved_quantity + ?, "
                    + "updated_at = NOW(), updated_by = ? WHERE product_variant_id = ?", q, q, workerId, variantId);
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
        var d = lockDelivery(deliveryId);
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
     */
    @Transactional
    public void complete(long deliveryId, String receivePlace, Long workerId) {
        String place = Rules.trimToNull(receivePlace);
        Rules.check(place == null || place.length() <= 100, "INVALID_RECEIVE_PLACE", "수령장소는 100자까지입니다");
        var d = lockDelivery(deliveryId);
        if (!"IN_TRANSIT".equals(d.get("delivery_status_code")))
            throw ApiException.conflict("INVALID_DELIVERY_STATUS", "배송중인 송장만 배송완료로 바꿀 수 있습니다");
        jdbc.update("UPDATE delivery SET delivery_status_code = 'DELIVERED', delivery_completed_at = NOW(), "
                + "delivery_completed_actor_code = 'ADMIN', receive_place = ?, worker_id = ?, updated_at = NOW(), updated_by = ? "
                + "WHERE delivery_id = ?", place, workerId, workerId, deliveryId);
        for (var it : deliveryItems(deliveryId)) {
            long itemId = num(it, "order_item_id");
            Integer arrived = jdbc.queryForObject("SELECT COALESCE(SUM(di.delivery_quantity),0) FROM delivery_item di "
                    + "JOIN delivery d ON d.delivery_id = di.delivery_id WHERE di.order_item_id = ? "
                    + "AND d.delivery_reason_code IN ('FIRST','RESEND') AND d.delivery_status_code = 'DELIVERED'", Integer.class, itemId);
            if ("SHIPPING".equals(it.get("order_item_status_code")) && arrived != null && arrived >= num(it, "order_quantity"))
                setItemStatus(itemId, "SHIPPING", "DELIVERED", "ADMIN", workerId);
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
    private Map<String, Object> lockDelivery(long deliveryId) {
        var found = jdbc.queryForList("SELECT order_id FROM delivery WHERE delivery_id = ?", deliveryId);
        if (found.isEmpty()) throw ApiException.notFound("DELIVERY_NOT_FOUND", "송장을 찾을 수 없습니다");
        long orderId = num(found.get(0), "order_id");
        lockOrder(orderId);
        jdbc.queryForList("SELECT order_item_id FROM order_item WHERE order_id = ? ORDER BY order_item_id FOR UPDATE", orderId);
        return jdbc.queryForMap("SELECT * FROM delivery WHERE delivery_id = ? FOR UPDATE", deliveryId);
    }

    private void lockOrder(long orderId) {
        if (jdbc.queryForList("SELECT order_id FROM orders WHERE order_id = ? FOR UPDATE", orderId).isEmpty())
            throw ApiException.notFound("ORDER_NOT_FOUND", "주문을 찾을 수 없습니다");
    }

    private List<Map<String, Object>> deliveryItems(long deliveryId) {
        return jdbc.queryForList("SELECT oi.* FROM delivery_item di JOIN order_item oi ON oi.order_item_id = di.order_item_id "
                + "WHERE di.delivery_id = ? ORDER BY oi.order_item_id", deliveryId);
    }

    private void setItemStatus(long itemId, String from, String to, String actor, Long workerId) {
        jdbc.update("UPDATE order_item SET order_item_status_code = ?, updated_at = NOW(), updated_by = ? WHERE order_item_id = ?",
                to, workerId, itemId);
        jdbc.update("INSERT INTO order_item_status_history (order_item_id, previous_status_code, changed_status_code, "
                + "status_changed_at, change_actor_code, worker_id, created_at, created_by, updated_at, updated_by) "
                + "VALUES (?,?,?,NOW(6),?,?,NOW(),?,NOW(),?)", itemId, from, to, actor, workerId, workerId, workerId);
    }

    private void stockChange(long variantId, int qty, String reason, long orderId, Long workerId) {
        jdbc.update("INSERT INTO stock_change_history (product_variant_id, stock_change_quantity, held_change_quantity, "
                + "stock_change_reason_code, stock_changed_at, order_id, worker_id, created_at, created_by, updated_at, updated_by) "
                + "VALUES (?,?,0,?,NOW(),?,?,NOW(),?,NOW(),?)", variantId, qty, reason, orderId, workerId, workerId, workerId);
    }

    private static Boolean asBool(Object o) {
        return o instanceof Boolean b ? b : o instanceof Number n ? n.intValue() != 0 : null;
    }

    private static long num(Map<String, Object> m, String k) {
        return ((Number) m.get(k)).longValue();
    }
}
