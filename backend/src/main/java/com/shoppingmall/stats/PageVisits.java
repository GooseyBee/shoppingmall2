package com.shoppingmall.stats;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

/**
 * 손님 화면 방문 기록(◆ 2027-01-02, 사용자 "오래 머문 화면, 화면 이동 흐름 기능"). 화면을 떠날 때 한 줄: 어느 화면, 어디서 왔나, 머문 시간.
 * - 서버 메모리에만 둠(DB 표를 만들지 않음 ◆ 표는 사용자와 설계할 일). 서버를 다시 켜면 비고, 가장 최근 2만 줄·24시간만 남김.
 * - 누구인지 남기지 않음: 회원 번호·아이피 없음. 탭마다 무작위로 만든 방문 번호만 받아 한 번의 방문을 이음.
 * - 누구나 보낼 수 있는 길이라 값은 모양만 맞으면 받고, 안 맞으면 버림. 머문 시간은 30분에서 자름.
 */
@Component
public class PageVisits {

    static final int MAX_ROWS = 20_000;
    static final long KEEP_MILLIS = 24 * 3_600_000L;
    static final long MAX_DWELL_MILLIS = 30 * 60_000L;
    private static final Pattern PAGE = Pattern.compile("[a-z][a-z0-9-]{0,30}");
    private static final Pattern VISIT = Pattern.compile("[A-Za-z0-9-]{8,40}");

    /** 방문 한 줄. who: BROWSER(사람이 브라우저로) · SHOPPER(자동 손님 프로그램) */
    public record Row(long at, String visit, String page, String from, long dwellMillis, String who) { }

    private final Deque<Row> rows = new ArrayDeque<>();

    /** 한 줄을 받음. 모양이 안 맞으면 버리고 false */
    public synchronized boolean add(String visit, String page, String from, Long dwellMillis, String who, long now) {
        if (visit == null || page == null || dwellMillis == null || !VISIT.matcher(visit).matches() || !PAGE.matcher(page).matches()) return false;
        if (from != null && !PAGE.matcher(from).matches()) return false;
        if (dwellMillis < 0) return false;
        rows.addLast(new Row(now, visit, page, from, Math.min(dwellMillis, MAX_DWELL_MILLIS), "SHOPPER".equals(who) ? "SHOPPER" : "BROWSER"));
        while (rows.size() > MAX_ROWS) rows.removeFirst();
        expire(now);      // 통계를 아무도 읽지 않아도 24시간 지난 줄이 메모리에 남지 않게(교차 검토 2027-01-02)
        return true;
    }

    /** 지금 메모리에 든 줄 수(시험용) */
    synchronized int size() { return rows.size(); }

    private void expire(long now) {
        while (!rows.isEmpty() && now - rows.peekFirst().at() > KEEP_MILLIS) rows.removeFirst();
    }

    private synchronized List<Row> recent(long now) {
        expire(now);
        return new ArrayList<>(rows);
    }

    /** 화면별 머문 시간: 방문 수, 가운데값·평균(초). 가운데값이 긴 순서. 사람과 자동 손님을 따로 셈 */
    public Map<String, Object> dwell(long now) {
        List<Row> all = recent(now);
        Map<String, Object> out = base(all, now);
        for (String who : List.of("BROWSER", "SHOPPER")) {
            Map<String, List<Long>> byPage = all.stream().filter(r -> r.who().equals(who))
                    .collect(Collectors.groupingBy(Row::page, LinkedHashMap::new, Collectors.mapping(Row::dwellMillis, Collectors.toList())));
            List<Map<String, Object>> list = new ArrayList<>();
            byPage.forEach((page, d) -> {
                d.sort(Comparator.naturalOrder());
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("page", page);
                m.put("visits", d.size());
                // 짝수 개면 가운데 두 값의 평균(전에는 큰 쪽 하나를 써서 0초·60초가 60초로 나왔음)
                int mid = d.size() / 2;
                double median = d.size() % 2 == 1 ? d.get(mid) : (d.get(mid - 1) + d.get(mid)) / 2.0;
                m.put("medianSeconds", Math.round(median / 100.0) / 10.0);
                m.put("averageSeconds", Math.round(d.stream().mapToLong(Long::longValue).average().orElse(0) / 100.0) / 10.0);
                list.add(m);
            });
            list.sort(Comparator.comparingDouble((Map<String, Object> m) -> (double) m.get("medianSeconds")).reversed());
            out.put(who.equals("BROWSER") ? "browser" : "shopper", list);
        }
        return out;
    }

    /** 화면 이동 흐름: 많이 간 길(어디서 → 어디로), 처음 들어온 화면, 마지막 화면, 많이 밟은 순서. 사람과 자동 손님을 합쳐 세고 수를 따로 알려 줌 */
    public Map<String, Object> flow(long now) {
        List<Row> all = recent(now);
        Map<String, Object> out = base(all, now);
        out.put("moves", top(all.stream().filter(r -> r.from() != null).map(r -> r.from() + " → " + r.page()).toList(), 15, "move"));
        Map<String, List<Row>> byVisit = all.stream().collect(Collectors.groupingBy(Row::visit, LinkedHashMap::new, Collectors.toList()));
        // 처음 들어온 화면은 방문마다 한 번만 셈: 그 방문의 첫 줄이고 앞 화면이 없을 때(서버를 켜기 전에 시작한 방문은 빼려고)
        out.put("entryPages", top(byVisit.values().stream().map(v -> v.get(0)).filter(r -> r.from() == null).map(Row::page).toList(), 5, "page"));
        out.put("lastPages", top(byVisit.values().stream().map(v -> v.get(v.size() - 1).page()).toList(), 5, "page"));
        out.put("paths", top(byVisit.values().stream().map(v -> v.stream().limit(8).map(Row::page).collect(Collectors.joining(" → "))).toList(), 8, "path"));
        return out;
    }

    private static Map<String, Object> base(List<Row> all, long now) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("note", "서버를 켠 뒤(최대 24시간) 모은 기록. 화면을 떠날 때 한 줄씩 남음. shopper는 자동 손님 프로그램이라 머문 시간이 사람과 다름");
        out.put("rows", all.size());
        out.put("browserRows", all.stream().filter(r -> r.who().equals("BROWSER")).count());
        out.put("shopperRows", all.stream().filter(r -> r.who().equals("SHOPPER")).count());
        out.put("visits", all.stream().map(Row::visit).distinct().count());
        out.put("sinceMinutes", all.isEmpty() ? 0 : (now - all.get(0).at()) / 60_000);
        return out;
    }

    private static List<Map<String, Object>> top(List<String> keys, int limit, String name) {
        return keys.stream().collect(Collectors.groupingBy(k -> k, LinkedHashMap::new, Collectors.counting())).entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed()).limit(limit)
                .map(e -> { Map<String, Object> m = new LinkedHashMap<>(); m.put(name, e.getKey()); m.put("count", e.getValue()); return m; }).toList();
    }
}
