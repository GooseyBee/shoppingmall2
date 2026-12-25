package com.shoppingmall.delivery.web;

import java.util.*;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import com.shoppingmall.delivery.service.ReturnService;
import com.shoppingmall.delivery.service.ReturnService.Request;
import com.shoppingmall.order.web.OrderAccess;
import com.shoppingmall.payment.service.PaymentService;
import com.shoppingmall.payment.service.PaymentService.Started;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;

/** 손님 반품·교환(5-20): 회원은 자기 주문, 비회원은 조회한 주문(OrderAccess) */
@RestController
@RequestMapping("/api/orders/{orderId}")
@RequiredArgsConstructor
public class ReturnController {

    private final ReturnService returns;
    private final PaymentService payments;
    private final OrderAccess access;

    /** 교환 배송비 결제 요청 본문(결제수단). */
    public record FeeRequest(String paymentMethod) {
    }

    /** GET /api/orders/{orderId}/return-options: 이 주문에서 반품·교환을 신청할 때 고를 수 있는 선택지를 돌려준다. */
    @GetMapping("/return-options")
    public Map<String, Object> options(@PathVariable long orderId, HttpServletRequest req) {
        access.check(req, orderId);
        return returns.options(orderId);
    }

    /** GET /api/orders/{orderId}/returns: 이 주문의 반품·교환 신청 목록을 돌려준다. */
    @GetMapping("/returns")
    public List<Map<String, Object>> list(@PathVariable long orderId, HttpServletRequest req) {
        access.check(req, orderId);
        return returns.forOrder(orderId);
    }

    /** POST /api/orders/{orderId}/returns: 손님이 반품·교환을 신청하고 새 신청 ID를 돌려준다. */
    @PostMapping("/returns")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> request(@PathVariable long orderId, @RequestBody Request r, HttpServletRequest req) {
        access.check(req, orderId);
        return Map.of("returnRequestId", returns.request(orderId, r, "CUSTOMER", null));
    }

    /** POST /api/orders/{orderId}/returns/{id}/revoke: 손님이 낸 반품·교환 신청을 철회한다. */
    @PostMapping("/returns/{id}/revoke")
    public Map<String, Object> revoke(@PathVariable long orderId, @PathVariable long id, HttpServletRequest req) {
        access.check(req, orderId);
        returns.revoke(orderId, id);
        return Map.of("returnRequestId", id);
    }

    /** 교환 왕복 배송비 결제 시작(카드·간편결제) */
    @PostMapping("/returns/{id}/fee-payment")
    @ResponseStatus(HttpStatus.CREATED)
    public Started feePayment(@PathVariable long orderId, @PathVariable long id, @RequestBody FeeRequest r, HttpServletRequest req) {
        access.check(req, orderId);
        return payments.startExchangeFee(orderId, id, r.paymentMethod(), req.getRemoteAddr());
    }
}
