package com.shoppingmall.policy;

import java.time.LocalDateTime;
import java.util.Map;

import org.springframework.web.bind.annotation.*;

import com.shoppingmall.admin.AdminApi;
import com.shoppingmall.admin.AdminWork;
import com.shoppingmall.admin.Menu;
import com.shoppingmall.admin.Task;

import lombok.RequiredArgsConstructor;

/** 기준(정책) 관리(5-19). 배송비·지역은 배송 메뉴, 결제 기한은 결제 메뉴, 주문 기준은 주문 메뉴, 적립금 기준은 회원 메뉴 권한(적립금 조정과 같음 ◆) */
@RestController
@RequestMapping("/api/admin/policies")
@RequiredArgsConstructor
public class AdminPolicyController {

    private final PolicyAdminService policies;

    /** 배송비 정책 추가 요청 본문(적용 시작일시, 무료 기준 금액, 기본 배송비). */
    public record DeliveryFeeRequest(LocalDateTime policyStartAt, Integer freeDeliveryStandardAmount, Integer baseDeliveryFeeAmount) {
    }

    /** 추가배송비 지역 추가 요청 본문(지역 이름, 우편번호 범위, 추가 배송비, 적용 기간). */
    public record AreaRequest(String areaName, String startPostalCode, String endPostalCode, Integer extraDeliveryFeeAmount, LocalDateTime areaStartAt, LocalDateTime areaEndAt) {
    }

    /** 추가배송비 지역 끝내기 요청 본문(적용 종료일시). */
    public record EndRequest(LocalDateTime areaEndAt) {
    }

    /** 결제 정책 추가 요청 본문(결제수단, 적용 시작일시, 결제기한분수, 입금기한분수). */
    public record PaymentRequest(String paymentMethodCode, LocalDateTime policyStartAt, Integer paymentLimitMinuteCount, Integer depositLimitMinuteCount) {
    }

    /** 주문 정책 추가 요청 본문(적용 시작일시, 자동 구매확정 일수, 비회원 장바구니 보관 일수, 미결제 주문 보관 일수). */
    public record OrderRequest(LocalDateTime policyStartAt, Integer autoConfirmDayCount, Integer guestCartKeepDayCount, Integer unpaidOrderKeepDayCount) {
    }

    /** 지금 로그인한 관리자 ID를 돌려준다(작업자로 기록). */
    static long by() {
        return AdminWork.now().admin().adminId();
    }

    /** GET /api/admin/policies/delivery: 배송비 정책과 추가배송비 지역 목록을 돌려준다. */
    @GetMapping("/delivery")
    @AdminApi(menu = Menu.DELIVERY, task = Task.VIEW)
    public Map<String, Object> delivery() {
        return policies.delivery();
    }

    /** POST /api/admin/policies/delivery-fee: 배송비 정책 줄을 새로 더하고 바뀐 배송 기준을 돌려준다. */
    @PostMapping("/delivery-fee")
    @AdminApi(menu = Menu.DELIVERY, task = Task.EDIT)
    public Map<String, Object> addDeliveryFee(@RequestBody DeliveryFeeRequest r) {
        policies.addDeliveryFee(r.policyStartAt(), r.freeDeliveryStandardAmount(), r.baseDeliveryFeeAmount(), by());
        return policies.delivery();
    }

    /** DELETE /api/admin/policies/delivery-fee/{id}: 아직 시작 전인 배송비 정책 줄을 지우고 바뀐 배송 기준을 돌려준다. */
    @DeleteMapping("/delivery-fee/{id}")
    @AdminApi(menu = Menu.DELIVERY, task = Task.EDIT)
    public Map<String, Object> deleteDeliveryFee(@PathVariable long id) {
        policies.deleteFuture("delivery-fee", id);
        return policies.delivery();
    }

    /** POST /api/admin/policies/areas: 추가배송비 지역을 더하고 바뀐 배송 기준을 돌려준다. */
    @PostMapping("/areas")
    @AdminApi(menu = Menu.DELIVERY, task = Task.EDIT)
    public Map<String, Object> addArea(@RequestBody AreaRequest r) {
        policies.addArea(r.areaName(), r.startPostalCode(), r.endPostalCode(), r.extraDeliveryFeeAmount(), r.areaStartAt(), r.areaEndAt(), by());
        return policies.delivery();
    }

    /** POST /api/admin/policies/areas/{id}/end: 추가배송비 지역 적용을 끝내고 바뀐 배송 기준을 돌려준다. */
    @PostMapping("/areas/{id}/end")
    @AdminApi(menu = Menu.DELIVERY, task = Task.EDIT)
    public Map<String, Object> endArea(@PathVariable long id, @RequestBody(required = false) EndRequest r) {
        policies.endArea(id, r == null ? null : r.areaEndAt(), by());
        return policies.delivery();
    }

    /** GET /api/admin/policies/payment: 결제수단별 결제 정책을 돌려준다. */
    @GetMapping("/payment")
    @AdminApi(menu = Menu.PAYMENT, task = Task.VIEW)
    public Map<String, Object> payment() {
        return policies.payment();
    }

    /** POST /api/admin/policies/payment: 결제 정책 줄을 새로 더하고 바뀐 결제 기준을 돌려준다. */
    @PostMapping("/payment")
    @AdminApi(menu = Menu.PAYMENT, task = Task.EDIT)
    public Map<String, Object> addPayment(@RequestBody PaymentRequest r) {
        policies.addPayment(r.paymentMethodCode(), r.policyStartAt(), r.paymentLimitMinuteCount(), r.depositLimitMinuteCount(), by());
        return policies.payment();
    }

    /** DELETE /api/admin/policies/payment/{id}: 아직 시작 전인 결제 정책 줄을 지우고 바뀐 결제 기준을 돌려준다. */
    @DeleteMapping("/payment/{id}")
    @AdminApi(menu = Menu.PAYMENT, task = Task.EDIT)
    public Map<String, Object> deletePayment(@PathVariable long id) {
        policies.deleteFuture("payment", id);
        return policies.payment();
    }

    /** GET /api/admin/policies/order: 주문 정책을 돌려준다. */
    @GetMapping("/order")
    @AdminApi(menu = Menu.ORDER, task = Task.VIEW)
    public Map<String, Object> order() {
        return policies.order();
    }

    /** POST /api/admin/policies/order: 주문 정책 줄을 새로 더하고 바뀐 주문 기준을 돌려준다. */
    @PostMapping("/order")
    @AdminApi(menu = Menu.ORDER, task = Task.EDIT)
    public Map<String, Object> addOrder(@RequestBody OrderRequest r) {
        policies.addOrder(r.policyStartAt(), r.autoConfirmDayCount(), r.guestCartKeepDayCount(), r.unpaidOrderKeepDayCount(), by());
        return policies.order();
    }

    /** DELETE /api/admin/policies/order/{id}: 아직 시작 전인 주문 정책 줄을 지우고 바뀐 주문 기준을 돌려준다. */
    @DeleteMapping("/order/{id}")
    @AdminApi(menu = Menu.ORDER, task = Task.EDIT)
    public Map<String, Object> deleteOrder(@PathVariable long id) {
        policies.deleteFuture("order", id);
        return policies.order();
    }

    /** 반품 정책 추가 요청 본문(적용 시작일시, 단순변심 반품 일수, 반품 배송비, 교환 왕복 배송비). */
    public record ReturnPolicyRequest(LocalDateTime policyStartAt, Integer changeOfMindReturnDayCount, Integer returnDeliveryFeeAmount,
                                      Integer exchangeRoundTripDeliveryFeeAmount) {
    }

    /** GET /api/admin/policies/return: 반품 정책을 돌려준다. */
    @GetMapping("/return")
    @AdminApi(menu = Menu.RETURN, task = Task.VIEW)
    public Map<String, Object> returns() {
        return policies.returns();
    }

    /** POST /api/admin/policies/return: 반품 정책 줄을 새로 더하고 바뀐 반품 기준을 돌려준다. */
    @PostMapping("/return")
    @AdminApi(menu = Menu.RETURN, task = Task.EDIT)
    public Map<String, Object> addReturn(@RequestBody ReturnPolicyRequest r) {
        policies.addReturn(r.policyStartAt(), r.changeOfMindReturnDayCount(), r.returnDeliveryFeeAmount(), r.exchangeRoundTripDeliveryFeeAmount(), by());
        return policies.returns();
    }

    /** DELETE /api/admin/policies/return/{id}: 아직 시작 전인 반품 정책 줄을 지우고 바뀐 반품 기준을 돌려준다. */
    @DeleteMapping("/return/{id}")
    @AdminApi(menu = Menu.RETURN, task = Task.EDIT)
    public Map<String, Object> deleteReturn(@PathVariable long id) {
        policies.deleteFuture("return", id);
        return policies.returns();
    }

    /** 적립금 정책 추가 요청 본문(적용 시작일시, 기본 적립률, 최소 사용 금액, 최대 사용 비율, 소멸 개월 수). */
    public record PointPolicyRequest(LocalDateTime policyStartAt, java.math.BigDecimal basePointRate, Integer minUsePointAmount, Integer maxUsePointRate,
                                     Integer pointExpireMonthCount) {
    }

    /** GET /api/admin/policies/point: 적립금 정책을 돌려준다. */
    @GetMapping("/point")
    @AdminApi(menu = Menu.MEMBER, task = Task.VIEW)
    public Map<String, Object> points() {
        return policies.points();
    }

    /** POST /api/admin/policies/point: 적립금 정책 줄을 새로 더하고 바뀐 적립금 기준을 돌려준다. */
    @PostMapping("/point")
    @AdminApi(menu = Menu.MEMBER, task = Task.EDIT)
    public Map<String, Object> addPoint(@RequestBody PointPolicyRequest r) {
        policies.addPoint(r.policyStartAt(), r.basePointRate(), r.minUsePointAmount(), r.maxUsePointRate(), r.pointExpireMonthCount(), by());
        return policies.points();
    }

    /** DELETE /api/admin/policies/point/{id}: 아직 시작 전인 적립금 정책 줄을 지우고 바뀐 적립금 기준을 돌려준다. */
    @DeleteMapping("/point/{id}")
    @AdminApi(menu = Menu.MEMBER, task = Task.EDIT)
    public Map<String, Object> deletePoint(@PathVariable long id) {
        policies.deleteFuture("point", id);
        return policies.points();
    }
}
