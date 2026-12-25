package com.shoppingmall.delivery.web;

import java.util.*;

import org.springframework.web.bind.annotation.*;

import com.shoppingmall.admin.AdminApi;
import com.shoppingmall.admin.AdminWork;
import com.shoppingmall.admin.Menu;
import com.shoppingmall.admin.Task;
import com.shoppingmall.delivery.service.DeliveryIssueService;
import com.shoppingmall.delivery.service.DeliveryIssueService.DamagedLine;
import com.shoppingmall.delivery.service.DeliveryIssueService.IssueRequest;
import com.shoppingmall.member.service.Rules;
import com.shoppingmall.order.service.OrderService;

import lombok.RequiredArgsConstructor;

/** 관리자 배송 메뉴: 배송 문제·되돌아옴·다시 보냄(5-18) */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminDeliveryIssueController {

    private final DeliveryIssueService issues;
    private final OrderService orders;

    /** 되돌아옴·상자 도착 요청: 망가진 상품 줄 목록(없으면 비움) */
    public record ReturnedRequest(List<DamagedLine> damaged) {
    }

    /** recipient: 받는 곳을 고쳐 보낼 때만(★2). 비우면 주문배송지 */
    public record ResendRequest(Long carrierId, String trackingNumber, OrderService.Recipient recipient) {
    }

    /** GET /api/admin/delivery-issues: 배송 문제 목록(open=true면 처리 중인 것만). 접속기록에 조회조건을 남김 */
    @GetMapping("/delivery-issues")
    @AdminApi(menu = Menu.DELIVERY, task = Task.VIEW)
    public Map<String, Object> list(@RequestParam(defaultValue = "true") boolean open, @RequestParam(defaultValue = "1") int page) {
        var m = issues.list(open, page);
        AdminWork.now().lookup(open ? "배송 문제 처리 중" : "배송 문제 모두", ((List<?>) m.get("rows")).size());
        return m;
    }

    /** GET /api/admin/deliveries/{id}/issues: 송장 하나의 배송 문제 목록과 화면에 쓸 코드표 */
    @GetMapping("/deliveries/{id}/issues")
    @AdminApi(menu = Menu.DELIVERY, task = Task.VIEW)
    public Map<String, Object> forDelivery(@PathVariable long id) {
        return Map.of("rows", issues.forDelivery(id), "codes", issues.allCodes());
    }

    /** POST /api/admin/deliveries/{id}/issues: 송장에 배송 문제 1건 적기. 새 배송 문제 번호를 돌려줌 */
    @PostMapping("/deliveries/{id}/issues")
    @AdminApi(menu = Menu.DELIVERY, task = Task.EDIT)
    public Map<String, Object> add(@PathVariable long id, @RequestBody IssueRequest r) {
        return Map.of("deliveryIssueId", issues.add(id, r, AdminWork.now().admin().adminId()));
    }

    /** PUT /api/admin/delivery-issues/{issueId}: 배송 문제 고치기 */
    @PutMapping("/delivery-issues/{issueId}")
    @AdminApi(menu = Menu.DELIVERY, task = Task.EDIT)
    public Map<String, Object> update(@PathVariable long issueId, @RequestBody IssueRequest r) {
        issues.update(issueId, r, AdminWork.now().admin().adminId());
        return Map.of("deliveryIssueId", issueId);
    }

    /** POST /api/admin/deliveries/{id}/returned: 송장 물건이 되돌아옴으로 처리(망가진 상품 줄을 함께 받음) */
    @PostMapping("/deliveries/{id}/returned")
    @AdminApi(menu = Menu.DELIVERY, task = Task.EDIT)
    public Map<String, Object> returned(@PathVariable long id, @RequestBody(required = false) ReturnedRequest r) {
        issues.returned(id, r == null ? null : r.damaged(), AdminWork.now().admin().adminId());
        return Map.of("deliveryStatusCode", "RETURNED");
    }

    /** 분실 상자를 그냥 드릴 때 요청: 고객에게 도착한 일시와 처리 내용 */
    public record GiveAwayRequest(java.time.LocalDateTime arrivedAt, String handlingContent) {
    }

    /** 분실 확정(D306) */
    @PostMapping("/deliveries/{id}/lost")
    @AdminApi(menu = Menu.DELIVERY, task = Task.EDIT)
    public Map<String, Object> lost(@PathVariable long id) {
        issues.lost(id, AdminWork.now().admin().adminId());
        return Map.of("deliveryStatusCode", "LOST");
    }

    /** 뒤늦게 고객에게 간 분실 상자를 그냥 드림(D308) */
    @PostMapping("/deliveries/{id}/give-away")
    @AdminApi(menu = Menu.DELIVERY, task = Task.EDIT)
    public Map<String, Object> giveAway(@PathVariable long id, @RequestBody GiveAwayRequest r) {
        issues.giveAway(id, r.arrivedAt(), r.handlingContent(), AdminWork.now().admin().adminId());
        return Map.of("deliveryStatusCode", "DELIVERED");
    }

    /** 배송완료로 둔 분실 상자가 창고에 도착(D310) */
    @PostMapping("/deliveries/{id}/box-arrived")
    @AdminApi(menu = Menu.DELIVERY, task = Task.EDIT)
    public Map<String, Object> boxArrived(@PathVariable long id, @RequestBody(required = false) ReturnedRequest r) {
        issues.boxArrived(id, r == null ? null : r.damaged(), AdminWork.now().admin().adminId());
        return Map.of("deliveryStatusCode", "DELIVERED");
    }

    /** 다시 보낼 때 왕복 배송비가 필요한지·수납 상태(조건 182) */
    @GetMapping("/deliveries/{id}/resend-fee")
    @AdminApi(menu = Menu.DELIVERY, task = Task.VIEW)
    public Map<String, Object> resendFee(@PathVariable long id) {
        return issues.resendFee(id);
    }

    /** 손님에게 왕복 배송비 청구(조건 182): 대기 수납을 만들어 손님 주문 화면에 '내기' 단추가 보임 */
    @PostMapping("/deliveries/{id}/resend-fee")
    @AdminApi(menu = Menu.DELIVERY, task = Task.EDIT)
    public Map<String, Object> requestResendFee(@PathVariable long id) {
        return Map.of("paymentCollectionId", issues.requestResendFee(id, AdminWork.now().admin().adminId()));
    }

    /** 왕복 배송비를 기한까지 안 내면 환불로 끝냄(조건 182): 상품 취소 + 왕복 배송비를 뺀 환불 */
    @PostMapping("/deliveries/{id}/finish-refund")
    @AdminApi(menu = Menu.DELIVERY, task = Task.EDIT)
    public Map<String, Object> finishWithRefund(@PathVariable long id) {
        var r = issues.finishWithRefund(id, AdminWork.now().admin().adminId());
        return Map.of("refundId", r.refundId(), "refundAmount", r.refundAmount(), "refundStatusCode", r.refundStatusCode());
    }

    /** POST /api/admin/deliveries/{id}/resend: 다시 보냄 송장 만들기(받는 곳을 고치면 주문배송지와 같은 검사). 새 송장 번호를 돌려줌 */
    @PostMapping("/deliveries/{id}/resend")
    @AdminApi(menu = Menu.DELIVERY, task = Task.EDIT)
    public Map<String, Object> resend(@PathVariable long id, @RequestBody ResendRequest r) {
        Rules.check(r.carrierId() != null, "INVALID_INPUT", "택배사를 골라 주세요");
        OrderService.Recipient to = r.recipient() == null ? null : orders.checkedRecipient(r.recipient());   // 주문배송지와 같은 검사
        return Map.of("deliveryId", issues.resend(id, r.carrierId(), r.trackingNumber(), to, AdminWork.now().admin().adminId()));
    }
}
