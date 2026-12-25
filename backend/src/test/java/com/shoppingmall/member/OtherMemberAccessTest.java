package com.shoppingmall.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.*;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * 점검 5단계(2026-12-23): 손님 B가 손님 A의 주문·주문상품·환불·반품·배송지·장바구니·후기·문의·재입고 알림 번호를 넣어
 * 손님 API를 부르면 모두 403/404여야 함(남의 것을 보거나 바꾸지 못함). 바꾸는 API도 부르지만 시험이 끝나면 되돌림(@Transactional).
 * 경로에 번호가 있는 손님 API를 자동으로 모두 찾음. 상품·전시·본인인증 번호처럼 누구나 보는 번호만 있는 경로는 뺌.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class OtherMemberAccessTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired @Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping mapping;

    /** 누구나 쓰는 번호(상품·전시·본인인증)뿐인 경로는 남의 것이 아님 */
    static final Set<String> PUBLIC_VARS = Set.of("productId", "displayGroupId");

    /** SQL 결과의 첫 번호를 돌려준다. 결과가 없으면 null. */
    Long one(String sql, Object... args) {
        var l = jdbc.queryForList(sql, Long.class, args);
        return l.isEmpty() ? null : l.get(0);
    }

    /**
     * 손님 B(user05)가 손님 A의 주문·환불·반품·배송지 등 번호로 손님 API를 모두 불러도, 로그인 없이 불러도,
     * 남의 비회원 주문 번호로 불러도 보거나 바꾸지 못하는지(403/404/빈 목록) 검사한다.
     */
    @Test
    void 다른_손님의_번호로는_보지도_바꾸지도_못한다() throws Exception {
        long b = one("SELECT member_id FROM member_login WHERE login_identifier = 'user05'");
        // A: 환불과 반품이 모두 있는 주문을 가진 다른 손님(없으면 주문이 있는 다른 손님)
        Long order = one("SELECT o.order_id FROM orders o WHERE o.member_id IS NOT NULL AND o.member_id <> ? "
                + "AND EXISTS (SELECT 1 FROM refund r WHERE r.order_id = o.order_id) AND EXISTS (SELECT 1 FROM return_request rr WHERE rr.order_id = o.order_id) "
                + "ORDER BY o.order_id LIMIT 1", b);
        if (order == null) order = one("SELECT order_id FROM orders WHERE member_id IS NOT NULL AND member_id <> ? ORDER BY order_id LIMIT 1", b);
        long a = one("SELECT member_id FROM orders WHERE order_id = ?", order);
        Map<String, Long> ids = new HashMap<>();
        ids.put("orderId", order);
        ids.put("itemId", one("SELECT order_item_id FROM order_item WHERE order_id = ? ORDER BY order_item_id LIMIT 1", order));
        ids.put("orderItemId", ids.get("itemId"));
        ids.put("refundId", one("SELECT refund_id FROM refund WHERE order_id = ? LIMIT 1", order));
        ids.put("id", one("SELECT return_request_id FROM return_request WHERE order_id = ? LIMIT 1", order));   // /orders/{orderId}/returns/{id}
        ids.put("addressId", one("SELECT member_address_id FROM member_address WHERE member_id <> ? ORDER BY member_id = ? DESC LIMIT 1", b, a));
        ids.put("cartItemId", one("SELECT ci.cart_item_id FROM cart_item ci JOIN cart c USING (cart_id) WHERE c.member_id IS NOT NULL AND c.member_id <> ? LIMIT 1", b));
        ids.put("reviewId", one("SELECT product_review_id FROM product_review WHERE member_id <> ? LIMIT 1", b));
        ids.put("inquiryId", one("SELECT product_inquiry_id FROM product_inquiry WHERE member_id <> ? LIMIT 1", b));
        ids.put("alertId", one("SELECT restock_alert_id FROM restock_alert WHERE member_id <> ? AND canceled_at IS NULL LIMIT 1", b));

        var s = new MockHttpSession();
        var r = mvc.perform(post("/api/auth/login").session(s).contentType(MediaType.APPLICATION_JSON)
                .content("{\"loginId\":\"user05\",\"password\":\"Test12345!\"}")).andExpect(status().isOk());
        if (r.andReturn().getRequest().getSession(false) instanceof MockHttpSession now) s = now;

        List<String> leaks = new ArrayList<>(), noData = new ArrayList<>();
        int[] checked = {0};
        probe(s, ids, false, leaks, noData, checked);
        // 로그인 없이 같은 번호로
        probe(new MockHttpSession(), ids, true, leaks, new ArrayList<>(), checked);
        // 비회원 주문 번호로(로그인한 손님 B가 남의 비회원 주문을 부름)
        Long guest = one("SELECT o.order_id FROM orders o JOIN guest_order g USING (order_id) WHERE o.member_id IS NULL ORDER BY o.order_id LIMIT 1");
        if (guest != null) {
            Map<String, Long> g = new HashMap<>(ids);
            g.put("orderId", guest);
            g.put("itemId", one("SELECT order_item_id FROM order_item WHERE order_id = ? ORDER BY order_item_id LIMIT 1", guest));
            g.put("orderItemId", g.get("itemId"));
            g.put("refundId", one("SELECT refund_id FROM refund WHERE order_id = ? LIMIT 1", guest));
            g.put("id", one("SELECT return_request_id FROM return_request WHERE order_id = ? LIMIT 1", guest));
            probe(s, g, false, leaks, new ArrayList<>(), checked);
        }
        System.out.println("남의 번호 점검: " + checked[0] + "번, 손님 A=" + a + " 주문=" + order + ", 자료가 없어 못 본 것 " + noData);
        assertThat(leaks).isEmpty();
        assertThat(checked[0]).isGreaterThan(50);
    }

    /** 경로에 번호가 있는 손님 API를 모두 찾아 ids의 번호로 부름. 403·404(로그인 없으면 401도)·빈 목록이 아니면 leaks에 넣음 */
    void probe(MockHttpSession s, Map<String, Long> ids, boolean anonymous, List<String> leaks, List<String> noData, int[] checked) throws Exception {
        for (var e : mapping.getHandlerMethods().entrySet()) {
            var info = e.getKey();
            HandlerMethod h = e.getValue();
            if (info.getPathPatternsCondition() == null) continue;
            for (String p : info.getPathPatternsCondition().getPatternValues()) {
                if (!p.startsWith("/api/") || p.startsWith("/api/admin") || !p.contains("{")) continue;
                var vars = new ArrayList<String>();
                var m = java.util.regex.Pattern.compile("\\{([^}]+)}").matcher(p);
                while (m.find()) vars.add(m.group(1));
                if (PUBLIC_VARS.containsAll(vars) || p.startsWith("/api/verifications")) continue;
                if (Arrays.stream(h.getMethodParameters()).anyMatch(x -> MultipartFile.class.isAssignableFrom(x.getParameterType()))) continue;
                String path = p;
                boolean missing = false;
                for (String v : vars) {
                    Long id = ids.get(v);
                    if (id == null) { missing = true; break; }
                    path = path.replace("{" + v + "}", String.valueOf(id));
                }
                var methods = info.getMethodsCondition().getMethods();
                for (var method : methods.isEmpty() ? Set.of(org.springframework.web.bind.annotation.RequestMethod.GET) : methods) {
                    String name = method + " " + p;
                    if (missing) { noData.add(name); continue; }
                    var req = MockMvcRequestBuilders.request(HttpMethod.valueOf(method.name()), path).session(s);
                    if (method != org.springframework.web.bind.annotation.RequestMethod.GET) {
                        // 입력 검사를 통과하는 값으로 채워, '내 것인지' 검사까지 가게 함(빈 몸이면 400에서 멈춰 소유 검사를 못 봄)
                        String body = "{\"quantity\":1,\"rating\":5,\"content\":\"남의 번호 점검용 글입니다\",\"secret\":false}";
                        for (var x : h.getMethodParameters())
                            if (x.hasParameterAnnotation(RequestBody.class) && (Collection.class.isAssignableFrom(x.getParameterType()) || x.getParameterType().isArray())) body = "[]";
                        req.contentType(MediaType.APPLICATION_JSON).content(body);
                    }
                    var res = mvc.perform(req).andReturn().getResponse();
                    checked[0]++;
                    boolean emptyList = res.getStatus() == 200 && res.getContentAsString().trim().equals("[]");   // 내 것만 거르는 목록(남의 주문이면 빈 목록)
                    if (res.getStatus() != 403 && res.getStatus() != 404 && !(anonymous && res.getStatus() == 401) && !emptyList)
                        leaks.add(name + " → " + res.getStatus() + " " + res.getContentAsString().replaceAll("\\s+", " ").substring(0, Math.min(160, res.getContentAsString().length())));
                }
            }
        }
    }
}
