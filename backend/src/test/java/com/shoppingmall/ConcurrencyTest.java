package com.shoppingmall;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.IntFunction;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;
import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.delivery.service.DeliveryIssueService;
import com.shoppingmall.delivery.service.DeliveryService;
import com.shoppingmall.delivery.service.DeliveryService.Line;
import com.shoppingmall.payment.FakeGateway;
import com.shoppingmall.payment.gateway.GatewayResponse;
import com.shoppingmall.point.PointService;

/**
 * 동시에 누르기 시험(6단계 1, 2026-12-23). 여러 스레드가 같은 순간에 요청을 보내고, 한 번만 일어나야 할 일이 한 번만 일어났는지 본다.
 * 다른 시험처럼 트랜잭션으로 되돌리면 서로의 잠금을 볼 수 없으므로 실제로 커밋한다. 그래서 개발 DB가 아니라
 * 이 시험 전용 DB(shoppingmall_concurrency, Flyway가 같은 표·예시 데이터로 만듦)를 쓴다. 만들기: db/setup_users.sh shoppingmall_concurrency
 */
@SpringBootTest(properties = {"DB_NAME=shoppingmall_concurrency", "spring.datasource.hikari.maximum-pool-size=12"})   // 8개가 동시에 연결을 잡게
@AutoConfigureMockMvc
class ConcurrencyTest {

    /** 가짜 대행사를 여러 스레드가 함께 불러도 안 깨지게(목록·맵이 스레드 안전하지 않음) */
    static class SyncGateway extends FakeGateway {
        /** 부모의 결제 승인을 한 번에 한 스레드만 부르게 함 */
        @Override public synchronized GatewayResponse confirm(String k, String o, int a) { return super.confirm(k, o, a); }
        /** 부모의 결제 취소를 한 번에 한 스레드만 부르게 함 */
        @Override public synchronized GatewayResponse cancel(String k, String r, Integer a, String i, RefundAccount acc) { return super.cancel(k, r, a, i, acc); }
        /** 부모의 결제 조회를 한 번에 한 스레드만 부르게 함 */
        @Override public synchronized GatewayResponse lookup(String k) { return super.lookup(k); }
    }

    /** 시험 동안 진짜 결제대행사 대신 스레드 안전한 가짜(SyncGateway)를 쓰게 하는 설정 */
    @TestConfiguration
    static class Config {
        /** 스레드 안전한 가짜 결제대행사를 만들어 진짜 대신 쓰도록 우선(@Primary) 등록함 */
        @Bean @Primary FakeGateway fakeGateway() { return new SyncGateway(); }
    }

    static final int N = 8;
    static final long CJ = 1, WORKER = 3L;

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired FakeGateway toss;
    @Autowired PointService points;
    @Autowired DeliveryService delivery;
    @Autowired DeliveryIssueService issues;
    @Autowired com.shoppingmall.common.JobSteps steps;
    @Autowired com.shoppingmall.order.service.OrderJobs orderJobs;
    final LocalDateTime now = LocalDateTime.now().withNano(0);

    /** 시험마다 가짜 결제대행사를 처음 상태로 되돌리고, 지금 DB가 동시 시험 전용 DB인지 확인함 */
    @BeforeEach
    void setUp() {
        synchronized (toss) { toss.reset(); }
        assertThat(jdbc.queryForObject("SELECT DATABASE()", String.class)).isEqualTo("shoppingmall_concurrency");   // 개발 DB를 건드리지 않음
    }

    // ───────── 돕는 것 ─────────

    /** 손님 user05로 로그인하고 (로그인 뒤 바뀐) 세션을 돌려줌 */
    MockHttpSession login() throws Exception {
        var s = new MockHttpSession();
        var res = mvc.perform(post("/api/auth/login").session(s).contentType(MediaType.APPLICATION_JSON)
                .content("{\"loginId\":\"user05\",\"password\":\"Test12345!\"}")).andExpect(status().isOk()).andReturn();
        var fresh = (MockHttpSession) res.getRequest().getSession(false);   // 로그인하면 세션이 바뀜
        return fresh != null ? fresh : s;
    }

    /** 요청 결과의 HTTP 상태와 응답 본문을 담는 기록 */
    record Res(int status, String body) {}

    /** 주어진 세션으로 요청을 보내고(JSON이 있으면 본문에 담음) 상태와 본문을 돌려줌 */
    Res call(MockHttpSession s, MockHttpServletRequestBuilder b, String json) throws Exception {
        if (json != null) b.contentType(MediaType.APPLICATION_JSON).content(json);
        var r = mvc.perform(b.session(s)).andReturn().getResponse();
        return new Res(r.getStatus(), r.getContentAsString());
    }

    /** n개 일을 같은 순간에 시작해 결과를 모음 */
    <T> List<T> together(int n, IntFunction<Callable<T>> work) throws Exception {
        var pool = Executors.newFixedThreadPool(n);
        var start = new CountDownLatch(1);
        List<Future<T>> fs = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Callable<T> c = work.apply(i);
            fs.add(pool.submit(() -> { start.await(); return c.call(); }));
        }
        start.countDown();
        List<T> out = new ArrayList<>();
        for (var f : fs) out.add(f.get(60, TimeUnit.SECONDS));
        pool.shutdown();
        return out;
    }

    static int seq;

    /** 주어진 재고로 판매 중인 30,000원짜리 시험 상품과 단품을 만들고 단품 번호를 돌려줌 */
    long variant(int stock) {
        jdbc.update("INSERT INTO product (product_code, product_name, sale_status_code, sale_start_at, notice_type_code, manufacture_company_name, manufacture_country_code, washing_method_content, manufacture_year_month) VALUES (?,?, 'ON_SALE', ?, 'CLOTHING', '시험제조사', 'KR', '손세탁', '202601')",
                "ZC" + (++seq) + System.nanoTime() % 1_000_000, "동시시험" + seq, now.minusDays(1));
        long pid = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        jdbc.update("INSERT INTO product_price_history (product_id, price_start_at, normal_price, discount_method_code) VALUES (?,?,30000,'NONE')", pid, now.minusDays(1));
        jdbc.update("INSERT INTO product_variant (product_id, color_code, size_code, product_variant_code, stock_quantity) VALUES (?, 'BK', 'M', ?, ?)", pid, "ZCV" + pid, stock);
        return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    /** 주문 요청 JSON 글을 만들어 돌려줌(주문 요청 키·단품·수량, 적립금을 쓰면 사용 금액도 담음) */
    static String orderJson(String key, long variantId, int qty, int usedPoint) {
        return "{\"orderRequestKey\":\"" + key + "\",\"orderChannel\":\"PC\",\"orderSource\":\"DIRECT\",\"paymentMethod\":\"CARD\",\"items\":[{\"productVariantId\":"
                + variantId + ",\"quantity\":" + qty + "}],\"recipient\":{\"name\":\"받는분\",\"mobilePhone\":\"01012345678\",\"postalCode\":\"04524\",\"baseAddress\":\"서울 중구 세종대로 1\"}"
                + (usedPoint > 0 ? ",\"usedPointAmount\":" + usedPoint : "") + "}";
    }

    /** 그 세션으로 단품 하나를 주문하고(201이어야 함) 주문 번호를 돌려줌 */
    long order(MockHttpSession s, long variantId) throws Exception {
        var r = call(s, post("/api/orders"), orderJson(UUID.randomUUID().toString(), variantId, 1, 0));
        assertThat(r.status()).as(r.body()).isEqualTo(201);
        return ((Number) JsonPath.read(r.body(), "$.orderId")).longValue();
    }

    /** 주문하고 카드 결제 승인까지 마친 주문 번호를 돌려줌 */
    long paidOrder(MockHttpSession s, long variantId) throws Exception {
        long orderId = order(s, variantId);
        var st = call(s, post("/api/orders/" + orderId + "/payments"), "{\"paymentMethod\":\"CARD\"}");
        var c = call(s, post("/api/payments/confirm"), "{\"paymentKey\":\"pk_" + UUID.randomUUID() + "\",\"orderId\":\"" + JsonPath.read(st.body(), "$.paymentRequestKey")
                + "\",\"amount\":" + JsonPath.read(st.body(), "$.amount") + "}");
        assertThat(c.status()).as(c.body()).isEqualTo(200);
        return orderId;
    }

    /** 단품의 {재고, 잡아 둔 개수, 묶인 개수}를 돌려줌 */
    int[] stock(long v) {
        var m = jdbc.queryForMap("SELECT stock_quantity, reserved_quantity, held_quantity FROM product_variant WHERE product_variant_id = ?", v);
        return new int[] {((Number) m.get("stock_quantity")).intValue(), ((Number) m.get("reserved_quantity")).intValue(), ((Number) m.get("held_quantity")).intValue()};
    }

    /** 시험 손님 user05의 회원 번호를 돌려줌 */
    long memberId() {
        return jdbc.queryForObject("SELECT member_id FROM member_login WHERE login_method_code = 'ID' AND login_identifier = 'user05'", Long.class);
    }

    /** 결과 목록에서 주어진 HTTP 상태인 것이 몇 개인지 셈 */
    static long count(List<Res> rs, int status) {
        return rs.stream().filter(r -> r.status() == status).count();
    }

    // ───────── 시험 ─────────

    /** (RUN_AGENT_LAB=true일 때만) 재고 10개에 주문 1000건을 동시에 보내면 10건만 되고 990건은 409여야 함. 처리량·응답 시간도 찍음 */
    @Test
    @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named="RUN_AGENT_LAB",matches="true")
    void limitedDrop() throws Exception {
        long v=variant(10);
        var sessions=new ArrayList<MockHttpSession>();
        for(int i=0;i<N;i++) sessions.add(login());
        var active=new java.util.concurrent.atomic.AtomicInteger();
        var peak=new java.util.concurrent.atomic.AtomicInteger();
        var latencies=new long[1000];
        long began=System.nanoTime();
        try (var pool=Executors.newFixedThreadPool(N)) {
            var jobs=new ArrayList<Future<Res>>();
            for (int i=0;i<latencies.length;i++) {
                int index=i;
                String key=UUID.nameUUIDFromBytes(("lab-"+v+"-"+i).getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
                jobs.add(pool.submit(() -> {
                    long start=System.nanoTime();
                    peak.accumulateAndGet(active.incrementAndGet(),Math::max);
                    try { return call(sessions.get(index%N),post("/api/orders"),orderJson(key,v,1,0)); }
                    finally {
                        active.decrementAndGet();
                        latencies[index]=(System.nanoTime()-start)/1000;
                    }
                }));
            }
            var results=new ArrayList<Res>();
            for(var job:jobs) results.add(job.get(120,TimeUnit.SECONDS));
            long elapsed=System.nanoTime()-began;
            Arrays.sort(latencies);
            System.out.printf("MockMvc requests=%d peak=%d tps=%.1f p95us=%d p99us=%d%n",
                    results.size(),peak.get(),1e9*results.size()/elapsed,latencies[949],latencies[989]);
            assertThat(count(results,201)).isEqualTo(10);
            assertThat(count(results,409)).isEqualTo(990);
            assertThat(stock(v)).containsExactly(10,10,0);
        }
    }

    /** 마지막 1개를 여러 명이 동시에 주문하면 한 명만 되고 나머지는 409, 잡아 둔 개수는 1을 넘지 않아야 함 */
    @Test
    void 마지막_1개를_여럿이_동시에_주문하면_한_명만_된다() throws Exception {
        long v = variant(1);
        List<MockHttpSession> ss = new ArrayList<>();
        for (int i = 0; i < N; i++) ss.add(login());
        var rs = together(N, i -> () -> call(ss.get(i), post("/api/orders"), orderJson(UUID.randomUUID().toString(), v, 1, 0)));
        assertThat(count(rs, 201)).as(rs.toString()).isEqualTo(1);
        assertThat(count(rs, 409)).isEqualTo(N - 1);
        assertThat(stock(v)).containsExactly(1, 1, 0);   // 잡아 둔 것 1개, 넘치지 않음
    }

    /** 같은 주문 요청 키로 주문하기를 동시에 여러 번 눌러도 서버 오류 없이 주문은 하나만 생겨야 함 */
    @Test
    void 주문하기를_여러번_눌러도_주문은_하나() throws Exception {
        long v = variant(10);
        var s = login();
        String key = UUID.randomUUID().toString();
        var rs = together(N, i -> () -> call(s, post("/api/orders"), orderJson(key, v, 1, 0)));
        assertThat(rs.stream().allMatch(r -> r.status() < 500)).as(rs.toString()).isTrue();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM orders WHERE order_request_key = ?", Integer.class, key)).isEqualTo(1);
        assertThat(stock(v)[1]).isEqualTo(1);
    }

    /** 같은 결제를 동시에 여러 번 승인해도 대행사 승인 호출은 한 번, 결제 완료도 하나여야 함 */
    @Test
    void 같은_결제를_동시에_여러번_승인해도_대행사_승인은_한번() throws Exception {
        long v = variant(10);
        var s = login();
        long orderId = order(s, v);
        var st = call(s, post("/api/orders/" + orderId + "/payments"), "{\"paymentMethod\":\"CARD\"}");
        String body = "{\"paymentKey\":\"pk_" + UUID.randomUUID() + "\",\"orderId\":\"" + JsonPath.read(st.body(), "$.paymentRequestKey")
                + "\",\"amount\":" + JsonPath.read(st.body(), "$.amount") + "}";
        var rs = together(N, i -> () -> call(s, post("/api/payments/confirm"), body));
        assertThat(rs.stream().allMatch(r -> r.status() < 500)).as(rs.toString()).isTrue();
        assertThat(rs.stream().anyMatch(r -> r.status() == 200)).isTrue();
        long confirms;
        synchronized (toss) { confirms = toss.calls.stream().filter(c -> c.startsWith("confirm")).count(); }
        assertThat(confirms).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payment p JOIN payment_collection pc ON pc.payment_collection_id = p.payment_collection_id "
                + "WHERE pc.order_id = ? AND p.payment_status_code = 'PAID'", Integer.class, orderId)).isEqualTo(1);
    }

    /** 결제한 주문을 동시에 여러 번 취소해도 취소는 한 번만 되고 환불·대행사 취소도 한 번, 잡아 둔 재고도 한 번만 풀려야 함 */
    @Test
    void 결제한_주문을_동시에_여러번_취소해도_환불은_한번() throws Exception {
        long v = variant(10);
        var s = login();
        long orderId = paidOrder(s, v);
        var rs = together(N, i -> () -> call(s, post("/api/orders/" + orderId + "/cancel"), "{\"reasonCode\":\"CHANGE_OF_MIND\"}"));
        assertThat(rs.stream().allMatch(r -> r.status() < 500)).as(rs.toString()).isTrue();
        assertThat(count(rs, 200)).as(rs.toString()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM refund WHERE order_id = ?", Integer.class, orderId)).isEqualTo(1);
        long cancels;
        synchronized (toss) { cancels = toss.calls.stream().filter(c -> c.startsWith("cancel")).count(); }
        assertThat(cancels).isEqualTo(1);
        assertThat(stock(v)).containsExactly(10, 0, 0);   // 잡아 둔 개수를 한 번만 풂
    }

    /** 적립금 잔액 전부를 두 주문에 동시에 쓰면 하나만 되고, 잔액은 0 아래로 안 가며 잔액이 기록 합과 같아야 함 */
    @Test
    void 적립금을_두_주문에_동시에_다_쓰면_하나만_되고_잔액은_0_아래로_안_감() throws Exception {
        long v = variant(10);
        long mid = memberId();
        int have = points.balance(mid);
        // 잔액을 꼭 20,000원으로 맞춤. 전에는 모자랄 때만 채워서, 시험을 여러 번 돌려 잔액이 60,000원을 넘으면 두 주문이 모두 정당하게 되어 실패했음(2026-12-23)
        if (have != 20000) points.adjust(mid, 20000 - have, "동시 시험용", WORKER);
        int bal = points.balance(mid);
        List<MockHttpSession> ss = List.of(login(), login());
        // 30,000원 상품에 잔액 전부(최대 30,000원까지)를 두 주문이 동시에 씀
        int use = Math.min(bal, 30000);
        var rs = together(2, i -> () -> call(ss.get(i), post("/api/orders"), orderJson(UUID.randomUUID().toString(), v, 1, use)));
        assertThat(count(rs, 201)).as(rs.toString()).isEqualTo(1);
        assertThat(points.balance(mid)).isEqualTo(bal - use).isGreaterThanOrEqualTo(0);
        assertThat(jdbc.queryForObject("SELECT COALESCE(SUM(point_change_amount),0) FROM point_history WHERE member_id = ?", Integer.class, mid))
                .isEqualTo(points.balance(mid));   // 잔액 = 기록 합
    }

    /** 되돌아온 송장을 관리자 여럿이 동시에 다시 보내도 재발송은 한 번만 되고 창고 재고도 한 번만 빠져야 함 */
    @Test
    void 관리자_둘이_되돌아온_송장을_동시에_다시_보내도_한_번만() throws Exception {
        long v = variant(10);
        var s = login();
        long orderId = paidOrder(s, v);
        long it = jdbc.queryForObject("SELECT order_item_id FROM order_item WHERE order_id = ?", Long.class, orderId);
        long d = delivery.print(orderId, CJ, String.valueOf(800_000_000_000L + System.nanoTime() % 99_999_999_999L), List.of(new Line(it, 1)), WORKER);
        delivery.handOver(d, WORKER);
        issues.returned(d, null, WORKER);   // 손님 탓 문제 없이 되돌아옴(왕복 배송비 없음)
        var rs = together(N, i -> () -> {
            try {
                return "OK " + issues.resend(d, CJ, String.valueOf(700_000_000_000L + i * 1_000_003L + System.nanoTime() % 1_000_000), WORKER);
            } catch (ApiException e) {
                return e.getCode();
            }
        });
        assertThat(rs.stream().filter(r -> r.startsWith("OK")).count()).as(rs.toString()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM delivery WHERE origin_delivery_id = ?", Integer.class, d)).isEqualTo(1);
        assertThat(stock(v)[0]).isEqualTo(9);   // 창고에서 한 번만 뺌
    }

    /** 같은 번호로 인증번호를 8번 동시에 요청하면 5번만 보내고 나머지는 429여야 함 */
    @Test
    void 인증번호를_8번_동시에_요청해도_5번만_보냄() throws Exception {
        String phone = "0108" + String.format("%07d", (int) (Math.random() * 10_000_000));
        var rs = together(N, i -> () -> call(new MockHttpSession(), post("/api/verifications"), "{\"purpose\":\"JOIN\",\"mobilePhone\":\"" + phone + "\"}"));
        assertThat(rs.stream().filter(r -> r.status() == 201).count()).isEqualTo(5);
        assertThat(rs.stream().filter(r -> r.status() == 429).count()).isEqualTo(N - 5);
    }

    // ───────── 저절로 도는 일의 평소 길(트랜잭션 밖, 6단계 3) ─────────
    // 다른 시험은 한 트랜잭션 안에서 불러 저장점 길만 봄. 여기는 커밋하는 DB라 한 건마다 새 트랜잭션인 평소 길을 봄

    /** 트랜잭션 밖에서 여러 건을 돌릴 때 한 건이 실패해도 그 건만 되돌아가고 나머지는 커밋되어야 함 */
    @Test
    void 트랜잭션_밖에서_한_건이_실패해도_나머지는_커밋된다() {
        long[] v = {variant(10), variant(10), variant(10)};
        int done = steps.each("시험", List.of(0, 1, 2), i -> {
            jdbc.update("UPDATE product_variant SET stock_quantity = 99 WHERE product_variant_id = ?", v[i]);
            if (i == 1) throw new IllegalStateException("일부러 실패");
            return true;
        });
        assertThat(done).isEqualTo(2);
        assertThat(stock(v[0])[0]).isEqualTo(99);
        assertThat(stock(v[1])[0]).isEqualTo(10);   // 실패한 건은 되돌아감
        assertThat(stock(v[2])[0]).isEqualTo(99);
    }

    /** 결제기한이 지난 주문은 자동 작업이 돌면 취소되고 잡아 둔 재고가 풀려야 함 */
    @Test
    void 결제기한이_지난_주문은_일이_돌면_취소되고_재고가_풀린다() throws Exception {
        long v = variant(10);
        long orderId = order(login(), v);
        assertThat(stock(v)[1]).isEqualTo(1);
        jdbc.update("UPDATE orders SET ordered_at = ?, payment_expires_at = ? WHERE order_id = ?", LocalDateTime.now().minusHours(1), LocalDateTime.now().minusMinutes(1), orderId);   // 기한 > 주문일시
        assertThat(orderJobs.cancelExpiredOrders()).isGreaterThanOrEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT order_item_status_code FROM order_item WHERE order_id = ?", String.class, orderId)).isEqualTo("CANCELED");
        assertThat(stock(v)[1]).isZero();
    }
}
