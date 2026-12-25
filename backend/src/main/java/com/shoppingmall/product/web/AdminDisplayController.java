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

    /** 진열 묶음 순서 이동 요청 본문(direction: -1=위, 1=아래). */
    public record MoveRequest(Integer direction) {
    }

    /** 진열 상품 넣기 요청 본문(상품 ID). */
    public record ProductRequest(Long productId) {
    }

    /** 진열 순서 저장 요청 본문(새 순서대로 놓은 상품 ID 목록). */
    public record OrderRequest(List<Long> productIds) {
    }

    /** 대표 카테고리 지정 요청 본문(진열 묶음 ID). */
    public record RepresentativeRequest(Long displayGroupId) {
    }

    /** GET /api/admin/display-groups: 진열 묶음(카테고리·기획전) 목록과 화면에 쓸 코드 이름들을 돌려준다. */
    @GetMapping("/display-groups")
    @AdminApi(menu = Menu.DISPLAY, task = Task.VIEW)
    public Map<String, Object> groups() {
        var rows = display.groups();
        AdminWork.now().lookup("진열 묶음 목록", rows.size());
        return Map.of("rows", rows, "types", codes.names("DISP_TP"), "linkTypes", codes.names("PRODUCT_LINK_TYPE"), "statuses", codes.names("SALE_STAT"));
    }

    /** POST /api/admin/display-groups: 진열 묶음을 새로 만들고 ID를 돌려준다. */
    @PostMapping("/display-groups")
    @ResponseStatus(HttpStatus.CREATED)
    @AdminApi(menu = Menu.DISPLAY, task = Task.EDIT)
    public Map<String, Object> create(@RequestBody GroupInput in) {
        long id = display.createGroup(in, worker());
        return done("진열 묶음 만들기", id);
    }

    /** PUT /api/admin/display-groups/{id}: 진열 묶음 정보를 고친다. */
    @PutMapping("/display-groups/{id}")
    @AdminApi(menu = Menu.DISPLAY, task = Task.EDIT)
    public Map<String, Object> update(@PathVariable long id, @RequestBody GroupInput in) {
        display.updateGroup(id, in, worker());
        return done("진열 묶음 고치기", id);
    }

    /** POST /api/admin/display-groups/{id}/move: 진열 묶음을 한 칸 옮긴다(direction -1=위, 1=아래, 그 밖의 값은 거절). */
    @PostMapping("/display-groups/{id}/move")
    @AdminApi(menu = Menu.DISPLAY, task = Task.EDIT)
    public Map<String, Object> move(@PathVariable long id, @RequestBody MoveRequest r) {
        display.moveGroup(id, r.direction() == null ? 0 : r.direction(), worker());
        return done("진열 묶음 순서", id);
    }

    /** DELETE /api/admin/display-groups/{id}: 진열 묶음을 지운다. */
    @DeleteMapping("/display-groups/{id}")
    @AdminApi(menu = Menu.DISPLAY, task = Task.DELETE)
    public Map<String, Object> delete(@PathVariable long id) {
        display.deleteGroup(id);
        return done("진열 묶음 지우기", id);
    }

    /** GET /api/admin/display-groups/{id}/products: 진열 묶음에 든 상품 목록을 돌려준다. */
    @GetMapping("/display-groups/{id}/products")
    @AdminApi(menu = Menu.DISPLAY, task = Task.VIEW)
    public List<Map<String, Object>> products(@PathVariable long id) {
        var rows = display.groupProducts(id);
        AdminWork.now().lookup("진열 상품: 묶음 " + id, rows.size());
        return rows;
    }

    /** POST /api/admin/display-groups/{id}/products: 진열 묶음에 상품을 넣는다. 상품이 없으면 400. */
    @PostMapping("/display-groups/{id}/products")
    @AdminApi(menu = Menu.DISPLAY, task = Task.EDIT)
    public Map<String, Object> add(@PathVariable long id, @RequestBody ProductRequest r) {
        if (r.productId() == null) throw com.shoppingmall.common.web.ApiException.badRequest("INVALID_PRODUCT", "상품을 골라 주세요");
        display.addProduct(id, r.productId(), worker());
        return done("진열 넣기: 상품 " + r.productId() + ",", id);
    }

    /** DELETE /api/admin/display-groups/{id}/products/{productId}: 진열 묶음에서 상품을 뺀다. */
    @DeleteMapping("/display-groups/{id}/products/{productId}")
    @AdminApi(menu = Menu.DISPLAY, task = Task.DELETE)
    public Map<String, Object> remove(@PathVariable long id, @PathVariable long productId) {
        display.removeProduct(id, productId);
        return done("진열 빼기: 상품 " + productId + ",", id);
    }

    /** PUT /api/admin/display-groups/{id}/products/order: 진열 묶음 안 상품 순서를 받은 순서대로 저장한다. */
    @PutMapping("/display-groups/{id}/products/order")
    @AdminApi(menu = Menu.DISPLAY, task = Task.EDIT)
    public Map<String, Object> reorder(@PathVariable long id, @RequestBody OrderRequest r) {
        display.reorder(id, r.productIds(), worker());
        return done("진열 순서", id);
    }

    /** GET /api/admin/products/{id}/display: 상품 하나의 전시 정보(어느 묶음에 들었는지 등)를 돌려준다. */
    @GetMapping("/products/{id}/display")
    @AdminApi(menu = Menu.DISPLAY, task = Task.VIEW)
    public Map<String, Object> productDisplay(@PathVariable long id) {
        var m = display.productDisplay(id);
        AdminWork.now().lookup("상품 전시: 상품번호 " + id, 1);
        return m;
    }

    /** PUT /api/admin/products/{id}/representative-category: 상품의 대표 카테고리를 정한다. */
    @PutMapping("/products/{id}/representative-category")
    @AdminApi(menu = Menu.DISPLAY, task = Task.EDIT)
    public Map<String, Object> representative(@PathVariable long id, @RequestBody RepresentativeRequest r) {
        display.setRepresentative(id, r.displayGroupId(), worker());
        AdminWork.now().lookup("대표 카테고리: 상품번호 " + id, 1);
        return Map.of("productId", id);
    }

    /** PUT /api/admin/products/{id}/links: 상품의 함께 스타일링 연결 목록을 저장한다. */
    @PutMapping("/products/{id}/links")
    @AdminApi(menu = Menu.DISPLAY, task = Task.EDIT)
    public Map<String, Object> links(@PathVariable long id, @RequestBody List<LinkInput> rows) {
        display.saveLinks(id, rows, worker());
        AdminWork.now().lookup("함께 스타일링: 상품번호 " + id, 1);
        return Map.of("productId", id);
    }

    /** 지금 로그인한 관리자 ID를 돌려준다(작업자로 기록). */
    private static long worker() {
        return AdminWork.now().admin().adminId();
    }

    /** 작업 내용을 조회 기록에 남기고 진열 묶음 ID를 담은 응답을 돌려준다. */
    private static Map<String, Object> done(String what, long groupId) {
        AdminWork.now().lookup(what + " 진열묶음번호 " + groupId, 1);
        return Map.of("displayGroupId", groupId);
    }
}
