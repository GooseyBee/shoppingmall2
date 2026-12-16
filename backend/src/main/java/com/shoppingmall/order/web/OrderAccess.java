package com.shoppingmall.order.web;

import java.util.HashSet;
import java.util.Set;

import org.springframework.stereotype.Component;

import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.common.web.LoginSession;
import com.shoppingmall.order.service.OrderService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;

/**
 * 이 요청이 그 주문을 다룰 수 있는지: 회원은 자기 주문, 비회원은 이 브라우저에서 주문했거나 조회에 성공한 주문.
 * 주문·결제 컨트롤러가 함께 쓴다.
 */
@Component
@RequiredArgsConstructor
public class OrderAccess {

    /** 비회원이 이 브라우저에서 주문했거나 조회에 성공한 주문번호들 */
    private static final String GUEST_ORDER_IDS = "GUEST_ORDER_IDS";

    private final OrderService orders;

    public void check(HttpServletRequest req, long orderId) {
        Long memberId = LoginSession.memberIdOrNull(req);
        if (memberId != null) orders.memberOrder(memberId, orderId);   // 내 주문인지 확인(아니면 404)
        else if (!guestAllowed(req, orderId) || orders.personalDataRemoved(orderId)) throw ApiException.notFound("ORDER_NOT_FOUND", "주문을 찾을 수 없습니다");
    }

    @SuppressWarnings("unchecked")
    public static void allowGuest(HttpServletRequest req, long orderId) {
        HttpSession s = req.getSession(true);
        Set<Long> ids = (Set<Long>) s.getAttribute(GUEST_ORDER_IDS);
        if (ids == null) ids = new HashSet<>();
        ids.add(orderId);
        s.setAttribute(GUEST_ORDER_IDS, ids);
    }

    @SuppressWarnings("unchecked")
    private static boolean guestAllowed(HttpServletRequest req, long orderId) {
        HttpSession s = req.getSession(false);
        Set<Long> ids = s == null ? null : (Set<Long>) s.getAttribute(GUEST_ORDER_IDS);
        return ids != null && ids.contains(orderId);
    }
}
