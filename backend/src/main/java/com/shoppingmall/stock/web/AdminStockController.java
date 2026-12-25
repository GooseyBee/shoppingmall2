package com.shoppingmall.stock.web;

import org.springframework.http.ResponseEntity;
import com.shoppingmall.common.web.Csv;
import java.util.*;

import org.springframework.web.bind.annotation.*;

import com.shoppingmall.admin.AdminApi;
import com.shoppingmall.admin.AdminWork;
import com.shoppingmall.admin.Menu;
import com.shoppingmall.admin.Task;
import com.shoppingmall.stock.service.StockService;

import lombok.RequiredArgsConstructor;

/** 관리자 재고 메뉴(5-13): 재고 목록, 단품 재고·이력, 입고·불량·폐기·실사, 알림 기준, 재고대기 */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminStockController {

    private final StockService stock;

    /** 재고 변경 요청 본문(변경 종류, 수량). */
    public record ChangeRequest(String type, Integer quantity) {
    }

    /** 재고 알림 기준 요청 본문(알림 기준 수량). */
    public record AlertRequest(Integer quantity) {
    }

    /** GET /api/admin/stock: 재고 목록을 보기·검색어로 걸러 쪽 단위로 돌려준다. */
    @GetMapping("/stock")
    @AdminApi(menu = Menu.STOCK, task = Task.VIEW)
    public Map<String, Object> list(@RequestParam(required = false) String view, @RequestParam(required = false) String keyword,
                                    @RequestParam(defaultValue = "1") int page) {
        return stock.list(view, keyword, page);
    }

    /** 재고 내려받기(권한 12) ◆ */
    @GetMapping("/stock/download")
    @AdminApi(menu = Menu.STOCK, task = Task.DOWNLOAD)
    public ResponseEntity<byte[]> download(@RequestParam(required = false) String view, @RequestParam(required = false) String keyword) {
        var rows = Csv.all(p -> stock.list(view, keyword, p));
        AdminWork.now().lookup("재고 내려받기" + (view == null || view.isBlank() ? "" : " 보기 " + view) + (keyword == null || keyword.isBlank() ? "" : " 검색어 " + keyword.strip()), rows.size());
        return Csv.file("재고", List.of(Csv.col("상품", "product_name"), Csv.col("색상", r -> Objects.requireNonNullElse(r.get("color_name"), r.get("color_code"))),
                Csv.col("사이즈", r -> Objects.requireNonNullElse(r.get("size_name"), r.get("size_code"))), Csv.col("단품코드", "product_variant_code"),
                Csv.col("창고", "stock_quantity"), Csv.col("잡아 둔", "reserved_quantity"), Csv.col("묶인", "held_quantity"),
                Csv.col("팔 수 있는", "available_quantity"), Csv.col("알림 기준", "stock_alert_quantity"), Csv.col("재고대기", "backordered_quantity"),
                Csv.yes("이력 합계와 다름", "mismatch"), Csv.yes("판매중지", "is_variant_sale_stopped")), rows);
    }

    /** GET /api/admin/product-variants/{id}/stock: 단품 하나의 재고와 이력을 돌려준다. */
    @GetMapping("/product-variants/{id}/stock")
    @AdminApi(menu = Menu.STOCK, task = Task.VIEW)
    public Map<String, Object> detail(@PathVariable long id, @RequestParam(defaultValue = "1") int page) {
        return stock.detail(id, page);
    }

    /** POST /api/admin/product-variants/{id}/stock-changes: 단품 재고를 종류(입고·불량·폐기·실사 등)와 수량대로 바꾼다. */
    @PostMapping("/product-variants/{id}/stock-changes")
    @AdminApi(menu = Menu.STOCK, task = Task.EDIT)
    public Map<String, Object> change(@PathVariable long id, @RequestBody ChangeRequest r) {
        return stock.change(id, r.type(), r.quantity(), AdminWork.now().admin().adminId());
    }

    /** PUT /api/admin/product-variants/{id}/stock-alert: 단품의 재고 알림 기준 수량을 저장한다. */
    @PutMapping("/product-variants/{id}/stock-alert")
    @AdminApi(menu = Menu.STOCK, task = Task.EDIT)
    public Map<String, Object> alert(@PathVariable long id, @RequestBody AlertRequest r) {
        stock.alert(id, r.quantity(), AdminWork.now().admin().adminId());
        return Map.of("saved", true);
    }

    /** 재고대기 다시 셈: 송장 취소·주문 취소로 남는 개수가 생겼을 때 관리자가 누름 ◆ */
    @PostMapping("/product-variants/{id}/release-backorders")
    @AdminApi(menu = Menu.STOCK, task = Task.EDIT)
    public Map<String, Object> release(@PathVariable long id) {
        return Map.of("released", stock.releaseBackorders(id));
    }

    /** 손님의 답(전화 등)을 받아 관리자가 재고대기로 바꿈(★3 A). 주문 메뉴 권한 */
    @PostMapping("/orders/{orderId}/items/{itemId}/backorder")
    @AdminApi(menu = Menu.ORDER, task = Task.EDIT)
    public Map<String, Object> backorder(@PathVariable long orderId, @PathVariable long itemId) {
        long id = stock.backorder(orderId, itemId, "ADMIN", AdminWork.now().admin().adminId());
        AdminWork.now().subject("ORDER", orderId).lookup("재고대기 " + id, 1);
        return Map.of("orderItemId", id);
    }
}
