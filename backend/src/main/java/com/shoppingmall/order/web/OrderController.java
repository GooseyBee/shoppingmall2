package com.shoppingmall.order.web;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.common.web.LoginSession;
import com.shoppingmall.order.service.OrderService;
import com.shoppingmall.order.service.OrderService.AddressChange;
import com.shoppingmall.order.service.OrderService.Candidate;
import com.shoppingmall.order.service.OrderService.OrderView;
import com.shoppingmall.order.service.OrderService.PlaceRequest;
import com.shoppingmall.order.service.OrderService.Placed;
import com.shoppingmall.order.service.OrderService.Recipient;
import com.shoppingmall.order.service.OrderService.Summary;
import com.shoppingmall.payment.gateway.PaymentGateway.RefundAccount;
import com.shoppingmall.payment.service.PaymentService;
import com.shoppingmall.payment.service.PaymentService.CancelPart;
import com.shoppingmall.payment.service.PaymentService.RefundSummary;
import com.shoppingmall.payment.service.PaymentService.Started;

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
    private final com.shoppingmall.stock.service.StockService stock;

    /**
     * 취소 요청. 입금 전이면 주문 전체(items 비움). 결제 뒤면 items가 비면 남은 상품 전체, 있으면 그 상품·수량만.
     * 가상계좌로 낸 주문은 돌려받을 계좌(refundAccount) 필수.
     */
    public record CancelRequest(String reasonCode, String reasonContent, List<CancelPart> items, RefundAccount refundAccount) {
    }

    /** 비회원 주문 조회·동의 철회·가져오기 요청 본문(주문번호, 주문 비밀번호). */
    public record GuestPasswordRequest(String orderNumber, String password) {
    }

    /** POST /api/orders: 주문을 만든다. 같은 주문요청키로 겹쳐 눌러 실패하면 앞서 만든 주문을 돌려주고, 비회원이면 이 브라우저에 주문을 허락한다. */
    @PostMapping("/orders")
    @ResponseStatus(HttpStatus.CREATED)
    public Placed place(@RequestBody PlaceRequest r, HttpServletRequest req) {
        Long memberId = LoginSession.memberIdOrNull(req);
        Placed p;
        try {
            p = orders.place(memberId, r);
        } catch (RuntimeException e) {
            // 겹쳐 누르면 뒤 요청은 재고 부족·중복 키로 실패함. 앞 요청이 주문을 만들었으면 그 주문을 돌려줌(2026-12-21)
            p = orders.placedByKey(memberId, r.orderRequestKey()).orElseThrow(() -> e);
        }
        if (memberId == null) OrderAccess.allowGuest(req, p.orderId());
        return p;
    }

    /** 주문서 금액 미리 보기 요청 본문(상품 목록, 우편번호, 쓸 적립금). */
    public record QuoteRequest(List<OrderService.Item> items, String postalCode, Integer usedPointAmount) {
    }

    /** 주문서 금액 미리 보기(5-15 ◆): 재고는 잡지 않음 */
    @PostMapping("/orders/quote")
    public OrderService.Quote quote(@RequestBody QuoteRequest r, HttpServletRequest req) {
        return orders.quote(LoginSession.memberIdOrNull(req), r.items(), r.postalCode(), r.usedPointAmount());
    }

    /** GET /api/terms/guest-order: 비회원 주문 때 보여 줄 약관 목록을 돌려준다. */
    @GetMapping("/terms/guest-order")
    public List<Map<String, Object>> guestTerms() {
        return orders.guestTermsView();
    }

    /** GET /api/members/me/orders: 로그인한 회원의 주문 목록을 돌려준다. */
    @GetMapping("/members/me/orders")
    public List<Summary> myOrders(HttpServletRequest req) {
        return orders.myOrders(LoginSession.requireMemberId(req));
    }

    /** GET /api/members/me/orders/{orderId}: 로그인한 회원의 주문 상세를 돌려준다. */
    @GetMapping("/members/me/orders/{orderId}")
    public OrderView myOrder(@PathVariable long orderId, HttpServletRequest req) {
        return orders.memberOrder(LoginSession.requireMemberId(req), orderId);
    }

    /** POST /api/guest-orders/lookup: 주문번호·비밀번호로 비회원 주문을 찾아 돌려주고, 이 브라우저에 그 주문을 허락한다. */
    @PostMapping("/guest-orders/lookup")
    public OrderView guestLookup(@RequestBody GuestPasswordRequest r, HttpServletRequest req) {
        OrderView v = orders.guestLookup(r.orderNumber(), r.password());
        OrderAccess.allowGuest(req, v.orderId());
        return v;
    }

    /** 비회원 주문 비밀번호 재설정 요청: 주문번호, 주문자 휴대전화, 인증 요청 번호(GUEST_PASSWORD), 새 비밀번호 */
    public record GuestResetRequest(String orderNumber, String mobilePhone, Long verificationId, String newPassword) {
    }

    /** POST /api/guest-orders/reset-password: 주문자 휴대전화 인증 뒤 비회원 주문 비밀번호를 새로 정한다(조회는 새 비밀번호로 다시) */
    @PostMapping("/guest-orders/reset-password")
    public Map<String, Object> guestResetPassword(@RequestBody GuestResetRequest r) {
        orders.resetGuestPassword(r.orderNumber(), r.mobilePhone(), r.verificationId(), r.newPassword());
        return Map.of("reset", true);
    }

    /** 비회원 개인정보 동의 철회(5-6 ★3). archived가 true면 이제 조회할 수 없고, false면 주문이 끝난 뒤 옮긴다 */
    @PostMapping("/guest-orders/revoke-consent")
    public Map<String, Object> revokeConsent(@RequestBody GuestPasswordRequest r) {
        return Map.of("revoked", true, "archived", orders.revokeGuestConsent(r.orderNumber(), r.password()));
    }

    /** POST /api/orders/{orderId}/cancel: 주문을 취소한다. 입금 전이면 주문 전체만 취소하고 가상계좌를 닫으며, 결제 뒤면 고른 상품·수량을 취소하고 환불 정보를 돌려준다. */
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
            payments.voidVirtualAccounts(orderId);   // 취소가 끝난 뒤 대행사에서 가상계좌를 닫음(결제 조건 99)
            return Map.of("canceled", true);
        }
        if ("OUT_OF_STOCK".equals(r.reasonCode())) stock.checkOutOfStockCancel(orderId, r.items());
        return Map.of("canceled", true, "refund", payments.cancelPaid(orderId, r.items(), r.reasonCode(), r.reasonContent(), r.refundAccount()));
    }

    /** 재고가 모자란 주문상품(조건 241, 5-13). canWait면 기다리기를 고를 수 있음(배송준비중만) */
    @GetMapping("/orders/{orderId}/shortages")
    public List<Map<String, Object>> shortages(@PathVariable long orderId, HttpServletRequest req) {
        access.check(req, orderId);
        return stock.shortagesOfOrder(orderId);
    }

    /** 손님이 기다리기를 고름(BACKORDERED, 5-13 ★3 A). 취소는 /cancel(사유 OUT_OF_STOCK이 아니라 손님 사유로) */
    @PostMapping("/orders/{orderId}/items/{itemId}/backorder")
    public Map<String, Object> backorder(@PathVariable long orderId, @PathVariable long itemId, HttpServletRequest req) {
        access.check(req, orderId);
        return Map.of("orderItemId", stock.backorder(orderId, itemId, "CUSTOMER", null));
    }

    /** 배송지 변경. 결제 뒤 추가배송비가 줄면 차액을 돌려주며 바꿈(가상계좌로 냈으면 refundAccount 필수) */
    public record AddressRequest(String name, String mobilePhone, String phone, String postalCode, String baseAddress,
                                 String detailAddress, String deliveryMessage, RefundAccount refundAccount, String paymentMethod) {
        /** 요청의 받는 분·주소 칸으로 Recipient를 만든다. */
        Recipient recipient() {
            return new Recipient(name, mobilePhone, phone, postalCode, baseAddress, detailAddress, deliveryMessage);
        }
    }

    /**
     * 배송지 변경(주문 조건 36, 결제 조건 213·273). 결제 뒤 추가배송비가 늘면 409 EXTRA_PAYMENT_REQUIRED:
     * 화면은 같은 내용으로 POST .../address/payment를 불러 차액을 결제하고, 결제가 완료되면 주소가 바뀐다
     */
    @PatchMapping("/orders/{orderId}/address")
    public OrderView changeAddress(@PathVariable long orderId, @RequestBody AddressRequest r, HttpServletRequest req) {
        access.check(req, orderId);
        AddressChange c = orders.changeAddress(orderId, r.recipient());
        if (c.difference() > 0)
            throw ApiException.conflict("EXTRA_PAYMENT_REQUIRED", "추가배송비 " + String.format("%,d", c.difference()) + "원을 더 내야 배송지를 바꿀 수 있습니다");
        if (c.difference() < 0) payments.changeAddressWithRefund(orderId, c.recipient(), r.refundAccount());
        return orders.view(orderId);
    }

    /** 늘어난 추가배송비 결제 시작(카드·간편결제). 새 주소는 이 브라우저 세션에만 두고 결제가 완료되면 바꿈(결제 조건 273) */
    @PostMapping("/orders/{orderId}/address/payment")
    @ResponseStatus(HttpStatus.CREATED)
    public Started startAddressPayment(@PathVariable long orderId, @RequestBody AddressRequest r, HttpServletRequest req) {
        access.check(req, orderId);
        Recipient rc = orders.checkedRecipient(r.recipient());
        Started s = payments.startExtraDelivery(orderId, rc, r.paymentMethod(), req.getRemoteAddr());
        PendingAddress.put(req, s.paymentRequestKey(), rc);
        return s;
    }

    /** 주문의 환불 목록. accountNeeded면 환불 계좌를 받아야 함(늦은 가상계좌 입금, 결제 조건 272) */
    @GetMapping("/orders/{orderId}/refunds")
    public List<RefundSummary> refunds(@PathVariable long orderId, HttpServletRequest req) {
        access.check(req, orderId);
        return payments.refunds(orderId);
    }

    /** POST /api/orders/{orderId}/refunds/{refundId}/account: 손님이 환불받을 계좌를 적는다. */
    @PostMapping("/orders/{orderId}/refunds/{refundId}/account")
    public RefundSummary refundAccount(@PathVariable long orderId, @PathVariable long refundId, @RequestBody RefundAccount a, HttpServletRequest req) {
        access.check(req, orderId);
        return payments.submitRefundAccount(orderId, refundId, a);
    }

    /** 손님이 직접 구매확정(ORD-09, 5-5 ★4). 회원은 자기 주문, 비회원은 조회에 성공한 주문 */
    @PostMapping("/orders/{orderId}/items/{orderItemId}/confirm")
    public OrderView confirm(@PathVariable long orderId, @PathVariable long orderItemId, HttpServletRequest req) {
        access.check(req, orderId);
        orders.confirm(orderId, orderItemId, "CUSTOMER");
        return orders.view(orderId);
    }

    /** GET /api/members/me/guest-orders/candidates: 로그인한 회원이 가져올 수 있는 비회원 주문 후보 목록을 돌려준다. */
    @GetMapping("/members/me/guest-orders/candidates")
    public List<Candidate> linkCandidates(HttpServletRequest req) {
        return orders.linkCandidates(LoginSession.requireMemberId(req));
    }

    /** POST /api/members/me/guest-orders/link: 주문번호·비밀번호가 맞는 비회원 주문을 로그인한 회원 주문으로 가져오고 주문 ID를 돌려준다. */
    @PostMapping("/members/me/guest-orders/link")
    public Map<String, Object> link(@RequestBody GuestPasswordRequest r, HttpServletRequest req) {
        return Map.of("orderId", orders.link(LoginSession.requireMemberId(req), r.orderNumber(), r.password()));
    }
}
