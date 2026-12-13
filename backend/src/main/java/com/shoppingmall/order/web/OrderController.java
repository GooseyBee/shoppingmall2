package com.shoppingmall.order.web;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.common.web.LoginSession;
import com.shoppingmall.order.service.OrderService;
import com.shoppingmall.order.service.OrderService.Candidate;
import com.shoppingmall.order.service.OrderService.OrderView;
import com.shoppingmall.order.service.OrderService.PlaceRequest;
import com.shoppingmall.order.service.OrderService.Placed;
import com.shoppingmall.order.service.OrderService.Summary;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;

/** 주문하기·조회·입금 전 취소·비회원 주문 가져오기 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class OrderController {

    /** 비회원이 이 브라우저에서 주문했거나 조회에 성공한 주문번호들(그 주문만 취소할 수 있게) */
    private static final String GUEST_ORDER_IDS = "GUEST_ORDER_IDS";

    private final OrderService orders;

    public record CancelRequest(String reasonCode, String reasonContent) {
    }

    public record GuestPasswordRequest(String orderNumber, String password) {
    }

    @PostMapping("/orders")
    @ResponseStatus(HttpStatus.CREATED)
    public Placed place(@RequestBody PlaceRequest r, HttpServletRequest req) {
        Long memberId = LoginSession.memberIdOrNull(req);
        Placed p = orders.place(memberId, r);
        if (memberId == null) allowGuest(req, p.orderId());
        return p;
    }

    @GetMapping("/members/me/orders")
    public List<Summary> myOrders(HttpServletRequest req) {
        return orders.myOrders(LoginSession.requireMemberId(req));
    }

    @GetMapping("/members/me/orders/{orderId}")
    public OrderView myOrder(@PathVariable long orderId, HttpServletRequest req) {
        return orders.memberOrder(LoginSession.requireMemberId(req), orderId);
    }

    @PostMapping("/guest-orders/lookup")
    public OrderView guestLookup(@RequestBody GuestPasswordRequest r, HttpServletRequest req) {
        OrderView v = orders.guestLookup(r.orderNumber(), r.password());
        allowGuest(req, v.orderId());
        return v;
    }

    @PostMapping("/orders/{orderId}/cancel")
    public Map<String, Object> cancel(@PathVariable long orderId, @RequestBody CancelRequest r, HttpServletRequest req) {
        Long memberId = LoginSession.memberIdOrNull(req);
        if (memberId != null) orders.memberOrder(memberId, orderId);   // 내 주문인지 확인(아니면 404)
        else if (!guestAllowed(req, orderId)) throw ApiException.notFound("ORDER_NOT_FOUND", "주문을 찾을 수 없습니다");
        orders.cancelBeforePayment(orderId, r.reasonCode(), r.reasonContent());
        return Map.of("canceled", true);
    }

    @GetMapping("/members/me/guest-orders/candidates")
    public List<Candidate> linkCandidates(HttpServletRequest req) {
        return orders.linkCandidates(LoginSession.requireMemberId(req));
    }

    @PostMapping("/members/me/guest-orders/link")
    public Map<String, Object> link(@RequestBody GuestPasswordRequest r, HttpServletRequest req) {
        return Map.of("orderId", orders.link(LoginSession.requireMemberId(req), r.orderNumber(), r.password()));
    }

    @SuppressWarnings("unchecked")
    private static void allowGuest(HttpServletRequest req, long orderId) {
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
