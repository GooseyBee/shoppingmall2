package com.shoppingmall.member.service;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.*;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shoppingmall.common.web.ApiException;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 회원 등급 기준 관리와 정기 산정(CUS-06, GRADE_CHG_RSN REGULAR). 등급 종류·기준 금액이 설계 미정이라 규칙은 구현창이 정함(◆, 대조표 5-25).
 * 구매금액 = 구매확정(교환완료 포함)한 주문상품의 결제금액 합. 등급마다 자기 산정개월수 안에서 세고, 최소구매금액을 넘는 쓰는 등급 중 가장 높은 것.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GradeService {

    private final JdbcTemplate jdbc;

    /** 등급 추가·고치기 요청: 이름, 최소 구매 금액, 산정 개월 수(비우면 전체 기간), 추가 적립률, 정렬 순번, 사용 여부 */
    public record GradeEdit(String name, Integer minimumPurchaseAmount, Integer calculationMonthCount, BigDecimal extraPointRate, Integer sortSequence, Boolean used) {
    }

    /** 확정된 주문상품과 확정 시각(가장 늦은 확정·교환완료 이력). 지금도 확정·교환완료인 것만 */
    static final String CONFIRMED_ITEMS = "SELECT o.member_id, oi.order_item_payment_amount AS amount, "
            + "(SELECT MAX(h.status_changed_at) FROM order_item_status_history h WHERE h.order_item_id = oi.order_item_id AND h.changed_status_code IN ('CONFIRMED','EXCHANGED')) AS confirmed_at "
            + "FROM order_item oi JOIN orders o ON o.order_id = oi.order_id WHERE o.member_id IS NOT NULL AND oi.order_item_status_code IN ('CONFIRMED','EXCHANGED')";

    /** 등급 목록: 모든 등급과 등급마다 탈퇴하지 않은 회원 수. 쓰는 등급부터, 정렬 순번 순 */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> list() {
        return jdbc.queryForList("SELECT g.*, (SELECT COUNT(*) FROM member m WHERE m.member_grade_id = g.member_grade_id AND m.member_status_code <> 'WITHDRAWN') AS member_count "
                + "FROM member_grade g ORDER BY g.is_used DESC, g.sort_sequence, g.member_grade_id");
    }

    /** 등급 추가(id null)·고치기. 고친 적립률은 고친 뒤 주문부터(주문 때 적립예정금액을 저장, D123) */
    @Transactional
    public long save(Long id, GradeEdit e, long by) {
        Rules.check(e != null, "INVALID_GRADE", "등급 내용을 넣어 주세요");
        String name = Rules.trimToNull(e.name());
        Rules.check(name != null && name.length() <= 100, "INVALID_GRADE_NAME", "등급 이름은 1~100자로 써 주세요");
        Rules.check(e.minimumPurchaseAmount() != null && e.minimumPurchaseAmount() >= 0 && e.minimumPurchaseAmount() <= 1_000_000_000, "INVALID_MINIMUM", "최소 구매 금액은 0원~10억 원입니다");
        Rules.check(e.calculationMonthCount() == null || (e.calculationMonthCount() >= 1 && e.calculationMonthCount() <= 60), "INVALID_MONTHS", "산정 개월 수는 1~60개월이거나 비워 둡니다(전체 기간)");
        BigDecimal rate = e.extraPointRate();
        Rules.check(rate != null && rate.signum() >= 0 && rate.compareTo(BigDecimal.valueOf(20)) <= 0 && rate.stripTrailingZeros().scale() <= 1, "INVALID_RATE", "추가 적립률은 0~20%, 소수 한 자리까지입니다");
        Rules.check(e.sortSequence() != null && e.sortSequence() >= 0 && e.sortSequence() <= 999, "INVALID_SORT", "정렬 순번은 0~999입니다");
        boolean used = !Boolean.FALSE.equals(e.used());
        jdbc.queryForList("SELECT member_grade_id FROM member_grade FOR UPDATE");   // 등급표를 한 사람씩 고침
        if (id != null) {
            var cur = jdbc.queryForList("SELECT is_used FROM member_grade WHERE member_grade_id = ?", id);
            if (cur.isEmpty()) throw ApiException.notFound("GRADE_NOT_FOUND", "등급을 찾을 수 없습니다");
            if (!used) {
                Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM member WHERE member_grade_id = ? AND member_status_code <> 'WITHDRAWN'", Integer.class, id);
                if (n != null && n > 0) throw ApiException.conflict("GRADE_IN_USE", "이 등급인 회원이 " + n + "명 있어 쓰지 않음으로 바꿀 수 없습니다. 다른 등급으로 옮긴 뒤 바꿔 주세요");
            }
        }
        // 쓰는 등급 사이의 약속(바꾼 뒤 모습으로 먼저 따짐): 기본 등급(최소 0원)이 하나, 순번은 겹치지 않음, 높은 등급일수록 최소 금액이 큼
        List<int[]> after = new ArrayList<>();   // {최소금액, 순번}
        for (var g : jdbc.queryForList("SELECT member_grade_id, minimum_purchase_amount, sort_sequence FROM member_grade WHERE is_used"))
            if (id == null || ((Number) g.get("member_grade_id")).longValue() != id)
                after.add(new int[] {((Number) g.get("minimum_purchase_amount")).intValue(), ((Number) g.get("sort_sequence")).intValue()});
        if (used) after.add(new int[] {e.minimumPurchaseAmount(), e.sortSequence()});
        after.sort(Comparator.comparingInt(a -> a[1]));
        if (after.stream().filter(a -> a[0] == 0).count() != 1) throw ApiException.conflict("BASE_GRADE", "최소 구매 금액이 0원인 기본 등급이 쓰는 등급 중에 꼭 하나 있어야 합니다");
        for (int i = 1; i < after.size(); i++) {
            if (after.get(i - 1)[1] == after.get(i)[1]) throw ApiException.conflict("SAME_SORT", "쓰는 등급끼리 정렬 순번이 같을 수 없습니다");
            if (after.get(i - 1)[0] >= after.get(i)[0]) throw ApiException.conflict("MINIMUM_ORDER", "순번이 높은 등급일수록 최소 구매 금액이 커야 합니다");
        }
        long gradeId;
        try {
            if (id == null) {
                jdbc.update("INSERT INTO member_grade (member_grade_name, minimum_purchase_amount, calculation_month_count, extra_point_rate, sort_sequence, is_used, created_by, updated_by) "
                        + "VALUES (?,?,?,?,?,?,?,?)", name, e.minimumPurchaseAmount(), e.calculationMonthCount(), rate, e.sortSequence(), used, by, by);
                gradeId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
            } else {
                jdbc.update("UPDATE member_grade SET member_grade_name = ?, minimum_purchase_amount = ?, calculation_month_count = ?, extra_point_rate = ?, sort_sequence = ?, is_used = ?, "
                        + "updated_at = NOW(), updated_by = ? WHERE member_grade_id = ?", name, e.minimumPurchaseAmount(), e.calculationMonthCount(), rate, e.sortSequence(), used, by, id);
                gradeId = id;
            }
        } catch (DuplicateKeyException x) {
            throw ApiException.conflict("SAME_GRADE_NAME", "같은 이름의 등급이 있습니다");
        }
        return gradeId;
    }

    /** 한 회원의 산정 결과(관리자 회원 상세): 등급마다 그 기간의 구매금액과 들어가는지 */
    @Transactional(readOnly = true)
    public Map<String, Object> check(long memberId, LocalDateTime asOf) {
        var items = jdbc.queryForList("SELECT * FROM (" + CONFIRMED_ITEMS + ") x WHERE x.member_id = ? AND x.confirmed_at < ?", memberId, Timestamp.valueOf(asOf));
        var grades = jdbc.queryForList("SELECT member_grade_id, member_grade_name, minimum_purchase_amount, calculation_month_count, sort_sequence FROM member_grade WHERE is_used ORDER BY sort_sequence");
        List<Map<String, Object>> rows = new ArrayList<>();
        Object target = null;
        for (var g : grades) {
            long sum = sum(items, (Integer) g.get("calculation_month_count"), asOf);
            boolean ok = sum >= ((Number) g.get("minimum_purchase_amount")).longValue();
            if (ok) target = g.get("member_grade_id");
            var r = new LinkedHashMap<String, Object>(g);
            r.put("purchaseAmount", sum);
            r.put("qualified", ok);
            rows.add(r);
        }
        return Map.of("asOf", asOf, "grades", rows, "targetGradeId", target == null ? 0 : target);
    }

    /** 확정 주문상품 목록 중 산정 기간(asOf 전 months개월, months가 null이면 전체) 안의 결제금액을 더해 돌려준다 */
    static long sum(List<Map<String, Object>> items, Integer months, LocalDateTime asOf) {
        LocalDateTime from = months == null ? LocalDateTime.MIN : asOf.minusMonths(months);
        long s = 0;
        for (var i : items) {
            Object v = i.get("confirmed_at");
            LocalDateTime at = v instanceof Timestamp t ? t.toLocalDateTime() : (LocalDateTime) v;
            if (!at.isBefore(from) && at.isBefore(asOf)) s += ((Number) i.get("amount")).longValue();
        }
        return s;
    }

    /** 정기 산정: 탈퇴하지 않은 모든 회원. 바뀐 회원만 등급 이력에 REGULAR(시스템이라 created_by 비움). 관리자 조정(MANUAL)도 다음 산정 때 덮음(◆) */
    @Transactional
    public Map<String, Object> calculate(LocalDateTime asOf) {
        var grades = jdbc.queryForList("SELECT member_grade_id, minimum_purchase_amount, calculation_month_count FROM member_grade WHERE is_used ORDER BY sort_sequence");
        var items = jdbc.queryForList("SELECT * FROM (" + CONFIRMED_ITEMS + ") x WHERE x.confirmed_at < ?", Timestamp.valueOf(asOf));
        Map<Long, List<Map<String, Object>>> byMember = new HashMap<>();
        for (var i : items) byMember.computeIfAbsent(((Number) i.get("member_id")).longValue(), k -> new ArrayList<>()).add(i);
        var members = jdbc.queryForList("SELECT member_id, member_grade_id FROM member WHERE member_status_code <> 'WITHDRAWN' FOR UPDATE");
        int up = 0, down = 0;
        Timestamp at = jdbc.queryForObject("SELECT NOW(6)", Timestamp.class);
        Map<Long, Integer> rank = new HashMap<>();
        for (int i = 0; i < grades.size(); i++) rank.put(((Number) grades.get(i).get("member_grade_id")).longValue(), i);
        for (var m : members) {
            long id = ((Number) m.get("member_id")).longValue(), cur = ((Number) m.get("member_grade_id")).longValue();
            var mine = byMember.getOrDefault(id, List.of());
            long target = -1;
            for (var g : grades)
                if (sum(mine, (Integer) g.get("calculation_month_count"), asOf) >= ((Number) g.get("minimum_purchase_amount")).longValue())
                    target = ((Number) g.get("member_grade_id")).longValue();
            if (target < 0 || target == cur) continue;
            jdbc.update("UPDATE member_grade_history SET grade_end_at = ?, updated_at = NOW() WHERE member_id = ? AND grade_end_at IS NULL", at, id);
            jdbc.update("INSERT INTO member_grade_history (member_id, grade_start_at, member_grade_id, grade_change_reason_code) VALUES (?, ?, ?, 'REGULAR')", id, at, target);
            jdbc.update("UPDATE member SET member_grade_id = ?, updated_at = NOW(), updated_by = NULL WHERE member_id = ?", target, id);
            if (rank.getOrDefault(cur, -1) < rank.get(target)) up++; else down++;
        }
        if (up + down > 0) log.info("회원 등급 정기 산정: 오름 {}명, 내림 {}명", up, down);
        return Map.of("checked", members.size(), "up", up, "down", down);
    }

    /** 매달 1일 새벽 4시 30분(◆) */
    @Scheduled(cron = "0 30 4 1 * *", zone = "Asia/Seoul")
    public void monthly() {
        calculate(LocalDateTime.now().withNano(0));
    }
}
