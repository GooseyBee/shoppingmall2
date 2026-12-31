package com.shoppingmall.policy;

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
 * 기준(정책) 관리(5-19): 배송비 정책, 추가배송비 지역, 결제 기한, 주문 기준.
 * 규칙: 고치지 않고 새 줄(DLV-11, 결제 103, 주문 '수정' 규칙), 시작일시는 지금보다 뒤(조건 81·102), 적용한 줄은 지우지 않음.
 * 지역은 같은 때에 우편번호 범위가 겹치지 않음(조건 199). 규칙과 ◆는 docs/implementation/checks/설계_구현_대조_5-19_정책.md.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PolicyAdminService {

    static final int AMOUNT_MAX = 10_000_000;

    private final JdbcTemplate jdbc;
    private final CodeService codes;

    // ───────── 보기 ─────────

    /** 배송 기준 보기: 배송비 정책 목록(최근 시작부터)과 추가배송비 지역 목록(지금 쓰는 것 먼저). future는 아직 시작 전, live는 끝나지 않은 지역 */
    public Map<String, Object> delivery() {
        return Map.of("feePolicies", jdbc.queryForList("SELECT delivery_fee_policy_id, policy_start_at, free_delivery_standard_amount, base_delivery_fee_amount, "
                        + "policy_start_at > NOW() AS future FROM delivery_fee_policy ORDER BY policy_start_at DESC"),
                "areas", jdbc.queryForList("SELECT extra_delivery_fee_area_id, area_name, start_postal_code, end_postal_code, extra_delivery_fee_amount, area_start_at, area_end_at, "
                        + "area_start_at > NOW() AS future, (area_end_at IS NULL OR area_end_at > NOW()) AS live FROM extra_delivery_fee_area "
                        + "ORDER BY (area_end_at IS NULL OR area_end_at > NOW()) DESC, start_postal_code, area_start_at DESC"));
    }

    /** 결제 기한 기준 보기: 결제수단별 결제정책 목록과 결제수단 이름표 */
    public Map<String, Object> payment() {
        return Map.of("policies", jdbc.queryForList("SELECT payment_policy_id, payment_method_code, policy_start_at, payment_limit_minute_count, deposit_limit_minute_count, "
                        + "policy_start_at > NOW() AS future FROM payment_policy ORDER BY payment_method_code, policy_start_at DESC"),
                "methods", codes.names("PAY_METHOD"));
    }

    /** 주문 기준 보기: 주문정책 목록(자동 구매확정 일수·비회원 장바구니 보관 일수·미결제 주문 보관 일수) */
    public Map<String, Object> order() {
        return Map.of("policies", jdbc.queryForList("SELECT order_policy_id, policy_start_at, auto_confirm_day_count, guest_cart_keep_day_count, unpaid_order_keep_day_count, "
                + "policy_start_at > NOW() AS future FROM order_policy ORDER BY policy_start_at DESC"));
    }

    /** 반품·교환 기준(D192, 반품정책) */
    public Map<String, Object> returns() {
        return Map.of("policies", jdbc.queryForList("SELECT return_policy_id, policy_start_at, change_of_mind_return_day_count, return_delivery_fee_amount, "
                + "exchange_round_trip_delivery_fee_amount, policy_start_at > NOW() AS future FROM return_policy ORDER BY policy_start_at DESC"));
    }

    /** 적립금 기준(적립금정책, D321·D328) */
    public Map<String, Object> points() {
        return Map.of("policies", jdbc.queryForList("SELECT point_policy_id, policy_start_at, base_point_rate, min_use_point_amount, max_use_point_rate, "
                + "point_expire_month_count, policy_start_at > NOW() AS future FROM point_policy ORDER BY policy_start_at DESC"));
    }

    // ───────── 새 기준 ─────────

    /** 시작 일시를 검사해 돌려줌: 꼭 있어야 하고 지금보다 뒤여야 함(나노초는 0으로) */
    private static LocalDateTime future(LocalDateTime start) {
        Rules.check(start != null, "START_REQUIRED", "적용을 시작할 일시를 적어 주세요");
        LocalDateTime s = start.withNano(0);
        Rules.check(s.isAfter(LocalDateTime.now()), "START_NOT_FUTURE", "시작 일시는 지금보다 뒤여야 합니다(적용 중인 기준은 고치지 않고 새 기준을 더함)");
        return s;
    }

    /** 금액이 min원 이상 1천만 원 이하인지 검사해 돌려줌 */
    private static int amount(Integer n, int min, String what) {
        Rules.check(n != null && n >= min && n <= AMOUNT_MAX, "INVALID_AMOUNT", what + "을(를) " + min + "원 이상으로 적어 주세요");
        return n;
    }

    /** 새 배송비 정책 더하기: 시작 일시(미래)·무료 배송 기준 금액·기본 배송비 */
    @Transactional
    public void addDeliveryFee(LocalDateTime start, Integer freeStandard, Integer baseFee, long by) {
        LocalDateTime s = future(start);
        int f = amount(freeStandard, 0, "무료 배송 기준 금액"), b = amount(baseFee, 0, "기본 배송비");
        insert("INSERT INTO delivery_fee_policy (policy_start_at, free_delivery_standard_amount, base_delivery_fee_amount, created_by, updated_by) VALUES (?,?,?,?,?)", s, f, b, by, by);
    }

    /** 새 결제 기한 정책 더하기: 결제수단·시작 일시(미래)·결제 기한(분). 입금 기한(분)은 가상계좌만 적음 */
    @Transactional
    public void addPayment(String method, LocalDateTime start, Integer limitMinutes, Integer depositMinutes, long by) {
        Rules.check(method != null && codes.names("PAY_METHOD").containsKey(method), "INVALID_METHOD", "결제수단을 골라 주세요");   // 조건 133
        LocalDateTime s = future(start);
        Rules.check(limitMinutes != null && limitMinutes >= 1 && limitMinutes <= 129600, "INVALID_MINUTES", "결제 기한을 1분 이상으로 적어 주세요");
        boolean va = "VIRTUAL_ACCOUNT".equals(method);
        if (va) Rules.check(depositMinutes != null && depositMinutes >= 1 && depositMinutes <= 129600, "INVALID_DEPOSIT_MINUTES", "가상계좌는 입금 기한을 1~129600분으로 적어 주세요");
        else Rules.check(depositMinutes == null, "DEPOSIT_ONLY_VA", "입금 기한은 가상계좌만 적습니다");
        insert("INSERT INTO payment_policy (payment_method_code, policy_start_at, payment_limit_minute_count, deposit_limit_minute_count, created_by, updated_by) VALUES (?,?,?,?,?,?)",
                method, s, limitMinutes, depositMinutes, by, by);
    }

    /** 새 주문 기준 더하기: 시작 일시(미래)·자동 구매확정 일수·비회원 장바구니 보관 일수·미결제 주문 보관 일수(각 1~3650일) */
    @Transactional
    public void addOrder(LocalDateTime start, Integer autoConfirmDays, Integer guestCartDays, Integer unpaidKeepDays, long by) {
        LocalDateTime s = future(start);
        for (Integer d : new Integer[]{autoConfirmDays, guestCartDays, unpaidKeepDays})
            Rules.check(d != null && d >= 1 && d <= 3650, "INVALID_DAYS", "일수는 1일 이상으로 적어 주세요");   // 조건 25
        insert("INSERT INTO order_policy (policy_start_at, auto_confirm_day_count, guest_cart_keep_day_count, unpaid_order_keep_day_count, created_by, updated_by) VALUES (?,?,?,?,?,?)",
                s, autoConfirmDays, guestCartDays, unpaidKeepDays, by, by);
    }

    /** 반품·교환 기준 더하기. 변심 기한은 법보다 짧을 수 없음(법 17조 1항 7일, ◆ 위는 3650일) */
    @Transactional
    public void addReturn(LocalDateTime start, Integer days, Integer returnFee, Integer exchangeFee, long by) {
        LocalDateTime s = future(start);
        Rules.check(days != null && days >= 7 && days <= 3650, "INVALID_DAYS", "변심 반품 기한은 7일 이상이어야 합니다(전자상거래법 17조)");
        int r = amount(returnFee, 0, "반품 배송비"), e = amount(exchangeFee, 0, "교환 왕복 배송비");
        insert("INSERT INTO return_policy (policy_start_at, change_of_mind_return_day_count, return_delivery_fee_amount, exchange_round_trip_delivery_fee_amount, created_by, updated_by) "
                + "VALUES (?,?,?,?,?,?)", s, days, r, e, by, by);
    }

    /** 적립금 기준 더하기(조건 296: 비율 0~100, 최소 금액 0 이상, 소멸 1개월 이상. 위 한도 1200개월은 ◆) */
    @Transactional
    public void addPoint(LocalDateTime start, java.math.BigDecimal baseRate, Integer minUse, Integer maxRate, Integer months, long by) {
        LocalDateTime s = future(start);
        Rules.check(baseRate != null && baseRate.signum() >= 0 && baseRate.compareTo(java.math.BigDecimal.valueOf(100)) <= 0 && baseRate.stripTrailingZeros().scale() <= 1,
                "INVALID_RATE", "기본 적립률을 0~100% 사이로, 소수 첫째 자리까지 적어 주세요");
        int m = amount(minUse, 0, "최소 사용 금액");
        Rules.check(maxRate != null && maxRate >= 0 && maxRate <= 100, "INVALID_RATE", "최대 사용 비율을 0~100% 사이로 적어 주세요");
        Rules.check(months != null && months >= 1 && months <= 1200, "INVALID_MONTHS", "소멸 개월 수를 1개월 이상으로 적어 주세요");
        insert("INSERT INTO point_policy (policy_start_at, base_point_rate, min_use_point_amount, max_use_point_rate, point_expire_month_count, created_by, updated_by) "
                + "VALUES (?,?,?,?,?,?,?)", s, baseRate, m, maxRate, months, by, by);
    }

    /** 기준 1줄을 넣음. 같은 시작 일시가 이미 있으면 SAME_START 오류 */
    private void insert(String sql, Object... args) {
        try {
            jdbc.update(sql, args);
        } catch (DuplicateKeyException e) {
            throw ApiException.conflict("SAME_START", "같은 시작 일시의 기준이 이미 있습니다");
        }
    }

    /** 아직 시작하지 않은 기준만 지움(적용한 기준은 지우지 않음 ◆: 시작 전 줄은 적용한 적이 없음) */
    @Transactional
    public void deleteFuture(String kind, long id) {
        String[] t = switch (kind) {
            case "delivery-fee" -> new String[]{"delivery_fee_policy", "delivery_fee_policy_id"};
            case "payment" -> new String[]{"payment_policy", "payment_policy_id"};
            case "order" -> new String[]{"order_policy", "order_policy_id"};
            case "return" -> new String[]{"return_policy", "return_policy_id"};
            case "point" -> new String[]{"point_policy", "point_policy_id"};
            default -> throw ApiException.notFound("POLICY_NOT_FOUND", "기준을 찾을 수 없습니다");
        };
        int n = jdbc.update("DELETE FROM " + t[0] + " WHERE " + t[1] + " = ? AND policy_start_at > NOW()", id);
        if (n == 0) throw ApiException.conflict("POLICY_STARTED", "이미 적용을 시작한 기준이거나 없는 기준입니다. 적용한 기준은 지우지 않습니다");
    }

    // ───────── 추가배송비 지역 ─────────

    /** 지역 더하기. 시작은 지금이나 뒤, 끝은 비우거나 시작보다 뒤(조건 199). 같은 때에 범위가 겹치면 막음 */
    @Transactional
    public void addArea(String name, String from, String to, Integer fee, LocalDateTime start, LocalDateTime end, long by) {
        String n = Rules.trimToNull(name);
        Rules.check(n != null && n.length() <= 100, "INVALID_AREA_NAME", "지역 이름을 100자 안으로 적어 주세요");
        Rules.check(from != null && from.matches("\\d{5}") && to != null && to.matches("\\d{5}") && from.compareTo(to) <= 0,
                "INVALID_POSTAL_RANGE", "우편번호 범위를 다섯 자리 숫자로, 시작 ≤ 끝으로 적어 주세요");
        int f = amount(fee, 1, "추가 배송비");
        LocalDateTime s = start == null ? LocalDateTime.now().withNano(0) : start.withNano(0);
        Rules.check(!s.isBefore(LocalDateTime.now().withNano(0).minusMinutes(1)), "START_NOT_FUTURE", "시작 일시는 지금이나 그 뒤여야 합니다");
        LocalDateTime e = end == null ? null : end.withNano(0);
        Rules.check(e == null || e.isAfter(s), "INVALID_END", "끝 일시는 시작보다 뒤여야 합니다");
        jdbc.queryForList("SELECT extra_delivery_fee_area_id FROM extra_delivery_fee_area FOR UPDATE");   // 겹침 검사 동안 다른 추가를 기다리게
        overlap(from, to, s, e, null);
        jdbc.update("INSERT INTO extra_delivery_fee_area (area_name, start_postal_code, end_postal_code, extra_delivery_fee_amount, area_start_at, area_end_at, created_by, updated_by) "
                + "VALUES (?,?,?,?,?,?,?,?)", n, from, to, f, s, e, by, by);
    }

    /** 지역 끝내기: 끝 일시를 적음(지금이나 뒤). 이미 끝난 지역은 못 바꿈 */
    @Transactional
    public void endArea(long id, LocalDateTime end, long by) {
        var a = jdbc.queryForList("SELECT * FROM extra_delivery_fee_area WHERE extra_delivery_fee_area_id = ? FOR UPDATE", id);
        if (a.isEmpty()) throw ApiException.notFound("AREA_NOT_FOUND", "지역을 찾을 수 없습니다");
        LocalDateTime now = LocalDateTime.now().withNano(0), old = (LocalDateTime) a.get(0).get("area_end_at"), start = (LocalDateTime) a.get(0).get("area_start_at");
        if (old != null && !old.isAfter(now)) throw ApiException.conflict("AREA_ENDED", "이미 끝난 지역입니다");
        LocalDateTime e = end == null ? now : end.withNano(0);
        Rules.check(!e.isBefore(now), "INVALID_END", "끝 일시는 지금이나 그 뒤여야 합니다(지난 주문의 배송비는 바꾸지 않음)");
        if (!e.isAfter(start)) {
            // 아직 시작 전이면 끝 = 시작이 되므로 그 줄을 지움(적용한 적 없음 ◆)
            jdbc.update("DELETE FROM extra_delivery_fee_area WHERE extra_delivery_fee_area_id = ?", id);
            return;
        }
        jdbc.update("UPDATE extra_delivery_fee_area SET area_end_at = ?, updated_at = NOW(), updated_by = ? WHERE extra_delivery_fee_area_id = ?", e, by, id);
    }

    /** 같은 때에 우편번호 범위가 겹치는 지역이 있으면 AREA_OVERLAP 오류(except는 검사에서 뺄 지역 번호) */
    private void overlap(String from, String to, LocalDateTime s, LocalDateTime e, Long except) {
        var hit = jdbc.queryForList("SELECT area_name, start_postal_code, end_postal_code FROM extra_delivery_fee_area "
                + "WHERE start_postal_code <= ? AND end_postal_code >= ? AND (area_end_at IS NULL OR area_end_at > ?) AND (? IS NULL OR area_start_at < ?) "
                + "AND extra_delivery_fee_area_id <> ? LIMIT 1", to, from, s, e, e, except == null ? -1 : except);
        if (!hit.isEmpty()) {
            var h = hit.get(0);
            throw ApiException.conflict("AREA_OVERLAP", "같은 때에 우편번호가 겹치는 지역이 있습니다: " + h.get("area_name") + " " + h.get("start_postal_code") + "~" + h.get("end_postal_code")
                    + ". 그 지역을 먼저 끝내거나 시작 일시를 그 뒤로 합니다");
        }
    }
}
