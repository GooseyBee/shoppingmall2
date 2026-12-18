package com.shoppingmall.product.web;

import java.util.*;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import com.shoppingmall.admin.AdminApi;
import com.shoppingmall.admin.AdminWork;
import com.shoppingmall.admin.Menu;
import com.shoppingmall.admin.Task;
import com.shoppingmall.common.code.CodeService;
import com.shoppingmall.product.service.DisplayAdminService;
import com.shoppingmall.product.service.DisplayAdminService.GroupInput;
import com.shoppingmall.product.service.DisplayAdminService.LinkInput;

import lombok.RequiredArgsConstructor;

/** 관리자 전시 메뉴(5-10): 카테고리·기획전, 진열 상품·순서, 대표 카테고리, 함께 스타일링. 모두 DISPLAY 권한(5-10 대조표 5절) */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminDisplayController {

    private final DisplayAdminService display;
    private final CodeService codes;

    public record MoveRequest(Integer direction) {
    }

    public record ProductRequest(Long productId) {
    }

    public record OrderRequest(List<Long> productIds) {
    }

    public record RepresentativeRequest(Long displayGroupId) {
    }

    @GetMapping("/display-groups")
    @AdminApi(menu = Menu.DISPLAY, task = Task.VIEW)
    public Map<String, Object> groups() {
        var rows = display.groups();
        AdminWork.now().lookup("진열 묶음 목록", rows.size());
        return Map.of("rows", rows, "types", codes.names("DISP_TP"), "linkTypes", codes.names("PRODUCT_LINK_TYPE"), "statuses", codes.names("SALE_STAT"));
    }

    @PostMapping("/display-groups")
    @ResponseStatus(HttpStatus.CREATED)
    @AdminApi(menu = Menu.DISPLAY, task = Task.EDIT)
    public Map<String, Object> create(@RequestBody GroupInput in) {
        long id = display.createGroup(in, worker());
        return done("진열 묶음 만들기", id);
    }

    @PutMapping("/display-groups/{id}")
    @AdminApi(menu = Menu.DISPLAY, task = Task.EDIT)
    public Map<String, Object> update(@PathVariable long id, @RequestBody GroupInput in) {
        display.updateGroup(id, in, worker());
        return done("진열 묶음 고치기", id);
    }

    @PostMapping("/display-groups/{id}/move")
    @AdminApi(menu = Menu.DISPLAY, task = Task.EDIT)
    public Map<String, Object> move(@PathVariable long id, @RequestBody MoveRequest r) {
        display.moveGroup(id, r.direction() == null ? 0 : r.direction(), worker());
        return done("진열 묶음 순서", id);
    }

    @DeleteMapping("/display-groups/{id}")
    @AdminApi(menu = Menu.DISPLAY, task = Task.DELETE)
    public Map<String, Object> delete(@PathVariable long id) {
        display.deleteGroup(id);
        return done("진열 묶음 지우기", id);
    }

    @GetMapping("/display-groups/{id}/products")
    @AdminApi(menu = Menu.DISPLAY, task = Task.VIEW)
    public List<Map<String, Object>> products(@PathVariable long id) {
        var rows = display.groupProducts(id);
        AdminWork.now().lookup("진열 상품: 묶음 " + id, rows.size());
        return rows;
    }

    @PostMapping("/display-groups/{id}/products")
    @AdminApi(menu = Menu.DISPLAY, task = Task.EDIT)
    public Map<String, Object> add(@PathVariable long id, @RequestBody ProductRequest r) {
        if (r.productId() == null) throw com.shoppingmall.common.web.ApiException.badRequest("INVALID_PRODUCT", "상품을 골라 주세요");
        display.addProduct(id, r.productId(), worker());
        return done("진열 넣기: 상품 " + r.productId() + ",", id);
    }

    @DeleteMapping("/display-groups/{id}/products/{productId}")
    @AdminApi(menu = Menu.DISPLAY, task = Task.DELETE)
    public Map<String, Object> remove(@PathVariable long id, @PathVariable long productId) {
        display.removeProduct(id, productId);
        return done("진열 빼기: 상품 " + productId + ",", id);
    }

    @PutMapping("/display-groups/{id}/products/order")
    @AdminApi(menu = Menu.DISPLAY, task = Task.EDIT)
    public Map<String, Object> reorder(@PathVariable long id, @RequestBody OrderRequest r) {
        display.reorder(id, r.productIds(), worker());
        return done("진열 순서", id);
    }

    @GetMapping("/products/{id}/display")
    @AdminApi(menu = Menu.DISPLAY, task = Task.VIEW)
    public Map<String, Object> productDisplay(@PathVariable long id) {
        var m = display.productDisplay(id);
        AdminWork.now().lookup("상품 전시: 상품번호 " + id, 1);
        return m;
    }

    @PutMapping("/products/{id}/representative-category")
    @AdminApi(menu = Menu.DISPLAY, task = Task.EDIT)
    public Map<String, Object> representative(@PathVariable long id, @RequestBody RepresentativeRequest r) {
        display.setRepresentative(id, r.displayGroupId(), worker());
        AdminWork.now().lookup("대표 카테고리: 상품번호 " + id, 1);
        return Map.of("productId", id);
    }

    @PutMapping("/products/{id}/links")
    @AdminApi(menu = Menu.DISPLAY, task = Task.EDIT)
    public Map<String, Object> links(@PathVariable long id, @RequestBody List<LinkInput> rows) {
        display.saveLinks(id, rows, worker());
        AdminWork.now().lookup("함께 스타일링: 상품번호 " + id, 1);
        return Map.of("productId", id);
    }

    private static long worker() {
        return AdminWork.now().admin().adminId();
    }

    private static Map<String, Object> done(String what, long groupId) {
        AdminWork.now().lookup(what + " 진열묶음번호 " + groupId, 1);
        return Map.of("displayGroupId", groupId);
    }
}
