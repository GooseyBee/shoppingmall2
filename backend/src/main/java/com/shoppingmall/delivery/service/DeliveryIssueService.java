package com.shoppingmall.delivery.service;

import java.time.LocalDateTime;
import java.util.*;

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
 * 배송 문제·되돌아옴·다시 보냄(5-18, DLV-08·09·16~18, D298). 규칙은 docs/구현/설계_구현_대조_5-18_배송문제.md.
 * - 문제(delivery_issue): 유형·책임·처리방법·택배사 확인·배상 청구/수령·해결
 * - 되돌아옴: 물건이 창고에 도착할 때 배송 RETURNED + 재고 DLV_BACK(창고 +) 한 트랜잭션, 상한 것은 DFCT(묶인 +)
 * - 다시 보냄(RESEND): 되돌아왔거나 분실된 송장의 같은 상품·수량, 팔 수 있는 개수 확인 뒤 OUT(창고 −, 잡아 둔 개수는 그대로)
 */
@Service
@RequiredArgsConstructor
public class DeliveryIssueService {

    static final int TEXT_MAX = 1000;
    public static final int PAGE_SIZE = 50;

    private final JdbcTemplate jdbc;
    private final CodeService codes;
    private final DeliveryService deliveries;

    public record IssueRequest(String issueTypeCode, LocalDateTime issueFoundAt, String responsibilityCode, String handlingMethodCode,
                               String handlingContent, String carrierCheckContent, LocalDateTime compensationClaimedAt,
                               Integer compensationClaimAmount, Integer compensationReceivedAmount, LocalDateTime compensationCompletedAt,
                               Boolean resolved) {
    }

    public record DamagedLine(Long orderItemId, Integer quantity) {
    }

    // ───────── 보기 ─────────

    /** 문제 목록. open이면 해결 안 된 것만. 오래된 것부터(처리할 순서) */
    @Transactional(readOnly = true)
    public Map<String, Object> list(boolean open, int page) {
        int p = Math.max(1, page);
        String where = open ? " WHERE i.issue_resolved_at IS NULL" : "";
        Integer total = jdbc.queryForObject("SELECT COUNT(*) FROM delivery_issue i" + where, Integer.class);
        var rows = jdbc.queryForList("SELECT i.delivery_issue_id, i.delivery_id, i.issue_type_code, i.issue_found_at, i.responsibility_code, i.handling_method_code, "
                + "i.compensation_claimed_at, i.issue_resolved_at, d.tracking_number, d.delivery_status_code, c.carrier_name, o.order_id, o.order_number "
                + "FROM delivery_issue i JOIN delivery d ON d.delivery_id = i.delivery_id JOIN carrier c ON c.carrier_id = d.carrier_id "
                + "JOIN orders o ON o.order_id = d.order_id" + where
                + " ORDER BY i.issue_found_at" + (open ? "" : " DESC") + ", i.delivery_issue_id LIMIT ? OFFSET ?", PAGE_SIZE, (p - 1) * PAGE_SIZE);
        names(rows);
        return Map.of("rows", rows, "total", total, "page", p, "pageSize", PAGE_SIZE, "codes", allCodes());
    }

    /** 송장의 문제들 */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> forDelivery(long deliveryId) {
        var rows = jdbc.queryForList("SELECT i.*, a.admin_name AS worker_name FROM delivery_issue i LEFT JOIN admin a ON a.admin_id = i.worker_id "
                + "WHERE i.delivery_id = ? ORDER BY i.issue_found_at, i.delivery_issue_id", deliveryId);
        names(rows);
        return rows;
    }

    public Map<String, Map<String, String>> allCodes() {
        return Map.of("issueTypes", codes.names("ISSUE_TYPE"), "responsibilities", codes.names("RESPONSIBILITY"), "handlings", codes.names("ISSUE_HANDLING"));
    }

    private void names(List<Map<String, Object>> rows) {
        var t = codes.names("ISSUE_TYPE");
        var r = codes.names("RESPONSIBILITY");
        var h = codes.names("ISSUE_HANDLING");
        var s = codes.names("DELIVERY_STATUS");
        for (var x : rows) {
            x.put("issue_type_name", t.get((String) x.get("issue_type_code")));
            x.put("responsibility_name", r.get((String) x.get("responsibility_code")));
            x.put("handling_method_name", h.get((String) x.get("handling_method_code")));
            if (x.containsKey("delivery_status_code")) x.put("delivery_status_name", s.get((String) x.get("delivery_status_code")));
        }
    }

    // ───────── 문제 남기기·고치기 ─────────

    /** 문제 남기기. 취소한 송장에는 못 남김(◆). 유형 필수 */
    @Transactional
    public long add(long deliveryId, IssueRequest r, long workerId) {
        var d = deliveries.lockFirst(deliveryId);
        if ("CANCELED".equals(d.get("delivery_status_code"))) throw ApiException.conflict("DELIVERY_CANCELED", "취소한 송장입니다");
        Rules.check(r.issueTypeCode() != null && codes.names("ISSUE_TYPE").containsKey(r.issueTypeCode()), "INVALID_ISSUE_TYPE", "문제 유형을 골라 주세요");
        LocalDateTime found = r.issueFoundAt() == null ? LocalDateTime.now().withNano(0) : r.issueFoundAt().withNano(0);
        Rules.check(!found.isAfter(LocalDateTime.now()), "INVALID_FOUND_AT", "문제를 안 일시가 지금보다 뒤입니다");
        Rules.check(!found.isBefore(((LocalDateTime) d.get("tracking_printed_at")).withNano(0)), "INVALID_FOUND_AT", "문제를 안 일시가 송장을 뽑은 일시보다 앞입니다");
        check(r);
        var key = new GeneratedKeyHolder();
        jdbc.update(con -> {
            var ps = con.prepareStatement("INSERT INTO delivery_issue (delivery_id, issue_type_code, issue_found_at, responsibility_code, handling_method_code, "
                    + "handling_content, carrier_check_content, worker_id, created_by, updated_by) VALUES (?,?,?,?,?,?,?,?,?,?)", new String[]{"delivery_issue_id"});
            ps.setLong(1, deliveryId);
            ps.setString(2, r.issueTypeCode());
            ps.setObject(3, found);
            ps.setString(4, Rules.trimToNull(r.responsibilityCode()));
            ps.setString(5, Rules.trimToNull(r.handlingMethodCode()));
            ps.setString(6, Rules.trimToNull(r.handlingContent()));
            ps.setString(7, Rules.trimToNull(r.carrierCheckContent()));
            ps.setLong(8, workerId);
            ps.setLong(9, workerId);
            ps.setLong(10, workerId);
            return ps;
        }, key);
        return key.getKey().longValue();
    }

    /** 고치기: 책임·처리·택배사 확인·배상·해결. 해결한 문제는 고칠 수 없음(◆) */
    @Transactional
    public void update(long issueId, IssueRequest r, long workerId) {
        var found = jdbc.queryForList("SELECT delivery_id FROM delivery_issue WHERE delivery_issue_id = ?", issueId);
        if (found.isEmpty()) throw ApiException.notFound("ISSUE_NOT_FOUND", "배송 문제를 찾을 수 없습니다");
        deliveries.lockFirst(((Number) found.get(0).get("delivery_id")).longValue());
        var i = jdbc.queryForMap("SELECT * FROM delivery_issue WHERE delivery_issue_id = ? FOR UPDATE", issueId);
        if (i.get("issue_resolved_at") != null) throw ApiException.conflict("ISSUE_RESOLVED", "해결한 문제는 고칠 수 없습니다");
        check(r);
        LocalDateTime claimed = r.compensationClaimedAt() == null ? null : r.compensationClaimedAt().withNano(0);
        LocalDateTime done = r.compensationCompletedAt() == null ? null : r.compensationCompletedAt().withNano(0);
        LocalDateTime now = LocalDateTime.now();
        Rules.check(claimed == null || !claimed.isAfter(now), "INVALID_CLAIMED_AT", "배상을 청구한 일시가 지금보다 뒤입니다");
        Rules.check(claimed != null || r.compensationClaimAmount() == null && r.compensationReceivedAmount() == null && done == null,
                "CLAIM_FIRST", "배상 금액·완료는 청구한 일시를 먼저 적습니다");
        Rules.check(done == null || !done.isBefore(claimed) && !done.isAfter(now), "INVALID_COMPLETED_AT", "배상 완료 일시는 청구한 뒤, 지금보다 앞이어야 합니다");
        Rules.check(r.compensationReceivedAmount() == null || done != null, "COMPLETE_FIRST", "받은 금액은 배상 완료 일시와 함께 적습니다");
        boolean resolve = Boolean.TRUE.equals(r.resolved());
        if (resolve) Rules.check(Rules.trimToNull(r.handlingMethodCode()) != null, "HANDLING_REQUIRED", "해결하려면 처리 방법을 골라 주세요");
        jdbc.update("UPDATE delivery_issue SET responsibility_code = ?, handling_method_code = ?, handling_content = ?, carrier_check_content = ?, "
                + "compensation_claimed_at = ?, compensation_claim_amount = ?, compensation_received_amount = ?, compensation_completed_at = ?, "
                + "issue_resolved_at = IF(?, NOW(), NULL), worker_id = ?, updated_at = NOW(), updated_by = ? WHERE delivery_issue_id = ?",
                Rules.trimToNull(r.responsibilityCode()), Rules.trimToNull(r.handlingMethodCode()), Rules.trimToNull(r.handlingContent()),
                Rules.trimToNull(r.carrierCheckContent()), claimed, r.compensationClaimAmount(), r.compensationReceivedAmount(), done,
                resolve, workerId, workerId, issueId);
    }

    private void check(IssueRequest r) {
        String resp = Rules.trimToNull(r.responsibilityCode()), how = Rules.trimToNull(r.handlingMethodCode());
        Rules.check(resp == null || codes.names("RESPONSIBILITY").containsKey(resp), "INVALID_RESPONSIBILITY", "책임을 다시 골라 주세요");
        Rules.check(how == null || codes.names("ISSUE_HANDLING").containsKey(how), "INVALID_HANDLING", "처리 방법을 다시 골라 주세요");
        for (String t : new String[]{r.handlingContent(), r.carrierCheckContent()})
            Rules.check(t == null || t.strip().length() <= TEXT_MAX, "TEXT_TOO_LONG", "글은 " + TEXT_MAX + "자까지 적을 수 있습니다");
        for (Integer n : new Integer[]{r.compensationClaimAmount(), r.compensationReceivedAmount()})
            Rules.check(n == null || n >= 0, "INVALID_AMOUNT", "금액은 0원 이상이어야 합니다");
    }

    // ───────── 되돌아옴 ─────────

    /**
     * 되돌아온 물건이 창고에 도착(IN_TRANSIT → RETURNED, 조건 164·243, D298). 송장의 모든 수량을 DLV_BACK(창고 +),
     * 상한 수량은 DFCT(묶인 +). 주문상품 상태는 그대로(배송중) — 다시 보내거나 환불할 때 바뀜.
     */
    @Transactional
    public void returned(long deliveryId, List<DamagedLine> damaged, long workerId) {
        var d = deliveries.lockFirst(deliveryId);
        if (!"IN_TRANSIT".equals(d.get("delivery_status_code")))
            throw ApiException.conflict("INVALID_DELIVERY_STATUS", "배송중인 송장만 되돌아옴으로 바꿀 수 있습니다");
        long orderId = ((Number) d.get("order_id")).longValue();
        var items = jdbc.queryForList("SELECT * FROM delivery_item WHERE delivery_id = ? ORDER BY order_item_id", deliveryId);
        Map<Long, Integer> bad = new HashMap<>();
        for (DamagedLine l : damaged == null ? List.<DamagedLine>of() : damaged) {
            if (l == null || l.quantity() == null || l.quantity() == 0) continue;
            var it = items.stream().filter(x -> Objects.equals(((Number) x.get("order_item_id")).longValue(), l.orderItemId())).findFirst()
                    .orElseThrow(() -> ApiException.badRequest("INVALID_DELIVERY_ITEM", "송장에 없는 상품입니다"));
            Rules.check(l.quantity() >= 1 && l.quantity() <= ((Number) it.get("delivery_quantity")).intValue() && bad.put(l.orderItemId(), l.quantity()) == null,
                    "INVALID_QUANTITY", "상한 수량을 확인해 주세요");
        }
        jdbc.update("UPDATE delivery SET delivery_status_code = 'RETURNED', worker_id = ?, updated_at = NOW(), updated_by = ? WHERE delivery_id = ?",
                workerId, workerId, deliveryId);
        for (var it : items) {
            long variantId = ((Number) it.get("sent_product_variant_id")).longValue();
            int q = ((Number) it.get("delivery_quantity")).intValue();
            int b = bad.getOrDefault(((Number) it.get("order_item_id")).longValue(), 0);
            jdbc.queryForList("SELECT product_variant_id FROM product_variant WHERE product_variant_id = ? FOR UPDATE", variantId);
            jdbc.update("UPDATE product_variant SET stock_quantity = stock_quantity + ?, held_quantity = held_quantity + ?, updated_at = NOW(), updated_by = ? "
                    + "WHERE product_variant_id = ?", q, b, workerId, variantId);
            deliveries.stockChange(variantId, q, "DLV_BACK", orderId, workerId);
            if (b > 0)
                jdbc.update("INSERT INTO stock_change_history (product_variant_id, stock_change_quantity, held_change_quantity, stock_change_reason_code, "
                        + "stock_changed_at, order_id, worker_id, created_by, updated_by) VALUES (?,0,?,'DFCT',NOW(),?,?,?,?)", variantId, b, orderId, workerId, workerId, workerId);
        }
        // ◆ 입고와 달리 재고대기 줄을 되돌리지 않음(D257은 입고 때). 되돌아온 물건을 이 주문에 다시 보낼 수 있게
    }

    // ───────── 다시 보냄 ─────────

    /**
     * 다시 보냄(RESEND). 원래 송장이 되돌아왔거나(RETURNED), 배송중인데 해결 안 된 분실(LOST) 문제가 있을 때(◆).
     * 같은 상품·수량, 받는 곳은 지금 주문배송지에서 복사(조건 167). 팔 수 있는 개수(창고 − 잡아 둔 − 묶인) 확인 뒤 OUT(창고 −, D298).
     */
    @Transactional
    public long resend(long originId, long carrierId, String trackingNumber, long workerId) {
        String tracking = DeliveryService.normalizeTracking(trackingNumber);
        var o = deliveries.lockFirst(originId);
        long orderId = ((Number) o.get("order_id")).longValue();
        String st = (String) o.get("delivery_status_code");
        Integer lost = jdbc.queryForObject("SELECT COUNT(*) FROM delivery_issue WHERE delivery_id = ? AND issue_type_code = 'LOST' AND issue_resolved_at IS NULL",
                Integer.class, originId);
        if (!"RETURNED".equals(st) && !("IN_TRANSIT".equals(st) && lost != null && lost > 0))
            throw ApiException.conflict("NOT_RESENDABLE", "되돌아온 송장이나, 분실 문제를 남긴 배송중 송장만 다시 보낼 수 있습니다");
        Integer again = jdbc.queryForObject("SELECT COUNT(*) FROM delivery WHERE origin_delivery_id = ? AND delivery_status_code <> 'CANCELED'", Integer.class, originId);
        if (again != null && again > 0) throw ApiException.conflict("ALREADY_RESENT", "이미 다시 보낸 송장입니다");
        var carrier = jdbc.queryForList("SELECT is_used FROM carrier WHERE carrier_id = ?", carrierId);
        Rules.check(!carrier.isEmpty() && Boolean.TRUE.equals(asBool(carrier.get(0).get("is_used"))), "INVALID_CARRIER", "쓸 수 있는 택배사를 골라 주세요");
        Integer held = jdbc.queryForObject("SELECT COUNT(*) FROM payment_hold h JOIN payment p ON p.payment_id = h.payment_id "
                + "JOIN payment_collection pc ON pc.payment_collection_id = p.payment_collection_id WHERE pc.order_id = ? AND h.hold_released_at IS NULL", Integer.class, orderId);
        if (held != null && held > 0) throw ApiException.conflict("PAYMENT_HELD", "결제보류 중인 주문은 출고할 수 없습니다");
        var lines = jdbc.queryForList("SELECT di.*, oi.order_item_status_code, oi.product_name, oi.color_name, oi.size_name FROM delivery_item di "
                + "JOIN order_item oi ON oi.order_item_id = di.order_item_id WHERE di.delivery_id = ? ORDER BY di.order_item_id", originId);
        for (var l : lines)
            if (!"SHIPPING".equals(l.get("order_item_status_code")))
                throw ApiException.conflict("NOT_SHIPPABLE", l.get("product_name") + ": 배송중인 상품만 다시 보낼 수 있습니다(취소·완료된 상품이 있음)");
        var a = jdbc.queryForList("SELECT * FROM order_address WHERE order_id = ?", orderId);
        if (a.isEmpty()) throw ApiException.conflict("NO_ADDRESS", "주문배송지가 없습니다");
        var addr = a.get(0);
        long id;
        try {
            var key = new GeneratedKeyHolder();
            jdbc.update(con -> {
                var ps = con.prepareStatement("INSERT INTO delivery (order_id, carrier_id, tracking_number, delivery_reason_code, origin_delivery_id, "
                        + "recipient_name, recipient_mobile_phone_number, recipient_phone_number, postal_code, base_address, detail_address, delivery_message, "
                        + "delivery_status_code, tracking_printed_at, worker_id, created_by, updated_by) VALUES (?,?,?,'RESEND',?,?,?,?,?,?,?,?,'PRINTED',NOW(),?,?,?)",
                        new String[]{"delivery_id"});
                int k = 1;
                ps.setLong(k++, orderId);
                ps.setLong(k++, carrierId);
                ps.setString(k++, tracking);
                ps.setLong(k++, originId);
                for (String c : List.of("recipient_name", "recipient_mobile_phone_number", "recipient_phone_number", "postal_code", "base_address", "detail_address", "delivery_message"))
                    ps.setString(k++, (String) addr.get(c));
                ps.setLong(k++, workerId);
                ps.setLong(k++, workerId);
                ps.setLong(k, workerId);
                return ps;
            }, key);
            id = key.getKey().longValue();
        } catch (DuplicateKeyException e) {
            throw ApiException.conflict("DUPLICATE_TRACKING_NUMBER", "이 택배사에 이미 있는 송장번호입니다");
        }
        for (var l : lines) {
            long variantId = ((Number) l.get("sent_product_variant_id")).longValue();
            int q = ((Number) l.get("delivery_quantity")).intValue();
            var v = jdbc.queryForMap("SELECT stock_quantity, reserved_quantity, held_quantity FROM product_variant WHERE product_variant_id = ? FOR UPDATE", variantId);
            int sellable = ((Number) v.get("stock_quantity")).intValue() - ((Number) v.get("reserved_quantity")).intValue() - ((Number) v.get("held_quantity")).intValue();
            if (sellable < q)
                throw ApiException.conflict("OUT_OF_STOCK", l.get("product_name") + " " + l.get("color_name") + "/" + l.get("size_name")
                        + ": 팔 수 있는 개수가 모자라 다시 보낼 수 없습니다(" + sellable + "개)");
            jdbc.update("INSERT INTO delivery_item (delivery_id, order_item_id, sent_product_variant_id, delivery_quantity, created_by, updated_by) VALUES (?,?,?,?,?,?)",
                    id, l.get("order_item_id"), variantId, q, workerId, workerId);
            jdbc.update("UPDATE product_variant SET stock_quantity = stock_quantity - ?, updated_at = NOW(), updated_by = ? WHERE product_variant_id = ?", q, workerId, variantId);
            deliveries.stockChange(variantId, -q, "OUT", orderId, workerId);
        }
        return id;
    }

    private static Boolean asBool(Object o) {
        return o instanceof Boolean b ? b : o instanceof Number n ? n.intValue() != 0 : null;
    }
}
