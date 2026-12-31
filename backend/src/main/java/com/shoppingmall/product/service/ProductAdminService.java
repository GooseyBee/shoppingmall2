package com.shoppingmall.product.service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shoppingmall.common.code.CodeService;
import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.member.service.Rules;

import lombok.RequiredArgsConstructor;

/**
 * 관리자 상품 등록(5-9, PRD-01~04). 규칙은 docs/implementation/checks/설계_구현_대조_5-9_상품등록.md.
 * - 상품은 지우지 않고 판매종료로(D33). 처음 저장은 준비중(READY, D58)
 * - 판매 예약·판매중으로 바꿀 때 고시·가격·단품·대표 이미지를 모두 검사(D64)
 * - 단품코드 = 상품코드 + 색상코드 + 사이즈코드, 바꾸지 않음(D39)
 * - 가격은 선분 이력(D29): 새 가격의 시작 일시에 앞 가격을 끝냄(5-9 ★3)
 * - 입고는 재고변동 IN(INV-03, 5-9 ★2)
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ProductAdminService {

    public static final int PAGE_SIZE = 50;
    static final Set<String> NOTICE_TYPES_WITH_MATERIAL_TABLE = Set.of("CLOTHING", "BEDDING");   // 소재는 product_material(product_notice 규칙)
    /** 고시 유형별 product_notice 필수 항목(product_notice 규칙, D64·D69). 굽·기능성·인증은 상품의 해당여부 칸으로(조건 275, FLAG_NOTICE_ITEMS) */
    static final Map<String, List<String>> REQUIRED_NOTICE_ITEMS = Map.of(
            "SHOES", List.of("MATERIAL"), "BAG", List.of("KIND", "MATERIAL"), "FASHION_ACC", List.of("KIND", "MATERIAL"),
            "BEDDING", List.of("COMPOSITION"));

    private final JdbcTemplate jdbc;
    private final CodeService codes;
    private final com.shoppingmall.stock.service.StockService stock;

    /** 상품 등록·수정 화면에서 받는 상품 기본 정보(상품코드·이름·시즌·고시 칸·해당여부·동영상 주소 등) */
    public record ProductInput(String productCode, String productName, String productEnglishName, String productDescription,
                               String seasonCode, LocalDateTime saleEndAt, Integer maxPurchaseQuantity, String noticeTypeCode,
                               String manufactureCompanyName, String importerName, String manufactureCountryCode,
                               String manufactureYearMonth, String washingMethodContent,
                               Boolean heeledWomenShoes, Boolean functionalProduct, Boolean kcCertificationTarget,
                               String productVideoUrl) {
    }

    /** 상품 해당여부 칸 → 꼭 있어야 하는(아니면 없어야 하는) 고시 항목(조건 275, D294) */
    static final Map<String, String> FLAG_NOTICE_ITEMS = Map.of(
            "is_heeled_women_shoes", "HEEL_HEIGHT", "is_functional_product", "FUNCTIONAL", "is_kc_certification_target", "CERTIFICATION");

    /** 단품 만들기 입력: 고른 색상들 × 사이즈들, 재고 알림 기준 */
    public record VariantInput(List<String> colorCodes, List<String> sizeCodes, Integer stockAlertQuantity) {
    }

    /** 이미지 한 장 입력: 이미지 주소와 색상코드(색상은 비워도 됨) */
    public record ImageInput(String imageUrl, String colorCode) {
    }

    /** 실측 한 줄 입력: 사이즈·실측 부위·길이(cm) */
    public record MeasurementInput(String sizeCode, String measurementPartCode, BigDecimal measurementLength) {
    }

    /** 소재 한 줄 입력: 소재 부위·섬유·혼용률(%) */
    public record MaterialInput(String materialPartCode, String fiberCode, Integer materialRate) {
    }

    /** 고시 한 줄 입력: 고시 항목 코드와 내용 */
    public record NoticeInput(String noticeItemCode, String noticeContent) {
    }

    /** 새 가격 입력: 정상가격·할인방법·할인율 또는 할인가·가격시작일시 */
    public record PriceInput(Integer normalPrice, String discountMethodCode, Integer discountRate, Integer discountPrice, LocalDateTime priceStartAt) {
    }

    // ───────── 조회 ─────────

    /**
     * 관리자 상품 목록: 상품코드·이름 검색어와 판매상태로 걸러 한 쪽(50개)씩 돌려줌.
     * 단품 수·판매 가능 수량·대표 이미지·지금 정상가격을 함께 보여 줌
     */
    @Transactional(readOnly = true)
    public Map<String, Object> list(String keyword, String status, int page) {
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> args = new ArrayList<>();
        String k = Rules.trimToNull(keyword);
        if (k != null) {
            where.append(" AND (p.product_code LIKE ? OR p.product_name LIKE ?)");
            args.add("%" + k + "%");
            args.add("%" + k + "%");
        }
        if (Rules.trimToNull(status) != null) {
            where.append(" AND p.sale_status_code = ?");
            args.add(status);
        }
        int p = Math.max(1, page);
        Integer total = jdbc.queryForObject("SELECT COUNT(*) FROM product p" + where, Integer.class, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(PAGE_SIZE);
        pageArgs.add((p - 1) * PAGE_SIZE);
        var rows = jdbc.queryForList("SELECT p.product_id AS productId, p.product_code AS productCode, p.product_name AS productName, "
                + "p.sale_status_code AS saleStatusCode, p.sale_start_at AS saleStartAt, p.sale_end_at AS saleEndAt, "
                + "(SELECT COUNT(*) FROM product_variant v WHERE v.product_id = p.product_id) AS variantCount, "
                + "(SELECT COALESCE(SUM(v.stock_quantity - v.reserved_quantity - v.held_quantity),0) FROM product_variant v WHERE v.product_id = p.product_id) AS sellableQuantity, "
                + "(SELECT i.image_url FROM product_image i WHERE i.product_id = p.product_id AND i.image_sequence = 1) AS imageUrl, "
                + "(SELECT h.normal_price FROM product_price_history h WHERE h.product_id = p.product_id AND h.price_start_at <= NOW(6) "
                + "  AND (h.price_end_at IS NULL OR h.price_end_at > NOW(6)) LIMIT 1) AS normalPrice "
                + "FROM product p" + where + " ORDER BY p.product_id DESC LIMIT ? OFFSET ?", pageArgs.toArray());
        var m = new LinkedHashMap<String, Object>();
        m.put("total", total);
        m.put("page", p);
        m.put("pageSize", PAGE_SIZE);
        m.put("rows", rows);
        return m;
    }

    /** 관리자 상품 상세: 상품 칸과 단품·이미지·실측·소재·고시·가격 이력·판매상태이력, 판매하려면 빠진 것 목록을 한 번에 돌려줌 */
    @Transactional(readOnly = true)
    public Map<String, Object> detail(long productId) {
        var list = jdbc.queryForList("SELECT * FROM product WHERE product_id = ?", productId);
        if (list.isEmpty()) throw notFound();
        var m = new LinkedHashMap<String, Object>(list.get(0));
        m.put("variants", jdbc.queryForList("SELECT product_variant_id, color_code, size_code, product_variant_code, stock_quantity, "
                + "reserved_quantity, held_quantity, stock_alert_quantity, stock_quantity - reserved_quantity - held_quantity AS sellable_quantity, "
                + "is_variant_sale_stopped FROM product_variant WHERE product_id = ? ORDER BY product_variant_id", productId));
        m.put("images", jdbc.queryForList("SELECT image_sequence, image_url, color_code FROM product_image WHERE product_id = ? ORDER BY image_sequence", productId));
        m.put("measurements", jdbc.queryForList("SELECT size_code, measurement_part_code, measurement_length FROM product_measurement "
                + "WHERE product_id = ? ORDER BY size_code, measurement_part_code", productId));
        m.put("materials", jdbc.queryForList("SELECT material_part_code, fiber_code, material_rate FROM product_material "
                + "WHERE product_id = ? ORDER BY material_part_code, material_rate DESC", productId));
        m.put("notices", jdbc.queryForList("SELECT notice_item_code, notice_content FROM product_notice WHERE product_id = ? ORDER BY notice_item_code", productId));
        m.put("prices", jdbc.queryForList("SELECT price_start_at, price_end_at, normal_price, discount_method_code, discount_rate, discount_price, "
                + "worker_id FROM product_price_history WHERE product_id = ? ORDER BY price_start_at DESC", productId));
        m.put("statusHistory", jdbc.queryForList("SELECT sale_status_changed_at, previous_sale_status_code, changed_sale_status_code, worker_id "
                + "FROM sale_status_history WHERE product_id = ? ORDER BY sale_status_changed_at DESC", productId));
        m.put("missingForSale", missing(productId, LocalDateTime.now()));
        return m;
    }

    // ───────── 상품 ─────────

    /** 상품 등록. 준비중으로 저장하고 판매상태이력 1줄(이전 상태 빈칸) */
    public long create(ProductInput in, long workerId) {
        String code = Rules.trimToNull(in.productCode());
        Rules.check(code != null && code.length() <= 30 && code.matches("^[A-Z0-9]+$"), "INVALID_PRODUCT_CODE",
                "상품코드는 영문 대문자와 숫자로 30자 안에서 적어 주세요");
        var p = checked(in, "READY", null);
        try {
            jdbc.update("INSERT INTO product (product_code, product_name, product_english_name, product_description, season_code, "
                            + "sale_status_code, sale_end_at, max_purchase_quantity, notice_type_code, manufacture_company_name, importer_name, "
                            + "manufacture_country_code, manufacture_year_month, washing_method_content, is_heeled_women_shoes, is_functional_product, "
                            + "is_kc_certification_target, product_video_url, created_by, updated_by) VALUES (?,?,?,?,?, 'READY', ?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                    code, p.productName(), p.productEnglishName(), p.productDescription(), p.seasonCode(), p.saleEndAt(),
                    p.maxPurchaseQuantity(), p.noticeTypeCode(), p.manufactureCompanyName(), p.importerName(), p.manufactureCountryCode(),
                    p.manufactureYearMonth(), p.washingMethodContent(), p.heeledWomenShoes(), p.functionalProduct(), p.kcCertificationTarget(),
                    p.productVideoUrl(), workerId, workerId);
        } catch (DuplicateKeyException e) {
            throw ApiException.conflict("DUPLICATE_PRODUCT_CODE", "이미 있는 상품코드입니다");
        }
        long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        history(id, null, "READY", workerId);
        return id;
    }

    /** 상품 정보 수정. 상품코드는 단품코드에 들어가므로 바꾸지 않음(◆, D39). 판매상태는 changeStatus로만 */
    public void update(long productId, ProductInput in, long workerId) {
        var cur = lock(productId);
        String status = (String) cur.get("sale_status_code");
        var p = checked(in, status, (LocalDateTime) cur.get("sale_start_at"));
        jdbc.update("UPDATE product SET product_name = ?, product_english_name = ?, product_description = ?, season_code = ?, sale_end_at = ?, "
                        + "max_purchase_quantity = ?, notice_type_code = ?, manufacture_company_name = ?, importer_name = ?, manufacture_country_code = ?, "
                        + "manufacture_year_month = ?, washing_method_content = ?, is_heeled_women_shoes = ?, is_functional_product = ?, "
                        + "is_kc_certification_target = ?, product_video_url = ?, updated_at = NOW(), updated_by = ? WHERE product_id = ?",
                p.productName(), p.productEnglishName(), p.productDescription(), p.seasonCode(), p.saleEndAt(), p.maxPurchaseQuantity(),
                p.noticeTypeCode(), p.manufactureCompanyName(), p.importerName(), p.manufactureCountryCode(), p.manufactureYearMonth(),
                p.washingMethodContent(), p.heeledWomenShoes(), p.functionalProduct(), p.kcCertificationTarget(), p.productVideoUrl(), workerId, productId);
        if (!"READY".equals(status) || cur.get("sale_start_at") != null) {
            // 판매 중이거나 예약된 상품은 고시가 늘 갖춰져 있어야 함(D64). 소재 표 쪽 고시 항목이 바뀐 경우도 여기서 막힘
            List<String> miss = missing(productId, saleCheckTime(cur));
            if (!miss.isEmpty()) throw notReady(miss);
        }
    }

    /**
     * 판매상태 바꾸기(D7·D61·D62·D64·D65).
     * - to READY + startAt: 판매 예약(미래 일시). startAt 빈칸이면 예약 취소. 준비중일 때만
     * - to ON_SALE: 준비중·일시중지·판매종료에서. 판매종료에서는 종료 일시가 비었거나 미래일 때만(D62). 시작 일시가 없거나 미래면 지금으로(◆)
     * - to PAUSE: 판매중에서 / to END: 판매중·일시중지에서
     * - 준비중으로 되돌리기·준비중에서 바로 판매종료는 받지 않음(◆, 설계에 없음)
     */
    public void changeStatus(long productId, String to, LocalDateTime startAt, long workerId) {
        var cur = lock(productId);
        String from = (String) cur.get("sale_status_code");
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        Rules.check(to != null && codes.exists("SALE_STAT", to), "INVALID_SALE_STATUS", "판매상태를 골라 주세요");
        switch (to) {
            case "READY" -> {
                Rules.check("READY".equals(from), "INVALID_STATUS_CHANGE", "준비중 상품만 판매 예약을 바꿀 수 있습니다. 판매를 시작한 상품은 준비중으로 되돌릴 수 없습니다");
                if (startAt == null) {
                    jdbc.update("UPDATE product SET sale_start_at = NULL, updated_at = NOW(), updated_by = ? WHERE product_id = ?", workerId, productId);
                    return;
                }
                LocalDateTime start = startAt.truncatedTo(ChronoUnit.SECONDS);
                // 미래 일시로는 판매중 불가, 준비중으로 예약(D65)
                Rules.check(start.isAfter(now), "INVALID_SALE_START", "판매 예약은 지금보다 뒤의 일시로 적어 주세요. 바로 팔려면 '판매중'으로 바꿉니다");
                LocalDateTime end = (LocalDateTime) cur.get("sale_end_at");
                Rules.check(end == null || end.isAfter(start), "INVALID_SALE_END", "판매시작일시가 판매종료일시보다 앞이어야 합니다");
                List<String> miss = missing(productId, start);
                if (!miss.isEmpty()) throw notReady(miss);
                jdbc.update("UPDATE product SET sale_start_at = ?, updated_at = NOW(), updated_by = ? WHERE product_id = ?", start, workerId, productId);
            }
            case "ON_SALE" -> {
                Rules.check(Set.of("READY", "PAUSE", "END").contains(from), "INVALID_STATUS_CHANGE", "이미 판매중입니다");
                LocalDateTime end = (LocalDateTime) cur.get("sale_end_at");
                Rules.check(end == null || end.isAfter(now), "SALE_END_PASSED", "판매종료일시가 지났습니다. 판매종료일시를 비우거나 뒤로 고친 뒤 다시 여세요");
                // 가격 시작 일시는 마이크로초까지라 자르지 않은 지금으로 검사
                List<String> miss = missing(productId, LocalDateTime.now());
                if (!miss.isEmpty()) throw notReady(miss);
                LocalDateTime start = (LocalDateTime) cur.get("sale_start_at");
                if (start == null || start.isAfter(now)) start = now;
                jdbc.update("UPDATE product SET sale_status_code = 'ON_SALE', sale_start_at = ?, updated_at = NOW(), updated_by = ? WHERE product_id = ?",
                        start, workerId, productId);
                history(productId, from, to, workerId);
            }
            case "PAUSE" -> {
                Rules.check("ON_SALE".equals(from), "INVALID_STATUS_CHANGE", "판매중 상품만 일시중지할 수 있습니다");
                jdbc.update("UPDATE product SET sale_status_code = 'PAUSE', updated_at = NOW(), updated_by = ? WHERE product_id = ?", workerId, productId);
                history(productId, from, to, workerId);
            }
            case "END" -> {
                Rules.check("ON_SALE".equals(from) || "PAUSE".equals(from), "INVALID_STATUS_CHANGE", "판매중·일시중지 상품만 판매종료할 수 있습니다");
                jdbc.update("UPDATE product SET sale_status_code = 'END', updated_at = NOW(), updated_by = ? WHERE product_id = ?", workerId, productId);
                history(productId, from, to, workerId);
            }
            default -> throw ApiException.badRequest("INVALID_SALE_STATUS", "판매상태를 골라 주세요");
        }
    }

    // ───────── 단품·입고 ─────────

    /** 고른 색상 × 사이즈 조합마다 단품을 만듦. 이미 있는 조합은 건너뜀. 만든 단품 번호를 돌려줌 */
    public List<Long> addVariants(long productId, VariantInput in, long workerId) {
        var cur = lock(productId);
        Rules.check(in.colorCodes() != null && !in.colorCodes().isEmpty() && in.sizeCodes() != null && !in.sizeCodes().isEmpty(),
                "NO_VARIANT", "색상과 사이즈를 하나 이상 골라 주세요");
        for (String c : in.colorCodes()) must("COLR", c, "색상");
        for (String s : in.sizeCodes()) must("SIZE", s, "사이즈");
        alert(in.stockAlertQuantity());
        String productCode = (String) cur.get("product_code");
        List<Long> made = new ArrayList<>();
        for (String c : new LinkedHashSet<>(in.colorCodes()))
            for (String s : new LinkedHashSet<>(in.sizeCodes())) {
                Integer exists = jdbc.queryForObject("SELECT COUNT(*) FROM product_variant WHERE product_id = ? AND color_code = ? AND size_code = ?",
                        Integer.class, productId, c, s);
                if (exists != null && exists > 0) continue;
                String variantCode = productCode + c + s;   // D39
                Rules.check(variantCode.length() <= 30, "VARIANT_CODE_TOO_LONG", "단품코드(" + variantCode + ")가 30자를 넘습니다");
                try {
                    jdbc.update("INSERT INTO product_variant (product_id, color_code, size_code, product_variant_code, stock_alert_quantity, created_by, updated_by) "
                            + "VALUES (?,?,?,?,?,?,?)", productId, c, s, variantCode, in.stockAlertQuantity(), workerId, workerId);
                } catch (DuplicateKeyException e) {
                    throw ApiException.conflict("DUPLICATE_VARIANT_CODE", "이미 있는 단품코드입니다: " + variantCode);
                }
                made.add(jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class));
            }
        return made;
    }

    /** 단품 판매중지 켜고 끄기(조건 274, D293). 이력 표 없이 수정사용자·수정일시만. 이미 받은 주문은 그대로 */
    public void changeVariantSaleStopped(long variantId, boolean stopped, long workerId) {
        if (jdbc.update("UPDATE product_variant SET is_variant_sale_stopped = ?, updated_at = NOW(), updated_by = ? WHERE product_variant_id = ?",
                stopped, workerId, variantId) == 0)
            throw ApiException.notFound("VARIANT_NOT_FOUND", "단품을 찾을 수 없습니다");
    }

    /** 단품의 재고 알림 기준을 바꿈. 단품이 없으면 VARIANT_NOT_FOUND 오류 */
    public void changeVariantAlert(long variantId, Integer stockAlertQuantity, long workerId) {
        alert(stockAlertQuantity);
        if (jdbc.update("UPDATE product_variant SET stock_alert_quantity = ?, updated_at = NOW(), updated_by = ? WHERE product_variant_id = ?",
                stockAlertQuantity, workerId, variantId) == 0)
            throw ApiException.notFound("VARIANT_NOT_FOUND", "단품을 찾을 수 없습니다");
    }

    /**
     * 단품 지우기: 주문·장바구니·재고 기록이 가리키지 않는 단품만(◆). 판매 중인 상품의 마지막 단품은 남김(D64).
     * 그 색의 단품이 모두 없어지면 그 색 이미지도 남을 수 없으므로 막음(product_image 규칙)
     */
    public void deleteVariant(long variantId, long workerId) {
        var v = jdbc.queryForList("SELECT product_id, color_code FROM product_variant WHERE product_variant_id = ?", variantId);
        if (v.isEmpty()) throw ApiException.notFound("VARIANT_NOT_FOUND", "단품을 찾을 수 없습니다");
        long productId = ((Number) v.get(0).get("product_id")).longValue();
        String color = (String) v.get(0).get("color_code");
        var cur = lock(productId);
        Integer left = jdbc.queryForObject("SELECT COUNT(*) FROM product_variant WHERE product_id = ? AND product_variant_id <> ?", Integer.class, productId, variantId);
        if ((!"READY".equals(cur.get("sale_status_code")) || cur.get("sale_start_at") != null) && left != null && left == 0)
            throw ApiException.conflict("LAST_VARIANT", "판매 중이거나 예약된 상품의 마지막 단품은 지울 수 없습니다");
        Integer sameColor = jdbc.queryForObject("SELECT COUNT(*) FROM product_variant WHERE product_id = ? AND color_code = ? AND product_variant_id <> ?",
                Integer.class, productId, color, variantId);
        Integer colorImages = jdbc.queryForObject("SELECT COUNT(*) FROM product_image WHERE product_id = ? AND color_code = ?", Integer.class, productId, color);
        if (sameColor != null && sameColor == 0 && colorImages != null && colorImages > 0)
            throw ApiException.conflict("COLOR_IMAGE_EXISTS", "이 색의 이미지가 있어 마지막 단품을 지울 수 없습니다. 이미지의 색을 먼저 바꿔 주세요");
        try {
            jdbc.update("DELETE FROM product_variant WHERE product_variant_id = ?", variantId);
        } catch (DataIntegrityViolationException e) {
            throw ApiException.conflict("VARIANT_IN_USE", "주문·장바구니·재고 기록이 있는 단품은 지울 수 없습니다");
        }
        jdbc.update("UPDATE product SET updated_at = NOW(), updated_by = ? WHERE product_id = ?", workerId, productId);
    }

    /** 입고: 창고 개수를 늘리고 재고변동 IN 1줄(INV-03, 조건 242, 5-9 ★2). 재고 메뉴와 같은 처리(5-13 StockService) */
    public void stockIn(long variantId, Integer quantity, long workerId) {
        stock.change(variantId, "IN", quantity, workerId);
    }

    // ───────── 이미지·실측·소재·고시 (목록 통째로 바꿈) ─────────

    /** 이미지 목록을 통째로 바꿈. 보낸 순서가 이미지순번(1번이 대표). 색상은 이 상품의 단품에 있는 색만 */
    public void saveImages(long productId, List<ImageInput> images, long workerId) {
        var cur = lock(productId);
        List<ImageInput> list = images == null ? List.of() : images;
        Set<String> colors = new HashSet<>(jdbc.queryForList("SELECT DISTINCT color_code FROM product_variant WHERE product_id = ?", String.class, productId));
        for (ImageInput i : list) {
            Rules.check(i != null && Rules.trimToNull(i.imageUrl()) != null && i.imageUrl().trim().length() <= 500, "INVALID_IMAGE_URL", "이미지 주소를 확인해 주세요");
            String c = Rules.trimToNull(i.colorCode());
            Rules.check(c == null || colors.contains(c), "INVALID_IMAGE_COLOR", "이미지 색상은 이 상품의 단품에 있는 색만 고를 수 있습니다");
        }
        if (list.isEmpty() && (!"READY".equals(cur.get("sale_status_code")) || cur.get("sale_start_at") != null))
            throw notReady(List.of("대표 이미지"));
        jdbc.update("DELETE FROM product_image WHERE product_id = ?", productId);
        int seq = 1;
        for (ImageInput i : list)
            jdbc.update("INSERT INTO product_image (product_id, image_sequence, image_url, color_code, created_by, updated_by) VALUES (?,?,?,?,?,?)",
                    productId, seq++, i.imageUrl().trim(), Rules.trimToNull(i.colorCode()), workerId, workerId);
        touch(productId, workerId);
    }

    /** 실측 목록을 통째로 바꿈. 사이즈·부위 코드와 길이(0보다 큰 cm, 소수 첫째 자리까지)를 검사하고 같은 사이즈·부위가 두 번이면 막음 */
    public void saveMeasurements(long productId, List<MeasurementInput> rows, long workerId) {
        lock(productId);
        List<MeasurementInput> list = rows == null ? List.of() : rows;
        Set<String> keys = new HashSet<>();
        for (MeasurementInput m : list) {
            Rules.check(m != null, "INVALID_MEASUREMENT", "실측 줄을 확인해 주세요");
            must("SIZE", m.sizeCode(), "사이즈");
            must("MSR_PART", m.measurementPartCode(), "실측 부위");
            Rules.check(m.measurementLength() != null && m.measurementLength().signum() > 0 && m.measurementLength().scale() <= 1
                    && m.measurementLength().compareTo(new BigDecimal("9999.9")) <= 0, "INVALID_LENGTH", "실측 길이는 0보다 큰 cm로, 소수점 첫째 자리까지 적어 주세요");
            Rules.check(keys.add(m.sizeCode() + "/" + m.measurementPartCode()), "DUPLICATE_MEASUREMENT", "같은 사이즈·부위가 두 번 있습니다");
        }
        jdbc.update("DELETE FROM product_measurement WHERE product_id = ?", productId);
        for (MeasurementInput m : list)
            jdbc.update("INSERT INTO product_measurement (product_id, size_code, measurement_part_code, measurement_length, created_by, updated_by) VALUES (?,?,?,?,?,?)",
                    productId, m.sizeCode(), m.measurementPartCode(), m.measurementLength(), workerId, workerId);
        touch(productId, workerId);
    }

    /** 소재 구성. 부위별 혼용률 합 100(product_material 규칙) */
    public void saveMaterials(long productId, List<MaterialInput> rows, long workerId) {
        var cur = lock(productId);
        List<MaterialInput> list = rows == null ? List.of() : rows;
        Map<String, Integer> sum = new LinkedHashMap<>();
        Set<String> keys = new HashSet<>();
        for (MaterialInput m : list) {
            Rules.check(m != null, "INVALID_MATERIAL", "소재 줄을 확인해 주세요");
            must("MATR_PART", m.materialPartCode(), "소재 부위");
            must("FIBR", m.fiberCode(), "섬유");
            Rules.check(m.materialRate() != null && m.materialRate() >= 1 && m.materialRate() <= 100, "INVALID_MATERIAL_RATE", "혼용률은 1~100으로 적어 주세요");
            Rules.check(keys.add(m.materialPartCode() + "/" + m.fiberCode()), "DUPLICATE_MATERIAL", "같은 부위에 같은 섬유가 두 번 있습니다");
            sum.merge(m.materialPartCode(), m.materialRate(), Integer::sum);
        }
        var names = codes.names("MATR_PART");
        for (var e : sum.entrySet())
            Rules.check(e.getValue() == 100, "MATERIAL_RATE_SUM", names.getOrDefault(e.getKey(), e.getKey()) + "의 혼용률 합이 " + e.getValue() + "%입니다. 100%가 되게 적어 주세요");
        jdbc.update("DELETE FROM product_material WHERE product_id = ?", productId);
        for (MaterialInput m : list)
            jdbc.update("INSERT INTO product_material (product_id, material_part_code, fiber_code, material_rate, created_by, updated_by) VALUES (?,?,?,?,?,?)",
                    productId, m.materialPartCode(), m.fiberCode(), m.materialRate(), workerId, workerId);
        touch(productId, workerId);
        afterNoticeChange(cur, productId);
    }

    /** 고시 항목. 의류·침구의 소재는 소재 표에 적으므로 여기에 중복 등록하지 않음(product_notice 규칙) */
    public void saveNotices(long productId, List<NoticeInput> rows, long workerId) {
        var cur = lock(productId);
        List<NoticeInput> list = rows == null ? List.of() : rows;
        Set<String> keys = new HashSet<>();
        for (NoticeInput n : list) {
            Rules.check(n != null, "INVALID_NOTICE", "고시 줄을 확인해 주세요");
            must("NOTICE_ITEM", n.noticeItemCode(), "고시 항목");
            Rules.check(Rules.trimToNull(n.noticeContent()) != null, "INVALID_NOTICE_CONTENT", "고시 내용을 적어 주세요");
            Rules.check(keys.add(n.noticeItemCode()), "DUPLICATE_NOTICE", "같은 고시 항목이 두 번 있습니다");
            Rules.check(!("MATERIAL".equals(n.noticeItemCode()) && NOTICE_TYPES_WITH_MATERIAL_TABLE.contains(cur.get("notice_type_code"))),
                    "NOTICE_IN_OTHER_TABLE", "의류·침구의 소재는 '소재 구성'에 적습니다");
        }
        jdbc.update("DELETE FROM product_notice WHERE product_id = ?", productId);
        for (NoticeInput n : list)
            jdbc.update("INSERT INTO product_notice (product_id, notice_item_code, notice_content, created_by, updated_by) VALUES (?,?,?,?,?)",
                    productId, n.noticeItemCode(), n.noticeContent().trim(), workerId, workerId);
        touch(productId, workerId);
        afterNoticeChange(cur, productId);
    }

    // ───────── 가격 ─────────

    /**
     * 새 가격(D4·D15·D29, 5-9 ★3). 시작 일시가 비면 지금. 지난 일시는 받지 않음(◆: 이미 판 가격을 바꾸지 않게).
     * 그 시각에 걸쳐 있는 가격 줄은 그 시각에 끝내고, 뒤에 예약된 가격이 있으면 새 가격은 그 시작 일시에 끝남(기간 겹침 금지, D80)
     */
    public void addPrice(long productId, PriceInput in, long workerId) {
        lock(productId);
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.MICROS);
        LocalDateTime start = in.priceStartAt() == null ? now : in.priceStartAt().truncatedTo(ChronoUnit.SECONDS);
        Rules.check(!start.isBefore(now.truncatedTo(ChronoUnit.MINUTES)), "PRICE_START_PASSED", "가격시작일시는 지금이나 그 뒤로 적어 주세요");
        String method = in.discountMethodCode() == null ? "NONE" : in.discountMethodCode();
        must("DC_MTHD", method, "할인방법");
        Rules.check(in.normalPrice() != null && in.normalPrice() > 0, "INVALID_PRICE", "정상가격을 0보다 크게 적어 주세요");
        switch (method) {
            case "RATE" -> Rules.check(in.discountRate() != null && in.discountRate() >= 1 && in.discountRate() <= 99 && in.discountPrice() == null,
                    "INVALID_DISCOUNT", "할인율은 1~99로 적어 주세요");
            case "PRICE" -> Rules.check(in.discountPrice() != null && in.discountPrice() >= 0 && in.discountPrice() < in.normalPrice() && in.discountRate() == null,
                    "INVALID_DISCOUNT", "할인가는 정상가격보다 작게 적어 주세요");
            default -> Rules.check(in.discountRate() == null && in.discountPrice() == null, "INVALID_DISCOUNT", "할인 없음에는 할인율·할인가를 적지 않습니다");
        }
        Integer same = jdbc.queryForObject("SELECT COUNT(*) FROM product_price_history WHERE product_id = ? AND price_start_at = ?", Integer.class, productId, start);
        Rules.check(same == null || same == 0, "DUPLICATE_PRICE_START", "같은 시작 일시의 가격이 이미 있습니다");
        LocalDateTime nextStart = jdbc.query("SELECT MIN(price_start_at) FROM product_price_history WHERE product_id = ? AND price_start_at > ?",
                (rs, i) -> rs.getObject(1, LocalDateTime.class), productId, start).stream().filter(Objects::nonNull).findFirst().orElse(null);
        jdbc.update("UPDATE product_price_history SET price_end_at = ?, updated_at = NOW(), updated_by = ? "
                + "WHERE product_id = ? AND price_start_at < ? AND (price_end_at IS NULL OR price_end_at > ?)", start, workerId, productId, start, start);
        jdbc.update("INSERT INTO product_price_history (product_id, price_start_at, price_end_at, normal_price, discount_method_code, discount_rate, "
                        + "discount_price, worker_id, created_by, updated_by) VALUES (?,?,?,?,?,?,?,?,?,?)",
                productId, start, nextStart, in.normalPrice(), method, in.discountRate(), in.discountPrice(), workerId, workerId, workerId);
        touch(productId, workerId);
    }

    /** 아직 시작하지 않은 예약 가격 지우기(◆). 앞 가격이 이 가격 시작에 끝나 있었으면 이 가격의 끝까지 늘림 */
    public void deleteFuturePrice(long productId, LocalDateTime priceStartAt, long workerId) {
        var cur = lock(productId);
        var row = jdbc.queryForList("SELECT price_end_at FROM product_price_history WHERE product_id = ? AND price_start_at = ?", productId, priceStartAt);
        if (row.isEmpty()) throw ApiException.notFound("PRICE_NOT_FOUND", "가격을 찾을 수 없습니다");
        Rules.check(priceStartAt.isAfter(LocalDateTime.now()), "PRICE_STARTED", "이미 적용된 가격은 지울 수 없습니다. 새 가격을 넣어 바꿉니다");
        Object end = row.get(0).get("price_end_at");
        jdbc.update("DELETE FROM product_price_history WHERE product_id = ? AND price_start_at = ?", productId, priceStartAt);
        jdbc.update("UPDATE product_price_history SET price_end_at = ?, updated_at = NOW(), updated_by = ? WHERE product_id = ? AND price_end_at = ?",
                end, workerId, productId, priceStartAt);
        touch(productId, workerId);
        afterNoticeChange(cur, productId);
    }

    // ───────── 판매 준비 검사(D64) ─────────

    /** 판매하려면 빠진 것 목록. 비어 있으면 판매 예약·판매중으로 바꿀 수 있음 */
    @Transactional(readOnly = true)
    public List<String> missing(long productId, LocalDateTime at) {
        var p = jdbc.queryForMap("SELECT * FROM product WHERE product_id = ?", productId);
        List<String> miss = new ArrayList<>();
        String type = (String) p.get("notice_type_code");
        if (type == null) miss.add("고시 유형");
        if (p.get("manufacture_company_name") == null) miss.add("제조회사");
        if (p.get("manufacture_country_code") == null) miss.add("제조국");
        if (type != null && !"ETC".equals(type) && p.get("washing_method_content") == null) miss.add("세탁방법·취급 시 주의사항");
        if ("CLOTHING".equals(type) && p.get("manufacture_year_month") == null) miss.add("제조연월");
        if (type != null) {
            Set<String> have = new HashSet<>(jdbc.queryForList("SELECT notice_item_code FROM product_notice WHERE product_id = ?", String.class, productId));
            var names = codes.names("NOTICE_ITEM");
            for (String item : REQUIRED_NOTICE_ITEMS.getOrDefault(type, List.of()))
                if (!have.contains(item)) miss.add("고시 항목 " + names.getOrDefault(item, item));
            // 해당여부가 true면 그 줄이 꼭 있고, false면 두지 않음(조건 275, D294)
            for (var e : FLAG_NOTICE_ITEMS.entrySet()) {
                boolean on = Boolean.TRUE.equals(p.get(e.getKey()));
                String n = names.getOrDefault(e.getValue(), e.getValue());
                if (on && !have.contains(e.getValue())) miss.add("고시 항목 " + n);
                if (!on && have.contains(e.getValue())) miss.add("고시 항목 " + n + " 줄 빼기(해당 상품이 아님)");
            }
            // 의류·침구의 소재는 소재 표에서 보임(product_notice 규칙)
            if (NOTICE_TYPES_WITH_MATERIAL_TABLE.contains(type)) {
                Integer mat = jdbc.queryForObject("SELECT COUNT(*) FROM product_material WHERE product_id = ?", Integer.class, productId);
                if (mat == null || mat == 0) miss.add("소재 구성");
            }
        }
        Integer price = jdbc.queryForObject("SELECT COUNT(*) FROM product_price_history WHERE product_id = ? AND price_start_at <= ? "
                + "AND (price_end_at IS NULL OR price_end_at > ?)", Integer.class, productId, at, at);
        if (price == null || price == 0) miss.add("가격(" + at.toString().replace('T', ' ').substring(0, 16) + "에 적용될 가격)");
        Integer variants = jdbc.queryForObject("SELECT COUNT(*) FROM product_variant WHERE product_id = ?", Integer.class, productId);
        if (variants == null || variants == 0) miss.add("단품(색상·사이즈)");
        Integer image = jdbc.queryForObject("SELECT COUNT(*) FROM product_image WHERE product_id = ? AND image_sequence = 1", Integer.class, productId);
        if (image == null || image == 0) miss.add("대표 이미지");
        return miss;
    }

    // ───────── 도움 ─────────

    /**
     * 상품 입력값을 검사하고 다듬은 새 ProductInput을 돌려줌(코드 칸 확인, 수입자·제조연월·판매종료일시 규칙,
     * 준비중이 아니면 고시 칸이 비지 않았는지 확인)
     */
    private ProductInput checked(ProductInput in, String status, LocalDateTime saleStartAt) {
        String name = Rules.trimToNull(in.productName());
        Rules.check(name != null && name.length() <= 100, "INVALID_PRODUCT_NAME", "상품명을 100자 안으로 적어 주세요");
        String eng = Rules.trimToNull(in.productEnglishName());
        Rules.check(eng == null || eng.length() <= 100, "INVALID_ENGLISH_NAME", "영문명을 100자 안으로 적어 주세요");
        String video = Rules.trimToNull(in.productVideoUrl());   // 많아야 1개, 비우면 없음(D311). 우리 서버 주소나 https만 ◆
        Rules.check(video == null || video.length() <= 500 && video.matches("^(/(?!/)|https://)\\S+$"), "INVALID_VIDEO_URL", "동영상 주소는 /로 시작하는 서버 주소나 https:// 주소로 500자 안에서 적어 주세요");
        String season = Rules.trimToNull(in.seasonCode());
        if (season != null) codes.require("SEASON", season, "시즌");
        String type = Rules.trimToNull(in.noticeTypeCode());
        if (type != null) codes.require("NOTICE_TYPE", type, "고시 유형");
        String country = Rules.trimToNull(in.manufactureCountryCode());
        if (country != null) codes.require("COUNTRY", country, "제조국");
        String maker = Rules.trimToNull(in.manufactureCompanyName()), importer = Rules.trimToNull(in.importerName());
        Rules.check(maker == null || maker.length() <= 100, "INVALID_MANUFACTURER", "제조회사를 100자 안으로 적어 주세요");
        Rules.check(importer == null || importer.length() <= 100, "INVALID_IMPORTER", "수입자를 100자 안으로 적어 주세요");
        // 제조국이 KR이 아니면 수입자 필수, 국내 제조품은 비움(D54·D59, ck_product_importer)
        boolean imported = country != null && !"KR".equals(country);
        Rules.check(imported == (importer != null), "INVALID_IMPORTER", imported ? "수입품은 수입자를 적어 주세요" : "국내 제조품이거나 제조국이 없으면 수입자를 비워 주세요");
        String ym = Rules.trimToNull(in.manufactureYearMonth());
        Rules.check(ym == null || ym.matches("^[0-9]{4}(0[1-9]|1[0-2])$"), "INVALID_YEAR_MONTH", "제조연월은 202601처럼 6자리로 적어 주세요");
        Rules.check(in.maxPurchaseQuantity() == null || in.maxPurchaseQuantity() >= 1, "INVALID_MAX_PURCHASE", "최대구매수량은 1 이상이거나 비워 둡니다");
        LocalDateTime end = in.saleEndAt() == null ? null : in.saleEndAt().truncatedTo(ChronoUnit.SECONDS);
        if (end != null) {
            Rules.check(saleStartAt != null || !"READY".equals(status), "SALE_END_NEEDS_START", "판매종료일시는 판매 예약이나 판매를 시작한 뒤 적습니다");
            Rules.check(saleStartAt == null || end.isAfter(saleStartAt), "INVALID_SALE_END", "판매종료일시는 판매시작일시보다 뒤여야 합니다");
        }
        if (!"READY".equals(status)) {
            // 준비중이 아니면 고시 칸이 비면 안 됨(D58, ck_product_notice)
            List<String> miss = new ArrayList<>();
            if (type == null) miss.add("고시 유형");
            if (maker == null) miss.add("제조회사");
            if (country == null) miss.add("제조국");
            if (type != null && !"ETC".equals(type) && Rules.trimToNull(in.washingMethodContent()) == null) miss.add("세탁방법·취급 시 주의사항");
            if ("CLOTHING".equals(type) && ym == null) miss.add("제조연월");
            if (!miss.isEmpty()) throw notReady(miss);
        }
        return new ProductInput(null, name, eng, Rules.trimToNull(in.productDescription()), season, end, in.maxPurchaseQuantity(), type, maker,
                importer, country, ym, Rules.trimToNull(in.washingMethodContent()), Boolean.TRUE.equals(in.heeledWomenShoes()),
                Boolean.TRUE.equals(in.functionalProduct()), Boolean.TRUE.equals(in.kcCertificationTarget()), video);
    }

    /** 판매 중이거나 예약된 상품의 고시·가격이 바뀐 뒤 다시 검사 */
    private void afterNoticeChange(Map<String, Object> cur, long productId) {
        if ("READY".equals(cur.get("sale_status_code")) && cur.get("sale_start_at") == null) return;
        if ("END".equals(cur.get("sale_status_code"))) return;
        List<String> miss = missing(productId, saleCheckTime(cur));
        if (!miss.isEmpty()) throw notReady(miss);
    }

    /** 판매 준비 검사를 할 시각: 판매 예약 일시가 미래면 그 일시, 아니면 지금 */
    private static LocalDateTime saleCheckTime(Map<String, Object> cur) {
        LocalDateTime start = (LocalDateTime) cur.get("sale_start_at"), now = LocalDateTime.now();
        return start != null && start.isAfter(now) ? start : now;
    }

    /** 상품 줄을 FOR UPDATE로 잠그고 돌려줌. 없으면 PRODUCT_NOT_FOUND 오류 */
    private Map<String, Object> lock(long productId) {
        var list = jdbc.queryForList("SELECT * FROM product WHERE product_id = ? FOR UPDATE", productId);
        if (list.isEmpty()) throw notFound();
        return list.get(0);
    }

    /** 상품의 수정일시·수정사용자만 고침(딸린 표를 바꾼 뒤 부름) */
    private void touch(long productId, long workerId) {
        jdbc.update("UPDATE product SET updated_at = NOW(), updated_by = ? WHERE product_id = ?", workerId, productId);
    }

    /** 판매상태이력 1줄. 기본키가 (상품, 변경일시)라 같은 때에 두 번 바뀌면 앞 줄보다 뒤로 둠(SaleStatusAutoChanger와 같음) */
    private void history(long productId, String from, String to, long workerId) {
        LocalDateTime at = LocalDateTime.now().truncatedTo(ChronoUnit.MICROS);
        LocalDateTime last = jdbc.queryForObject("SELECT MAX(sale_status_changed_at) FROM sale_status_history WHERE product_id = ?", LocalDateTime.class, productId);
        if (last != null && !at.isAfter(last)) at = last.plusNanos(1_000);
        jdbc.update("INSERT INTO sale_status_history (product_id, sale_status_changed_at, previous_sale_status_code, changed_sale_status_code, worker_id, "
                + "created_by, updated_by) VALUES (?,?,?,?,?,?,?)", productId, at, from, to, workerId, workerId, workerId);
    }

    /** 꼭 골라야 하는 코드 칸: 비어 있으면 안 되고 등록된 코드여야 함 */
    private void must(String group, String code, String what) {
        Rules.check(Rules.trimToNull(code) != null, "INVALID_CODE", what + " 값을 골라 주세요");
        codes.require(group, code, what);
    }

    /** 재고 알림 기준 검사: 비었거나 0 이상이어야 함 */
    private static void alert(Integer q) {
        Rules.check(q == null || q >= 0, "INVALID_ALERT_QUANTITY", "재고 알림 기준은 0 이상이거나 비워 둡니다");
    }

    /** 판매하려면 빠진 것을 알려 주는 NOT_READY_FOR_SALE 오류를 만듦 */
    private static ApiException notReady(List<String> miss) {
        return ApiException.conflict("NOT_READY_FOR_SALE", "판매하려면 먼저 채워 주세요: " + String.join(", ", miss));
    }

    /** 상품을 찾지 못했을 때의 PRODUCT_NOT_FOUND 오류를 만듦 */
    private static ApiException notFound() {
        return ApiException.notFound("PRODUCT_NOT_FOUND", "상품을 찾을 수 없습니다");
    }
}
