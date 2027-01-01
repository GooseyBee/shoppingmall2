package com.shoppingmall.stats;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.shoppingmall.agent.AgentBudget;
import com.shoppingmall.agent.AgentConfig;

import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.json.JsonMapper;

/**
 * 관리자 관제 화면의 실시간 숫자(◆ 2027-01-01). 오늘과 지난 60분만 보고, 날짜 인덱스(idx_payment_status)를 타는 가벼운 질의만 씀.
 * 보는 사람이 여럿이어도 1초에 한 번만 DB를 읽음(같은 결과를 나눠 씀).
 * 개인정보는 싣지 않음: 이름·주소 없이 주문번호·상품 이름·금액·시도(우편번호 앞 두 자리)만.
 * 손님 종류는 주문요청키 머리말로 가림: ais-a- = AI 손님이 고름, ais-r- = 규칙 손님, 그 밖 = 사람(화면 주문).
 */
@Slf4j
@Service
public class LiveStatsService {

    static final int WINDOW_MINUTES = 60;
    static final int EVENT_LIMIT = 30;
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");

    /**
     * 우편번호 앞 두 자리 → 시도(2015년부터 쓰는 다섯 자리 국가기초구역번호).
     * 출처 없음(Claude 기억). 개발 DB의 배송지 17종(03~07 서울, 10·13·16·18 경기, 21 인천, 24 강원, 34 대전, 41 대구, 44 울산, 48 부산, 61 광주, 63 제주)과는 맞음.
     */
    static String region(String postalCode) {
        if (postalCode == null || postalCode.length() < 2 || !Character.isDigit(postalCode.charAt(0)) || !Character.isDigit(postalCode.charAt(1))) return "모름";
        int p = Integer.parseInt(postalCode.substring(0, 2));
        if (p >= 1 && p <= 9) return "서울";
        if (p <= 20) return p == 0 ? "모름" : "경기";
        if (p <= 23) return "인천";
        if (p <= 26) return "강원";
        if (p <= 29) return "충북";
        if (p == 30) return "세종";
        if (p <= 33) return "충남";
        if (p <= 35) return "대전";
        if (p <= 40) return "경북";
        if (p <= 43) return "대구";
        if (p <= 45) return "울산";
        if (p <= 49) return "부산";
        if (p <= 53) return "경남";
        if (p <= 56) return "전북";
        if (p <= 60) return "전남";
        if (p <= 62) return "광주";
        if (p == 63) return "제주";
        return "모름";
    }

    /** 주문요청키로 손님 종류를 가림 */
    static String shopper(String orderRequestKey) {
        if (orderRequestKey == null) return "HUMAN";
        if (orderRequestKey.startsWith("ais-a-")) return "AI";
        if (orderRequestKey.startsWith("ais-r-")) return "RULE";
        return "HUMAN";
    }

    private final JdbcTemplate jdbc;
    private final AgentConfig.BudgetSettings budget;
    private final String collabUrl;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(300)).build();
    private final JsonMapper json = JsonMapper.builder().build();
    private Map<String, Object> cached;
    private long cachedAt;

    public LiveStatsService(JdbcTemplate jdbc, AgentConfig.BudgetSettings budget, @Value("${live.collab-url:}") String collabUrl) {
        this.jdbc = jdbc;
        this.budget = budget;
        // 협업 상태판은 이 PC 안(127.0.0.1)의 주소만 받음. 다른 주소면 쓰지 않음
        this.collabUrl = collabUrl != null && collabUrl.startsWith("http://127.0.0.1:") ? collabUrl : "";
    }

    /** 지금 화면에 보일 한 장. 1초 안에 다시 부르면 앞 결과를 그대로 줌 */
    public synchronized Map<String, Object> snapshot() {
        long t = System.currentTimeMillis();
        if (cached != null && t - cachedAt < 1000) return cached;
        cached = build(LocalDateTime.now().withNano(0));
        cachedAt = t;
        return cached;
    }

    /** 오늘 합계(결제 요청 시각이 dayStart 뒤인 것): 결제 건수·금액·실패·한 건 평균·성공률, 돌려준 건수·금액. 관제 화면과 관리자 도우미가 같이 씀 */
    public Map<String, Object> today(LocalDateTime dayStart) {
        Map<String, Object> today = new LinkedHashMap<>();
        jdbc.query("SELECT COUNT(payment_approved_at), COALESCE(SUM(CASE WHEN payment_approved_at IS NOT NULL THEN approved_payment_amount END), 0), "
                + "SUM(payment_status_code = 'FAILED') FROM payment WHERE payment_requested_at >= ?", rs -> {
            long paid = rs.getLong(1), amount = rs.getLong(2), failed = rs.getLong(3);
            today.put("paidCount", paid);
            today.put("paidAmount", amount);
            today.put("failedCount", failed);
            today.put("averageAmount", paid == 0 ? null : Math.round((double) amount / paid));
            today.put("successRate", paid + failed == 0 ? null : Math.round(1000.0 * paid / (paid + failed)) / 10.0);
        }, dayStart);
        jdbc.query("SELECT COUNT(*), COALESCE(SUM(cancel_amount), 0) FROM payment_cancel WHERE cancel_status_code = 'DONE' AND cancel_requested_at >= ?", rs -> {
            today.put("canceledCount", rs.getLong(1));
            today.put("canceledAmount", rs.getLong(2));
        }, dayStart);
        return today;
    }

    Map<String, Object> build(LocalDateTime now) {
        LocalDateTime dayStart = LocalDate.from(now).atStartOfDay();
        LocalDateTime windowStart = now.minusMinutes(WINDOW_MINUTES - 1).withSecond(0);   // 분 칸 60개의 첫 칸이 시작하는 때(칸과 점·목록이 같은 창을 보게)
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("now", now.toString());

        out.put("today", today(dayStart));

        // 지난 60분, 1분 단위 매출(빈 분은 0으로 채움)
        Map<String, long[]> byMinute = new LinkedHashMap<>();
        for (int i = WINDOW_MINUTES - 1; i >= 0; i--) byMinute.put(now.minusMinutes(i).format(HM), new long[6]);
        // 분봉: 그 1분 동안 결제 한 건 금액의 시작·최고·최저·끝(승인 시각 순). 한 분의 결제는 많지 않아 GROUP_CONCAT으로 처음·끝을 집음
        jdbc.query("SELECT DATE_FORMAT(payment_approved_at, '%H:%i'), SUM(approved_payment_amount), COUNT(*), "
                + "SUBSTRING_INDEX(GROUP_CONCAT(approved_payment_amount ORDER BY payment_approved_at, payment_id), ',', 1), "
                + "MAX(approved_payment_amount), MIN(approved_payment_amount), "
                + "SUBSTRING_INDEX(GROUP_CONCAT(approved_payment_amount ORDER BY payment_approved_at DESC, payment_id DESC), ',', 1) FROM payment "
                + "WHERE payment_requested_at >= ? AND payment_approved_at >= ? GROUP BY 1", rs -> {
            long[] v = byMinute.get(rs.getString(1));
            if (v != null) for (int i = 0; i < 6; i++) v[i] = rs.getLong(i + 2);
        }, windowStart.minusMinutes(5), windowStart);
        List<Map<String, Object>> minutes = new ArrayList<>();
        byMinute.forEach((k, v) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("t", k);
            m.put("amount", v[0]);
            m.put("count", v[1]);
            if (v[1] > 0) {
                m.put("open", v[2]);
                m.put("high", v[3]);
                m.put("low", v[4]);
                m.put("close", v[5]);
            }
            minutes.add(m);
        });
        out.put("minutes", minutes);

        // 방금 끝난 결제(승인·실패) 최근 30건
        List<Map<String, Object>> events = jdbc.query("SELECT p.payment_id, p.payment_status_code, p.payment_method_code, "
                + "COALESCE(p.approved_payment_amount, p.requested_payment_amount), COALESCE(p.payment_approved_at, p.payment_failed_at) t, "
                + "o.order_number, o.order_request_key, o.order_channel_code, a.postal_code, "
                + "(SELECT i.product_name FROM order_item i WHERE i.order_id = o.order_id ORDER BY i.order_item_id LIMIT 1), "
                + "(SELECT COUNT(*) FROM order_item i WHERE i.order_id = o.order_id) "
                + "FROM payment p JOIN payment_collection pc ON pc.payment_collection_id = p.payment_collection_id "
                + "JOIN orders o ON o.order_id = pc.order_id LEFT JOIN order_address a ON a.order_id = o.order_id "
                + "WHERE p.payment_requested_at >= ? AND (p.payment_approved_at IS NOT NULL OR p.payment_status_code = 'FAILED') "
                + "ORDER BY t DESC, p.payment_id DESC LIMIT " + EVENT_LIMIT, (rs, n) -> {
            Map<String, Object> e = new LinkedHashMap<>();
            e.put("paymentId", rs.getLong(1));
            e.put("result", rs.getTimestamp("t") != null && "FAILED".equals(rs.getString(2)) ? "FAILED" : "PAID");
            e.put("method", rs.getString(3));
            e.put("amount", rs.getLong(4));
            e.put("at", rs.getTimestamp(5) == null ? null : rs.getTimestamp(5).toLocalDateTime().toString());
            e.put("orderNumber", rs.getString(6));
            e.put("shopper", shopper(rs.getString(7)));
            e.put("channel", rs.getString(8));
            e.put("region", region(rs.getString(9)));
            e.put("productName", rs.getString(10));
            e.put("itemCount", rs.getInt(11));
            return e;
        }, windowStart.minusMinutes(5));
        out.put("events", events);

        // 지난 60분에 많이 팔린 상품(결제된 주문의 주문상품, 위에서 12개)
        out.put("movers", jdbc.query("SELECT i.product_name, SUM(i.order_quantity), SUM(i.order_item_payment_amount), MAX(p.payment_approved_at) "
                + "FROM payment p JOIN payment_collection pc ON pc.payment_collection_id = p.payment_collection_id "
                + "JOIN order_item i ON i.order_id = pc.order_id WHERE p.payment_requested_at >= ? AND p.payment_approved_at >= ? "
                + "GROUP BY i.product_name ORDER BY 2 DESC, 3 DESC, 1 LIMIT 12", (rs, n) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("productName", rs.getString(1));
            m.put("quantity", rs.getLong(2));
            m.put("amount", rs.getLong(3));
            m.put("lastAt", rs.getTimestamp(4).toLocalDateTime().toString());
            return m;
        }, windowStart.minusMinutes(5), windowStart));

        // 오늘 결제된 주문: 시도별·손님 종류별
        Map<String, long[]> regions = new LinkedHashMap<>(), shoppers = new LinkedHashMap<>();
        for (String k : List.of("AI", "RULE", "HUMAN")) shoppers.put(k, new long[2]);
        jdbc.query("SELECT a.postal_code, o.order_request_key, p.approved_payment_amount FROM payment p "
                + "JOIN payment_collection pc ON pc.payment_collection_id = p.payment_collection_id JOIN orders o ON o.order_id = pc.order_id "
                + "LEFT JOIN order_address a ON a.order_id = o.order_id WHERE p.payment_requested_at >= ? AND p.payment_approved_at IS NOT NULL LIMIT 20000", rs -> {
            long[] r = regions.computeIfAbsent(region(rs.getString(1)), k -> new long[2]);
            long[] s = shoppers.get(shopper(rs.getString(2)));
            r[0]++;
            r[1] += rs.getLong(3);
            s[0]++;
            s[1] += rs.getLong(3);
        }, dayStart);
        List<Map<String, Object>> regionList = new ArrayList<>();
        regions.forEach((k, v) -> regionList.add(Map.of("region", k, "count", v[0], "amount", v[1])));
        regionList.sort((x, y) -> Long.compare((long) y.get("count"), (long) x.get("count")));
        out.put("regions", regionList);
        Map<String, Object> shopperMap = new LinkedHashMap<>();
        shoppers.forEach((k, v) -> shopperMap.put(k, Map.of("count", v[0], "amount", v[1])));
        out.put("shoppers", shopperMap);

        // 지금 처리 중인 주문상품(상품준비·배송중·배송완료 후 확정 전)
        Map<String, Object> flow = new LinkedHashMap<>();
        for (String k : List.of("PENDING", "PREPARING", "SHIPPING", "DELIVERED")) flow.put(k, 0L);
        jdbc.query("SELECT order_item_status_code, COUNT(*) FROM order_item WHERE order_item_status_code IN ('PENDING','PREPARING','SHIPPING','DELIVERED') GROUP BY 1",
                rs -> { flow.put(rs.getString(1), rs.getLong(2)); });
        out.put("flow", flow);

        // 상품준비 중인 주문상품을 주문 뒤 지난 날로 나눔(0일·1일·2~3일·4일 이상). 나누는 자리는 화면용(◆), 업무 규칙이 아님
        long[] aging = new long[4];
        jdbc.query("SELECT DATEDIFF(?, o.ordered_at), COUNT(*) FROM order_item i JOIN orders o ON o.order_id = i.order_id "
                + "WHERE i.order_item_status_code = 'PREPARING' GROUP BY 1", rs -> {
            int d = rs.getInt(1);
            aging[d <= 0 ? 0 : d == 1 ? 1 : d <= 3 ? 2 : 3] += rs.getLong(2);
        }, now);
        out.put("aging", List.of(Map.of("label", "오늘", "count", aging[0]), Map.of("label", "1일", "count", aging[1]),
                Map.of("label", "2~3일", "count", aging[2]), Map.of("label", "4일 이상", "count", aging[3])));

        // 지난 60초: 결제를 시작한 수, 승인된 수, 실패한 수(위쪽 흐름 띠)
        Map<String, Object> pulse = new LinkedHashMap<>();
        jdbc.query("SELECT COUNT(*), COALESCE(SUM(payment_approved_at >= ?), 0), COALESCE(SUM(payment_failed_at >= ?), 0), COALESCE(SUM(payment_requested_at >= ?), 0) "
                + "FROM payment WHERE payment_requested_at >= ?", rs -> {
            pulse.put("requested", rs.getLong(4));
            pulse.put("approved", rs.getLong(2));
            pulse.put("failed", rs.getLong(3));
        }, now.minusSeconds(60), now.minusSeconds(60), now.minusSeconds(60), now.minusMinutes(30));
        out.put("pulse", pulse);

        // 점 그림: 지난 60분의 결제 하나가 점 하나(몇 초 전, 금액, 손님 종류, 실패 여부). 가장 최근 600개까지
        out.put("points", jdbc.query("SELECT p.payment_id, TIMESTAMPDIFF(SECOND, COALESCE(p.payment_approved_at, p.payment_failed_at), ?), "
                + "COALESCE(p.approved_payment_amount, p.requested_payment_amount), o.order_request_key, p.payment_status_code "
                + "FROM payment p JOIN payment_collection pc ON pc.payment_collection_id = p.payment_collection_id JOIN orders o ON o.order_id = pc.order_id "
                + "WHERE p.payment_requested_at >= ? AND (p.payment_approved_at >= ? OR p.payment_failed_at >= ?) ORDER BY p.payment_id DESC LIMIT 600", (rs, n) ->
                List.of(rs.getLong(1), Math.max(0, rs.getLong(2)), rs.getLong(3), shopper(rs.getString(4)), "FAILED".equals(rs.getString(5)) ? 1 : 0),
                now, windowStart.minusMinutes(5), windowStart, windowStart));

        // 시간별 결제 건수: 오늘과 어제(0~23시)
        long[][] hours = new long[2][24];
        jdbc.query("SELECT DATE(payment_approved_at) = ?, HOUR(payment_approved_at), COUNT(*) FROM payment "
                + "WHERE payment_requested_at >= ? AND payment_approved_at >= ? GROUP BY 1, 2", rs -> {
            hours[rs.getBoolean(1) ? 0 : 1][rs.getInt(2)] = rs.getLong(3);
        }, LocalDate.from(now), dayStart.minusDays(1).minusMinutes(5), dayStart.minusDays(1));
        List<Map<String, Object>> hourList = new ArrayList<>();
        for (int h = 0; h < 24; h++) hourList.add(Map.of("hour", h, "today", hours[0][h], "yesterday", hours[1][h]));
        out.put("hours", hourList);

        out.put("aiBudget", aiBudget());
        out.put("collab", collab());
        return out;
    }

    /** AI 요금 장부(읽기만). 장부가 아직 없으면 0, 못 읽으면 null */
    private Map<String, Object> aiBudget() {
        try {
            if (!Files.exists(budget.path())) return Map.of("usedUsd", 0.0, "heldUsd", 0.0, "limitUsd", Math.min(budget.totalUsd(), 7.0), "todayUsd", 0.0,
                    "dailyLimitUsd", Math.min(budget.dailyUsd(), 2.0), "blocked", false, "realSessions", 0);
            AgentBudget.Snapshot s = AgentBudget.peek(budget.path(), budget.totalMicros(), budget.dailyMicros(), budget.sessionMicros());
            return Map.of("usedUsd", s.totalMicros() / 1e6, "heldUsd", s.heldMicros() / 1e6, "limitUsd", s.totalLimitMicros() / 1e6,
                    "todayUsd", s.todayMicros() / 1e6, "dailyLimitUsd", s.dailyLimitMicros() / 1e6, "blocked", s.blocked(), "realSessions", s.realSessionCount());
        } catch (RuntimeException e) {
            log.warn("AI 요금 장부를 읽지 못함: {}", e.getMessage());
            return null;
        }
    }

    /** AI 협업 상태판(이 PC의 python -m aihs.web)에서 받은 그대로. 꺼져 있으면 null → 화면은 "자료 없음" */
    private Object collab() {
        if (collabUrl.isEmpty()) return null;
        try {
            HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create(collabUrl)).timeout(Duration.ofMillis(400)).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            return r.statusCode() == 200 ? json.readValue(r.body(), Map.class) : null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Exception e) {
            return null;
        }
    }
}
