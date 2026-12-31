package com.shoppingmall.delivery.service;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shoppingmall.common.code.CodeService;
import com.shoppingmall.common.crypto.CryptoService;
import com.shoppingmall.order.service.OrderPolicies;
import com.shoppingmall.payment.service.PaymentService;
import com.shoppingmall.order.service.OrderService.Recipient;
import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.member.service.Rules;

import lombok.RequiredArgsConstructor;

/**
 * 배송 문제·되돌아옴·다시 보냄(5-18, DLV-08·09·16~18, D298). 규칙은 docs/implementation/checks/설계_구현_대조_5-18_배송문제.md.
 * - 문제(delivery_issue): 유형·책임·처리방법·택배사 확인·배상 청구/수령·해결
 * - 되돌아옴: 물건이 창고에 도착할 때 배송 RETURNED + 재고 DLV_BACK(창고 +) 한 트랜잭션, 상한 것은 DFCT(묶인 +)
 * - 분실(D306~D310): 택배사 확인 뒤 LOST, 창고로 돌아오면 RETURNED, 뒤늦게 고객에게 가서 그냥 드리면 DELIVERED.
 *   배송완료로 둔 분실 상자가 창고로 오면 배송상태는 그대로 두고 상자도착일시만 적음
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
    private final CryptoService crypto;
    private final OrderPolicies policies;
    private final PaymentService payments;

    /** 손님 탓으로 되돌아온 배송문제 유형(조건 182, D187): 다시 보내려면 왕복 배송비를 먼저 받음 */
    static final Set<String> CUSTOMER_FAULT = Set.of("ADDRESS_ERROR", "ABSENT", "REFUSED");
    /** 왕복 배송비 납부기한(일). ◆ 교환 왕복 배송비와 같게(수납 납부기한 제안값 = 만든 일시 + 3일) */
    static final int RESEND_FEE_DAYS = 3;

    /** 배송 문제 남기기·고치기 요청 본문: 유형, 안 일시, 책임, 처리 방법·내용, 택배사 확인 내용, 배상 청구·받은 금액·완료 일시, 해결 여부. */
    public record IssueRequest(String issueTypeCode, LocalDateTime issueFoundAt, String responsibilityCode, String handlingMethodCode,
                               String handlingContent, String carrierCheckContent, LocalDateTime compensationClaimedAt,
                               Integer compensationClaimAmount, Integer compensationReceivedAmount, LocalDateTime compensationCompletedAt,
                               Boolean resolved) {
    }

    /** 되돌아온 물건 중 상한 것 한 줄(주문상품 ID, 상한 수량). */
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
                + "i.compensation_claimed_at, i.issue_resolved_at, i.box_arrived_at, d.tracking_number, d.delivery_status_code, c.carrier_name, o.order_id, o.order_number "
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

    /** 배송 문제 화면에 쓸 코드 이름 표(문제 유형, 책임, 처리 방법)를 돌려준다. */
    public Map<String, Map<String, String>> allCodes() {
        return Map.of("issueTypes", codes.names("ISSUE_TYPE"), "responsibilities", codes.names("RESPONSIBILITY"), "handlings", codes.names("ISSUE_HANDLING"));
    }

    /** 문제 목록의 줄마다 유형·책임·처리 방법(있으면 배송상태) 코드의 화면 이름을 붙인다. */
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
        LocalDateTime printed = ((LocalDateTime) d.get("tracking_printed_at")).withNano(0);
        LocalDateTime asked = r.issueFoundAt() == null ? LocalDateTime.now().withNano(0) : r.issueFoundAt().withNano(0);
        LocalDateTime found = asked.equals(printed.truncatedTo(ChronoUnit.MINUTES)) ? printed : asked;   // 화면은 분까지만 적음(뽑은 바로 그 분)
        Rules.check(!found.isAfter(LocalDateTime.now()), "INVALID_FOUND_AT", "문제를 안 일시가 지금보다 뒤입니다");
        Rules.check(!found.isBefore(printed), "INVALID_FOUND_AT", "문제를 안 일시가 송장을 뽑은 일시보다 앞입니다");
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
        // 못 받음은 택배사에 확인한 내용이 있어야 해결(조건 181)
        if (resolve) Rules.check(!"NOT_RECEIVED".equals(i.get("issue_type_code")) || Rules.trimToNull(r.carrierCheckContent()) != null,
                "CARRIER_CHECK_REQUIRED", "못 받음 문제는 택배사에 확인한 내용을 적어야 해결할 수 있습니다");
        jdbc.update("UPDATE delivery_issue SET responsibility_code = ?, handling_method_code = ?, handling_content = ?, carrier_check_content = ?, "
                + "compensation_claimed_at = ?, compensation_claim_amount = ?, compensation_received_amount = ?, compensation_completed_at = ?, "
                + "issue_resolved_at = IF(?, NOW(), NULL), worker_id = ?, updated_at = NOW(), updated_by = ? WHERE delivery_issue_id = ?",
                Rules.trimToNull(r.responsibilityCode()), Rules.trimToNull(r.handlingMethodCode()), Rules.trimToNull(r.handlingContent()),
                Rules.trimToNull(r.carrierCheckContent()), claimed, r.compensationClaimAmount(), r.compensationReceivedAmount(), done,
                resolve, workerId, workerId, issueId);
    }

    /** 책임·처리 방법 코드, 글 길이(최대 TEXT_MAX자), 배상 금액(0원 이상)이 올바른지 확인한다. 틀리면 400. */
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
     * 되돌아온 물건이 창고에 도착(IN_TRANSIT·LOST → RETURNED, 조건 164·243, D298·D307). 송장의 모든 수량을 DLV_BACK(창고 +),
     * 상한 수량은 DFCT(묶인 +). 주문상품 상태는 그대로(배송중) — 다시 보내거나 환불할 때 바뀜.
     */
    @Transactional
    public void returned(long deliveryId, List<DamagedLine> damaged, long workerId) {
        var d = deliveries.lockFirst(deliveryId);
        if (!Set.of("IN_TRANSIT", "LOST").contains(d.get("delivery_status_code")))
            throw ApiException.conflict("INVALID_DELIVERY_STATUS", "배송중이거나 분실한 송장만 되돌아옴으로 바꿀 수 있습니다");
        jdbc.update("UPDATE delivery SET delivery_status_code = 'RETURNED', worker_id = ?, updated_at = NOW(), updated_by = ? WHERE delivery_id = ?",
                workerId, workerId, deliveryId);
        backToWarehouse(d, damaged, workerId);
    }

    /** 송장의 모든 수량을 창고에 더함(DLV_BACK), 상한 수량은 묶음(DFCT) */
    private void backToWarehouse(Map<String, Object> d, List<DamagedLine> damaged, long workerId) {
        long deliveryId = ((Number) d.get("delivery_id")).longValue();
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

    // ───────── 분실(D306~D310) ─────────

    /** 분실 확정(IN_TRANSIT → LOST, 조건 164, D306): 택배사가 못 찾는다고 확인한 뒤. 유형이 분실인 문제가 있어야 함 */
    @Transactional
    public void lost(long deliveryId, long workerId) {
        var d = deliveries.lockFirst(deliveryId);
        if (!"IN_TRANSIT".equals(d.get("delivery_status_code")))
            throw ApiException.conflict("INVALID_DELIVERY_STATUS", "배송중인 송장만 분실로 바꿀 수 있습니다");
        if (lostIssues(deliveryId).isEmpty()) throw ApiException.conflict("LOST_ISSUE_REQUIRED", "먼저 분실 문제를 남겨 주세요");
        jdbc.update("UPDATE delivery SET delivery_status_code = 'LOST', worker_id = ?, updated_at = NOW(), updated_by = ? WHERE delivery_id = ?",
                workerId, workerId, deliveryId);
    }

    /**
     * 그냥 드림(LOST → DELIVERED, D308): 잃어버린 상자가 뒤늦게 고객에게 갔고 회수하지 않기로 함. 창고 개수는 그대로.
     * 분실 문제에 처리방법 NONE과 처리내용을 적고 해결함. 이미 다른 처리(다시 보냄 등)를 적은 문제면 새 줄로 남김(◆)
     */
    @Transactional
    public void giveAway(long deliveryId, LocalDateTime arrivedAt, String content, long workerId) {
        String why = Rules.trimToNull(content);
        Rules.check(why != null, "HANDLING_CONTENT_REQUIRED", "회수하지 않고 드리는 이유를 적어 주세요");
        Rules.check(why.length() <= TEXT_MAX, "TEXT_TOO_LONG", "글은 " + TEXT_MAX + "자까지 적을 수 있습니다");
        var d = deliveries.lockFirst(deliveryId);
        if (!"LOST".equals(d.get("delivery_status_code"))) throw ApiException.conflict("INVALID_DELIVERY_STATUS", "분실한 송장만 그냥 드림으로 바꿀 수 있습니다");
        // 가장 나중 분실 줄이 아직 처리 전이면 거기에, 아니면 새 줄로(가장 나중에 정한 처리가 '그냥 드림'이 되게 — resend()가 그것을 봄)
        var all = lostIssues(deliveryId);
        var open = all.stream().skip(Math.max(0, all.size() - 1)).filter(i -> i.get("issue_resolved_at") == null && i.get("handling_content") == null
                && (i.get("handling_method_code") == null || "NONE".equals(i.get("handling_method_code")))).findFirst();
        if (open.isPresent())
            jdbc.update("UPDATE delivery_issue SET handling_method_code = 'NONE', handling_content = ?, issue_resolved_at = NOW(), worker_id = ?, updated_at = NOW(), "
                    + "updated_by = ? WHERE delivery_issue_id = ?", why, workerId, workerId, open.get().get("delivery_issue_id"));
        else
            jdbc.update("INSERT INTO delivery_issue (delivery_id, issue_type_code, issue_found_at, handling_method_code, handling_content, issue_resolved_at, "
                    + "worker_id, created_by, updated_by) VALUES (?, 'LOST', NOW(), 'NONE', ?, NOW(), ?, ?, ?)", deliveryId, why, workerId, workerId, workerId);
        deliveries.arrive(d, arrivedAt, null, workerId);
    }

    /**
     * 상자 돌아옴(D310, 조건 278): 배송완료로 둔 채 분실로 적은 상자가 창고에 도착. 배송상태는 그대로, 상자도착일시를 적으면서 창고에 더함.
     * 한 상자에 한 번만. 해결한 문제여도 됨. 분실 문제가 여러 줄이면 먼저 적은 줄에(◆)
     */
    @Transactional
    public void boxArrived(long deliveryId, List<DamagedLine> damaged, long workerId) {
        var d = deliveries.lockFirst(deliveryId);
        if ("LOST".equals(d.get("delivery_status_code"))) throw ApiException.conflict("USE_RETURNED", "분실한 송장은 '되돌아옴'으로 바꿔 주세요");
        if (!"DELIVERED".equals(d.get("delivery_status_code"))) throw ApiException.conflict("INVALID_DELIVERY_STATUS", "배송완료로 둔 분실 상자만 적을 수 있습니다");
        var issues = lostIssues(deliveryId);
        if (issues.isEmpty()) throw ApiException.conflict("LOST_ISSUE_REQUIRED", "분실 문제가 없는 송장입니다");
        if (issues.stream().anyMatch(i -> i.get("box_arrived_at") != null)) throw ApiException.conflict("BOX_ALREADY_ARRIVED", "이미 창고에 더한 상자입니다");
        jdbc.update("UPDATE delivery_issue SET box_arrived_at = NOW(), worker_id = ?, updated_at = NOW(), updated_by = ? WHERE delivery_issue_id = ?",
                workerId, workerId, issues.get(0).get("delivery_issue_id"));
        backToWarehouse(d, damaged, workerId);
    }

    /** 유형이 분실인 문제(먼저 적은 것부터) */
    private List<Map<String, Object>> lostIssues(long deliveryId) {
        return jdbc.queryForList("SELECT * FROM delivery_issue WHERE delivery_id = ? AND issue_type_code = 'LOST' ORDER BY delivery_issue_id", deliveryId);
    }

    // ───────── 다시 보냄 ─────────

    /**
     * 다시 보냄(RESEND, 조건 164). 원래 송장이 되돌아왔거나(RETURNED) 분실(LOST), 또는 배송완료인데 분실 + 처리방법 '다시 보냄'인 문제가 있을 때(D309). 한 번만.
     * 같은 상품·수량, 받는 곳은 지금 주문배송지에서 복사(조건 167). 팔 수 있는 개수(창고 − 잡아 둔 − 묶인) 확인 뒤 OUT(창고 −, D298).
     */
    @Transactional
    public long resend(long originId, long carrierId, String trackingNumber, long workerId) {
        return resend(originId, carrierId, trackingNumber, null, workerId);
    }

    /**
     * ★2(2026-12-23 사용자 "ㅇ"): 주소 오류로 되돌아온 경우처럼 받는 곳을 고쳐 다시 보낼 수 있음. newAddress가 있으면 그것을(검사는 주문배송지와 같은 규칙,
     * 컨트롤러에서), 없으면 주문배송지를 씀. 주문배송지는 바꾸지 않고 이 송장에만 남김(◆), 다시 보내는 배송비는 받지 않음(◆ 가게가 보내는 것).
     */
    @Transactional
    public long resend(long originId, long carrierId, String trackingNumber, Recipient newAddress, long workerId) {
        String tracking = DeliveryService.normalizeTracking(trackingNumber);
        var o = deliveries.lockFirst(originId);
        long orderId = ((Number) o.get("order_id")).longValue();
        String st = (String) o.get("delivery_status_code");
        boolean deliveredLost = "DELIVERED".equals(st) && "RESEND".equals(lostIssues(originId).stream().map(i -> i.get("handling_method_code"))
                .filter(java.util.Objects::nonNull).reduce(null, (a, b) -> b));   // 가장 나중에 정한 처리. 그 뒤 '그냥 드림'을 했으면 못 보냄(D308)
        if (!Set.of("RETURNED", "LOST").contains(st) && !deliveredLost)
            throw ApiException.conflict("NOT_RESENDABLE", "되돌아왔거나 분실한 송장, 또는 배송완료인데 분실 문제의 처리 방법이 '다시 보냄'인 송장만 다시 보낼 수 있습니다");
        Integer again = jdbc.queryForObject("SELECT COUNT(*) FROM delivery WHERE origin_delivery_id = ? AND delivery_status_code <> 'CANCELED'", Integer.class, originId);
        if (again != null && again > 0) throw ApiException.conflict("ALREADY_RESENT", "이미 다시 보낸 송장입니다");
        var carrier = jdbc.queryForList("SELECT is_used FROM carrier WHERE carrier_id = ?", carrierId);
        Rules.check(!carrier.isEmpty() && Boolean.TRUE.equals(asBool(carrier.get(0).get("is_used"))), "INVALID_CARRIER", "쓸 수 있는 택배사를 골라 주세요");
        Integer held = jdbc.queryForObject("SELECT COUNT(*) FROM payment_hold h JOIN payment p ON p.payment_id = h.payment_id "
                + "JOIN payment_collection pc ON pc.payment_collection_id = p.payment_collection_id WHERE pc.order_id = ? AND h.hold_released_at IS NULL", Integer.class, orderId);
        if (held != null && held > 0) throw ApiException.conflict("PAYMENT_HELD", "결제보류 중인 주문은 출고할 수 없습니다");
        // 조건 182: 주소오류·부재·수취거부로 되돌아왔으면 손님이 왕복 배송비를 낸 뒤에만 다시 보냄
        if (customerFault(originId) && !resendFeePaid(orderId))
            throw ApiException.conflict("RESEND_FEE_UNPAID", "손님 사유(주소오류·부재·수취거부)로 되돌아온 물건입니다. 손님이 왕복 배송비를 낸 뒤에 다시 보낼 수 있습니다");
        var lines = jdbc.queryForList("SELECT di.*, oi.order_item_status_code, oi.product_name, oi.color_name, oi.size_name FROM delivery_item di "
                + "JOIN order_item oi ON oi.order_item_id = di.order_item_id WHERE di.delivery_id = ? ORDER BY di.order_item_id", originId);
        for (var l : lines)
            // 배송완료로 둔 분실이면 주문상품도 배송완료·구매확정일 수 있음(◆). 상태는 그대로 둠
            if (!"SHIPPING".equals(l.get("order_item_status_code")) && !(deliveredLost && Set.of("DELIVERED", "CONFIRMED").contains(l.get("order_item_status_code"))))
                throw ApiException.conflict("NOT_SHIPPABLE", l.get("product_name") + ": 배송중인 상품만 다시 보낼 수 있습니다(취소·완료된 상품이 있음)");
        Map<String, Object> addr;
        if (newAddress != null) {
            addr = new HashMap<>();
            addr.put("recipient_name", crypto.encrypt(newAddress.name()));
            addr.put("recipient_mobile_phone_number", crypto.encrypt(newAddress.mobilePhone()));
            addr.put("recipient_phone_number", encOrNull(newAddress.phone()));
            addr.put("postal_code", newAddress.postalCode());
            addr.put("base_address", crypto.encrypt(newAddress.baseAddress()));
            addr.put("detail_address", encOrNull(newAddress.detailAddress()));
            addr.put("delivery_message", encOrNull(newAddress.deliveryMessage()));
        } else {
            var a = jdbc.queryForList("SELECT * FROM order_address WHERE order_id = ?", orderId);
            if (a.isEmpty()) throw ApiException.conflict("NO_ADDRESS", "주문배송지가 없습니다");
            addr = a.get(0);
        }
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

    /** DB 값(Boolean 또는 숫자)을 참·거짓으로 바꾼다. 둘 다 아니면 null. */
    private static Boolean asBool(Object o) {
        return o instanceof Boolean b ? b : o instanceof Number n ? n.intValue() != 0 : null;
    }

    /** 글이 비어 있으면 null, 아니면 암호화한 글을 돌려준다. */
    private String encOrNull(String s) {
        return s == null || s.isBlank() ? null : crypto.encrypt(s);
    }

    // ───────── 되돌아온 물건 왕복 배송비(조건 182) ─────────

    /** 이 송장의 상품이 아직 배송중인가(환불로 끝내 취소된 송장이면 거짓) */
    private boolean stillShipping(long deliveryId) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM delivery_item di JOIN order_item oi ON oi.order_item_id = di.order_item_id "
                + "WHERE di.delivery_id = ? AND oi.order_item_status_code = 'SHIPPING'", Integer.class, deliveryId);
        return n != null && n > 0;
    }

    /** 이 송장에 손님 탓(주소오류·부재·수취거부) 배송문제가 있나 */
    public boolean customerFault(long deliveryId) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM delivery_issue WHERE delivery_id = ? AND issue_type_code IN ('ADDRESS_ERROR','ABSENT','REFUSED')",
                Integer.class, deliveryId);
        return n != null && n > 0;
    }

    /** 아직 쓰지 않은 낸 왕복 배송비가 있나: 완료된 수납 수 > 손님 탓 송장을 다시 보낸(취소 안 된) 수 */
    boolean resendFeePaid(long orderId) {
        Integer paid = jdbc.queryForObject("SELECT COUNT(*) FROM payment_collection WHERE order_id = ? AND collection_reason_code = 'RESEND_DELIVERY' "
                + "AND collection_status_code = 'PAID'", Integer.class, orderId);
        Integer used = jdbc.queryForObject("SELECT COUNT(*) FROM delivery r JOIN delivery o ON o.delivery_id = r.origin_delivery_id WHERE r.order_id = ? "
                + "AND r.delivery_reason_code = 'RESEND' AND r.delivery_status_code <> 'CANCELED' "
                + "AND EXISTS (SELECT 1 FROM delivery_issue i WHERE i.delivery_id = o.delivery_id AND i.issue_type_code IN ('ADDRESS_ERROR','ABSENT','REFUSED'))",
                Integer.class, orderId);
        return (paid == null ? 0 : paid) > (used == null ? 0 : used);
    }

    /** 관리자 화면: 이 송장을 다시 보낼 때 왕복 배송비가 필요한지와 지금 수납 상태 */
    @Transactional(readOnly = true)
    public Map<String, Object> resendFee(long deliveryId) {
        var d = jdbc.queryForMap("SELECT order_id FROM delivery WHERE delivery_id = ?", deliveryId);
        long orderId = ((Number) d.get("order_id")).longValue();
        var m = new LinkedHashMap<String, Object>();
        boolean need = customerFault(deliveryId) && stillShipping(deliveryId);
        m.put("required", need);
        m.put("amount", policies.baseDeliveryFee(LocalDateTime.now()) * 2);
        m.put("paid", need && resendFeePaid(orderId));
        var pending = jdbc.queryForList("SELECT collection_amount, collection_due_at FROM payment_collection WHERE order_id = ? AND collection_reason_code = 'RESEND_DELIVERY' "
                + "AND collection_status_code = 'PENDING' AND collection_due_at > NOW() ORDER BY payment_collection_id DESC LIMIT 1", orderId);
        m.put("pendingAmount", pending.isEmpty() ? null : pending.get(0).get("collection_amount"));
        m.put("pendingDueAt", pending.isEmpty() ? null : pending.get(0).get("collection_due_at"));
        m.put("expired", need && resendFeeExpired(orderId));
        return m;
    }

    /**
     * 손님에게 왕복 배송비 청구(조건 182): 대기 수납 1줄(금액 = 기준 배송비 × 2, 납부기한 = 지금 + 3일 ◆). 되돌아온(RETURNED) 송장에 손님 탓 문제가 있을 때만.
     * 이미 낸 것(아직 안 씀)이나 기한 안의 대기 수납이 있으면 새로 만들지 않음. 기한 지난 대기 수납은 기한만료로 바꿈
     */
    @Transactional
    public long requestResendFee(long deliveryId, long workerId) {
        var d = deliveries.lockFirst(deliveryId);
        long orderId = ((Number) d.get("order_id")).longValue();
        if (!"RETURNED".equals(d.get("delivery_status_code")) || !customerFault(deliveryId) || !stillShipping(deliveryId))
            throw ApiException.conflict("RESEND_FEE_NOT_NEEDED", "주소오류·부재·수취거부 문제가 있는 되돌아온 송장에만 왕복 배송비를 청구합니다");
        if (resendFeePaid(orderId)) throw ApiException.conflict("RESEND_FEE_ALREADY_PAID", "손님이 이미 왕복 배송비를 냈습니다");
        LocalDateTime now = LocalDateTime.now().withNano(0);
        expireResendFees(orderId, now);
        var open = jdbc.queryForList("SELECT payment_collection_id FROM payment_collection WHERE order_id = ? AND collection_reason_code = 'RESEND_DELIVERY' "
                + "AND collection_status_code = 'PENDING'", Long.class, orderId);
        if (!open.isEmpty()) return open.get(0);
        int amount = policies.baseDeliveryFee(now) * 2;
        jdbc.update("INSERT INTO payment_collection (order_id, collection_reason_code, collection_amount, collection_status_code, collection_due_at, "
                + "worker_id, created_at, created_by, updated_at, updated_by) VALUES (?, 'RESEND_DELIVERY', ?, 'PENDING', ?, ?, ?, ?, ?, ?)",
                orderId, amount, now.plusDays(RESEND_FEE_DAYS), workerId, now, workerId, now, workerId);
        return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    /** 기한 지난 대기 왕복 배송비 수납은 기한만료로, 그 준비 결제는 실패로 */
    private void expireResendFees(long orderId, LocalDateTime now) {
        jdbc.update("UPDATE payment SET payment_status_code = 'FAILED', payment_failed_at = ?, payment_failure_code = 'COLLECTION_EXPIRED', payment_failure_content = '납부기한 지남', "
                + "updated_at = ? WHERE payment_status_code = 'READY' AND payment_collection_id IN (SELECT payment_collection_id FROM (SELECT payment_collection_id FROM payment_collection "
                + "WHERE order_id = ? AND collection_reason_code = 'RESEND_DELIVERY' AND collection_status_code = 'PENDING' AND collection_due_at <= ?) x)", now, now, orderId, now);
        jdbc.update("UPDATE payment_collection SET collection_status_code = 'EXPIRED', updated_at = ? WHERE order_id = ? AND collection_reason_code = 'RESEND_DELIVERY' "
                + "AND collection_status_code = 'PENDING' AND collection_due_at <= ?", now, orderId, now);
    }

    /** 청구한 왕복 배송비의 기한이 지났고 아직 안 냈나(환불로 끝낼 수 있나) */
    boolean resendFeeExpired(long orderId) {
        Integer expired = jdbc.queryForObject("SELECT COUNT(*) FROM payment_collection WHERE order_id = ? AND collection_reason_code = 'RESEND_DELIVERY' "
                + "AND (collection_status_code = 'EXPIRED' OR collection_status_code = 'PENDING' AND collection_due_at <= NOW())", Integer.class, orderId);
        Integer open = jdbc.queryForObject("SELECT COUNT(*) FROM payment_collection WHERE order_id = ? AND collection_reason_code = 'RESEND_DELIVERY' "
                + "AND collection_status_code = 'PENDING' AND collection_due_at > NOW()", Integer.class, orderId);
        return expired != null && expired > 0 && (open == null || open == 0) && !resendFeePaid(orderId);
    }

    /**
     * 손님이 기한까지 왕복 배송비를 내지 않으면 관리자가 환불로 끝냄(조건 182, 2026-12-23 사용자 "ㅇ"): 이 송장의 상품을 취소하고
     * 돌려줄 돈에서 왕복 배송비(기준 배송비 × 2)를 뺌. 자동으로 하지 않음(관리자가 손님과 통화해 볼 틈을 둠)
     */
    @Transactional
    public PaymentService.RefundView finishWithRefund(long deliveryId, long workerId) {
        var d = deliveries.lockFirst(deliveryId);
        long orderId = ((Number) d.get("order_id")).longValue();
        if (!"RETURNED".equals(d.get("delivery_status_code")) || !customerFault(deliveryId))
            throw ApiException.conflict("NOT_FINISHABLE", "주소오류·부재·수취거부 문제가 있는 되돌아온 송장만 환불로 끝낼 수 있습니다");
        Integer again = jdbc.queryForObject("SELECT COUNT(*) FROM delivery WHERE origin_delivery_id = ? AND delivery_status_code <> 'CANCELED'", Integer.class, deliveryId);
        if (again != null && again > 0) throw ApiException.conflict("ALREADY_RESENT", "이미 다시 보낸 송장입니다");
        if (!resendFeeExpired(orderId))
            throw ApiException.conflict("RESEND_FEE_NOT_EXPIRED", "왕복 배송비를 청구하고 납부기한이 지나도 내지 않았을 때만 환불로 끝낼 수 있습니다");
        LocalDateTime now = LocalDateTime.now().withNano(0);
        expireResendFees(orderId, now);
        Map<Long, Integer> lines = new LinkedHashMap<>();
        for (var l : jdbc.queryForList("SELECT order_item_id, delivery_quantity FROM delivery_item WHERE delivery_id = ? ORDER BY order_item_id", deliveryId))
            lines.put(((Number) l.get("order_item_id")).longValue(), ((Number) l.get("delivery_quantity")).intValue());
        return payments.refundReturnedDelivery(orderId, lines, policies.baseDeliveryFee(now) * 2,
                "손님 사유로 되돌아온 물건, 왕복 배송비를 기한까지 내지 않아 환불로 끝냄", workerId);
    }
}
