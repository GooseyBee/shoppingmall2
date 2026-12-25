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

    /** 판매상태 바꾸기 요청: 바꿀 판매상태와 판매 예약 일시 */
    public record StatusRequest(String saleStatusCode, LocalDateTime saleStartAt) {
    }

    /** 단품 재고 알림 기준 바꾸기 요청 */
    public record AlertRequest(Integer stockAlertQuantity) {
    }

    /** 입고 요청: 들어온 수량 */
    public record StockInRequest(Integer quantity) {
    }

    /** GET /api/admin/products: 관리자 상품 목록(검색어·판매상태·쪽). 판매상태 이름표도 함께 주고 접속기록에 조회조건을 남김 */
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

    /** GET /api/admin/products/{id}: 상품 상세(단품·이미지·실측·소재·고시·가격 등) */
    @GetMapping("/products/{id}")
    @AdminApi(menu = Menu.PRODUCT, task = Task.VIEW)
    public Map<String, Object> detail(@PathVariable long id) {
        var d = products.detail(id);
        done("상품 보기", id);
        return d;
    }

    /** POST /api/admin/products: 상품 등록(준비중으로 저장). 새 상품 번호를 돌려줌 */
    @PostMapping("/products")
    @ResponseStatus(HttpStatus.CREATED)
    @AdminApi(menu = Menu.PRODUCT, task = Task.EDIT)
    public Map<String, Object> create(@RequestBody ProductInput in) {
        long id = products.create(in, worker());
        done("상품 등록", id);
        return Map.of("productId", id);
    }

    /** PUT /api/admin/products/{id}: 상품 정보 수정 */
    @PutMapping("/products/{id}")
    @AdminApi(menu = Menu.PRODUCT, task = Task.EDIT)
    public Map<String, Object> update(@PathVariable long id, @RequestBody ProductInput in) {
        products.update(id, in, worker());
        return done("상품 정보 수정", id);
    }

    /** POST /api/admin/products/{id}/status: 판매상태 바꾸기(판매 예약·판매중·일시중지·판매종료) */
    @PostMapping("/products/{id}/status")
    @AdminApi(menu = Menu.PRODUCT, task = Task.EDIT)
    public Map<String, Object> status(@PathVariable long id, @RequestBody StatusRequest r) {
        products.changeStatus(id, r.saleStatusCode(), r.saleStartAt(), worker());
        return done("판매상태 " + r.saleStatusCode() + (r.saleStartAt() == null ? "" : " 예약 " + r.saleStartAt()), id);
    }

    /** POST /api/admin/products/{id}/variants: 색상 × 사이즈 단품 만들기. 만든 단품 번호들을 돌려줌 */
    @PostMapping("/products/{id}/variants")
    @AdminApi(menu = Menu.PRODUCT, task = Task.EDIT)
    public Map<String, Object> addVariants(@PathVariable long id, @RequestBody VariantInput in) {
        var made = products.addVariants(id, in, worker());
        done("단품 만들기 " + made.size() + "개", id);
        return Map.of("productVariantIds", made);
    }

    /** PUT /api/admin/product-variants/{variantId}: 단품의 재고 알림 기준 바꾸기 */
    @PutMapping("/product-variants/{variantId}")
    @AdminApi(menu = Menu.PRODUCT, task = Task.EDIT)
    public Map<String, Object> changeVariant(@PathVariable long variantId, @RequestBody AlertRequest r) {
        products.changeVariantAlert(variantId, r.stockAlertQuantity(), worker());
        AdminWork.now().lookup("단품 재고 알림 기준 수정: 단품번호 " + variantId, 1);
        return Map.of("changed", true);
    }

    /** 단품 판매중지 켜고 끄기 요청 */
    public record SaleStopRequest(Boolean saleStopped) {
    }

    /** PUT /api/admin/product-variants/{variantId}/sale-stopped: 단품 판매중지 켜고 끄기 */
    @PutMapping("/product-variants/{variantId}/sale-stopped")
    @AdminApi(menu = Menu.PRODUCT, task = Task.EDIT)
    public Map<String, Object> changeVariantSaleStopped(@PathVariable long variantId, @RequestBody SaleStopRequest r) {
        Rules.check(r.saleStopped() != null, "INVALID_SALE_STOPPED", "판매중지 여부를 골라 주세요");
        products.changeVariantSaleStopped(variantId, r.saleStopped(), worker());
        AdminWork.now().lookup("단품 판매" + (r.saleStopped() ? "중지" : " 다시 시작") + ": 단품번호 " + variantId, 1);
        return Map.of("changed", true);
    }

    /** DELETE /api/admin/product-variants/{variantId}: 단품 지우기(쓰인 적 없는 단품만) */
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

    /** POST /api/admin/product-images: 이미지 파일을 올려 저장하고 이미지 주소를 돌려줌 */
    @PostMapping("/product-images")
    @AdminApi(menu = Menu.PRODUCT, task = Task.EDIT)
    public Map<String, Object> upload(@RequestParam("file") MultipartFile file) {
        String url = images.save(file);
        AdminWork.now().lookup("이미지 올림: " + url, 1);
        return Map.of("imageUrl", url);
    }

    /** PUT /api/admin/products/{id}/images: 상품 이미지 목록을 통째로 저장(보낸 순서가 이미지순번) */
    @PutMapping("/products/{id}/images")
    @AdminApi(menu = Menu.PRODUCT, task = Task.EDIT)
    public Map<String, Object> saveImages(@PathVariable long id, @RequestBody List<ImageInput> rows) {
        products.saveImages(id, rows, worker());
        return done("이미지 저장", id);
    }

    /** PUT /api/admin/products/{id}/measurements: 실측 목록을 통째로 저장 */
    @PutMapping("/products/{id}/measurements")
    @AdminApi(menu = Menu.PRODUCT, task = Task.EDIT)
    public Map<String, Object> saveMeasurements(@PathVariable long id, @RequestBody List<MeasurementInput> rows) {
        products.saveMeasurements(id, rows, worker());
        return done("실측 저장", id);
    }

    /** PUT /api/admin/products/{id}/materials: 소재 구성 목록을 통째로 저장 */
    @PutMapping("/products/{id}/materials")
    @AdminApi(menu = Menu.PRODUCT, task = Task.EDIT)
    public Map<String, Object> saveMaterials(@PathVariable long id, @RequestBody List<MaterialInput> rows) {
        products.saveMaterials(id, rows, worker());
        return done("소재 저장", id);
    }

    /** PUT /api/admin/products/{id}/notices: 고시 항목 목록을 통째로 저장 */
    @PutMapping("/products/{id}/notices")
    @AdminApi(menu = Menu.PRODUCT, task = Task.EDIT)
    public Map<String, Object> saveNotices(@PathVariable long id, @RequestBody List<NoticeInput> rows) {
        products.saveNotices(id, rows, worker());
        return done("고시 저장", id);
    }

    /** POST /api/admin/products/{id}/prices: 새 가격 등록(지금이나 앞으로 시작하는 가격) */
    @PostMapping("/products/{id}/prices")
    @AdminApi(menu = Menu.PRODUCT, task = Task.EDIT)
    public Map<String, Object> addPrice(@PathVariable long id, @RequestBody PriceInput in) {
        products.addPrice(id, in, worker());
        return done("가격 등록", id);
    }

    /** DELETE /api/admin/products/{id}/prices?priceStartAt=...: 아직 시작하지 않은 예약 가격 지우기 */
    @DeleteMapping("/products/{id}/prices")
    @AdminApi(menu = Menu.PRODUCT, task = Task.DELETE)
    public Map<String, Object> deletePrice(@PathVariable long id,
                                           @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime priceStartAt) {
        products.deleteFuturePrice(id, priceStartAt, worker());
        return done("예약 가격 지우기 " + priceStartAt, id);
    }

    /** 로그인한 관리자 번호(작업자번호) */
    private static long worker() {
        return AdminWork.now().admin().adminId();
    }

    /** 접속기록에 "무엇: 상품번호"를 남기고 상품 번호를 응답으로 돌려줌 */
    private static Map<String, Object> done(String what, long productId) {
        AdminWork.now().lookup(what + ": 상품번호 " + productId, 1);
        return Map.of("productId", productId);
    }
}
