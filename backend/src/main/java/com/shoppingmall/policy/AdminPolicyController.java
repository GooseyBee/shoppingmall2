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

    public record DeliveryFeeRequest(LocalDateTime policyStartAt, Integer freeDeliveryStandardAmount, Integer baseDeliveryFeeAmount) {
    }

    public record AreaRequest(String areaName, String startPostalCode, String endPostalCode, Integer extraDeliveryFeeAmount, LocalDateTime areaStartAt, LocalDateTime areaEndAt) {
    }

    public record EndRequest(LocalDateTime areaEndAt) {
    }

    public record PaymentRequest(String paymentMethodCode, LocalDateTime policyStartAt, Integer paymentLimitMinuteCount, Integer depositLimitMinuteCount) {
    }

    public record OrderRequest(LocalDateTime policyStartAt, Integer autoConfirmDayCount, Integer guestCartKeepDayCount, Integer unpaidOrderKeepDayCount) {
    }

    static long by() {
        return AdminWork.now().admin().adminId();
    }

    @GetMapping("/delivery")
    @AdminApi(menu = Menu.DELIVERY, task = Task.VIEW)
    public Map<String, Object> delivery() {
        return policies.delivery();
    }

    @PostMapping("/delivery-fee")
    @AdminApi(menu = Menu.DELIVERY, task = Task.EDIT)
    public Map<String, Object> addDeliveryFee(@RequestBody DeliveryFeeRequest r) {
        policies.addDeliveryFee(r.policyStartAt(), r.freeDeliveryStandardAmount(), r.baseDeliveryFeeAmount(), by());
        return policies.delivery();
    }

    @DeleteMapping("/delivery-fee/{id}")
    @AdminApi(menu = Menu.DELIVERY, task = Task.EDIT)
    public Map<String, Object> deleteDeliveryFee(@PathVariable long id) {
        policies.deleteFuture("delivery-fee", id);
        return policies.delivery();
    }

    @PostMapping("/areas")
    @AdminApi(menu = Menu.DELIVERY, task = Task.EDIT)
    public Map<String, Object> addArea(@RequestBody AreaRequest r) {
        policies.addArea(r.areaName(), r.startPostalCode(), r.endPostalCode(), r.extraDeliveryFeeAmount(), r.areaStartAt(), r.areaEndAt(), by());
        return policies.delivery();
    }

    @PostMapping("/areas/{id}/end")
    @AdminApi(menu = Menu.DELIVERY, task = Task.EDIT)
    public Map<String, Object> endArea(@PathVariable long id, @RequestBody(required = false) EndRequest r) {
        policies.endArea(id, r == null ? null : r.areaEndAt(), by());
        return policies.delivery();
    }

    @GetMapping("/payment")
    @AdminApi(menu = Menu.PAYMENT, task = Task.VIEW)
    public Map<String, Object> payment() {
        return policies.payment();
    }

    @PostMapping("/payment")
    @AdminApi(menu = Menu.PAYMENT, task = Task.EDIT)
    public Map<String, Object> addPayment(@RequestBody PaymentRequest r) {
        policies.addPayment(r.paymentMethodCode(), r.policyStartAt(), r.paymentLimitMinuteCount(), r.depositLimitMinuteCount(), by());
        return policies.payment();
    }

    @DeleteMapping("/payment/{id}")
    @AdminApi(menu = Menu.PAYMENT, task = Task.EDIT)
    public Map<String, Object> deletePayment(@PathVariable long id) {
        policies.deleteFuture("payment", id);
        return policies.payment();
    }

    @GetMapping("/order")
    @AdminApi(menu = Menu.ORDER, task = Task.VIEW)
    public Map<String, Object> order() {
        return policies.order();
    }

    @PostMapping("/order")
    @AdminApi(menu = Menu.ORDER, task = Task.EDIT)
    public Map<String, Object> addOrder(@RequestBody OrderRequest r) {
        policies.addOrder(r.policyStartAt(), r.autoConfirmDayCount(), r.guestCartKeepDayCount(), r.unpaidOrderKeepDayCount(), by());
        return policies.order();
    }

    @DeleteMapping("/order/{id}")
    @AdminApi(menu = Menu.ORDER, task = Task.EDIT)
    public Map<String, Object> deleteOrder(@PathVariable long id) {
        policies.deleteFuture("order", id);
        return policies.order();
    }

    public record ReturnPolicyRequest(LocalDateTime policyStartAt, Integer changeOfMindReturnDayCount, Integer returnDeliveryFeeAmount,
                                      Integer exchangeRoundTripDeliveryFeeAmount) {
    }

    @GetMapping("/return")
    @AdminApi(menu = Menu.RETURN, task = Task.VIEW)
    public Map<String, Object> returns() {
        return policies.returns();
    }

    @PostMapping("/return")
    @AdminApi(menu = Menu.RETURN, task = Task.EDIT)
    public Map<String, Object> addReturn(@RequestBody ReturnPolicyRequest r) {
        policies.addReturn(r.policyStartAt(), r.changeOfMindReturnDayCount(), r.returnDeliveryFeeAmount(), r.exchangeRoundTripDeliveryFeeAmount(), by());
        return policies.returns();
    }

    @DeleteMapping("/return/{id}")
    @AdminApi(menu = Menu.RETURN, task = Task.EDIT)
    public Map<String, Object> deleteReturn(@PathVariable long id) {
        policies.deleteFuture("return", id);
        return policies.returns();
    }

    public record PointPolicyRequest(LocalDateTime policyStartAt, java.math.BigDecimal basePointRate, Integer minUsePointAmount, Integer maxUsePointRate,
                                     Integer pointExpireMonthCount) {
    }

    @GetMapping("/point")
    @AdminApi(menu = Menu.MEMBER, task = Task.VIEW)
    public Map<String, Object> points() {
        return policies.points();
    }

    @PostMapping("/point")
    @AdminApi(menu = Menu.MEMBER, task = Task.EDIT)
    public Map<String, Object> addPoint(@RequestBody PointPolicyRequest r) {
        policies.addPoint(r.policyStartAt(), r.basePointRate(), r.minUsePointAmount(), r.maxUsePointRate(), r.pointExpireMonthCount(), by());
        return policies.points();
    }

    @DeleteMapping("/point/{id}")
    @AdminApi(menu = Menu.MEMBER, task = Task.EDIT)
    public Map<String, Object> deletePoint(@PathVariable long id) {
        policies.deleteFuture("point", id);
        return policies.points();
    }
}
