package com.shoppingmall.stats;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

/** 화면 방문 기록: 모양이 안 맞는 값은 버리고, 머문 시간·이동 흐름을 센 수가 넣은 줄과 맞아야 함 */
class PageVisitsTest {

    static final String A = "aaaaaaaa-1111", B = "bbbbbbbb-2222";

    @Test
    void 모양이_안_맞으면_버리고_머문_시간은_30분에서_자름() {
        PageVisits v = new PageVisits();
        assertThat(v.add(A, "list", null, 1_000L, null, 0)).isTrue();
        assertThat(v.add("short", "list", null, 1_000L, null, 0)).isFalse();
        assertThat(v.add(A, "../etc", null, 1_000L, null, 0)).isFalse();
        assertThat(v.add(A, "list", "<script>", 1_000L, null, 0)).isFalse();
        assertThat(v.add(A, "list", null, -1L, null, 0)).isFalse();
        assertThat(v.add(A, "list", null, null, null, 0)).isFalse();
        assertThat(v.add(A, "product", "list", 99 * 60_000L, "SHOPPER", 0)).isTrue();
        Map<String, Object> d = v.dwell(1_000);
        assertThat(d.get("rows")).isEqualTo(2);
        assertThat(d.get("browserRows")).isEqualTo(1L);
        assertThat(d.get("shopperRows")).isEqualTo(1L);
        @SuppressWarnings("unchecked") List<Map<String, Object>> shopper = (List<Map<String, Object>>) d.get("shopper");
        assertThat(shopper.get(0).get("medianSeconds")).isEqualTo(1800.0);
    }

    @Test
    @SuppressWarnings("unchecked")
    void 머문_시간은_가운데값이_긴_순서이고_이동_흐름은_많은_순서() {
        PageVisits v = new PageVisits();
        v.add(A, "list", null, 4_000L, null, 0);
        v.add(A, "product", "list", 30_000L, null, 0);
        v.add(A, "cart", "product", 5_000L, null, 0);
        v.add(B, "list", null, 6_000L, null, 0);
        v.add(B, "product", "list", 50_000L, null, 0);
        List<Map<String, Object>> browser = (List<Map<String, Object>>) v.dwell(1_000).get("browser");
        assertThat(browser.stream().map(m -> m.get("page"))).containsExactly("product", "list", "cart");
        assertThat(browser.get(0)).containsEntry("visits", 2).containsEntry("medianSeconds", 40.0).containsEntry("averageSeconds", 40.0);
        Map<String, Object> f = v.flow(1_000);
        assertThat(f.get("visits")).isEqualTo(2L);
        assertThat(((List<Map<String, Object>>) f.get("moves")).get(0)).containsEntry("move", "list → product").containsEntry("count", 2L);
        assertThat(((List<Map<String, Object>>) f.get("entryPages")).get(0)).containsEntry("page", "list").containsEntry("count", 2L);
        assertThat(((List<Map<String, Object>>) f.get("lastPages")).stream().map(m -> m.get("page"))).containsExactlyInAnyOrder("cart", "product");
        assertThat(((List<Map<String, Object>>) f.get("paths")).stream().map(m -> m.get("path"))).contains("list → product → cart");
    }

    @Test
    void 하루가_지난_줄과_2만_줄을_넘는_줄은_버림() {
        PageVisits v = new PageVisits();
        v.add(A, "list", null, 1L, null, 0);
        v.add(A, "cart", "list", 1L, null, PageVisits.KEEP_MILLIS);
        assertThat(v.dwell(PageVisits.KEEP_MILLIS + 1).get("rows")).isEqualTo(1);
        for (int i = 0; i < PageVisits.MAX_ROWS + 5; i++) v.add(B, "list", null, 1L, null, PageVisits.KEEP_MILLIS + 2);
        assertThat(v.dwell(PageVisits.KEEP_MILLIS + 3).get("rows")).isEqualTo(PageVisits.MAX_ROWS);
    }

    @Test
    void 통계를_읽지_않아도_새_줄을_넣을_때_하루_지난_줄이_지워짐() {
        PageVisits v = new PageVisits();
        v.add(A, "list", null, 1L, null, 0);
        v.add(A, "cart", "list", 1L, null, 10);
        assertThat(v.size()).isEqualTo(2);
        v.add(B, "list", null, 1L, null, PageVisits.KEEP_MILLIS + 5);      // 첫 줄만 하루를 넘김
        assertThat(v.size()).isEqualTo(2);
    }

    @Test
    @SuppressWarnings("unchecked")
    void 가운데값은_짝수_개면_두_값의_평균이고_처음_화면은_방문마다_한_번만_셈() {
        PageVisits v = new PageVisits();
        v.add(A, "list", null, 0L, null, 0);
        v.add(A, "list", null, 60_000L, null, 0);        // 같은 방문이 앞 화면 없이 한 번 더 보냄
        v.add(B, "index", null, 3_000L, null, 0);
        v.add(B, "index", null, 9_000L, null, 0);
        v.add(B, "index", null, 5_000L, null, 0);
        List<Map<String, Object>> browser = (List<Map<String, Object>>) v.dwell(1).get("browser");
        assertThat(browser.get(0)).containsEntry("page", "list").containsEntry("medianSeconds", 30.0);
        assertThat(browser.get(1)).containsEntry("page", "index").containsEntry("medianSeconds", 5.0);
        List<Map<String, Object>> entry = (List<Map<String, Object>>) v.flow(1).get("entryPages");
        assertThat(entry).allSatisfy(m -> assertThat(m.get("count")).isEqualTo(1L));
    }
}
