package com.shoppingmall.order.web;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.common.web.LoginSession;
import com.shoppingmall.order.service.OrderService;
import com.shoppingmall.order.service.OrderService.Candidate;
import com.shoppingmall.order.service.OrderService.OrderView;
import com.shoppingmall.order.service.OrderService.PlaceRequest;
import com.shoppingmall.order.service.OrderService.Placed;
import com.shoppingmall.order.service.OrderService.Recipient;
import com.shoppingmall.order.service.OrderService.Summary;
import com.shoppingmall.payment.gateway.PaymentGateway.RefundAccount;
import com.shoppingmall.payment.service.PaymentService;
import com.shoppingmall.payment.service.PaymentService.CancelPart;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;

/** 주문하기·조회·취소·배송지 변경·비회원 주문 가져오기 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orders;
    private final PaymentService payments;
    private final OrderAccess access;

    /**
     * 취소 요청. 입금 전이면 주문 전체(items 비움). 결제 뒤면 items가 비면 남은 상품 전체, 있으면 그 상품·수량만.
     * 가상계좌로 낸 주문은 돌려받을 계좌(refundAccount) 필수.
     */
    public record CancelRequest(String reasonCode, String reasonContent, List<CancelPart> items, RefundAccount refundAccount) {
    }

    public record GuestPasswordRequest(String orderNumber, String password) {
    }

    @PostMapping("/orders")
    @ResponseStatus(HttpStatus.CREATED)
    public Placed place(@RequestBody PlaceRequest r, HttpServletRequest req) {
        Long memberId = LoginSession.memberIdOrNull(req);
        Placed p = orders.place(memberId, r);
        if (memberId == null) OrderAccess.allowGuest(req, p.orderId());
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
        OrderAccess.allowGuest(req, v.orderId());
        return v;
    }

    /** 비회원 개인정보 동의 철회(5-6 ★3). archived가 true면 이제 조회할 수 없고, false면 주문이 끝난 뒤 옮긴다 */
    @PostMapping("/guest-orders/revoke-consent")
    public Map<String, Object> revokeConsent(@RequestBody GuestPasswordRequest r) {
        return Map.of("revoked", true, "archived", orders.revokeGuestConsent(r.orderNumber(), r.password()));
    }

    @PostMapping("/orders/{orderId}/cancel")
    public Map<String, Object> cancel(@PathVariable long orderId, @RequestBody CancelRequest r, HttpServletRequest req) {
        access.check(req, orderId);
        boolean beforePayment = orders.view(orderId).items().stream()
                .filter(i -> !"CANCELED".equals(i.statusCode())).allMatch(i -> "PENDING".equals(i.statusCode()));
        if (beforePayment) {
            // 입금 전에는 주문 전체만(결제 조건 99)
            if (r.items() != null && !r.items().isEmpty())
                throw ApiException.badRequest("WHOLE_ORDER_ONLY", "입금 전에는 주문 전체만 취소할 수 있습니다");
            orders.cancelBeforePayment(orderId, r.reasonCode(), r.reasonContent());
            return Map.of("canceled", true);
        }
        return Map.of("canceled", true, "refund", payments.cancelPaid(orderId, r.items(), r.reasonCode(), r.reasonContent(), r.refundAccount()));
    }

    @PatchMapping("/orders/{orderId}/address")
    public OrderView changeAddress(@PathVariable long orderId, @RequestBody Recipient r, HttpServletRequest req) {
        access.check(req, orderId);
        return orders.changeAddress(orderId, r);
    }

    /** 손님이 직접 구매확정(ORD-09, 5-5 ★4). 회원은 자기 주문, 비회원은 조회에 성공한 주문 */
    @PostMapping("/orders/{orderId}/items/{orderItemId}/confirm")
    public OrderView confirm(@PathVariable long orderId, @PathVariable long orderItemId, HttpServletRequest req) {
        access.check(req, orderId);
        orders.confirm(orderId, orderItemId, "CUSTOMER");
        return orders.view(orderId);
    }

    @GetMapping("/members/me/guest-orders/candidates")
    public List<Candidate> linkCandidates(HttpServletRequest req) {
        return orders.linkCandidates(LoginSession.requireMemberId(req));
    }

    @PostMapping("/members/me/guest-orders/link")
    public Map<String, Object> link(@RequestBody GuestPasswordRequest r, HttpServletRequest req) {
        return Map.of("orderId", orders.link(LoginSession.requireMemberId(req), r.orderNumber(), r.password()));
    }
}
