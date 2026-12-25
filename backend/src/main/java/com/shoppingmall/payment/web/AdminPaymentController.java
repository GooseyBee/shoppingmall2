package com.shoppingmall.payment.web;

import org.springframework.http.ResponseEntity;
import com.shoppingmall.common.web.Csv;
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

    /** 결제취소 다시 시도 요청: 실패 원인을 확인한 내용 */
    public record RetryRequest(String checkContent) {
    }

    /** 결제보류·해제 요청: 사유 */
    public record ReasonRequest(String reasonContent) {
    }

    /** GET /api/admin/refunds: 환불 처리 목록(view로 실패·처리중·계좌 필요·기한 지남·완료를 고름). 접속기록에 조회조건을 남김 */
    @GetMapping("/refunds")
    @AdminApi(menu = Menu.PAYMENT, task = Task.VIEW)
    public Map<String, Object> refunds(@RequestParam(required = false) String view, @RequestParam(defaultValue = "1") int page) {
        var m = admin.refunds(view, page);
        AdminWork.now().lookup("환불 처리 목록" + (view == null || view.isBlank() ? "" : " " + view), ((List<?>) m.get("rows")).size());
        return m;
    }

    /** 결제 내려받기(권한 20): 환불 처리 목록과 같은 칸. 결제취소는 줄마다 한 칸으로 ◆ */
    @GetMapping("/refunds/download")
    @AdminApi(menu = Menu.PAYMENT, task = Task.DOWNLOAD)
    @SuppressWarnings("unchecked")
    public ResponseEntity<byte[]> download(@RequestParam(required = false) String view) {
        var rows = Csv.all(p -> admin.refunds(view, p));
        AdminWork.now().lookup("환불 내려받기" + (view == null || view.isBlank() ? "" : " " + view), rows.size());
        return Csv.file("환불", List.of(Csv.col("환불번호", "refund_id"), Csv.col("주문번호", "order_number"), Csv.col("사유", "refund_reason_name"),
                Csv.col("환불금액", "refund_amount"), Csv.col("상태", "refund_status_name"), Csv.yes("손님 계좌 필요", "account_needed"),
                Csv.yes("가상계좌 환불 실패", "va_refund_failed"), Csv.col("신청", "refund_requested_at"), Csv.col("기한", "refund_due_at"),
                Csv.yes("기한 지남", "overdue"), Csv.col("마친 때", "refund_completed_at"),
                Csv.col("결제취소", r -> String.join(" / ", ((List<Map<String, Object>>) r.get("cancels")).stream()
                        .map(x -> x.get("payment_method_name") + " " + x.get("cancel_amount") + "원 " + x.get("cancel_status_code")).toList()))), rows);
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

    /** POST /api/admin/orders/{orderId}/holds: 주문의 완료된 결제를 결제보류(사유 필수). 새 보류 번호를 돌려줌 */
    @PostMapping("/orders/{orderId}/holds")
    @ResponseStatus(HttpStatus.CREATED)
    @AdminApi(menu = Menu.PAYMENT, task = Task.EDIT)
    public Map<String, Object> hold(@PathVariable long orderId, @RequestBody ReasonRequest r) {
        long id = admin.hold(orderId, r.reasonContent(), AdminWork.now().admin().adminId());
        AdminWork.now().subject("ORDER", orderId).lookup("결제보류 " + id, 1);
        return Map.of("paymentHoldId", id);
    }

    /** POST /api/admin/payment-holds/{holdId}/release: 결제보류 해제(사유 필수). 접속기록에 그 주문을 남김 */
    @PostMapping("/payment-holds/{holdId}/release")
    @AdminApi(menu = Menu.PAYMENT, task = Task.EDIT)
    public Map<String, Object> release(@PathVariable long holdId, @RequestBody ReasonRequest r) {
        long orderId = admin.release(holdId, r.reasonContent(), AdminWork.now().admin().adminId());
        AdminWork.now().subject("ORDER", orderId).lookup("결제보류 해제 " + holdId, 1);
        return Map.of("released", true);
    }
}
