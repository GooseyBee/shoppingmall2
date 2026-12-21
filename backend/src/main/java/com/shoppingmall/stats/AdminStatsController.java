package com.shoppingmall.stats;

import java.time.LocalDate;
import java.util.Map;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import com.shoppingmall.admin.AdminApi;
import com.shoppingmall.admin.Menu;
import com.shoppingmall.admin.Task;

import lombok.RequiredArgsConstructor;

/**
 * 관리자 통계(◆). 권한은 새 메뉴 코드를 만들지 않고 숫자가 나온 메뉴의 보기 권한을 그대로 씀:
 * 매출 = 결제, 주문·많이 팔린 상품 = 주문, 반품 = 반품, 회원 = 회원.
 */
@RestController
@RequestMapping("/api/admin/stats")
@RequiredArgsConstructor
public class AdminStatsController {

    private final StatsService stats;

    private static StatsService.Range range(LocalDate from, LocalDate to, String unit) {
        return new StatsService.Range(from, to, unit == null ? "DAY" : unit);
    }

    @GetMapping("/sales")
    @AdminApi(menu = Menu.PAYMENT, task = Task.VIEW)
    public Map<String, Object> sales(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, @RequestParam(required = false) String unit) {
        return stats.sales(range(from, to, unit));
    }

    @GetMapping("/orders")
    @AdminApi(menu = Menu.ORDER, task = Task.VIEW)
    public Map<String, Object> orders(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, @RequestParam(required = false) String unit) {
        return stats.orders(range(from, to, unit));
    }

    @GetMapping("/products")
    @AdminApi(menu = Menu.ORDER, task = Task.VIEW)
    public Map<String, Object> products(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return stats.products(range(from, to, "MONTH"));
    }

    @GetMapping("/returns")
    @AdminApi(menu = Menu.RETURN, task = Task.VIEW)
    public Map<String, Object> returns(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return stats.returns(range(from, to, "MONTH"));
    }

    @GetMapping("/members")
    @AdminApi(menu = Menu.MEMBER, task = Task.VIEW)
    public Map<String, Object> members(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, @RequestParam(required = false) String unit) {
        return stats.members(range(from, to, unit));
    }
}
