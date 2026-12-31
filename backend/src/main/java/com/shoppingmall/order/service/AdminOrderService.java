package com.shoppingmall.order.service;

import java.time.LocalDate;
import java.util.*;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shoppingmall.common.code.CodeService;
import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.member.service.Rules;

import lombok.RequiredArgsConstructor;

/**
 * 관리자 주문 관리(5-11): 주문 찾기·보기, 주문메모. 취소는 OrderService·PaymentService의 관리자 취소.
 * 규칙은 docs/implementation/checks/설계_구현_대조_5-11_주문관리.md.
 * 목록에는 이름·연락처를 넣지 않고(회원 아이디·비회원만) 상세에서만 보여 줌(◆).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminOrderService {

    public static final int PAGE_SIZE = 50;
    static final int MEMO_MAX = 1000;

    private final JdbcTemplate jdbc;
    private final CodeService codes;
    private final OrderService orders;
    private final com.shoppingmall.payment.service.AdminPaymentService payments;
    private final com.shoppingmall.stock.service.StockService stock;

    /** 관리자 주문 찾기 조건: 주문번호(앞부분)·주문일 기간·주문상품 상태·회원 아이디·환불 계좌가 필요한 주문만 */
    public record Search(String orderNumber, LocalDate from, LocalDate to, String itemStatus, String memberLoginId, boolean refundAccountNeeded) {
    }

    /** 주문 목록. 최근 주문부터 50건씩 */
    public Map<String, Object> list(Search q, int page) {
        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        if (Rules.trimToNull(q.orderNumber()) != null) {
            where.append(" AND o.order_number LIKE ?");
            args.add(q.orderNumber().trim().replace("%", "") + "%");
        }
        if (q.from() != null) {
            where.append(" AND o.ordered_at >= ?");
            args.add(q.from().atStartOfDay());
        }
        if (q.to() != null) {
            where.append(" AND o.ordered_at < ?");
            args.add(q.to().plusDays(1).atStartOfDay());
        }
        if (Rules.trimToNull(q.itemStatus()) != null) {
            where.append(" AND EXISTS (SELECT 1 FROM order_item x WHERE x.order_id = o.order_id AND x.order_item_status_code = ?)");
            args.add(q.itemStatus());
        }
        if (Rules.trimToNull(q.memberLoginId()) != null) {
            where.append(" AND EXISTS (SELECT 1 FROM member_login ml WHERE ml.member_id = o.member_id AND ml.login_identifier = ?)");
            args.add(q.memberLoginId().trim());
        }
        if (q.refundAccountNeeded())
            where.append(" AND EXISTS (SELECT 1 FROM refund r WHERE r.order_id = o.order_id AND r.refund_status_code = 'REQUESTED' "
                    + "AND r.refund_reason_code IN ('LATE_PAYMENT','RETURN') AND r.refund_account_number IS NULL)");
        int p = Math.max(1, page);
        Integer total = jdbc.queryForObject("SELECT COUNT(*) FROM orders o" + where, Integer.class, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(PAGE_SIZE);
        pageArgs.add((p - 1) * PAGE_SIZE);
        Map<String, String> payN = codes.names("PAY_STATUS"), itemN = codes.names("ORDER_ITEM_STATUS");
        var rows = jdbc.queryForList("SELECT o.order_id, o.order_number, o.ordered_at, o.member_id, o.expected_payment_amount, " + OrderService.TOTAL_PAYMENT + " AS total_payment_amount, "
                + "(SELECT ml.login_identifier FROM member_login ml WHERE ml.member_id = o.member_id ORDER BY ml.member_login_id LIMIT 1) AS member_login_id, "
                + "(SELECT oi.product_name FROM order_item oi WHERE oi.order_id = o.order_id ORDER BY oi.order_item_id LIMIT 1) AS first_product, "
                + "(SELECT COUNT(*) FROM order_item oi WHERE oi.order_id = o.order_id) AS item_count, "
                + "(SELECT GROUP_CONCAT(oi.order_item_status_code ORDER BY oi.order_item_id) FROM order_item oi WHERE oi.order_id = o.order_id) AS item_statuses, "
                + "(SELECT p.payment_status_code FROM payment p JOIN payment_collection pc ON pc.payment_collection_id = p.payment_collection_id "
                + "  WHERE pc.order_id = o.order_id AND pc.collection_reason_code = 'ORDER' ORDER BY p.payment_id DESC LIMIT 1) AS payment_status, "
                + "EXISTS (SELECT 1 FROM refund r WHERE r.order_id = o.order_id AND r.refund_status_code = 'REQUESTED' "
                + "  AND r.refund_reason_code IN ('LATE_PAYMENT','RETURN') AND r.refund_account_number IS NULL) AS refund_account_needed "
                + "FROM orders o" + where + " ORDER BY o.ordered_at DESC, o.order_id DESC LIMIT ? OFFSET ?", pageArgs.toArray());
        for (var r : rows) {
            r.put("payment_status_name", payN.get((String) r.get("payment_status")));
            String st = (String) r.get("item_statuses");
            var lines = new LinkedHashMap<String, Integer>();   // 관리자는 처리할 주문상품 줄 수를 셈(알릴 것 68)
            if (st != null) for (String c : st.split(",")) lines.merge(c, 1, Integer::sum);
            r.put("item_status_names", lines.isEmpty() ? "" : OrderService.statusLabel(lines, itemN, "건"));
        }
        var m = new LinkedHashMap<String, Object>();
        m.put("page", p);
        m.put("pageSize", PAGE_SIZE);
        m.put("total", total);
        m.put("rows", rows);
        m.put("itemStatuses", itemN);
        return m;
    }

    /** 주문 상세: 손님 화면과 같은 주문 정보 + 상태이력(작업자) + 환불 + 주문메모 */
    public Map<String, Object> detail(long orderId) {
        var o = jdbc.queryForList("SELECT order_id, member_id, personal_data_removed_at FROM orders WHERE order_id = ?", orderId);
        if (o.isEmpty()) throw ApiException.notFound("ORDER_NOT_FOUND", "주문을 찾을 수 없습니다");
        var m = new LinkedHashMap<String, Object>();
        m.put("order", orders.view(orderId));
        m.put("memberLoginId", o.get(0).get("member_id") == null ? null : jdbc.queryForList(
                "SELECT login_identifier FROM member_login WHERE member_id = ? ORDER BY member_login_id LIMIT 1", String.class, o.get(0).get("member_id"))
                .stream().findFirst().orElse(null));
        m.put("personalDataRemoved", o.get(0).get("personal_data_removed_at") != null);
        Map<String, String> itemN = codes.names("ORDER_ITEM_STATUS"), reasonN = codes.names("ORDER_CHG_RSN");
        var history = jdbc.queryForList("SELECT h.order_item_id, h.previous_status_code, h.changed_status_code, h.status_changed_at, "
                + "h.change_actor_code, h.worker_id, a.admin_name AS worker_name, h.change_reason_code, h.change_reason_content "
                + "FROM order_item_status_history h JOIN order_item oi ON oi.order_item_id = h.order_item_id LEFT JOIN admin a ON a.admin_id = h.worker_id "
                + "WHERE oi.order_id = ? ORDER BY h.status_changed_at, h.order_item_status_history_id", orderId);
        for (var h : history) {
            h.put("previous_status_name", itemN.get((String) h.get("previous_status_code")));
            h.put("changed_status_name", itemN.get((String) h.get("changed_status_code")));
            h.put("change_reason_name", reasonN.get((String) h.get("change_reason_code")));
        }
        m.put("statusHistory", history);
        m.put("refunds", jdbc.queryForList("SELECT refund_id, refund_reason_code, refund_item_total_amount, delivery_fee_refund_amount, "
                + "initial_delivery_fee_deduction_amount, refund_amount, refund_status_code, refund_due_at, refund_requested_at, refund_completed_at, "
                + "refund_bank_code, refund_status_code = 'REQUESTED' AND refund_reason_code IN ('LATE_PAYMENT','RETURN') AND refund_account_number IS NULL AS account_needed "
                + "FROM refund WHERE order_id = ? ORDER BY refund_id", orderId));
        m.put("memos", memos(orderId));
        m.put("holds", payments.holds(orderId));   // 결제보류(5-12)
        m.put("shortages", stock.shortagesOfOrder(orderId));   // 재고가 모자란 주문상품(5-13)
        var reasons = new LinkedHashMap<String, String>();
        reasons.put("CHANGE_OF_MIND", "단순변심(고객 요청)");
        reasons.put("OUT_OF_STOCK", "품절");
        reasons.put("ETC", "기타");
        m.put("cancelReasons", reasons);
        m.put("banks", codes.names("BANK"));
        m.put("paymentMethods", codes.names("PAY_METHOD"));
        return m;
    }

    /** 주문메모 목록: 쓴 관리자 이름과 함께 최근 것부터 */
    public List<Map<String, Object>> memos(long orderId) {
        return jdbc.queryForList("SELECT m.order_memo_id, m.memo_content, m.created_at, m.memo_writer_id, a.admin_name AS writer_name "
                + "FROM order_memo m JOIN admin a ON a.admin_id = m.memo_writer_id WHERE m.order_id = ? ORDER BY m.order_memo_id DESC", orderId);
    }

    /** 주문메모 추가(조건 74: 고치지 않고 새로 씀). 개인정보를 적지 않게 화면에서 안내(조건 75) */
    @Transactional
    public long addMemo(long orderId, String content, long workerId) {
        if (jdbc.queryForList("SELECT order_id FROM orders WHERE order_id = ?", orderId).isEmpty())
            throw ApiException.notFound("ORDER_NOT_FOUND", "주문을 찾을 수 없습니다");
        String c = Rules.trimToNull(content);
        Rules.check(c != null && c.length() <= MEMO_MAX, "INVALID_MEMO", "메모를 " + MEMO_MAX + "자 안으로 적어 주세요");
        jdbc.update("INSERT INTO order_memo (order_id, memo_writer_id, memo_content, created_by, updated_by) VALUES (?,?,?,?,?)",
                orderId, workerId, c, workerId, workerId);
        return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }
}
