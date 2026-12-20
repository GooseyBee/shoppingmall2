package com.shoppingmall.review;

import java.util.*;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import com.shoppingmall.admin.AdminApi;
import com.shoppingmall.admin.AdminWork;
import com.shoppingmall.admin.Menu;
import com.shoppingmall.admin.Task;
import com.shoppingmall.common.web.LoginSession;
import com.shoppingmall.review.ReviewService.Write;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;

/** 상품 후기(5-23 ◆): 상품 화면 보기, 회원 쓰기·고치기·지우기, 관리자(상담 메뉴) 보기·숨기기 */
@RestController
@RequiredArgsConstructor
public class ReviewController {

    private final ReviewService reviews;

    public record HideRequest(Boolean hidden, String reason) {
    }

    @GetMapping("/api/products/{productId}/reviews")
    public Map<String, Object> ofProduct(@PathVariable long productId, @RequestParam(defaultValue = "1") int page) {
        return reviews.forProduct(productId, page);
    }

    @GetMapping("/api/orders/{orderId}/reviews")
    public List<Map<String, Object>> ofOrder(@PathVariable long orderId, HttpServletRequest req) {
        return reviews.forOrder(LoginSession.requireMemberId(req), orderId);
    }

    @PostMapping("/api/orders/{orderId}/items/{itemId}/review")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> write(@PathVariable long orderId, @PathVariable long itemId, @RequestBody Write w, HttpServletRequest req) {
        return Map.of("reviewId", reviews.write(LoginSession.requireMemberId(req), orderId, itemId, w));
    }

    @PutMapping("/api/members/me/reviews/{reviewId}")
    public Map<String, Object> edit(@PathVariable long reviewId, @RequestBody Write w, HttpServletRequest req) {
        reviews.edit(LoginSession.requireMemberId(req), reviewId, w);
        return Map.of("reviewId", reviewId);
    }

    @DeleteMapping("/api/members/me/reviews/{reviewId}")
    public Map<String, Object> delete(@PathVariable long reviewId, HttpServletRequest req) {
        reviews.delete(LoginSession.requireMemberId(req), reviewId);
        return Map.of("deleted", true);
    }

    @GetMapping("/api/admin/reviews")
    @AdminApi(menu = Menu.INQUIRY, task = Task.VIEW)
    public Map<String, Object> adminList(@RequestParam(required = false) String view, @RequestParam(required = false) Long productId,
                                         @RequestParam(defaultValue = "1") int page) {
        var m = reviews.adminList(view, productId, page);
        AdminWork.now().lookup("후기 목록" + (view == null || view.isBlank() ? "" : " " + view) + (productId == null ? "" : " 상품 " + productId),
                ((List<?>) m.get("rows")).size());
        return m;
    }

    @PostMapping("/api/admin/reviews/{reviewId}/hidden")
    @AdminApi(menu = Menu.INQUIRY, task = Task.EDIT)
    public Map<String, Object> hide(@PathVariable long reviewId, @RequestBody HideRequest r) {
        boolean hidden = Boolean.TRUE.equals(r.hidden());
        long member = reviews.hide(reviewId, hidden, r.reason(), AdminWork.now().admin().adminId());
        AdminWork.now().subject("MEMBER", member);
        return Map.of("hidden", hidden);
    }
}
