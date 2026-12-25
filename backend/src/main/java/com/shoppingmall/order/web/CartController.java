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

    /** 장바구니 담기 요청: 단품 번호와 수량 */
    public record AddRequest(Long productVariantId, Integer quantity) {
    }

    /** 수량 또는 옵션(다른 단품) 중 하나를 바꾼다 */
    public record ChangeRequest(Integer quantity, Long productVariantId) {
    }

    /** GET /api/cart: 내 장바구니 보기(회원은 회원 장바구니, 아니면 쿠키의 비회원 장바구니) */
    @GetMapping
    public CartView view(HttpServletRequest req) {
        Long memberId = LoginSession.memberIdOrNull(req);
        return cart.view(new Owner(memberId, memberId == null ? GuestCartCookie.read(req) : null));
    }

    /** POST /api/cart/items: 단품 담기. 비회원 쿠키가 없으면 새로 만들고, 바뀐 장바구니를 돌려줌 */
    @PostMapping("/items")
    public CartView add(@RequestBody AddRequest r, HttpServletRequest req, HttpServletResponse res) {
        Owner o = writeOwner(req, res);
        cart.add(o, r.productVariantId() == null ? -1 : r.productVariantId(), r.quantity() == null ? 0 : r.quantity());
        return cart.view(o);
    }

    /** PATCH /api/cart/items/{cartItemId}: 장바구니 줄의 옵션(단품)이나 수량 바꾸기. 바뀐 장바구니를 돌려줌 */
    @PatchMapping("/items/{cartItemId}")
    public CartView change(@PathVariable long cartItemId, @RequestBody ChangeRequest r, HttpServletRequest req,
                           HttpServletResponse res) {
        Owner o = writeOwner(req, res);
        if (r.productVariantId() != null) cart.changeOption(o, cartItemId, r.productVariantId());
        if (r.quantity() != null) cart.changeQuantity(o, cartItemId, r.quantity());
        return cart.view(o);
    }

    /** DELETE /api/cart/items/{cartItemId}: 장바구니 줄 하나 빼기 */
    @DeleteMapping("/items/{cartItemId}")
    public Map<String, Object> remove(@PathVariable long cartItemId, HttpServletRequest req, HttpServletResponse res) {
        cart.remove(writeOwner(req, res), cartItemId);
        return Map.of("removed", true);
    }

    /** 바꾸는 요청의 장바구니 주인: 로그인했으면 회원, 아니면 비회원 쿠키(없으면 새로 만듦) */
    private Owner writeOwner(HttpServletRequest req, HttpServletResponse res) {
        Long memberId = LoginSession.memberIdOrNull(req);
        return new Owner(memberId, memberId == null ? GuestCartCookie.readOrCreate(req, res) : null);
    }
}
