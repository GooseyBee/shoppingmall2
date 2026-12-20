package com.shoppingmall.product.web;

import org.springframework.http.ResponseEntity;
import com.shoppingmall.common.web.Csv;
import java.time.LocalDateTime;
import java.util.*;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import com.shoppingmall.member.service.Rules;
import com.shoppingmall.admin.AdminApi;
import com.shoppingmall.admin.AdminWork;
import com.shoppingmall.admin.Menu;
import com.shoppingmall.admin.Task;
import com.shoppingmall.common.code.CodeService;
import com.shoppingmall.product.service.ProductAdminService;
import com.shoppingmall.product.service.ProductAdminService.*;
import com.shoppingmall.product.service.ProductImageStore;

import lombok.RequiredArgsConstructor;

/** 관리자 상품 메뉴(5-9): 상품 등록·수정, 판매상태, 단품, 이미지, 실측, 소재, 고시, 가격. 입고는 재고 메뉴 권한 */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminProductController {

    private final ProductAdminService products;
    private final ProductImageStore images;
    private final CodeService codes;

    public record StatusRequest(String saleStatusCode, LocalDateTime saleStartAt) {
    }

    public record AlertRequest(Integer stockAlertQuantity) {
    }

    public record StockInRequest(Integer quantity) {
    }

    @GetMapping("/products")
    @AdminApi(menu = Menu.PRODUCT, task = Task.VIEW)
    public Map<String, Object> list(@RequestParam(required = false) String keyword, @RequestParam(required = false) String status,
                                    @RequestParam(defaultValue = "1") int page) {
        var m = products.list(keyword, status, page);
        AdminWork.now().lookup("상품 목록" + (keyword == null || keyword.isBlank() ? "" : " 검색어 " + keyword) + (status == null || status.isBlank() ? "" : " 상태 " + status),
                ((List<?>) m.get("rows")).size());
        m.put("statuses", codes.names("SALE_STAT"));
        return m;
    }

    /** 상품 내려받기(권한 4) ◆ */
    @GetMapping("/products/download")
    @AdminApi(menu = Menu.PRODUCT, task = Task.DOWNLOAD)
    public ResponseEntity<byte[]> download(@RequestParam(required = false) String keyword, @RequestParam(required = false) String status) {
        var rows = Csv.all(p -> products.list(keyword, status, p));
        var statusN = codes.names("SALE_STAT");
        AdminWork.now().lookup("상품 내려받기" + (keyword == null || keyword.isBlank() ? "" : " 검색어 " + keyword) + (status == null || status.isBlank() ? "" : " 상태 " + status), rows.size());
        return Csv.file("상품", List.of(Csv.col("번호", "productId"), Csv.col("상품코드", "productCode"), Csv.col("상품명", "productName"),
                Csv.col("판매상태", r -> statusN.getOrDefault((String) r.get("saleStatusCode"), (String) r.get("saleStatusCode"))),
                Csv.col("판매 시작", "saleStartAt"), Csv.col("판매 끝", "saleEndAt"), Csv.col("단품 수", "variantCount"),
                Csv.col("팔 수 있는 개수", "sellableQuantity"), Csv.col("지금 정상가", "normalPrice")), rows);
    }

    /** 등록 화면의 선택지(코드 그룹) */
    @GetMapping("/product-codes")
    @AdminApi(menu = Menu.PRODUCT, task = Task.VIEW)
    public Map<String, Object> productCodes() {
        var m = new LinkedHashMap<String, Object>();
        for (String g : List.of("SALE_STAT", "SEASON", "NOTICE_TYPE", "COUNTRY", "COLR", "SIZE", "MSR_PART", "MATR_PART", "FIBR", "NOTICE_ITEM", "DC_MTHD"))
            m.put(g, codes.names(g));
        return m;
    }

    @GetMapping("/products/{id}")
    @AdminApi(menu = Menu.PRODUCT, task = Task.VIEW)
    public Map<String, Object> detail(@PathVariable long id) {
        var d = products.detail(id);
        done("상품 보기", id);
        return d;
    }

    @PostMapping("/products")
    @ResponseStatus(HttpStatus.CREATED)
    @AdminApi(menu = Menu.PRODUCT, task = Task.EDIT)
    public Map<String, Object> create(@RequestBody ProductInput in) {
        long id = products.create(in, worker());
        done("상품 등록", id);
        return Map.of("productId", id);
    }

    @PutMapping("/products/{id}")
    @AdminApi(menu = Menu.PRODUCT, task = Task.EDIT)
    public Map<String, Object> update(@PathVariable long id, @RequestBody ProductInput in) {
        products.update(id, in, worker());
        return done("상품 정보 수정", id);
    }

    @PostMapping("/products/{id}/status")
    @AdminApi(menu = Menu.PRODUCT, task = Task.EDIT)
    public Map<String, Object> status(@PathVariable long id, @RequestBody StatusRequest r) {
        products.changeStatus(id, r.saleStatusCode(), r.saleStartAt(), worker());
        return done("판매상태 " + r.saleStatusCode() + (r.saleStartAt() == null ? "" : " 예약 " + r.saleStartAt()), id);
    }

    @PostMapping("/products/{id}/variants")
    @AdminApi(menu = Menu.PRODUCT, task = Task.EDIT)
    public Map<String, Object> addVariants(@PathVariable long id, @RequestBody VariantInput in) {
        var made = products.addVariants(id, in, worker());
        done("단품 만들기 " + made.size() + "개", id);
        return Map.of("productVariantIds", made);
    }

    @PutMapping("/product-variants/{variantId}")
    @AdminApi(menu = Menu.PRODUCT, task = Task.EDIT)
    public Map<String, Object> changeVariant(@PathVariable long variantId, @RequestBody AlertRequest r) {
        products.changeVariantAlert(variantId, r.stockAlertQuantity(), worker());
        AdminWork.now().lookup("단품 재고 알림 기준 수정: 단품번호 " + variantId, 1);
        return Map.of("changed", true);
    }

    public record SaleStopRequest(Boolean saleStopped) {
    }

    @PutMapping("/product-variants/{variantId}/sale-stopped")
    @AdminApi(menu = Menu.PRODUCT, task = Task.EDIT)
    public Map<String, Object> changeVariantSaleStopped(@PathVariable long variantId, @RequestBody SaleStopRequest r) {
        Rules.check(r.saleStopped() != null, "INVALID_SALE_STOPPED", "판매중지 여부를 골라 주세요");
        products.changeVariantSaleStopped(variantId, r.saleStopped(), worker());
        AdminWork.now().lookup("단품 판매" + (r.saleStopped() ? "중지" : " 다시 시작") + ": 단품번호 " + variantId, 1);
        return Map.of("changed", true);
    }

    @DeleteMapping("/product-variants/{variantId}")
    @AdminApi(menu = Menu.PRODUCT, task = Task.DELETE)
    public Map<String, Object> deleteVariant(@PathVariable long variantId) {
        products.deleteVariant(variantId, worker());
        AdminWork.now().lookup("단품 지우기: 단품번호 " + variantId, 1);
        return Map.of("deleted", true);
    }

    /** 입고(5-9 ★2). 재고 메뉴 권한 */
    @PostMapping("/product-variants/{variantId}/stock-in")
    @AdminApi(menu = Menu.STOCK, task = Task.EDIT)
    public Map<String, Object> stockIn(@PathVariable long variantId, @RequestBody StockInRequest r) {
        products.stockIn(variantId, r.quantity(), worker());
        AdminWork.now().lookup("입고 " + r.quantity() + "개: 단품번호 " + variantId, 1);
        return Map.of("stockedIn", r.quantity());
    }

    @PostMapping("/product-images")
    @AdminApi(menu = Menu.PRODUCT, task = Task.EDIT)
    public Map<String, Object> upload(@RequestParam("file") MultipartFile file) {
        String url = images.save(file);
        AdminWork.now().lookup("이미지 올림: " + url, 1);
        return Map.of("imageUrl", url);
    }

    @PutMapping("/products/{id}/images")
    @AdminApi(menu = Menu.PRODUCT, task = Task.EDIT)
    public Map<String, Object> saveImages(@PathVariable long id, @RequestBody List<ImageInput> rows) {
        products.saveImages(id, rows, worker());
        return done("이미지 저장", id);
    }

    @PutMapping("/products/{id}/measurements")
    @AdminApi(menu = Menu.PRODUCT, task = Task.EDIT)
    public Map<String, Object> saveMeasurements(@PathVariable long id, @RequestBody List<MeasurementInput> rows) {
        products.saveMeasurements(id, rows, worker());
        return done("실측 저장", id);
    }

    @PutMapping("/products/{id}/materials")
    @AdminApi(menu = Menu.PRODUCT, task = Task.EDIT)
    public Map<String, Object> saveMaterials(@PathVariable long id, @RequestBody List<MaterialInput> rows) {
        products.saveMaterials(id, rows, worker());
        return done("소재 저장", id);
    }

    @PutMapping("/products/{id}/notices")
    @AdminApi(menu = Menu.PRODUCT, task = Task.EDIT)
    public Map<String, Object> saveNotices(@PathVariable long id, @RequestBody List<NoticeInput> rows) {
        products.saveNotices(id, rows, worker());
        return done("고시 저장", id);
    }

    @PostMapping("/products/{id}/prices")
    @AdminApi(menu = Menu.PRODUCT, task = Task.EDIT)
    public Map<String, Object> addPrice(@PathVariable long id, @RequestBody PriceInput in) {
        products.addPrice(id, in, worker());
        return done("가격 등록", id);
    }

    @DeleteMapping("/products/{id}/prices")
    @AdminApi(menu = Menu.PRODUCT, task = Task.DELETE)
    public Map<String, Object> deletePrice(@PathVariable long id,
                                           @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime priceStartAt) {
        products.deleteFuturePrice(id, priceStartAt, worker());
        return done("예약 가격 지우기 " + priceStartAt, id);
    }

    private static long worker() {
        return AdminWork.now().admin().adminId();
    }

    private static Map<String, Object> done(String what, long productId) {
        AdminWork.now().lookup(what + ": 상품번호 " + productId, 1);
        return Map.of("productId", productId);
    }
}
