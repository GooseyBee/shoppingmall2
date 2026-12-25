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
 * 적립금(설계창 적립금 영역 D319~D329, 조건 282~299. 그전에는 구현창이 정함 ◆, 대조표 5-22).
 * 지금 값(회원.적립금잔액) + 이력(적립금변동이력). 잔액은 조건부 UPDATE 한 번으로 바꿔 동시에 써도 0 밑으로 내려가지 않음(재고와 같은 방식).
 * 기준 값은 적립금정책(point_policy): 고치지 않고 새 줄, 그 시각 이전의 가장 늦은 줄을 씀(조건 297).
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

    /** 적립금정책 한 줄: 기본 적립률(%), 최소 사용 금액, 최대 사용 비율(%), 소멸 개월 수 */
    public record Policy(BigDecimal baseRate, int minUseAmount, int maxUseRate, int expireMonths) {
        /** 상품 금액 중 적립금으로 낼 수 있는 가장 큰 금액(원 미만 버림, 조건 299) */
        public int maxUse(int productAmount) {
            return (int) ((long) productAmount * maxUseRate / 100);
        }
    }

    /** at 시각의 적립금정책. 없으면 쇼핑몰을 열기 전에 등록해야 하는 줄이 빠진 것(조건 297) */
    public Policy policy(LocalDateTime at) {
        var r = jdbc.queryForList("SELECT base_point_rate, min_use_point_amount, max_use_point_rate, point_expire_month_count FROM point_policy "
                + "WHERE policy_start_at <= ? ORDER BY policy_start_at DESC LIMIT 1", at);
        if (r.isEmpty()) throw new IllegalStateException("적립금정책이 없습니다(쇼핑몰을 열기 전에 첫 정책을 등록, 조건 297)");
        var m = r.get(0);
        return new Policy((BigDecimal) m.get("base_point_rate"), ((Number) m.get("min_use_point_amount")).intValue(),
                ((Number) m.get("max_use_point_rate")).intValue(), ((Number) m.get("point_expire_month_count")).intValue());
    }

    /** 회원의 지금 적립금 잔액을 돌려준다(없으면 0). */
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
        // D330(조건 292): 탈퇴한 회원에게 + 변동(탈퇴 뒤 주문 취소·반품의 USE_CNCL 등)이 생기면 같은 트랜잭션에서 그만큼 바로 소멸해 다시 0원
        if (amount > 0 && "WITHDRAWN".equals(jdbc.queryForObject("SELECT member_status_code FROM member WHERE member_id = ?", String.class, memberId)))
            return change(memberId, "EXPIRE", -amount, null, null, "탈퇴한 회원이라 돌아온 적립금을 바로 소멸(D330)", null);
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

    /** 적립률로 적립할 금액: 결제금액(적립금 뺀 것) × 율, 원 미만 버림(조건 298: 기본 몫과 등급 몫을 각각 셈) */
    public static int memberPoint(int paymentAmount, BigDecimal rate) {
        if (rate == null || rate.signum() <= 0 || paymentAmount <= 0) return 0;
        return BigDecimal.valueOf(paymentAmount).multiply(rate).divide(BigDecimal.valueOf(100), 0, RoundingMode.DOWN).intValue();
    }

    /** 회원 등급의 추가 적립률(%)을 돌려준다. */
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

    /** 구매확정·교환완료된 주문상품의 적립예정 금액을 회원에게 적립(EARN)한다. 비회원·탈퇴 회원·금액 0·이미 적립한 줄은 건너뛴다. */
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

    /**
     * 남은 적립금을 모두 소멸(EXPIRE). 탈퇴할 때(조건 292)와 마지막 적립 뒤 소멸 개월 수가 지났을 때(조건 293).
     * 회원 줄을 잠그고 잔액을 다시 읽음(그사이 쓰거나 적립했을 수 있음). 남은 게 없으면 줄을 남기지 않음(0은 남기지 않음, 조건 284)
     */
    public boolean expireAll(long memberId, String reason) {
        Integer b = jdbc.queryForObject("SELECT point_balance_amount FROM member WHERE member_id = ? FOR UPDATE", Integer.class, memberId);
        if (b == null || b <= 0) return false;
        change(memberId, "EXPIRE", -b, null, null, reason, null);
        return true;
    }

    /**
     * 3년 소멸의 "마지막 적립"(D331, 조건 293): 잔액이 새로 생긴 일 = EARN, 금액이 +인 ADJ(뒤에 후기 적립도 넣음).
     * USE_CNCL(쓴 것을 돌려받음)은 세지 않음
     */
    private static final String LAST_GAIN = "(SELECT MAX(h.point_changed_at) FROM point_history h WHERE h.member_id = m.member_id "
            + "AND (h.point_change_type_code = 'EARN' OR (h.point_change_type_code = 'ADJ' AND h.point_change_amount > 0)))";

    /** 3년 소멸 대상: 잔액이 있고 마지막 적립이 지금 정책의 소멸 개월 수보다 오래된 회원(조건 293) */
    public List<Long> expireTargets(LocalDateTime now) {
        int months = policy(now).expireMonths();
        return jdbc.queryForList("SELECT m.member_id FROM member m WHERE m.point_balance_amount > 0 AND " + LAST_GAIN + " <= ? "
                + "ORDER BY m.member_id", Long.class, now.minusMonths(months));
    }

    /** 한 회원 3년 소멸: 잠근 뒤 마지막 적립을 다시 확인(고른 뒤 새로 적립했을 수 있음) */
    public boolean expireIfOld(long memberId, LocalDateTime now) {
        int months = policy(now).expireMonths();
        jdbc.queryForObject("SELECT member_id FROM member WHERE member_id = ? FOR UPDATE", Long.class, memberId);
        LocalDateTime last = jdbc.queryForObject("SELECT " + LAST_GAIN + " FROM member m WHERE m.member_id = ?", LocalDateTime.class, memberId);
        if (last == null || last.isAfter(now.minusMonths(months))) return false;
        return expireAll(memberId, "마지막 적립 뒤 " + months + "개월 동안 새 적립이 없어 소멸(D320)");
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
