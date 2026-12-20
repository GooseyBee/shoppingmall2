package com.shoppingmall.member.web;

import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.*;

import com.shoppingmall.common.web.LoginSession;
import com.shoppingmall.member.service.ActivityService;
import com.shoppingmall.member.service.ActivityService.ProductState;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;

/** 좋아요·위시리스트·재입고 알림(D5·D17). 상태 보기만 비회원도(좋아요 수) */
@RestController
@RequiredArgsConstructor
public class ActivityController {

    private final ActivityService activity;

    public record RestockRequest(Long productVariantId) {
    }

    @GetMapping("/api/products/{productId}/my")
    public ProductState state(@PathVariable long productId, HttpServletRequest req) {
        return activity.state(LoginSession.memberIdOrNull(req), productId);
    }

    @PostMapping("/api/members/me/likes/{productId}")
    public ProductState like(@PathVariable long productId, HttpServletRequest req) {
        return activity.toggleLike(LoginSession.requireMemberId(req), productId);
    }

    @PutMapping("/api/members/me/wishlist/{productId}")
    public ProductState wish(@PathVariable long productId, HttpServletRequest req) {
        return activity.wish(LoginSession.requireMemberId(req), productId, true);
    }

    @DeleteMapping("/api/members/me/wishlist/{productId}")
    public ProductState unwish(@PathVariable long productId, HttpServletRequest req) {
        return activity.wish(LoginSession.requireMemberId(req), productId, false);
    }

    @GetMapping("/api/members/me/wishlist")
    public List<Map<String, Object>> wishlist(HttpServletRequest req) {
        return activity.wishlist(LoginSession.requireMemberId(req));
    }

    @PostMapping("/api/members/me/restock-alerts")
    public ProductState restock(@RequestBody RestockRequest body, HttpServletRequest req) {
        com.shoppingmall.member.service.Rules.check(body.productVariantId() != null, "INVALID_VARIANT", "옵션을 골라 주세요");
        return activity.requestRestock(LoginSession.requireMemberId(req), body.productVariantId());
    }

    @GetMapping("/api/members/me/restock-alerts")
    public List<Map<String, Object>> restocks(HttpServletRequest req) {
        return activity.restockAlerts(LoginSession.requireMemberId(req));
    }

    @PostMapping("/api/members/me/restock-alerts/{alertId}/cancel")
    public void cancel(@PathVariable long alertId, HttpServletRequest req) {
        activity.cancelRestock(LoginSession.requireMemberId(req), alertId);
    }
}
