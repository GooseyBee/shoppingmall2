package com.shoppingmall.stats;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.*;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.shoppingmall.common.code.CodeService;
import com.shoppingmall.common.web.ApiException;

import lombok.RequiredArgsConstructor;

/**
 * 관리자 통계(◆ 설계에 없는 화면, 2026-12-21 사용자 "통계도 있으면 좋을 것 같아"). 새 표 없이 있는 자료를 세기만 한다.
 * 기간 [from, to]는 날짜(둘 다 포함), 묶음은 DAY·WEEK(월요일 시작)·MONTH. 같은 길이의 바로 앞 기간 합계를 함께 돌려줘 비교한다.
 * 개인정보는 읽지 않고 합계·건수만 돌려준다.
 */
@Service
@RequiredArgsConstructor
public class StatsService {

    private final JdbcTemplate jdbc;
    private final CodeService codes;

    /** 조회 기간과 묶음 */
    public record Range(LocalDate from, LocalDate to, String unit) {
        /** 만들 때 기간·묶음이 올바른지 확인한다. 날짜가 없거나 순서가 틀리거나, 일별 1년·전체 10년을 넘으면 400을 던진다. */
        public Range {
            if (from == null || to == null) throw ApiException.badRequest("INVALID_RANGE", "기간을 고르세요");
            if (from.isAfter(to)) throw ApiException.badRequest("INVALID_RANGE", "시작일이 종료일보다 늦습니다");
            if (!List.of("DAY", "WEEK", "MONTH").contains(unit)) throw ApiException.badRequest("INVALID_UNIT", "묶음은 일·주·월 중 하나입니다");
            long days = ChronoUnit.DAYS.between(from, to) + 1;
            if (unit.equals("DAY") && days > 366) throw ApiException.badRequest("INVALID_RANGE", "일별은 1년까지 볼 수 있습니다. 주별이나 월별로 바꾸세요");
            if (days > 3700) throw ApiException.badRequest("INVALID_RANGE", "10년까지 볼 수 있습니다");
        }

        /** 같은 길이의 바로 앞 기간 */
        Range previous() {
            long days = ChronoUnit.DAYS.between(from, to) + 1;
            return new Range(from.minusDays(days), from.minusDays(1), unit);
        }

        /** SQL 물음표에 넣을 값(시작일 0시, 종료일 다음 날 0시)을 돌려준다. */
        Object[] args() {
            return new Object[] {from.atStartOfDay(), to.plusDays(1).atStartOfDay()};
        }

        /** 묶음 칸 이름(화면 x축) — SQL key()와 같은 모양 */
        List<String> buckets() {
            List<String> out = new ArrayList<>();
            LocalDate d = switch (unit) {
                case "WEEK" -> from.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
                case "MONTH" -> from.withDayOfMonth(1);
                default -> from;
            };
            while (!d.isAfter(to)) {
                out.add(unit.equals("MONTH") ? d.toString().substring(0, 7) : d.toString());
                d = switch (unit) {
                    case "WEEK" -> d.plusWeeks(1);
                    case "MONTH" -> d.plusMonths(1);
                    default -> d.plusDays(1);
                };
            }
            return out;
        }

        /** 날짜 칸(column)을 묶음 칸 이름으로 바꾸는 SQL 식을 돌려준다(일·주 월요일·월). */
        String key(String column) {
            return switch (unit) {
                case "WEEK" -> "DATE_FORMAT(DATE_SUB(DATE(" + column + "), INTERVAL WEEKDAY(" + column + ") DAY), '%Y-%m-%d')";
                case "MONTH" -> "DATE_FORMAT(" + column + ", '%Y-%m')";
                default -> "DATE_FORMAT(" + column + ", '%Y-%m-%d')";
            };
        }
    }

    /** 결제된 주문: 결제가 승인됐거나, 적립금으로 모두 내서 낼 돈이 0원인 주문(만들 때 바로 결제된 것으로 봄, D220). 나중에 취소한 주문도 둘 다 똑같이 셈 */
    private static final String PAID_ORDER = "(o.expected_payment_amount = 0 OR EXISTS (SELECT 1 FROM payment_collection pc JOIN payment p ON p.payment_collection_id = pc.payment_collection_id "
            + "WHERE pc.order_id = o.order_id AND pc.collection_reason_code = 'ORDER' AND p.payment_approved_at IS NOT NULL))";

    /** 묶음 칸 이름과 숫자 두 칸을 돌려주는 sql을 실행해 칸 이름 → 숫자 표로 돌려준다. */
    private Map<String, Long> byBucket(String sql, Range r) {
        Map<String, Long> m = new HashMap<>();
        jdbc.query(sql, rs -> { m.put(rs.getString(1), rs.getLong(2)); }, r.args());
        return m;
    }

    /** 숫자 하나를 돌려주는 sql을 실행해 그 값을 돌려준다(없으면 0). */
    private long one(String sql, Range r) {
        Long v = jdbc.queryForObject(sql, Long.class, r.args());
        return v == null ? 0 : v;
    }

    /** 묶음 칸마다 여러 숫자 열을 한 줄로 모아 화면 그래프용 목록을 만든다. 값이 없는 칸은 0. */
    private static List<Map<String, Object>> series(Range r, Map<String, Map<String, Long>> cols) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (String b : r.buckets()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("period", b);
            cols.forEach((name, m) -> row.put(name, m.getOrDefault(b, 0L)));
            out.add(row);
        }
        return out;
    }

    // ── 매출: 승인된 결제 금액 − 완료된 결제취소 금액(돌려준 돈) ──
    private static final String PAID_SUM = "SELECT COALESCE(SUM(approved_payment_amount), 0) FROM payment WHERE payment_approved_at >= ? AND payment_approved_at < ?";
    private static final String REFUND_SUM = "SELECT COALESCE(SUM(cancel_amount), 0) FROM payment_cancel WHERE cancel_status_code = 'DONE' AND cancel_completed_at >= ? AND cancel_completed_at < ?";

    /** 매출 통계: 묶음 칸별 결제·환불·순매출, 기간 합계, 앞 기간 순매출, 결제수단별 건수·금액을 돌려준다. */
    public Map<String, Object> sales(Range r) {
        Map<String, Long> paid = byBucket("SELECT " + r.key("payment_approved_at") + ", SUM(approved_payment_amount) FROM payment "
                + "WHERE payment_approved_at >= ? AND payment_approved_at < ? GROUP BY 1", r);
        Map<String, Long> refunded = byBucket("SELECT " + r.key("cancel_completed_at") + ", SUM(cancel_amount) FROM payment_cancel "
                + "WHERE cancel_status_code = 'DONE' AND cancel_completed_at >= ? AND cancel_completed_at < ? GROUP BY 1", r);
        Map<String, Long> net = new HashMap<>(paid);
        refunded.forEach((k, v) -> net.merge(k, -v, Long::sum));
        Range p = r.previous();
        long paidT = one(PAID_SUM, r), refundT = one(REFUND_SUM, r);
        long prevNet = one(PAID_SUM, p) - one(REFUND_SUM, p);
        Map<String, String> methodNames = codes.names("PAY_METHOD");
        List<Map<String, Object>> methods = new ArrayList<>();
        jdbc.query("SELECT payment_method_code, COUNT(*), SUM(approved_payment_amount) FROM payment WHERE payment_approved_at >= ? AND payment_approved_at < ? "
                + "GROUP BY 1 ORDER BY 3 DESC", rs -> {
                    methods.add(Map.of("code", rs.getString(1), "name", methodNames.getOrDefault(rs.getString(1), rs.getString(1)), "count", rs.getLong(2), "amount", rs.getLong(3)));
                }, r.args());
        Map<String, Map<String, Long>> cols = new LinkedHashMap<>();
        cols.put("paid", paid);
        cols.put("refunded", refunded);
        cols.put("net", net);
        return Map.of("series", series(r, cols), "paid", paidT, "refunded", refundT, "net", paidT - refundT, "previousNet", prevNet, "methods", methods);
    }

    // ── 주문: 결제된 주문 수·주문 1건당 평균 결제 예정 금액 ──
    public Map<String, Object> orders(Range r) {
        Map<String, Long> count = byBucket("SELECT " + r.key("o.ordered_at") + ", COUNT(*) FROM orders o WHERE o.ordered_at >= ? AND o.ordered_at < ? AND "
                + PAID_ORDER + " GROUP BY 1", r);
        Map<String, Long> avg = byBucket("SELECT " + r.key("o.ordered_at") + ", ROUND(AVG(o.expected_payment_amount)) FROM orders o WHERE o.ordered_at >= ? AND o.ordered_at < ? AND "
                + PAID_ORDER + " GROUP BY 1", r);
        String totals = "SELECT COUNT(*), COALESCE(ROUND(AVG(o.expected_payment_amount)), 0) FROM orders o WHERE o.ordered_at >= ? AND o.ordered_at < ? AND " + PAID_ORDER;
        long[] now = jdbc.queryForObject(totals, (rs, i) -> new long[] {rs.getLong(1), rs.getLong(2)}, r.args());
        long[] prev = jdbc.queryForObject(totals, (rs, i) -> new long[] {rs.getLong(1), rs.getLong(2)}, r.previous().args());
        long all = one("SELECT COUNT(*) FROM orders o WHERE o.ordered_at >= ? AND o.ordered_at < ?", r);
        Map<String, Map<String, Long>> cols = new LinkedHashMap<>();
        cols.put("orders", count);
        cols.put("average", avg);
        return Map.of("series", series(r, cols), "orders", now[0], "average", now[1], "previousOrders", prev[0], "previousAverage", prev[1], "allOrders", all);
    }

    // ── 많이 팔린 상품 10개: 결제된 주문의 주문상품(취소된 줄 빼고) ──
    public Map<String, Object> products(Range r) {
        List<Map<String, Object>> top = jdbc.queryForList("SELECT pr.product_id AS productId, pr.product_name AS productName, "
                + "(SELECT i.image_url FROM product_image i WHERE i.product_id = pr.product_id AND i.image_sequence = 1) AS imageUrl, "
                + "SUM(oi.order_quantity) AS quantity, SUM(oi.order_item_payment_amount) AS amount "
                + "FROM order_item oi JOIN orders o ON o.order_id = oi.order_id JOIN product_variant v ON v.product_variant_id = oi.product_variant_id "
                + "JOIN product pr ON pr.product_id = v.product_id "
                + "WHERE o.ordered_at >= ? AND o.ordered_at < ? AND oi.order_item_status_code <> 'CANCELED' AND " + PAID_ORDER + " "
                + "GROUP BY pr.product_id, pr.product_name ORDER BY quantity DESC, amount DESC LIMIT 10", r.args());
        return Map.of("top", top);
    }

    // ── 반품·교환·취소 ──
    public Map<String, Object> returns(Range r) {
        Map<String, String> reasonNames = codes.names("RETURN_RSN"), typeNames = codes.names("RETURN_TYPE");
        List<Map<String, Object>> reasons = new ArrayList<>(), types = new ArrayList<>();
        String where = "FROM return_request WHERE return_requested_at >= ? AND return_requested_at < ? AND return_request_status_code <> 'REVOKED'";
        jdbc.query("SELECT return_reason_code, COUNT(*) " + where + " GROUP BY 1 ORDER BY 2 DESC",
                rs -> { reasons.add(Map.of("code", rs.getString(1), "name", reasonNames.getOrDefault(rs.getString(1), rs.getString(1)), "count", rs.getLong(2))); }, r.args());
        jdbc.query("SELECT return_request_type_code, COUNT(*) " + where + " GROUP BY 1 ORDER BY 2 DESC",
                rs -> { types.add(Map.of("code", rs.getString(1), "name", typeNames.getOrDefault(rs.getString(1), rs.getString(1)), "count", rs.getLong(2))); }, r.args());
        long requests = one("SELECT COUNT(*) " + where, r);
        long paidOrders = one("SELECT COUNT(*) FROM orders o WHERE o.ordered_at >= ? AND o.ordered_at < ? AND " + PAID_ORDER, r);
        long[] items = jdbc.queryForObject("SELECT COALESCE(SUM(oi.order_quantity), 0), COALESCE(SUM(CASE WHEN oi.order_item_status_code = 'CANCELED' THEN oi.order_quantity END), 0) "
                + "FROM order_item oi JOIN orders o ON o.order_id = oi.order_id WHERE o.ordered_at >= ? AND o.ordered_at < ?",
                (rs, i) -> new long[] {rs.getLong(1), rs.getLong(2)}, r.args());
        return Map.of("requests", requests, "paidOrders", paidOrders, "reasons", reasons, "types", types, "items", items[0], "canceledItems", items[1]);
    }

    // ── 회원: 새로 가입한 회원 ──
    public Map<String, Object> members(Range r) {
        Map<String, Long> joined = byBucket("SELECT " + r.key("joined_at") + ", COUNT(*) FROM member WHERE joined_at >= ? AND joined_at < ? GROUP BY 1", r);
        String sql = "SELECT COUNT(*) FROM member WHERE joined_at >= ? AND joined_at < ?";
        long now = one(sql, r), prev = one(sql, r.previous());
        long withdrawn = one("SELECT COUNT(*) FROM member WHERE withdrawn_at >= ? AND withdrawn_at < ?", r);
        Long active = jdbc.queryForObject("SELECT COUNT(*) FROM member WHERE member_status_code = 'ACTIVE'", Long.class);
        return Map.of("series", series(r, new LinkedHashMap<>(Map.of("joined", joined))), "joined", now, "previousJoined", prev, "withdrawn", withdrawn,
                "active", active == null ? 0 : active);
    }
}
