package com.shoppingmall.payment.web;

import java.util.*;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import com.shoppingmall.admin.AdminApi;
import com.shoppingmall.admin.AdminWork;
import com.shoppingmall.admin.Menu;
import com.shoppingmall.admin.Task;
import com.shoppingmall.payment.service.AdminPaymentService;
import com.shoppingmall.payment.service.PaymentService;

import lombok.RequiredArgsConstructor;

/** 관리자 결제 메뉴(5-12): 환불 처리(실패한 결제취소 다시 시도), 결제보류·해제 */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminPaymentController {

    private final AdminPaymentService admin;
    private final PaymentService payments;

    public record RetryRequest(String checkContent) {
    }

    public record ReasonRequest(String reasonContent) {
    }

    @GetMapping("/refunds")
    @AdminApi(menu = Menu.PAYMENT, task = Task.VIEW)
    public Map<String, Object> refunds(@RequestParam(required = false) String view, @RequestParam(defaultValue = "1") int page) {
        var m = admin.refunds(view, page);
        AdminWork.now().lookup("환불 처리 목록" + (view == null || view.isBlank() ? "" : " " + view), ((List<?>) m.get("rows")).size());
        return m;
    }

    /** 실패한 결제취소 다시 시도(5-12 ★1 A). 확인 내용은 칸이 없어 접속기록에 남김 ◆ */
    @PostMapping("/refunds/{refundId}/cancels/{cancelId}/retry")
    @AdminApi(menu = Menu.PAYMENT, task = Task.EDIT)
    public Map<String, Object> retry(@PathVariable long refundId, @PathVariable long cancelId, @RequestBody RetryRequest r) {
        String status = payments.retryCancel(refundId, cancelId, r.checkContent(), AdminWork.now().admin().adminId());
        String check = r.checkContent().trim();
        AdminWork.now().lookup("결제취소 다시 시도: 환불 " + refundId + " 결제취소 " + cancelId + " 확인 내용 "
                + (check.length() > 200 ? check.substring(0, 200) : check), 1);
        return Map.of("refundStatusCode", status);
    }

    @PostMapping("/orders/{orderId}/holds")
    @ResponseStatus(HttpStatus.CREATED)
    @AdminApi(menu = Menu.PAYMENT, task = Task.EDIT)
    public Map<String, Object> hold(@PathVariable long orderId, @RequestBody ReasonRequest r) {
        long id = admin.hold(orderId, r.reasonContent(), AdminWork.now().admin().adminId());
        AdminWork.now().subject("ORDER", orderId).lookup("결제보류 " + id, 1);
        return Map.of("paymentHoldId", id);
    }

    @PostMapping("/payment-holds/{holdId}/release")
    @AdminApi(menu = Menu.PAYMENT, task = Task.EDIT)
    public Map<String, Object> release(@PathVariable long holdId, @RequestBody ReasonRequest r) {
        long orderId = admin.release(holdId, r.reasonContent(), AdminWork.now().admin().adminId());
        AdminWork.now().subject("ORDER", orderId).lookup("결제보류 해제 " + holdId, 1);
        return Map.of("released", true);
    }
}
