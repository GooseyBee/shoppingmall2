package com.shoppingmall.stats;

import java.time.LocalDate;
import java.util.Map;
import java.util.List;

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
    private final BreakdownService breakdown;

    /** 조회 기간(from~to)과 묶는 단위로 통계 범위를 만든다. 단위가 없으면 DAY(하루씩). */
    private static StatsService.Range range(LocalDate from, LocalDate to, String unit) {
        return new StatsService.Range(from, to, unit == null ? "DAY" : unit);
    }

    /** GET /api/admin/stats/sales: 기간별 매출 통계를 돌려준다(결제 보기 권한). */
    @GetMapping("/sales")
    @AdminApi(menu = Menu.PAYMENT, task = Task.VIEW)
    public Map<String, Object> sales(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, @RequestParam(required = false) String unit) {
        return stats.sales(range(from, to, unit));
    }

    /** GET /api/admin/stats/orders: 기간별 주문 통계를 돌려준다(주문 보기 권한). */
    @GetMapping("/orders")
    @AdminApi(menu = Menu.ORDER, task = Task.VIEW)
    public Map<String, Object> orders(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, @RequestParam(required = false) String unit) {
        return stats.orders(range(from, to, unit));
    }

    /** GET /api/admin/stats/products: 기간 안 많이 팔린 상품 통계를 월 단위로 돌려준다(주문 보기 권한). */
    @GetMapping("/products")
    @AdminApi(menu = Menu.ORDER, task = Task.VIEW)
    public Map<String, Object> products(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return stats.products(range(from, to, "MONTH"));
    }

    /** GET /api/admin/stats/returns: 기간 안 반품 통계를 월 단위로 돌려준다(반품 보기 권한). */
    @GetMapping("/returns")
    @AdminApi(menu = Menu.RETURN, task = Task.VIEW)
    public Map<String, Object> returns(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return stats.returns(range(from, to, "MONTH"));
    }

    /** GET /api/admin/stats/members: 기간별 회원 통계를 돌려준다(회원 보기 권한). */
    @GetMapping("/members")
    @AdminApi(menu = Menu.MEMBER, task = Task.VIEW)
    public Map<String, Object> members(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, @RequestParam(required = false) String unit) {
        return stats.members(range(from, to, unit));
    }

    @GetMapping("/detail/orders")
    @AdminApi(menu = Menu.ORDER, task = Task.VIEW)
    public List<Map<String,Object>> ordersDetail(@RequestParam String report,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return breakdown.orders(report, range(from, to, "MONTH"));
    }

    @GetMapping("/detail/interest")
    @AdminApi(menu = Menu.PRODUCT, task = Task.VIEW)
    public List<Map<String,Object>> interestDetail(@RequestParam String report,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return breakdown.interest(report, range(from, to, "MONTH"));
    }

    @GetMapping("/detail/members")
    @AdminApi(menu = Menu.MEMBER, task = Task.VIEW)
    public List<Map<String,Object>> membersDetail(@RequestParam String report,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return breakdown.members(report, range(from, to, "MONTH"));
    }

    @GetMapping("/detail/claims")
    @AdminApi(menu = Menu.RETURN, task = Task.VIEW)
    public List<Map<String,Object>> claimsDetail(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return breakdown.claims(range(from, to, "MONTH"));
    }
}
