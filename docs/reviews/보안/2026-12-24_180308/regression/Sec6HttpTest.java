package com.shoppingmall.sec6;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

/**
 * 6차: 진짜 Tomcat에 HTTP로 요청해 쿠키 속성·오류 화면·TRACE를 확인(개발 설정 기준, 임시 복사본 전용).
 * 운영(prod)의 Secure 쿠키·HTTPS는 배포 환경이 없어 여기서 확인하지 못함.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class Sec6HttpTest {

    @LocalServerPort int port;
    final HttpClient http = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();

    HttpResponse<String> send(String method, String path, String json) throws Exception {
        var b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).header("Origin", "http://localhost:" + port);
        b = json == null ? b.method(method, HttpRequest.BodyPublishers.noBody())
                : b.header("Content-Type", "application/json").method(method, HttpRequest.BodyPublishers.ofString(json));
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void 방어_세션_쿠키는_HttpOnly_SameSite_Lax이고_주소에_세션번호를_넣지_않는다() throws Exception {
        var r = send("POST", "/api/auth/login", "{\"loginId\":\"user05\",\"password\":\"Test12345!\"}");
        assertThat(r.statusCode()).isEqualTo(200);
        String c = r.headers().allValues("Set-Cookie").stream().filter(v -> v.startsWith("JSESSIONID=")).findFirst().orElseThrow();
        System.out.println("[6차] Set-Cookie(개발 설정) " + c.replaceAll("JSESSIONID=[^;]+", "JSESSIONID=…"));
        assertThat(c).contains("HttpOnly").containsIgnoringCase("SameSite=Lax").contains("Path=/");
        assertThat(c).doesNotContain("Secure");   // 개발 설정. 운영은 application-prod.yml secure: true(설정 파일로만 확인)
        assertThat(send("GET", "/api/members/me", null).statusCode()).isEqualTo(200);
        var page = send("GET", "/shop/index.html", null);
        assertThat(page.body()).doesNotContainIgnoringCase("jsessionid");
        send("POST", "/api/auth/logout", "{}");
        assertThat(send("GET", "/api/members/me", null).statusCode()).isEqualTo(401);
    }

    @Test
    void 방어_오류_화면에_스택과_예외_이름이_나오지_않고_TRACE는_막혀_있다() throws Exception {
        for (String p : List.of("/api/nothing-here", "/api/members/me/orders/abc", "/api/orders/quote")) {
            var r = send(p.endsWith("quote") ? "PUT" : "GET", p, null);
            assertThat(r.statusCode()).as(p).isBetween(400, 499);
            assertThat(r.body()).as(p).doesNotContain("trace").doesNotContain("Exception").doesNotContain("at org.").doesNotContain("at com.");
        }
        assertThat(send("TRACE", "/", null).statusCode()).isEqualTo(405);
        var any = send("GET", "/api/categories", null);
        assertThat(any.headers().firstValue("X-Powered-By")).isEmpty();
        System.out.println("[6차] Server 머리글=" + any.headers().firstValue("Server").orElse("(없음)")
                + " HSTS=" + any.headers().firstValue("Strict-Transport-Security").orElse("(없음)")
                + " Permissions-Policy=" + any.headers().firstValue("Permissions-Policy").orElse("(없음)"));
        assertThat(send("GET", "/actuator/env", null).statusCode()).isEqualTo(404);
    }
}
