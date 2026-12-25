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

    /** 후기 숨기기 요청 본문(숨길지 여부, 이유). */
    public record HideRequest(Boolean hidden, String reason) {
    }

    /** GET /api/products/{productId}/reviews: 상품 화면에 보일 후기 목록을 쪽(page) 단위로 돌려준다. */
    @GetMapping("/api/products/{productId}/reviews")
    public Map<String, Object> ofProduct(@PathVariable long productId, @RequestParam(defaultValue = "1") int page) {
        return reviews.forProduct(productId, page);
    }

    /** GET /api/orders/{orderId}/reviews: 로그인한 회원의 그 주문 후기 목록을 돌려준다. */
    @GetMapping("/api/orders/{orderId}/reviews")
    public List<Map<String, Object>> ofOrder(@PathVariable long orderId, HttpServletRequest req) {
        return reviews.forOrder(LoginSession.requireMemberId(req), orderId);
    }

    /** POST /api/orders/{orderId}/items/{itemId}/review: 회원이 주문상품에 후기를 쓰고 새 후기 ID를 돌려준다. */
    @PostMapping("/api/orders/{orderId}/items/{itemId}/review")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> write(@PathVariable long orderId, @PathVariable long itemId, @RequestBody Write w, HttpServletRequest req) {
        return Map.of("reviewId", reviews.write(LoginSession.requireMemberId(req), orderId, itemId, w));
    }

    /** PUT /api/members/me/reviews/{reviewId}: 회원이 자기 후기를 고친다. */
    @PutMapping("/api/members/me/reviews/{reviewId}")
    public Map<String, Object> edit(@PathVariable long reviewId, @RequestBody Write w, HttpServletRequest req) {
        reviews.edit(LoginSession.requireMemberId(req), reviewId, w);
        return Map.of("reviewId", reviewId);
    }

    /** DELETE /api/members/me/reviews/{reviewId}: 회원이 자기 후기를 지운다. */
    @DeleteMapping("/api/members/me/reviews/{reviewId}")
    public Map<String, Object> delete(@PathVariable long reviewId, HttpServletRequest req) {
        reviews.delete(LoginSession.requireMemberId(req), reviewId);
        return Map.of("deleted", true);
    }

    /** GET /api/admin/reviews: 관리자 후기 목록(보기·상품으로 거름)을 돌려주고 조회 기록을 남긴다(상담 보기 권한). */
    @GetMapping("/api/admin/reviews")
    @AdminApi(menu = Menu.INQUIRY, task = Task.VIEW)
    public Map<String, Object> adminList(@RequestParam(required = false) String view, @RequestParam(required = false) Long productId,
                                         @RequestParam(defaultValue = "1") int page) {
        var m = reviews.adminList(view, productId, page);
        AdminWork.now().lookup("후기 목록" + (view == null || view.isBlank() ? "" : " " + view) + (productId == null ? "" : " 상품 " + productId),
                ((List<?>) m.get("rows")).size());
        return m;
    }

    /** POST /api/admin/reviews/{reviewId}/hidden: 관리자가 후기를 숨기거나 다시 보이게 하고, 작업 대상 회원을 기록한다(상담 고치기 권한). */
    @PostMapping("/api/admin/reviews/{reviewId}/hidden")
    @AdminApi(menu = Menu.INQUIRY, task = Task.EDIT)
    public Map<String, Object> hide(@PathVariable long reviewId, @RequestBody HideRequest r) {
        boolean hidden = Boolean.TRUE.equals(r.hidden());
        long member = reviews.hide(reviewId, hidden, r.reason(), AdminWork.now().admin().adminId());
        AdminWork.now().subject("MEMBER", member);
        return Map.of("hidden", hidden);
    }
}
