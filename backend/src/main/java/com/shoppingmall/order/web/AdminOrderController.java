package com.shoppingmall.order.web;

import org.springframework.http.ResponseEntity;
import com.shoppingmall.common.web.Csv;
import java.time.LocalDate;
import java.util.*;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import com.shoppingmall.admin.AdminApi;
import com.shoppingmall.admin.AdminWork;
import com.shoppingmall.admin.Menu;
import com.shoppingmall.admin.Task;
import com.shoppingmall.order.service.AdminOrderService;
import com.shoppingmall.order.service.AdminOrderService.Search;
import com.shoppingmall.order.service.OrderService;
import com.shoppingmall.payment.gateway.PaymentGateway.RefundAccount;
import com.shoppingmall.payment.service.PaymentService;
import com.shoppingmall.payment.service.PaymentService.CancelPart;

import lombok.RequiredArgsConstructor;

/** 관리자 주문 메뉴(5-11): 주문 찾기·보기, 관리자 취소(출고 전), 주문메모. 개인정보를 다루므로 정보주체를 접속기록에(ADM-01·08) */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminOrderController {

    private final AdminOrderService admin;
    private final OrderService orders;
    private final PaymentService payments;

    /** 관리자 취소 요청 본문(취소 사유 코드·내용, 취소할 상품·수량, 환불 계좌). */
    public record CancelRequest(String reasonCode, String reasonContent, List<CancelPart> items, RefundAccount refundAccount) {
    }

    /** 주문메모 요청 본문(메모 내용). */
    public record MemoRequest(String memoContent) {
    }

    /** GET /api/admin/orders: 관리자 주문 목록을 주문번호·기간·상태·회원 등으로 걸러 돌려주고 조회 조건을 기록한다. */
    @GetMapping("/orders")
    @AdminApi(menu = Menu.ORDER, task = Task.VIEW)
    public Map<String, Object> list(@RequestParam(required = false) String orderNumber,
                                    @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                    @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                    @RequestParam(required = false) String itemStatus, @RequestParam(required = false) String memberLoginId,
                                    @RequestParam(defaultValue = "false") boolean refundAccountNeeded, @RequestParam(defaultValue = "1") int page) {
        var q = new Search(orderNumber, from, to, itemStatus, memberLoginId, refundAccountNeeded);
        var m = admin.list(q, page);
        StringBuilder c = new StringBuilder("주문 목록");
        if (orderNumber != null && !orderNumber.isBlank()) c.append(" 주문번호 ").append(orderNumber.trim());
        if (from != null || to != null) c.append(" 기간 ").append(from == null ? "" : from).append("~").append(to == null ? "" : to);
        if (itemStatus != null && !itemStatus.isBlank()) c.append(" 상태 ").append(itemStatus);
        if (memberLoginId != null && !memberLoginId.isBlank()) c.append(" 회원 ").append(memberLoginId.trim());
        if (refundAccountNeeded) c.append(" 계좌 받을 환불");
        AdminWork.now().lookup(c.toString(), ((List<?>) m.get("rows")).size());
        return m;
    }

    /** 주문 내려받기(권한 16): 목록과 같은 조건·같은 칸, 쪽 나눔 없이 ◆. 이름·연락처는 목록처럼 넣지 않음 */
    @GetMapping("/orders/download")
    @AdminApi(menu = Menu.ORDER, task = Task.DOWNLOAD)
    public ResponseEntity<byte[]> download(@RequestParam(required = false) String orderNumber,
                                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                           @RequestParam(required = false) String itemStatus, @RequestParam(required = false) String memberLoginId,
                                           @RequestParam(defaultValue = "false") boolean refundAccountNeeded) {
        var rows = Csv.all(p -> list(orderNumber, from, to, itemStatus, memberLoginId, refundAccountNeeded, p));
        AdminWork.now().lookup(AdminWork.now().condition().replace("주문 목록", "주문 내려받기"), rows.size());
        return Csv.file("주문", List.of(Csv.col("주문번호", "order_number"), Csv.col("주문일시", "ordered_at"),
                Csv.col("회원", r -> r.get("member_id") == null ? "비회원" : Objects.toString(r.get("member_login_id"), "회원 " + r.get("member_id"))),
                Csv.col("상품", r -> r.get("first_product") + (((Number) r.get("item_count")).intValue() > 1 ? " 외 " + (((Number) r.get("item_count")).intValue() - 1) + "건" : "")),
                Csv.col("결제금액", "total_payment_amount"), Csv.col("결제상태", "payment_status_name"), Csv.col("상품 상태", "item_status_names"),
                Csv.yes("계좌 받을 환불", "refund_account_needed")), rows);
    }

    /** GET /api/admin/orders/{id}: 관리자 주문 상세를 돌려주고 정보주체(주문)를 기록한다. */
    @GetMapping("/orders/{id}")
    @AdminApi(menu = Menu.ORDER, task = Task.VIEW)
    public Map<String, Object> detail(@PathVariable long id) {
        var m = admin.detail(id);
        AdminWork.now().subject("ORDER", id);
        return m;
    }

    /** 관리자 취소. 입금 전이면 주문 전체(items 비움), 결제 뒤면 상품·수량(5-11 ★1~4) */
    @PostMapping("/orders/{id}/cancel")
    @AdminApi(menu = Menu.ORDER, task = Task.EDIT)
    public Map<String, Object> cancel(@PathVariable long id, @RequestBody CancelRequest r) {
        long worker = AdminWork.now().admin().adminId();
        AdminWork.now().subject("ORDER", id);
        boolean beforePayment = orders.view(id).items().stream()
                .filter(i -> !"CANCELED".equals(i.statusCode())).allMatch(i -> "PENDING".equals(i.statusCode()));
        if (beforePayment) {
            if (r.items() != null && !r.items().isEmpty())
                throw com.shoppingmall.common.web.ApiException.badRequest("WHOLE_ORDER_ONLY", "입금 전에는 주문 전체만 취소할 수 있습니다");
            orders.adminCancelBeforePayment(id, r.reasonCode(), r.reasonContent(), worker);
            payments.voidVirtualAccounts(id);   // 결제 조건 99
            return Map.of("canceled", true);
        }
        return Map.of("canceled", true, "refund", payments.adminCancelPaid(id, r.items(), r.reasonCode(), r.reasonContent(), r.refundAccount(), worker));
    }

    /** 고객에게 물은 환불 계좌를 대신 적음(가상계좌 반품·늦은 입금) */
    @PostMapping("/orders/{id}/refunds/{refundId}/account")
    @AdminApi(menu = Menu.ORDER, task = Task.EDIT)
    public Map<String, Object> refundAccount(@PathVariable long id, @PathVariable long refundId, @RequestBody RefundAccount account) {
        AdminWork.now().subject("ORDER", id);
        return Map.of("refund", payments.submitRefundAccount(id, refundId, account, AdminWork.now().admin().adminId()));
    }

    /** POST /api/admin/orders/{id}/memos: 관리자가 주문메모를 더하고 새 메모 ID를 돌려준다. */
    @PostMapping("/orders/{id}/memos")
    @ResponseStatus(HttpStatus.CREATED)
    @AdminApi(menu = Menu.ORDER, task = Task.EDIT)
    public Map<String, Object> memo(@PathVariable long id, @RequestBody MemoRequest r) {
        long memoId = admin.addMemo(id, r.memoContent(), AdminWork.now().admin().adminId());
        AdminWork.now().subject("ORDER", id);
        return Map.of("orderMemoId", memoId);
    }
}
