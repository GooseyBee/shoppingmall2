package com.shoppingmall.point;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.*;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.member.service.Rules;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 적립금(포인트 영역은 설계 보류 D181 → 구현창이 정함 ◆, 대조표 5-22).
 * 지금 값(회원.적립금잔액) + 이력(적립금변동이력). 잔액은 조건부 UPDATE 한 번으로 바꿔 동시에 써도 0 밑으로 내려가지 않음(재고와 같은 방식).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PointService {

    public static final int PAGE_SIZE = 50;

    /**
     * 이 줄(oi)의 몫이 들어 있는 적립: 이 줄의 적립, 또는 나누기 전에 원래 줄이 한 적립(그때는 나눈 몫까지 들어 있었음).
     * 나눈 뒤에 원래 줄이 한 적립은 줄어든 원래 줄 몫만이라 넣지 않음.
     */
    private static final String EARNED_FOR_LINE = "(h.order_item_id = oi.order_item_id OR (h.order_item_id = oi.origin_order_item_id AND h.point_changed_at <= oi.created_at))";

    private final JdbcTemplate jdbc;

    public int balance(long memberId) {
        Integer b = jdbc.queryForObject("SELECT point_balance_amount FROM member WHERE member_id = ?", Integer.class, memberId);
        return b == null ? 0 : b;
    }

    /** 잔액을 바꾸고 이력 1줄. 모자라면 409 NOT_ENOUGH_POINT. 바뀐 뒤 잔액을 돌려줌 */
    int change(long memberId, String type, int amount, Long orderId, Long orderItemId, String reason, Long workerId) {
        if (amount == 0) return balance(memberId);
        int n = jdbc.update("UPDATE member SET point_balance_amount = point_balance_amount + ?, updated_at = NOW() "
                + "WHERE member_id = ? AND point_balance_amount + ? >= 0", amount, memberId, amount);
        if (n == 0) throw ApiException.conflict("NOT_ENOUGH_POINT", "적립금이 모자랍니다(지금 " + balance(memberId) + "원)");
        int after = balance(memberId);
        LocalDateTime now = LocalDateTime.now().withNano(0);
        jdbc.update("INSERT INTO point_history (member_id, point_change_type_code, point_change_amount, point_balance_after_amount, point_changed_at, "
                        + "order_id, order_item_id, point_change_reason_content, worker_id, created_at, created_by, updated_at, updated_by) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)",
                memberId, type, amount, after, now, orderId, orderItemId, reason, workerId, now, workerId, now, workerId);
        return after;
    }

    /** 주문에 사용(주문하기와 같은 트랜잭션). 비회원은 쓸 수 없음(조건 30·52) */
    public void use(long memberId, long orderId, int amount) {
        if (amount > 0) change(memberId, "USE", -amount, orderId, null, null, null);
    }

    /**
     * 쓴 적립금을 나눠 담음: 상품 판매금액 비율로, 원 미만은 버리고 남는 원은 마지막 상품에(조건 29와 같은 방식 ◆).
     * lineAmounts = 상품마다 판매단가 × 수량
     */
    public static int[] allocate(int used, int[] lineAmounts) {
        int[] out = new int[lineAmounts.length];
        long total = Arrays.stream(lineAmounts).asLongStream().sum();
        int given = 0;
        for (int i = 0; i < out.length - 1; i++) {
            out[i] = total == 0 ? 0 : (int) (used * (long) lineAmounts[i] / total);
            given += out[i];
        }
        if (out.length > 0) out[out.length - 1] = used - given;
        return out;
    }

    /** 회원 등급의 추가적립률로 적립할 금액: 결제금액(적립금 뺀 것) × 율, 원 미만 버림(◆) */
    public static int memberPoint(int paymentAmount, BigDecimal rate) {
        if (rate == null || rate.signum() <= 0 || paymentAmount <= 0) return 0;
        return BigDecimal.valueOf(paymentAmount).multiply(rate).divide(BigDecimal.valueOf(100), 0, RoundingMode.DOWN).intValue();
    }

    public BigDecimal gradeRate(long memberId) {
        return jdbc.queryForObject("SELECT g.extra_point_rate FROM member m JOIN member_grade g ON g.member_grade_id = m.member_grade_id WHERE m.member_id = ?",
                BigDecimal.class, memberId);
    }

    /**
     * 주문상품 상태가 바뀐 뒤 부름(OrderService.history). 구매확정·교환완료면 적립(◆ 교환도 끝난 것으로 봄),
     * 취소·반품이면 그 상품에 나눈 적립금 중 아직 돌려주지 않은 만큼 돌려줌(RFD-11 ◆: 돈이 아니라 적립금으로)
     */
    public void afterStatus(long orderItemId, String to) {
        if ("CONFIRMED".equals(to) || "EXCHANGED".equals(to)) earn(orderItemId);
        else if ("CANCELED".equals(to) || "RETURNED".equals(to)) {
            Long orderId = jdbc.queryForObject("SELECT order_id FROM order_item WHERE order_item_id = ?", Long.class, orderItemId);
            giveBack(orderId);
            if ("RETURNED".equals(to)) takeBackEarn(orderItemId);
        }
    }

    private void earn(long orderItemId) {
        var r = jdbc.queryForMap("SELECT o.order_id, o.member_id, m.member_status_code, "
                + "oi.expected_product_point_amount + oi.expected_member_point_amount + oi.expected_coupon_point_amount AS amount, "
                + "(SELECT COUNT(*) FROM point_history h WHERE h.point_change_type_code = 'EARN' AND " + EARNED_FOR_LINE + ") AS done "
                + "FROM order_item oi JOIN orders o ON o.order_id = oi.order_id LEFT JOIN member m ON m.member_id = o.member_id WHERE oi.order_item_id = ?", orderItemId);
        int amount = ((Number) r.get("amount")).intValue();
        // 비회원·탈퇴 회원은 적립하지 않음(◆)
        if (r.get("member_id") == null || amount <= 0 || ((Number) r.get("done")).intValue() > 0 || "WITHDRAWN".equals(r.get("member_status_code"))) return;
        change(((Number) r.get("member_id")).longValue(), "EARN", amount, ((Number) r.get("order_id")).longValue(), orderItemId, null, null);
    }

    /**
     * ★1(2026-12-23): 구매확정 때 적립한 상품이 반품되면 그 줄의 적립 몫을 되돌림(EARN_CNCL).
     * 나눈 줄(일부 반품)은 원래 줄에서 적립했으므로 원래 줄의 적립을 보고, 되돌릴 금액은 나눈 줄에 옮겨 간 적립예정 몫.
     * 이미 쓴 적립금이면 잔액까지만 빼고 모자란 몫은 포기한다(D323 사용자 결정 2026-12-23: 환불 금액은 깎지 않고 잔액은 0원 밑으로 가지 않음).
     * 포기한 금액은 사유 칸과 서버 기록에 남김.
     */
    void takeBackEarn(long orderItemId) {
        var r = jdbc.queryForMap("SELECT o.order_id, o.member_id, m.member_status_code, oi.origin_order_item_id, "
                + "oi.expected_product_point_amount + oi.expected_member_point_amount + oi.expected_coupon_point_amount AS share, "
                + "(SELECT COALESCE(SUM(h.point_change_amount),0) FROM point_history h WHERE h.point_change_type_code = 'EARN' AND " + EARNED_FOR_LINE + ") AS earned, "
                + "(SELECT COUNT(*) FROM point_history h WHERE h.point_change_type_code = 'EARN_CNCL' AND h.order_item_id = oi.order_item_id) AS done "
                + "FROM order_item oi JOIN orders o ON o.order_id = oi.order_id LEFT JOIN member m ON m.member_id = o.member_id WHERE oi.order_item_id = ?", orderItemId);
        int earned = ((Number) r.get("earned")).intValue();
        if (r.get("member_id") == null || earned <= 0 || ((Number) r.get("done")).intValue() > 0 || "WITHDRAWN".equals(r.get("member_status_code"))) return;
        int due = Math.min(((Number) r.get("share")).intValue(), earned);
        if (due <= 0) return;
        long memberId = ((Number) r.get("member_id")).longValue();
        long orderId = ((Number) r.get("order_id")).longValue();
        int take = Math.min(due, balance(memberId));
        String note = take < due ? "잔액이 모자라 " + (due - take) + "원은 못 뺌(D323: 포기)" : null;
        if (take < due) log.warn("반품 적립 취소: 회원 {} 주문 {} 주문상품 {} — {}원 중 {}원만 뺌(잔액 부족)", memberId, orderId, orderItemId, due, take);
        if (take > 0) change(memberId, "EARN_CNCL", -take, orderId, orderItemId, note, null);
    }

    /** 취소·반품된 상품의 적립금 몫 합 − 이미 돌려준 합. 나눈 줄(부분 취소)도 줄마다 몫이 있어 그대로 셈 */
    void giveBack(long orderId) {
        var r = jdbc.queryForMap("SELECT o.member_id, "
                + "(SELECT COALESCE(SUM(oi.point_discount_amount),0) FROM order_item oi WHERE oi.order_id = o.order_id AND oi.order_item_status_code IN ('CANCELED','RETURNED')) AS gone, "
                + "(SELECT COALESCE(SUM(h.point_change_amount),0) FROM point_history h WHERE h.order_id = o.order_id AND h.point_change_type_code = 'USE_CNCL') AS back "
                + "FROM orders o WHERE o.order_id = ?", orderId);
        if (r.get("member_id") == null) return;
        int due = ((Number) r.get("gone")).intValue() - ((Number) r.get("back")).intValue();
        if (due > 0) change(((Number) r.get("member_id")).longValue(), "USE_CNCL", due, orderId, null, null, null);
    }

    /** 관리자 조정(회원 등록수정 권한). 사유 필수, 빼는 것은 잔액까지만 */
    @Transactional
    public int adjust(long memberId, Integer amount, String reason, long workerId) {
        String why = Rules.trimToNull(reason);
        Rules.check(amount != null && amount != 0, "INVALID_POINT_AMOUNT", "더하거나 뺄 금액을 적어 주세요(0은 안 됨)");
        Rules.check(Math.abs((long) amount) <= 10_000_000, "INVALID_POINT_AMOUNT", "한 번에 1천만 원까지 조정할 수 있습니다");
        Rules.check(why != null, "REASON_REQUIRED", "조정 사유를 적어 주세요");
        Rules.check(why.length() <= 500, "REASON_TOO_LONG", "사유는 500자까지 쓸 수 있습니다");
        Integer exists = jdbc.queryForObject("SELECT COUNT(*) FROM member WHERE member_id = ? AND member_status_code <> 'WITHDRAWN'", Integer.class, memberId);
        if (exists == null || exists == 0) throw ApiException.notFound("MEMBER_NOT_FOUND", "회원을 찾을 수 없습니다(탈퇴 회원은 조정할 수 없음)");
        return change(memberId, "ADJ", amount, null, null, why, workerId);
    }

    /** 회원의 적립금 이력(최근 것부터) */
    @Transactional(readOnly = true)
    public Map<String, Object> history(long memberId, int page) {
        int p = Math.max(1, page);
        Integer total = jdbc.queryForObject("SELECT COUNT(*) FROM point_history WHERE member_id = ?", Integer.class, memberId);
        var rows = jdbc.queryForList("SELECT h.point_history_id AS pointHistoryId, h.point_change_type_code AS typeCode, c.code_name AS typeName, "
                + "h.point_change_amount AS amount, h.point_balance_after_amount AS balanceAfter, h.point_changed_at AS changedAt, "
                + "o.order_number AS orderNumber, oi.product_name AS productName, h.point_change_reason_content AS reason "
                + "FROM point_history h LEFT JOIN code c ON c.code_group_code = 'POINT_CHANGE_TYPE' AND c.code = h.point_change_type_code "
                + "LEFT JOIN orders o ON o.order_id = h.order_id LEFT JOIN order_item oi ON oi.order_item_id = h.order_item_id "
                + "WHERE h.member_id = ? ORDER BY h.point_changed_at DESC, h.point_history_id DESC LIMIT ? OFFSET ?", memberId, PAGE_SIZE, (p - 1) * PAGE_SIZE);
        var m = new LinkedHashMap<String, Object>();
        m.put("balance", balance(memberId));
        m.put("total", total);
        m.put("page", p);
        m.put("pageSize", PAGE_SIZE);
        m.put("rows", rows);
        return m;
    }
}
