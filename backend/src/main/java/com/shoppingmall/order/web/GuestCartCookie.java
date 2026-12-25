package com.shoppingmall.order.web;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 비회원 장바구니 쿠키. 값은 무작위 32바이트이고 DB에는 해시만 저장한다(cart.guest_token_hash).
 * 쿠키 수명은 길게 두고, 언제 지울지는 DB의 만료일시(주문정책 보관 일수)가 정한다.
 */
public final class GuestCartCookie {

    public static final String NAME = "GUEST_CART";
    private static final SecureRandom RANDOM = new SecureRandom();

    /** 쿠키 도구만 모은 클래스라 객체를 만들지 못하게 막음 */
    private GuestCartCookie() {
    }

    /** 요청의 비회원 장바구니 쿠키 값을 읽음. 없거나 모양(43자 URL용 Base64)이 틀리면 null */
    public static String read(HttpServletRequest req) {
        if (req.getCookies() == null) return null;
        return Arrays.stream(req.getCookies()).filter(c -> NAME.equals(c.getName())).map(c -> c.getValue())
                .filter(v -> v != null && v.matches("^[A-Za-z0-9_-]{43}$")).findFirst().orElse(null);
    }

    /** 있으면 그 값, 없으면 새로 만들어 응답에 심는다 */
    public static String readOrCreate(HttpServletRequest req, HttpServletResponse res) {
        String v = read(req);
        if (v != null) return v;
        byte[] b = new byte[32];
        RANDOM.nextBytes(b);
        v = Base64.getUrlEncoder().withoutPadding().encodeToString(b);
        set(res, v, Duration.ofDays(365));
        return v;
    }

    /** 비회원 장바구니 쿠키를 지움(빈 값, 수명 0) */
    public static void clear(HttpServletResponse res) {
        set(res, "", Duration.ZERO);
    }

    /** 비회원 장바구니 쿠키를 응답에 심음(HttpOnly, SameSite=Lax, 경로 /) */
    private static void set(HttpServletResponse res, String value, Duration maxAge) {
        res.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(NAME, value).httpOnly(true).sameSite("Lax").path("/")
                .maxAge(maxAge).build().toString());
    }
}
