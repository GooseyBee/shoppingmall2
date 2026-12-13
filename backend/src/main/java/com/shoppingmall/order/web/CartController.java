package com.shoppingmall.order.web;

import java.util.Map;

import org.springframework.web.bind.annotation.*;

import com.shoppingmall.common.web.LoginSession;
import com.shoppingmall.order.service.CartService;
import com.shoppingmall.order.service.CartService.CartView;
import com.shoppingmall.order.service.CartService.Owner;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

/** 장바구니. 로그인했으면 회원 장바구니, 아니면 비회원 쿠키의 장바구니 */
@RestController
@RequestMapping("/api/cart")
@RequiredArgsConstructor
public class CartController {

    private final CartService cart;

    public record AddRequest(Long productVariantId, Integer quantity) {
    }

    /** 수량 또는 옵션(다른 단품) 중 하나를 바꾼다 */
    public record ChangeRequest(Integer quantity, Long productVariantId) {
    }

    @GetMapping
    public CartView view(HttpServletRequest req) {
        Long memberId = LoginSession.memberIdOrNull(req);
        return cart.view(new Owner(memberId, memberId == null ? GuestCartCookie.read(req) : null));
    }

    @PostMapping("/items")
    public CartView add(@RequestBody AddRequest r, HttpServletRequest req, HttpServletResponse res) {
        Owner o = writeOwner(req, res);
        cart.add(o, r.productVariantId() == null ? -1 : r.productVariantId(), r.quantity() == null ? 0 : r.quantity());
        return cart.view(o);
    }

    @PatchMapping("/items/{cartItemId}")
    public CartView change(@PathVariable long cartItemId, @RequestBody ChangeRequest r, HttpServletRequest req,
                           HttpServletResponse res) {
        Owner o = writeOwner(req, res);
        if (r.productVariantId() != null) cart.changeOption(o, cartItemId, r.productVariantId());
        if (r.quantity() != null) cart.changeQuantity(o, cartItemId, r.quantity());
        return cart.view(o);
    }

    @DeleteMapping("/items/{cartItemId}")
    public Map<String, Object> remove(@PathVariable long cartItemId, HttpServletRequest req, HttpServletResponse res) {
        cart.remove(writeOwner(req, res), cartItemId);
        return Map.of("removed", true);
    }

    private Owner writeOwner(HttpServletRequest req, HttpServletResponse res) {
        Long memberId = LoginSession.memberIdOrNull(req);
        return new Owner(memberId, memberId == null ? GuestCartCookie.readOrCreate(req, res) : null);
    }
}
