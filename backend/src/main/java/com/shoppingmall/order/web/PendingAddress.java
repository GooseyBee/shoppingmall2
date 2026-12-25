package com.shoppingmall.order.web;

import java.util.HashMap;
import java.util.Map;

import com.shoppingmall.order.service.OrderService.Recipient;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

/**
 * 결제 뒤 배송지 변경의 새 주소를 결제가 끝날 때까지 서버 세션에만 둠(결제 조건 273: DB에 넣지 않음).
 * 키 = 추가배송비 결제의 결제요청키. 승인 요청이 오면 꺼내고 지움. 세션이 끝나면 함께 사라짐
 */
public final class PendingAddress {

    private static final String ATTR = "pendingAddress";

    /** 모든 기능이 static이라 객체를 만들지 못하게 막아 둔 생성자. */
    private PendingAddress() {
    }

    /** 결제요청키를 열쇠로 새 배송지를 세션에 넣어 둔다(세션이 없으면 새로 만듦). */
    @SuppressWarnings("unchecked")
    public static synchronized void put(HttpServletRequest req, String requestKey, Recipient rc) {
        HttpSession s = req.getSession(true);
        var map = (Map<String, Recipient>) s.getAttribute(ATTR);
        if (map == null) map = new HashMap<>();
        map.put(requestKey, rc);
        s.setAttribute(ATTR, map);
    }

    /** 결제요청키로 세션에 넣어 둔 새 배송지를 꺼내고 지운다. 없으면 null을 돌려준다. */
    @SuppressWarnings("unchecked")
    public static synchronized Recipient take(HttpServletRequest req, String requestKey) {
        HttpSession s = req.getSession(false);
        if (s == null || requestKey == null) return null;
        var map = (Map<String, Recipient>) s.getAttribute(ATTR);
        if (map == null) return null;
        Recipient rc = map.remove(requestKey);
        s.setAttribute(ATTR, map);
        return rc;
    }
}
