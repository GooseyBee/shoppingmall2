package com.shoppingmall.member.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.product.service.ProductQueryService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 고객 활동(D5·D17·D24, PRD-09·10): 좋아요(회원마다 상품당 1번, 다시 누르면 취소), 위시리스트(상품 단위), 재입고 알림(품절 단품, 회원만).
 * 재입고 알림을 실제로 보내는 일은 알림 영역(NTF, D302~). 여기서는 입고로 팔 수 있게 되면 알림일시를 적고 로그로 남김 ◆
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ActivityService {

    private final JdbcTemplate jdbc;
    private final ProductQueryService products;

    /** 상품 상세의 내 상태: 좋아요 눌렀는지, 좋아요 수, 위시리스트에 담았는지, 재입고 알림을 기다리는 단품 번호들 */
    public record ProductState(boolean liked, long likeCount, boolean wished, List<Long> waitingVariantIds) {
    }

    /** 상품 상세에서 쓰는 내 상태. 비회원이면 memberId null: 숫자만 */
    @Transactional(readOnly = true)
    public ProductState state(Long memberId, long productId) {
        long count = jdbc.queryForObject("SELECT COUNT(*) FROM product_like WHERE product_id = ?", Long.class, productId);
        if (memberId == null) return new ProductState(false, count, false, List.of());
        boolean liked = exists("SELECT COUNT(*) FROM product_like WHERE member_id = ? AND product_id = ?", memberId, productId);
        boolean wished = exists("SELECT COUNT(*) FROM wishlist WHERE member_id = ? AND product_id = ?", memberId, productId);
        List<Long> waiting = jdbc.queryForList("SELECT a.product_variant_id FROM restock_alert a JOIN product_variant v ON v.product_variant_id = a.product_variant_id "
                + "WHERE a.member_id = ? AND v.product_id = ? AND a.notified_at IS NULL AND a.canceled_at IS NULL", Long.class, memberId, productId);
        return new ProductState(liked, count, wished, waiting);
    }

    /** 좋아요 누르기: 이미 눌렀으면 취소(D5) */
    @Transactional
    public ProductState toggleLike(long memberId, long productId) {
        visible(productId);
        if (jdbc.update("DELETE FROM product_like WHERE member_id = ? AND product_id = ?", memberId, productId) == 0)
            jdbc.update("INSERT INTO product_like (member_id, product_id) VALUES (?,?)", memberId, productId);
        return state(memberId, productId);
    }

    /** 위시리스트 담기(on=true)·빼기(on=false). 이미 담겨 있으면 그대로 두고, 바뀐 내 상태를 돌려준다 */
    @Transactional
    public ProductState wish(long memberId, long productId, boolean on) {
        if (on) {
            visible(productId);
            jdbc.update("INSERT IGNORE INTO wishlist (member_id, product_id) VALUES (?,?)", memberId, productId);
        } else jdbc.update("DELETE FROM wishlist WHERE member_id = ? AND product_id = ?", memberId, productId);
        return state(memberId, productId);
    }

    /** 위시리스트: 담은 순서 거꾸로. 보이지 않게 된 상품(판매 전 등)은 이름만 ◆ */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> wishlist(long memberId) {
        return jdbc.queryForList("SELECT w.product_id, p.product_name, w.created_at FROM wishlist w JOIN product p ON p.product_id = w.product_id "
                + "WHERE w.member_id = ? ORDER BY w.created_at DESC, w.product_id DESC", memberId).stream().map(r -> {
            var m = new java.util.LinkedHashMap<String, Object>(r);
            try {
                var d = products.detail(((Number) r.get("product_id")).longValue());
                m.put("price", d.price());
                m.put("imageUrl", d.images().isEmpty() ? null : d.images().get(0).imageUrl());
                m.put("soldOut", d.soldOut());
                m.put("purchasable", d.purchasable());
                m.put("saleStatusCode", d.saleStatusCode());
            } catch (ApiException e) {
                m.put("hidden", true);
            }
            return (Map<String, Object>) m;
        }).toList();
    }

    /** 재입고 알림 신청: 품절(팔 수 있는 개수 0)이고 판매중지가 아닌 단품만 ◆, 같은 단품에 기다리는 신청은 하나(uk_restock_alert_waiting) */
    @Transactional
    public ProductState requestRestock(long memberId, long variantId) {
        var v = jdbc.queryForList("SELECT v.product_id, v.stock_quantity - v.reserved_quantity - v.held_quantity AS sellable, v.is_variant_sale_stopped, p.sale_status_code "
                + "FROM product_variant v JOIN product p ON p.product_id = v.product_id WHERE v.product_variant_id = ?", variantId).stream().findFirst()
                .orElseThrow(() -> ApiException.notFound("VARIANT_NOT_FOUND", "옵션을 찾을 수 없습니다"));
        long productId = ((Number) v.get("product_id")).longValue();
        visible(productId);
        if (Boolean.TRUE.equals(v.get("is_variant_sale_stopped")) || "END".equals(v.get("sale_status_code")))
            throw ApiException.conflict("NOT_RESTOCKING", "판매를 멈춘 옵션이라 재입고 알림을 받을 수 없습니다");
        if (((Number) v.get("sellable")).intValue() > 0) throw ApiException.conflict("IN_STOCK", "지금 살 수 있는 옵션입니다");
        if (!exists("SELECT COUNT(*) FROM restock_alert WHERE member_id = ? AND product_variant_id = ? AND notified_at IS NULL AND canceled_at IS NULL", memberId, variantId))
            jdbc.update("INSERT INTO restock_alert (member_id, product_variant_id, requested_at) VALUES (?,?,?)",
                    memberId, variantId, LocalDateTime.now().withNano(0));
        return state(memberId, productId);
    }

    /** 재입고 알림 신청 취소: 내 신청이고 아직 알림 전·취소 전이면 취소일시를 적는다. 없으면 404 */
    @Transactional
    public void cancelRestock(long memberId, long alertId) {
        int n = jdbc.update("UPDATE restock_alert SET canceled_at = ?, updated_at = NOW() WHERE restock_alert_id = ? AND member_id = ? "
                + "AND notified_at IS NULL AND canceled_at IS NULL", LocalDateTime.now().withNano(0), alertId, memberId);
        if (n == 0) throw ApiException.notFound("ALERT_NOT_FOUND", "기다리는 재입고 알림이 없습니다");
    }

    /** 내 재입고 알림 목록(취소한 것 빼고 최근 50개): 상품·색상·사이즈 이름, 신청·알림 일시, 지금 팔 수 있는 개수 */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> restockAlerts(long memberId) {
        return jdbc.queryForList("SELECT a.restock_alert_id, a.product_variant_id, v.product_id, p.product_name, cc.code_name AS color_name, sc.code_name AS size_name, "
                + "a.requested_at, a.notified_at, v.stock_quantity - v.reserved_quantity - v.held_quantity AS sellable FROM restock_alert a "
                + "JOIN product_variant v ON v.product_variant_id = a.product_variant_id JOIN product p ON p.product_id = v.product_id "
                + "LEFT JOIN code cc ON cc.code_group_code = 'COLR' AND cc.code = v.color_code "
                + "LEFT JOIN code sc ON sc.code_group_code = 'SIZE' AND sc.code = v.size_code "
                + "WHERE a.member_id = ? AND a.canceled_at IS NULL ORDER BY a.notified_at IS NULL DESC, a.requested_at DESC LIMIT 50", memberId);
    }

    /**
     * 재고가 늘어 팔 수 있게 된 단품의 기다리는 신청에 알림일시를 적음(재고 화면 입고·반품 합격 뒤 부름).
     * 보내기는 알림 영역(NTF)이 맡을 때까지 로그만 ◆. 반환: 알린 수
     */
    @Transactional
    public int notifyRestocked(long variantId) {
        Integer sellable = jdbc.queryForObject("SELECT stock_quantity - reserved_quantity - held_quantity FROM product_variant WHERE product_variant_id = ?", Integer.class, variantId);
        if (sellable == null || sellable <= 0) return 0;
        int n = jdbc.update("UPDATE restock_alert SET notified_at = ?, updated_at = NOW() WHERE product_variant_id = ? AND notified_at IS NULL AND canceled_at IS NULL",
                LocalDateTime.now().withNano(0), variantId);
        if (n > 0) log.info("재입고 알림 {}건(단품 {}): 보내기는 알림 영역에서", n, variantId);
        return n;
    }

    /** 고객에게 보이는 상품인지 확인한다. 판매 전이거나 없는 상품이면 404 */
    private void visible(long productId) {
        products.detail(productId);   // 판매 전·없는 상품이면 404
    }

    /** COUNT(*) 질의 결과가 1 이상이면 true */
    private boolean exists(String sql, Object... args) {
        Long n = jdbc.queryForObject(sql, Long.class, args);
        return n != null && n > 0;
    }
}
