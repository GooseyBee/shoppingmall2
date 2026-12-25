package com.shoppingmall.payment.service;

import java.time.LocalDateTime;
import java.util.*;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shoppingmall.common.code.CodeService;
import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.member.service.Rules;

import lombok.RequiredArgsConstructor;

/**
 * 관리자 결제 관리(5-12): 환불 처리 목록, 결제보류·해제.
 * 결제취소 다시 시도는 대행사 호출이 있어 PaymentService.retryCancel.
 */
@Service
@RequiredArgsConstructor
public class AdminPaymentService {

    static final int PAGE_SIZE = 50;
    static final int HOLD_TEXT_MAX = 1000;   // ◆ 설계에 길이 없음(주문메모와 같게)

    private final JdbcTemplate jdbc;
    private final CodeService codes;

    /** 목록에서 고르는 것: FAILED 실패, IN_PROGRESS 처리중, ACCOUNT_NEEDED 손님 계좌 필요, OVERDUE 기한 지남(완료 전), 비우면 완료 아닌 것 모두 */
    private static final Map<String, String> VIEWS = Map.of(
            "FAILED", "r.refund_status_code = 'FAILED'",
            "IN_PROGRESS", "r.refund_status_code = 'IN_PROGRESS'",
            "ACCOUNT_NEEDED", "r.refund_status_code = 'REQUESTED' AND r.refund_reason_code IN ('LATE_PAYMENT','RETURN') AND r.refund_account_number IS NULL",
            "OVERDUE", "r.refund_status_code <> 'DONE' AND r.refund_due_at < NOW()",
            "DONE", "r.refund_status_code = 'DONE'");

    /**
     * 관리자 환불 처리 목록: view(VIEWS의 키, 비우면 완료 아닌 것)로 걸러 환불기한 이른 순으로 한 쪽(50개)씩.
     * 줄마다 기한 지남·손님 계좌 필요·가상계좌 환불 실패 여부와 결제취소 목록을 붙여 돌려줌
     */
    @Transactional(readOnly = true)
    public Map<String, Object> refunds(String view, int page) {
        String where = view == null || view.isBlank() ? "r.refund_status_code <> 'DONE'" : VIEWS.get(view);
        Rules.check(where != null, "INVALID_VIEW", "보기 조건을 확인해 주세요");
        int p = Math.max(1, page);
        Integer total = jdbc.queryForObject("SELECT COUNT(*) FROM refund r WHERE " + where, Integer.class);
        var rows = jdbc.queryForList("SELECT r.refund_id, r.order_id, o.order_number, r.refund_reason_code, r.refund_amount, r.refund_status_code, "
                + "r.refund_requested_at, r.refund_due_at, r.refund_completed_at, "
                + "(r.refund_status_code <> 'DONE' AND r.refund_due_at < NOW()) AS overdue, "
                + "(r.refund_status_code = 'REQUESTED' AND r.refund_reason_code IN ('LATE_PAYMENT','RETURN') AND r.refund_account_number IS NULL) AS account_needed, "
                + "EXISTS (SELECT 1 FROM payment_cancel c WHERE c.refund_id = r.refund_id AND c.virtual_account_refund_status_code IN ('FAILED','PARTIAL_FAILED')) "
                + "AS va_refund_failed FROM refund r JOIN orders o ON o.order_id = r.order_id WHERE " + where
                + " ORDER BY r.refund_due_at, r.refund_id LIMIT ? OFFSET ?", PAGE_SIZE, (p - 1) * PAGE_SIZE);
        Map<String, String> statusN = codes.names("REFUND_STAT"), reasonN = codes.names("PAY_CANCEL_RSN"), methodN = codes.names("PAY_METHOD");
        for (var r : rows) {
            r.put("refund_status_name", statusN.get((String) r.get("refund_status_code")));
            r.put("refund_reason_name", reasonN.get((String) r.get("refund_reason_code")));
            var cancels = jdbc.queryForList("SELECT c.payment_cancel_id, c.cancel_amount, c.cancel_status_code, c.cancel_attempt_count, c.cancel_failure_code, "
                    + "c.cancel_failure_content, c.virtual_account_refund_status_code, c.cancel_requested_at, c.cancel_completed_at, p.payment_method_code "
                    + "FROM payment_cancel c JOIN payment p ON p.payment_id = c.payment_id WHERE c.refund_id = ? ORDER BY c.payment_cancel_id", r.get("refund_id"));
            for (var c : cancels) c.put("payment_method_name", methodN.get((String) c.get("payment_method_code")));
            r.put("cancels", cancels);
        }
        var m = new LinkedHashMap<String, Object>();
        m.put("rows", rows);
        m.put("total", total);
        m.put("page", p);
        m.put("pageSize", PAGE_SIZE);
        return m;
    }

    /** 주문의 결제보류(주문 상세에서 봄) */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> holds(long orderId) {
        return jdbc.queryForList("SELECT h.payment_hold_id, h.payment_id, h.held_at, h.hold_reason_content, h.hold_released_at, h.release_reason_content, "
                + "hw.admin_name AS hold_worker_name, rw.admin_name AS release_worker_name FROM payment_hold h "
                + "JOIN payment p ON p.payment_id = h.payment_id JOIN payment_collection pc ON pc.payment_collection_id = p.payment_collection_id "
                + "LEFT JOIN admin hw ON hw.admin_id = h.hold_worker_id LEFT JOIN admin rw ON rw.admin_id = h.release_worker_id "
                + "WHERE pc.order_id = ? ORDER BY h.held_at DESC, h.payment_hold_id DESC", orderId);
    }

    /** 결제보류(payment_hold, 조건 130). 주문 결제의 완료된 결제에. 열린 보류는 결제마다 1개(uk_payment_hold_open) */
    @Transactional
    public long hold(long orderId, String reasonContent, long workerId) {
        String reason = text(reasonContent, "INVALID_HOLD_REASON", "보류 사유");
        var orders = jdbc.queryForList("SELECT order_id FROM orders WHERE order_id = ? FOR UPDATE", Long.class, orderId);
        if (orders.isEmpty()) throw ApiException.notFound("ORDER_NOT_FOUND", "주문을 찾을 수 없습니다");
        var pays = jdbc.queryForList("SELECT p.payment_id FROM payment p JOIN payment_collection pc ON pc.payment_collection_id = p.payment_collection_id "
                + "WHERE pc.order_id = ? AND pc.collection_reason_code = 'ORDER' AND p.payment_status_code IN ('PAID','PARTIAL_CANCELED') "
                + "ORDER BY p.payment_id DESC LIMIT 1", Long.class, orderId);
        if (pays.isEmpty()) throw ApiException.conflict("NOT_HOLDABLE", "보류할 결제(결제 완료)가 없습니다");
        LocalDateTime now = LocalDateTime.now().withNano(0);
        try {
            jdbc.update("INSERT INTO payment_hold (payment_id, held_at, hold_worker_id, hold_reason_content, created_at, created_by, updated_at, updated_by) "
                    + "VALUES (?,?,?,?,?,?,?,?)", pays.get(0), now, workerId, reason, now, workerId, now, workerId);
        } catch (DuplicateKeyException e) {
            throw ApiException.conflict("ALREADY_HELD", "이미 보류 중인 결제입니다");
        }
        return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    /** 보류 해제: 관리자가 풀면 해제작업자·사유 필수(조건 119). 주문번호를 돌려줌(접속기록) */
    @Transactional
    public long release(long holdId, String reasonContent, long workerId) {
        String reason = text(reasonContent, "INVALID_RELEASE_REASON", "해제 사유");
        var list = jdbc.queryForList("SELECT h.hold_released_at, pc.order_id FROM payment_hold h JOIN payment p ON p.payment_id = h.payment_id "
                + "JOIN payment_collection pc ON pc.payment_collection_id = p.payment_collection_id WHERE h.payment_hold_id = ? FOR UPDATE", holdId);
        if (list.isEmpty()) throw ApiException.notFound("HOLD_NOT_FOUND", "보류를 찾을 수 없습니다");
        if (list.get(0).get("hold_released_at") != null) throw ApiException.conflict("ALREADY_RELEASED", "이미 해제한 보류입니다");
        LocalDateTime now = LocalDateTime.now().withNano(0);
        jdbc.update("UPDATE payment_hold SET hold_released_at = ?, release_worker_id = ?, release_reason_content = ?, updated_at = ?, updated_by = ? "
                + "WHERE payment_hold_id = ?", now, workerId, reason, now, workerId, holdId);
        return ((Number) list.get(0).get("order_id")).longValue();
    }

    /** 사유 글을 다듬고 비었거나 1000자를 넘으면 code 오류. 다듬은 글을 돌려줌 */
    private static String text(String s, String code, String what) {
        String t = Rules.trimToNull(s);
        Rules.check(t != null && t.length() <= HOLD_TEXT_MAX, code, what + "를 " + HOLD_TEXT_MAX + "자 안으로 적어 주세요");
        return t;
    }
}
