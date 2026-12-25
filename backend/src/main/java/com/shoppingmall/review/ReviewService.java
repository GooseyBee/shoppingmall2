package com.shoppingmall.review;

import java.time.LocalDateTime;
import java.util.*;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.member.service.Rules;

import lombok.RequiredArgsConstructor;

/**
 * 상품 후기(리뷰 영역은 설계 보류 → 구현창이 정함 ◆, 대조표 5-23).
 * 구매확정한 주문상품마다 1개, 회원만. 상품 화면에는 숨기지 않은 것만, 쓴 사람은 아이디 앞 3자만 보임.
 */
@Service
@RequiredArgsConstructor
public class ReviewService {

    public static final int PAGE_SIZE = 20;
    static final int MIN_LEN = 10, MAX_LEN = 2000;

    private final JdbcTemplate jdbc;

    /** 후기 쓰기·고치기 입력: 별점(1~5)과 내용 */
    public record Write(Integer rating, String content) {
    }

    /** 후기 입력 검사: 별점 1~5, 내용 10~2000자. 다듬은 내용을 돌려줌 */
    private static String checkContent(Write w) {
        Rules.check(w != null && w.rating() != null && w.rating() >= 1 && w.rating() <= 5, "INVALID_RATING", "별점은 1~5 중에서 골라 주세요");
        String c = Rules.trimToNull(w.content());
        int n = c == null ? 0 : c.codePointCount(0, c.length());
        Rules.check(n >= MIN_LEN && n <= MAX_LEN, "INVALID_REVIEW_CONTENT", "후기는 " + MIN_LEN + "~" + MAX_LEN + "자로 써 주세요");
        return c;
    }

    /** 내 주문상품에 후기 쓰기: 구매확정한 것만, 하나만 */
    @Transactional
    public long write(long memberId, long orderId, long orderItemId, Write w) {
        String content = checkContent(w);
        var l = jdbc.queryForList("SELECT oi.order_item_status_code, o.member_id, v.product_id FROM order_item oi JOIN orders o ON o.order_id = oi.order_id "
                + "JOIN product_variant v ON v.product_variant_id = oi.product_variant_id WHERE oi.order_item_id = ? AND oi.order_id = ?", orderItemId, orderId);
        if (l.isEmpty() || !(l.get(0).get("member_id") instanceof Number owner) || owner.longValue() != memberId)
            throw ApiException.notFound("ORDER_ITEM_NOT_FOUND", "주문상품을 찾을 수 없습니다");
        if (!"CONFIRMED".equals(l.get(0).get("order_item_status_code")))
            throw ApiException.conflict("NOT_REVIEWABLE", "구매확정한 상품에만 후기를 쓸 수 있습니다");
        LocalDateTime now = LocalDateTime.now().withNano(0);
        try {
            jdbc.update("INSERT INTO product_review (order_item_id, product_id, member_id, review_rating, review_content, review_written_at, created_at, updated_at) "
                    + "VALUES (?,?,?,?,?,?,?,?)", orderItemId, l.get(0).get("product_id"), memberId, w.rating(), content, now, now, now);
        } catch (DuplicateKeyException e) {
            throw ApiException.conflict("ALREADY_REVIEWED", "이미 후기를 쓴 상품입니다");
        }
        return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    /** 내가 쓴 후기 줄을 잠그고 돌려줌. 없으면 REVIEW_NOT_FOUND 오류 */
    private Map<String, Object> mine(long memberId, long reviewId) {
        var l = jdbc.queryForList("SELECT * FROM product_review WHERE product_review_id = ? AND member_id = ? FOR UPDATE", reviewId, memberId);
        if (l.isEmpty()) throw ApiException.notFound("REVIEW_NOT_FOUND", "후기를 찾을 수 없습니다");
        return l.get(0);
    }

    /** 고치기. 관리자가 숨긴 후기도 고칠 수 있고 숨김은 그대로(◆) */
    @Transactional
    public void edit(long memberId, long reviewId, Write w) {
        String content = checkContent(w);
        mine(memberId, reviewId);
        LocalDateTime now = LocalDateTime.now().withNano(0);
        jdbc.update("UPDATE product_review SET review_rating = ?, review_content = ?, review_edited_at = ?, updated_at = ? WHERE product_review_id = ?",
                w.rating(), content, now, now, reviewId);
    }

    /** 지우기: 쓴 사람이 지우면 줄을 지움(◆). 지운 뒤 다시 쓸 수 있음 */
    @Transactional
    public void delete(long memberId, long reviewId) {
        mine(memberId, reviewId);
        jdbc.update("DELETE FROM product_review WHERE product_review_id = ?", reviewId);
    }

    /** 내 주문의 후기(주문 상세에서 '후기 쓰기·고치기') */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> forOrder(long memberId, long orderId) {
        return jdbc.queryForList("SELECT r.product_review_id AS reviewId, r.order_item_id AS orderItemId, r.review_rating AS rating, r.review_content AS content, "
                + "r.review_written_at AS writtenAt, r.is_review_hidden AS hidden FROM product_review r JOIN order_item oi ON oi.order_item_id = r.order_item_id "
                + "WHERE oi.order_id = ? AND r.member_id = ? ORDER BY r.order_item_id", orderId, memberId);
    }

    /** 상품 화면: 숨기지 않은 후기, 최근 것부터, 평균 별점·수 */
    @Transactional(readOnly = true)
    public Map<String, Object> forProduct(long productId, int page) {
        int p = Math.max(1, page);
        var sum = jdbc.queryForMap("SELECT COUNT(*) AS n, ROUND(AVG(review_rating), 1) AS avg FROM product_review WHERE product_id = ? AND NOT is_review_hidden", productId);
        var rows = jdbc.queryForList("SELECT r.product_review_id AS reviewId, r.review_rating AS rating, r.review_content AS content, r.review_written_at AS writtenAt, "
                + "r.review_edited_at AS editedAt, oi.color_name AS colorName, oi.size_name AS sizeName, "
                + "(SELECT ml.login_identifier FROM member_login ml WHERE ml.member_id = r.member_id AND ml.login_method_code = 'ID' LIMIT 1) AS loginId "
                + "FROM product_review r JOIN order_item oi ON oi.order_item_id = r.order_item_id WHERE r.product_id = ? AND NOT r.is_review_hidden "
                + "ORDER BY r.review_written_at DESC, r.product_review_id DESC LIMIT ? OFFSET ?", productId, PAGE_SIZE, (p - 1) * PAGE_SIZE);
        for (var r : rows) r.put("writer", mask((String) r.remove("loginId")));
        var m = new LinkedHashMap<String, Object>();
        m.put("count", sum.get("n"));
        m.put("average", sum.get("avg"));
        m.put("total", sum.get("n"));
        m.put("page", p);
        m.put("pageSize", PAGE_SIZE);
        m.put("rows", rows);
        return m;
    }

    /** 아이디 앞 3자 + ***. 아이디가 없으면(소셜만) '회원'(◆) */
    static String mask(String id) {
        if (id == null || id.isBlank()) return "회원";
        return id.substring(0, Math.min(3, id.length())) + "***";
    }

    // ───────── 관리자(상담 메뉴) ─────────

    /** 관리자 후기 목록: view가 HIDDEN이면 숨긴 것, LOW면 별점 2 이하인 보이는 것. 상품으로도 거르고 최근 것부터 한 쪽씩 돌려줌 */
    @Transactional(readOnly = true)
    public Map<String, Object> adminList(String view, Long productId, int page) {
        int p = Math.max(1, page);
        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        if ("HIDDEN".equals(view)) where.append(" AND r.is_review_hidden");
        else if ("LOW".equals(view)) where.append(" AND r.review_rating <= 2 AND NOT r.is_review_hidden");
        else Rules.check(view == null || view.isBlank(), "INVALID_VIEW", "보기 조건을 확인해 주세요");
        if (productId != null) {
            where.append(" AND r.product_id = ?");
            args.add(productId);
        }
        Integer total = jdbc.queryForObject("SELECT COUNT(*) FROM product_review r" + where, Integer.class, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(PAGE_SIZE);
        pageArgs.add((p - 1) * PAGE_SIZE);
        var rows = jdbc.queryForList("SELECT r.product_review_id, r.product_id, pr.product_name, oi.color_name, oi.size_name, o.order_id, o.order_number, r.member_id, "
                + "r.review_rating, r.review_content, r.review_written_at, r.review_edited_at, r.is_review_hidden, r.review_hidden_reason_content "
                + "FROM product_review r JOIN product pr ON pr.product_id = r.product_id JOIN order_item oi ON oi.order_item_id = r.order_item_id "
                + "JOIN orders o ON o.order_id = oi.order_id" + where + " ORDER BY r.review_written_at DESC, r.product_review_id DESC LIMIT ? OFFSET ?", pageArgs.toArray());
        var m = new LinkedHashMap<String, Object>();
        m.put("total", total);
        m.put("page", p);
        m.put("pageSize", PAGE_SIZE);
        m.put("rows", rows);
        return m;
    }

    /** 숨기기(사유 필수)·다시 보이기. 회원 글은 고치지 않음(◆) */
    @Transactional
    public long hide(long reviewId, boolean hidden, String reason, long workerId) {
        String why = Rules.trimToNull(reason);
        Rules.check(!hidden || why != null, "REASON_REQUIRED", "숨기는 사유를 적어 주세요");
        Rules.check(why == null || why.length() <= 500, "REASON_TOO_LONG", "사유는 500자까지 쓸 수 있습니다");
        var l = jdbc.queryForList("SELECT member_id FROM product_review WHERE product_review_id = ? FOR UPDATE", reviewId);
        if (l.isEmpty()) throw ApiException.notFound("REVIEW_NOT_FOUND", "후기를 찾을 수 없습니다");
        jdbc.update("UPDATE product_review SET is_review_hidden = ?, review_hidden_reason_content = ?, updated_at = NOW(), updated_by = ? WHERE product_review_id = ?",
                hidden, hidden ? why : null, workerId, reviewId);
        return ((Number) l.get(0).get("member_id")).longValue();
    }
}
