package com.shoppingmall.product.service;

import java.time.LocalDateTime;
import java.util.*;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

import com.shoppingmall.common.code.CodeService;
import com.shoppingmall.product.service.Pricing.Price;

import lombok.RequiredArgsConstructor;

/**
 * 장바구니·주문이 쓰는 단품 정보: 지금 가격, 팔 수 있는 개수, 구매 가능 여부.
 * 상품 화면(ProductQueryService)과 같은 규칙(D65, D252, 5-2 ★4·★5)을 쓴다.
 */
@Service
@RequiredArgsConstructor
public class VariantLookup {

    private final NamedParameterJdbcTemplate jdbc;
    private final CodeService codes;

    /** 단품 하나의 정보: 상품·색상·사이즈, 팔 수 있는 개수, 판매상태, 최대 구매 수량, 지금 가격, 구매 가능 여부, 대표 이미지, 단품 판매중지 여부. */
    public record VariantInfo(long productVariantId, long productId, String productName, String productVariantCode,
                              String colorCode, String colorName, String sizeCode, String sizeName, int sellable,
                              String saleStatusCode, Integer maxPurchaseQuantity, Price price, boolean purchasable,
                              String imageUrl, boolean saleStopped) {

        /** 살 수 없는 이유(조건 8: 품절·판매종료·일시중지·판매 시작 전·단품 판매중지). 살 수 있으면 null */
        public String unavailableReason() {
            if (!purchasable) return "NOT_ON_SALE";
            if (saleStopped) return "VARIANT_SALE_STOPPED";   // 조건 274(D293)
            if (sellable <= 0) return "SOLD_OUT";
            return null;
        }
    }

    /** 단품 ID들로 지금 시각 기준 단품 정보를 한 번에 읽어 단품 ID → 정보 표로 돌려준다. */
    public Map<Long, VariantInfo> find(Collection<Long> variantIds, LocalDateTime now) {
        if (variantIds.isEmpty()) return Map.of();
        Map<String, String> colorN = codes.names("COLR"), sizeN = codes.names("SIZE");
        Map<Long, VariantInfo> out = new LinkedHashMap<>();
        jdbc.query("SELECT v.product_variant_id, p.product_id, p.product_name, v.product_variant_code, v.color_code, "
                        + "v.size_code, v.stock_quantity - v.reserved_quantity - v.held_quantity, p.sale_status_code, "
                        + "p.max_purchase_quantity, p.sale_start_at, p.sale_end_at, "
                        + "pp.normal_price, pp.discount_method_code, pp.discount_rate, pp.discount_price, img.image_url, v.is_variant_sale_stopped "
                        + "FROM product_variant v JOIN product p ON p.product_id = v.product_id "
                        + "LEFT JOIN product_price_history pp ON pp.product_id = p.product_id "
                        + "  AND pp.price_start_at <= :now AND (pp.price_end_at IS NULL OR pp.price_end_at > :now) "
                        + "LEFT JOIN product_image img ON img.product_id = p.product_id AND img.image_sequence = 1 "
                        + "WHERE v.product_variant_id IN (:ids)",
                new MapSqlParameterSource("ids", variantIds).addValue("now", now), rs -> {
                    Integer normal = (Integer) rs.getObject(12);
                    Price price = normal == null ? null
                            : Pricing.of(normal, rs.getString(13), (Integer) rs.getObject(14), (Integer) rs.getObject(15));
                    LocalDateTime start = rs.getObject(10, LocalDateTime.class), end = rs.getObject(11, LocalDateTime.class);
                    boolean ok = ProductQueryService.purchasable(rs.getString(8), start, end, price, now);
                    long id = rs.getLong(1);
                    out.put(id, new VariantInfo(id, rs.getLong(2), rs.getString(3), rs.getString(4), rs.getString(5),
                            colorN.get(rs.getString(5)), rs.getString(6), sizeN.get(rs.getString(6)), rs.getInt(7),
                            rs.getString(8), (Integer) rs.getObject(9), price, ok, rs.getString(16), rs.getBoolean(17)));
                });
        return out;
    }

    /**
     * 회원이 이 상품을 이미 산 수량(최대 구매 수량 누적, D60). 취소·반품은 빼고, 이어붙인 비회원 주문도 넣는다(조건 222).
     */
    public Map<Long, Integer> memberBought(long memberId, Collection<Long> productIds) {
        if (productIds.isEmpty()) return Map.of();
        Map<Long, Integer> m = new HashMap<>();
        jdbc.query("SELECT v.product_id, SUM(oi.order_quantity) FROM order_item oi "
                        + "JOIN orders o ON o.order_id = oi.order_id "
                        + "JOIN product_variant v ON v.product_variant_id = oi.product_variant_id "
                        + "WHERE o.member_id = :m AND v.product_id IN (:ids) "
                        + "AND oi.order_item_status_code NOT IN ('CANCELED','RETURNED') GROUP BY v.product_id",
                new MapSqlParameterSource("m", memberId).addValue("ids", productIds),
                rs -> { m.put(rs.getLong(1), rs.getInt(2)); });
        return m;
    }
}
