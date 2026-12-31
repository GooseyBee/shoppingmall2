package com.shoppingmall.product.service;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shoppingmall.common.code.CodeService;
import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.product.service.Pricing.Price;

import lombok.RequiredArgsConstructor;

/**
 * 손님이 보는 상품 화면: 카테고리·기획전 메뉴, 목록, 상세.
 * 규칙의 근거는 docs/implementation/checks/설계_구현_대조_5-2_상품.md.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProductQueryService {

    /** 목록 정렬. 기본은 관리자가 정한 진열순번(D11) */
    public enum Sort { DISPLAY, NEW, PRICE_ASC, PRICE_DESC, POPULAR }

    /** 인기순은 최근 30일 판매량(D10) */
    static final int POPULAR_DAYS = 30;

    private final NamedParameterJdbcTemplate jdbc;
    private final CodeService codes;

    // ───────────── 화면에 내려 주는 모양 ─────────────

    /** 카테고리 메뉴의 한 칸(진열 묶음 ID, 이름, 아래 카테고리들). */
    public record GroupNode(long displayGroupId, String displayGroupName, List<GroupNode> children) {
    }

    /** 기획전 메뉴의 한 칸(진열 묶음 ID, 이름, 노출 시작·종료 일시). */
    public record Exhibition(long displayGroupId, String displayGroupName, LocalDateTime displayStartAt, LocalDateTime displayEndAt) {
    }

    /** 코드와 그 화면 이름 한 쌍. */
    public record CodeName(String code, String name) {
    }

    /** 상세 경로의 한 칸(진열 묶음 ID, 이름). */
    public record PathItem(long displayGroupId, String displayGroupName) {
    }

    /** 상품 목록 카드 한 장: 이름, 판매상태, 가격, 대표 이미지, 색상, 품절·구매 가능 여부, 사이즈별 품절, 후기 수, 영상 주소. */
    public record Card(long productId, String productName, String productEnglishName, String saleStatusCode,
                       Price price, String imageUrl, List<CodeName> colors, boolean soldOut, boolean purchasable, List<SizeState> sizes,
                       int reviewCount, String videoUrl) {
    }

    /** 목록 카드의 사이즈(화면 디자인 ◆, 2026-12-20): 그 사이즈에 팔 수 있는 단품이 하나도 없으면 품절(줄 그음) */
    public record SizeState(String code, String name, boolean soldOut) {
    }

    /** saleStopped: 판매중지 단품(조건 274, D293). 품절과 다르게 보이고 고를 수 없음 */
    public record Variant(long productVariantId, CodeName color, CodeName size, boolean soldOut, boolean saleStopped) {
    }

    /** 상품 이미지 한 장(순번, 주소, 색상 코드). */
    public record Image(int imageSequence, String imageUrl, String colorCode) {
    }

    /** 사이즈별 실측 한 칸(사이즈, 재는 부위, 길이 cm). */
    public record Measurement(CodeName size, CodeName part, java.math.BigDecimal lengthCm) {
    }

    /** 소재 한 줄(부위, 섬유, 혼용률). */
    public record Material(CodeName part, CodeName fiber, int rate) {
    }

    /** 상품정보고시 품목별 항목 한 줄(항목, 내용). */
    public record NoticeItem(CodeName item, String content) {
    }

    /** 상품정보고시 전체: 고시 종류, 제조사·수입자·제조국·제조연월·세탁 방법, 품목별 항목, 공통고시(품질보증기준·A/S 담당자·전화). */
    public record Notice(CodeName noticeType, String manufactureCompanyName, String importerName,
                         CodeName manufactureCountry, String manufactureYearMonth, String washingMethodContent,
                         List<NoticeItem> items, String qualityWarrantyStandardContent, String asManagerName,
                         String asPhoneNumber) {
    }

    /** 상품 상세 화면에 내려 주는 모든 정보(기본 정보, 경로, 가격, 품절·구매 가능, 이미지, 단품, 실측, 소재, 고시, 함께 스타일링). */
    public record Detail(long productId, String productCode, String productName, String productEnglishName,
                         String productDescription, String videoUrl, CodeName season, String saleStatusCode, LocalDateTime saleStartAt,
                         LocalDateTime saleEndAt, List<PathItem> path, Price price, boolean soldOut, boolean purchasable,
                         Integer maxPurchaseQuantity, List<Image> images, List<Variant> variants,
                         List<Measurement> measurements, List<Material> materials, Notice notice, List<Card> stylingWith) {
    }

    // ───────────── 카테고리·기획전 ─────────────

    /** 진열 묶음(카테고리·기획전) 한 줄을 DB에서 읽은 모양. */
    private record Group(long id, String name, String type, Long parentId, LocalDateTime start, LocalDateTime end, int sort) {
    }

    /** 진열 묶음 전부를 정렬순번 순서로 읽어 돌려준다. */
    private List<Group> allGroups() {
        return jdbc.query("SELECT display_group_id, display_group_name, display_type_code, parent_display_group_id, "
                        + "display_start_at, display_end_at, sort_sequence FROM display_group "
                        + "ORDER BY sort_sequence, display_group_id", Map.of(),
                (rs, i) -> new Group(rs.getLong(1), rs.getString(2), rs.getString(3),
                        (Long) rs.getObject(4), ts(rs.getTimestamp(5)), ts(rs.getTimestamp(6)), rs.getInt(7)));
    }

    /** 카테고리(CAT) 트리. 메뉴 순서 = sort_sequence. 3단계까지(D34, D258)는 등록할 때 막는 규칙이라 여기서는 있는 그대로 */
    public List<GroupNode> categories() {
        List<Group> cats = allGroups().stream().filter(g -> g.type().equals("CAT")).toList();
        return children(cats, null);
    }

    /** parentId 바로 아래 카테고리들을 찾아, 그 아래까지 되풀이해 트리로 만들어 돌려준다. */
    private List<GroupNode> children(List<Group> cats, Long parentId) {
        return cats.stream().filter(g -> Objects.equals(g.parentId(), parentId))
                .map(g -> new GroupNode(g.id(), g.name(), children(cats, g.id()))).toList();
    }

    /** 기획전(EXH)은 노출 시작~종료 사이에만 보인다(display_group). 기간이 비어 있으면 그쪽 제한 없음 */
    public List<Exhibition> exhibitions() {
        LocalDateTime now = LocalDateTime.now();
        return allGroups().stream().filter(g -> g.type().equals("EXH") && exhibitionOpen(g, now))
                .map(g -> new Exhibition(g.id(), g.name(), g.start(), g.end())).toList();
    }

    /** 기획전이 지금 노출 기간 안인지 돌려준다(시작·종료가 비어 있으면 그쪽 제한 없음). */
    private static boolean exhibitionOpen(Group g, LocalDateTime now) {
        return (g.start() == null || !g.start().isAfter(now)) && (g.end() == null || g.end().isAfter(now));
    }

    // ───────────── 목록 ─────────────

    /** 목록에 나올 수 있는 상품 한 줄(진열 정보 포함) */
    private record Row(long productId, String name, String englishName, String status, LocalDateTime startAt,
                       LocalDateTime endAt, long groupId, int displaySequence, Price price) {
    }

    /** 단품 하나의 재고 모양(상품, 단품, 색상, 사이즈, 팔 수 있는 개수, 판매중지 여부). */
    private record VariantStock(long productId, long variantId, String color, String size, int sellable, boolean saleStopped) {
    }

    /**
     * 상품 목록.
     * - 카테고리면 그 아래 카테고리에 진열된 상품도 함께(★1 사용자 결정). 기획전이면 노출 기간 안일 때만.
     * - 조건 검색: 색상·사이즈·품절 제외(★3 사용자 결정). 색상과 사이즈를 함께 고르면 그 조합의 단품이 있어야 함.
     */
    public List<Card> list(long displayGroupId, Sort sort, List<String> colors, List<String> sizes, boolean excludeSoldOut) {
        LocalDateTime now = LocalDateTime.now();
        List<Group> groups = allGroups();
        Group target = groups.stream().filter(g -> g.id() == displayGroupId).findFirst()
                .orElseThrow(() -> ApiException.notFound("GROUP_NOT_FOUND", "카테고리를 찾을 수 없습니다"));
        if (target.type().equals("EXH") && !exhibitionOpen(target, now))
            throw ApiException.notFound("GROUP_NOT_FOUND", "기획전 기간이 아닙니다");

        // 카테고리는 메뉴 순서(앞에서부터 깊게)대로 자기와 아래 카테고리를 모은다. 이 순서가 기본 정렬의 첫 기준
        List<Long> groupOrder = new ArrayList<>();
        if (target.type().equals("CAT")) collect(groups, target.id(), groupOrder);
        else groupOrder.add(target.id());

        List<Row> rows = visibleRows(groupOrder, now);
        // 한 상품이 여러 하위 카테고리에 있으면 메뉴 순서가 앞선 곳의 자리 하나만 남긴다
        Map<Long, Row> first = new LinkedHashMap<>();
        Comparator<Row> displayOrder = Comparator.comparingInt((Row r) -> groupOrder.indexOf(r.groupId()))
                .thenComparingInt(Row::displaySequence).thenComparingLong(Row::productId);
        rows.stream().sorted(displayOrder).forEach(r -> first.putIfAbsent(r.productId(), r));

        Map<Long, List<VariantStock>> stocks = variantStocks(first.keySet());
        boolean filtered = !colors.isEmpty() || !sizes.isEmpty() || excludeSoldOut;
        List<Row> picked = first.values().stream().filter(r -> {
            if (!filtered) return true;
            List<VariantStock> vs = stocks.getOrDefault(r.productId(), List.of());
            return vs.stream().anyMatch(v -> (colors.isEmpty() || colors.contains(v.color()))
                    && (sizes.isEmpty() || sizes.contains(v.size()))
                    && (!excludeSoldOut || v.sellable() > 0));
        }).collect(Collectors.toCollection(ArrayList::new));

        Comparator<Row> order = switch (sort) {
            case DISPLAY -> displayOrder;
            // 신상품 = 판매를 시작한 날(D12)
            case NEW -> Comparator.comparing(Row::startAt, Comparator.reverseOrder()).thenComparing(displayOrder);
            // 가격순 = 할인가(PRD-07)
            case PRICE_ASC -> Comparator.comparingInt((Row r) -> r.price().salePrice()).thenComparing(displayOrder);
            case PRICE_DESC -> Comparator.comparingInt((Row r) -> -r.price().salePrice()).thenComparing(displayOrder);
            case POPULAR -> {
                Map<Long, Long> sold = soldLast30Days(first.keySet(), now);
                yield Comparator.comparingLong((Row r) -> -sold.getOrDefault(r.productId(), 0L)).thenComparing(displayOrder);
            }
        };
        picked.sort(order);
        return cards(picked, stocks, now);
    }

    /** id와 그 아래 카테고리 전부를 메뉴 순서(앞에서부터 깊게)대로 out에 모은다. */
    private static void collect(List<Group> groups, long id, List<Long> out) {
        out.add(id);
        groups.stream().filter(g -> Objects.equals(g.parentId(), id)).forEach(g -> collect(groups, g.id(), out));
    }

    /**
     * 목록에 보이는 상품: 판매중·일시중지(READY 안 보임, END 목록 비노출, D7),
     * 판매 시작 시각이 지났고 종료 시각 전(자동 전환 작업이 돌기 전에도 시각으로 판단, D61·D65),
     * 지금 적용되는 가격 줄이 있음(★5 사용자 결정: 없으면 숨김).
     */
    private List<Row> visibleRows(List<Long> groupIds, LocalDateTime now) {
        if (groupIds.isEmpty()) return List.of();
        String sql = "SELECT p.product_id, p.product_name, p.product_english_name, p.sale_status_code, p.sale_start_at, "
                + "p.sale_end_at, dp.display_group_id, dp.display_sequence, "
                + "pp.normal_price, pp.discount_method_code, pp.discount_rate, pp.discount_price "
                + "FROM display_product dp JOIN product p ON p.product_id = dp.product_id "
                + "JOIN product_price_history pp ON pp.product_id = p.product_id "
                + "  AND pp.price_start_at <= :now AND (pp.price_end_at IS NULL OR pp.price_end_at > :now) "
                + "WHERE dp.display_group_id IN (:groups) " + VISIBLE;
        return jdbc.query(sql, new MapSqlParameterSource("groups", groupIds).addValue("now", now), (rs, i) -> new Row(
                rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), ts(rs.getTimestamp(5)),
                ts(rs.getTimestamp(6)), rs.getLong(7), rs.getInt(8),
                Pricing.of(rs.getInt(9), rs.getString(10), (Integer) rs.getObject(11), (Integer) rs.getObject(12))));
    }

    private static final String VISIBLE = "AND p.sale_status_code IN ('ON_SALE','PAUSE') "
            + "AND p.sale_start_at <= :now AND (p.sale_end_at IS NULL OR p.sale_end_at > :now) ";

    /** 단품마다 팔 수 있는 개수 = 창고 − 잡아 둔 − 묶인(D252). 0 이하면 품절(D256) */
    private Map<Long, List<VariantStock>> variantStocks(Collection<Long> productIds) {
        if (productIds.isEmpty()) return Map.of();
        return jdbc.query("SELECT v.product_id, v.product_variant_id, v.color_code, v.size_code, "
                                + "v.stock_quantity - v.reserved_quantity - v.held_quantity, v.is_variant_sale_stopped "
                                + "FROM product_variant v WHERE v.product_id IN (:ids) ORDER BY v.product_variant_id",
                        new MapSqlParameterSource("ids", productIds),
                        (rs, i) -> new VariantStock(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4), rs.getInt(5), rs.getBoolean(6)))
                .stream().collect(Collectors.groupingBy(VariantStock::productId));
    }

    /**
     * 인기순 = 최근 30일 판매량(D10).
     * ★2 사용자 결정: 주문 수량을 더하고 취소(CANCELED)된 주문상품은 뺀다. 기준 시각은 주문일시.
     */
    private Map<Long, Long> soldLast30Days(Collection<Long> productIds, LocalDateTime now) {
        if (productIds.isEmpty()) return Map.of();
        Map<Long, Long> m = new HashMap<>();
        jdbc.query("SELECT v.product_id, SUM(oi.order_quantity) FROM order_item oi "
                        + "JOIN orders o ON o.order_id = oi.order_id "
                        + "JOIN product_variant v ON v.product_variant_id = oi.product_variant_id "
                        + "WHERE v.product_id IN (:ids) AND o.ordered_at >= :from AND o.ordered_at <= :now "
                        + "AND oi.order_item_status_code <> 'CANCELED' GROUP BY v.product_id",
                new MapSqlParameterSource("ids", productIds).addValue("from", now.minusDays(POPULAR_DAYS)).addValue("now", now),
                rs -> { m.put(rs.getLong(1), rs.getLong(2)); });
        return m;
    }

    /** 목록 줄들을 화면 카드로 바꾼다. 대표 이미지·영상·후기 수를 한 번에 읽고, 색상·사이즈별 품절과 구매 가능 여부를 붙인다. */
    private List<Card> cards(List<Row> rows, Map<Long, List<VariantStock>> stocks, LocalDateTime now) {
        if (rows.isEmpty()) return List.of();
        List<Long> ids = rows.stream().map(Row::productId).toList();
        Map<Long, String> mainImage = new HashMap<>();
        jdbc.query("SELECT product_id, image_url FROM product_image WHERE product_id IN (:ids) AND image_sequence = 1",
                new MapSqlParameterSource("ids", ids), rs -> { mainImage.put(rs.getLong(1), rs.getString(2)); });
        Map<Long, String> video = new HashMap<>();   // 목록 카드의 영상(◆ 2026-12-21, 설계에 알릴 것 #81). 칸은 D311
        jdbc.query("SELECT product_id, product_video_url FROM product WHERE product_id IN (:ids) AND product_video_url <> ''",
                new MapSqlParameterSource("ids", ids), rs -> { video.put(rs.getLong(1), rs.getString(2)); });
        Map<Long, Integer> reviews = new HashMap<>();   // 목록의 '후기 (n)'(디자인 B 2026-12-21 ◆): 숨긴 후기는 세지 않음
        jdbc.query("SELECT product_id, COUNT(*) FROM product_review WHERE product_id IN (:ids) AND NOT is_review_hidden GROUP BY product_id",
                new MapSqlParameterSource("ids", ids), rs -> { reviews.put(rs.getLong(1), rs.getInt(2)); });
        Map<String, String> colorNames = codes.names("COLR"), sizeNames = codes.names("SIZE");
        return rows.stream().map(r -> {
            List<VariantStock> vs = stocks.getOrDefault(r.productId(), List.of());
            List<CodeName> colors = vs.stream().map(VariantStock::color).distinct()
                    .map(c -> new CodeName(c, colorNames.get(c))).toList();
            boolean soldOut = vs.stream().noneMatch(v -> v.sellable() > 0 && !v.saleStopped());   // D295
            List<SizeState> sizes = vs.stream().map(VariantStock::size).distinct()
                    .map(z -> new SizeState(z, sizeNames.getOrDefault(z, z),
                            vs.stream().noneMatch(v -> z.equals(v.size()) && v.sellable() > 0 && !v.saleStopped()))).toList();
            return new Card(r.productId(), r.name(), r.englishName(), r.status(), r.price(), mainImage.get(r.productId()),
                    colors, soldOut, purchasable(r.status(), r.startAt(), r.endAt(), r.price(), now), sizes,
                    reviews.getOrDefault(r.productId(), 0), video.get(r.productId()));
        }).toList();
    }

    /** 구매 가능 = ON_SALE이고 시작 ≤ 지금이고 종료가 비었거나 이후(D65). 가격 줄이 있어야 값을 매길 수 있다 */
    static boolean purchasable(String status, LocalDateTime start, LocalDateTime end, Price price, LocalDateTime now) {
        return "ON_SALE".equals(status) && start != null && !start.isAfter(now)
                && (end == null || end.isAfter(now)) && price != null;
    }

    // ───────────── 상세 ─────────────

    /**
     * 상품 상세. 준비중(READY)과 판매 시작 전 상품은 보이지 않는다(D7).
     * 판매종료(END)는 목록에서만 빠지므로(D7) 상세는 보이되 구매 불가.
     */
    public Detail detail(long productId) {
        LocalDateTime now = LocalDateTime.now();
        Map<String, Object> p = jdbc.queryForList("SELECT * FROM product WHERE product_id = :id",
                Map.of("id", productId)).stream().findFirst()
                .orElseThrow(() -> ApiException.notFound("PRODUCT_NOT_FOUND", "상품을 찾을 수 없습니다"));
        String status = (String) p.get("sale_status_code");
        LocalDateTime start = (LocalDateTime) p.get("sale_start_at");
        LocalDateTime end = (LocalDateTime) p.get("sale_end_at");
        if (status.equals("READY") || start == null || start.isAfter(now))
            throw ApiException.notFound("PRODUCT_NOT_FOUND", "상품을 찾을 수 없습니다");

        Price price = currentPrice(productId, now);
        Map<String, String> colorN = codes.names("COLR"), sizeN = codes.names("SIZE");

        List<VariantStock> vs = variantStocks(List.of(productId)).getOrDefault(productId, List.of());
        List<String> sizeOrder = new ArrayList<>(sizeN.keySet());
        List<Variant> variants = vs.stream()
                .sorted(Comparator.comparing(VariantStock::color).thenComparingInt(v -> sizeOrder.indexOf(v.size())))
                .map(v -> new Variant(v.variantId(), cn(v.color(), colorN), cn(v.size(), sizeN), v.sellable() <= 0, v.saleStopped())).toList();
        // 상품 품절 = 팔 수 있는 개수가 있고 판매중지가 아닌 단품이 하나도 없음(조건 274, D295)
        boolean soldOut = vs.stream().noneMatch(v -> v.sellable() > 0 && !v.saleStopped());

        List<Image> images = jdbc.query("SELECT image_sequence, image_url, color_code FROM product_image "
                        + "WHERE product_id = :id ORDER BY image_sequence", Map.of("id", productId),
                (rs, i) -> new Image(rs.getInt(1), rs.getString(2), rs.getString(3)));

        Map<String, String> partN = codes.names("MSR_PART");
        List<Measurement> measurements = jdbc.query("SELECT size_code, measurement_part_code, measurement_length "
                        + "FROM product_measurement WHERE product_id = :id", Map.of("id", productId),
                (rs, i) -> new Measurement(cn(rs.getString(1), sizeN), cn(rs.getString(2), partN), rs.getBigDecimal(3)));
        List<String> partOrder = new ArrayList<>(partN.keySet());
        measurements = measurements.stream().sorted(Comparator
                .comparingInt((Measurement m) -> sizeOrder.indexOf(m.size().code()))
                .thenComparingInt(m -> partOrder.indexOf(m.part().code()))).toList();

        Map<String, String> matN = codes.names("MATR_PART"), fibN = codes.names("FIBR");
        List<String> matOrder = new ArrayList<>(matN.keySet());
        List<Material> materials = jdbc.query("SELECT material_part_code, fiber_code, material_rate FROM product_material "
                                + "WHERE product_id = :id ORDER BY material_rate DESC", Map.of("id", productId),
                        (rs, i) -> new Material(cn(rs.getString(1), matN), cn(rs.getString(2), fibN), rs.getInt(3)))
                .stream().sorted(Comparator.comparingInt(m -> matOrder.indexOf(m.part().code()))).toList();

        return new Detail(productId, (String) p.get("product_code"), (String) p.get("product_name"),
                (String) p.get("product_english_name"), (String) p.get("product_description"), (String) p.get("product_video_url"),
                cn((String) p.get("season_code"), codes.names("SEASON")), status, start, end,
                path((Long) p.get("representative_display_group_id")), price, soldOut,
                purchasable(status, start, end, price, now), (Integer) p.get("max_purchase_quantity"),
                images, variants, measurements, materials, notice(productId, p), stylingWith(productId, now));
    }

    /** 지금 적용 중인 가격 줄로 가격을 계산해 돌려준다. 없으면 null. */
    private Price currentPrice(long productId, LocalDateTime now) {
        return jdbc.query("SELECT normal_price, discount_method_code, discount_rate, discount_price "
                        + "FROM product_price_history WHERE product_id = :id AND price_start_at <= :now "
                        + "AND (price_end_at IS NULL OR price_end_at > :now)",
                new MapSqlParameterSource("id", productId).addValue("now", now),
                (rs, i) -> Pricing.of(rs.getInt(1), rs.getString(2), (Integer) rs.getObject(3), (Integer) rs.getObject(4)))
                .stream().findFirst().orElse(null);
    }

    /** 상세 경로 = 대표 카테고리에서 맨 위까지(D55). 예: OUTER > JACKET */
    private List<PathItem> path(Long representativeGroupId) {
        if (representativeGroupId == null) return List.of();
        Map<Long, Group> byId = allGroups().stream().collect(Collectors.toMap(Group::id, g -> g));
        LinkedList<PathItem> out = new LinkedList<>();
        for (Group g = byId.get(representativeGroupId); g != null; g = g.parentId() == null ? null : byId.get(g.parentId()))
            out.addFirst(new PathItem(g.id(), g.name()));
        return out;
    }

    /** 상품정보고시 = 상품 칸 + 품목별 항목(product_notice) + 공통고시(common_notice, 항상 1번) */
    private Notice notice(long productId, Map<String, Object> p) {
        Map<String, String> itemN = codes.names("NOTICE_ITEM");
        List<String> itemOrder = new ArrayList<>(itemN.keySet());
        List<NoticeItem> items = jdbc.query("SELECT notice_item_code, notice_content FROM product_notice WHERE product_id = :id",
                        Map.of("id", productId), (rs, i) -> new NoticeItem(cn(rs.getString(1), itemN), rs.getString(2)))
                .stream().sorted(Comparator.comparingInt(n -> itemOrder.indexOf(n.item().code()))).toList();
        Map<String, Object> c = jdbc.queryForList("SELECT * FROM common_notice WHERE common_notice_id = 1", Map.of())
                .stream().findFirst().orElse(Map.of());
        return new Notice(cn((String) p.get("notice_type_code"), codes.names("NOTICE_TYPE")),
                (String) p.get("manufacture_company_name"), (String) p.get("importer_name"),
                cn((String) p.get("manufacture_country_code"), codes.names("COUNTRY")),
                (String) p.get("manufacture_year_month"), (String) p.get("washing_method_content"), items,
                (String) c.get("quality_warranty_standard_content"), (String) c.get("as_manager_name"),
                (String) c.get("as_phone_number"));
    }

    /**
     * 함께 스타일링(product_link, D259, PRD-12, ★6 사용자 결정으로 5-2에 넣음).
     * 연결순번 순. 이어진 상품이 READY·END면 숨김, 모두 품절이면 Sold Out(조건 247).
     * 목록과 같은 기준을 써서 판매 기간 밖이거나 지금 가격이 없는 상품도 숨김.
     */
    private List<Card> stylingWith(long productId, LocalDateTime now) {
        String sql = "SELECT p.product_id, p.product_name, p.product_english_name, p.sale_status_code, p.sale_start_at, "
                + "p.sale_end_at, 0, pl.link_sequence, "
                + "pp.normal_price, pp.discount_method_code, pp.discount_rate, pp.discount_price "
                + "FROM product_link pl JOIN product p ON p.product_id = pl.linked_product_id "
                + "JOIN product_price_history pp ON pp.product_id = p.product_id "
                + "  AND pp.price_start_at <= :now AND (pp.price_end_at IS NULL OR pp.price_end_at > :now) "
                + "WHERE pl.product_id = :id AND pl.product_link_type_code = 'STYLING' " + VISIBLE
                + "ORDER BY pl.link_sequence, p.product_id";
        List<Row> rows = jdbc.query(sql, new MapSqlParameterSource("id", productId).addValue("now", now), (rs, i) -> new Row(
                rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), ts(rs.getTimestamp(5)),
                ts(rs.getTimestamp(6)), rs.getLong(7), rs.getInt(8),
                Pricing.of(rs.getInt(9), rs.getString(10), (Integer) rs.getObject(11), (Integer) rs.getObject(12))));
        return cards(rows, variantStocks(rows.stream().map(Row::productId).toList()), now);
    }

    /** 코드와 이름 표로 CodeName을 만든다. 코드가 null이면 null. */
    private static CodeName cn(String code, Map<String, String> names) {
        return code == null ? null : new CodeName(code, names.get(code));
    }

    /** DB 시각(Timestamp)을 LocalDateTime으로 바꾼다. null이면 null. */
    private static LocalDateTime ts(Timestamp t) {
        return t == null ? null : t.toLocalDateTime();
    }
}
