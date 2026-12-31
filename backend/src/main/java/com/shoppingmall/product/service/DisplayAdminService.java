package com.shoppingmall.product.service;

import java.time.LocalDateTime;
import java.util.*;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shoppingmall.common.code.CodeService;
import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.member.service.Rules;

import lombok.RequiredArgsConstructor;

/**
 * 관리자 전시(5-10, PRD-05·12): 카테고리·기획전, 진열 상품과 순서, 대표 카테고리, 함께 스타일링.
 * 규칙은 docs/implementation/checks/설계_구현_대조_5-10_전시.md.
 * - 카테고리는 3단계까지, 상위는 카테고리만. 기획전은 맨 위 한 단계(5-10 ★3)
 * - 유형은 만든 뒤 못 바꿈, 상위는 3단계 안에서 바꿈(★4)
 * - 진열은 어느 단계 카테고리든(★5). 대표 카테고리인 진열은 빼지 못함(★2)
 */
@Service
@RequiredArgsConstructor
@Transactional
public class DisplayAdminService {

    static final int MAX_DEPTH = 3;
    static final int NAME_MAX = 100;

    private final JdbcTemplate jdbc;
    private final CodeService codes;

    /** 진열 묶음(카테고리·기획전) 만들기·고치기 입력: 이름·유형·상위 묶음·노출 시작/종료 일시 */
    public record GroupInput(String displayGroupName, String displayTypeCode, Long parentDisplayGroupId,
                             LocalDateTime displayStartAt, LocalDateTime displayEndAt) {
    }

    /** 함께 스타일링 한 줄 입력: 연결할 상품 번호와 연결 종류(비우면 STYLING) */
    public record LinkInput(Long linkedProductId, String productLinkTypeCode) {
    }

    // ───────── 진열 묶음 ─────────

    /** 묶음 전체(메뉴 순서) + 진열 상품 수 */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> groups() {
        return jdbc.queryForList("SELECT g.display_group_id, g.display_group_name, g.display_type_code, g.parent_display_group_id, "
                + "g.display_start_at, g.display_end_at, g.sort_sequence, "
                + "(SELECT COUNT(*) FROM display_product dp WHERE dp.display_group_id = g.display_group_id) AS product_count "
                + "FROM display_group g ORDER BY g.sort_sequence, g.display_group_id");
    }

    /** 진열 묶음 만들기: 이름·유형·놓을 자리·노출 기간을 검사하고 같은 상위의 맨 뒤 순서로 저장. 새 묶음 번호를 돌려줌 */
    public long createGroup(GroupInput in, long workerId) {
        String name = name(in.displayGroupName());
        String type = Rules.trimToNull(in.displayTypeCode());
        Rules.check(type != null, "INVALID_CODE", "카테고리인지 기획전인지 골라 주세요");
        codes.require("DISP_TP", type, "진열유형");
        Long parent = in.parentDisplayGroupId();
        checkPlace(null, type, parent);
        checkPeriod(type, in.displayStartAt(), in.displayEndAt());
        Integer seq = jdbc.queryForObject("SELECT COALESCE(MAX(sort_sequence), 0) + 1 FROM display_group WHERE parent_display_group_id <=> ?",
                Integer.class, parent);
        jdbc.update("INSERT INTO display_group (display_group_name, display_type_code, parent_display_group_id, display_start_at, display_end_at, "
                        + "sort_sequence, created_by, updated_by) VALUES (?,?,?,?,?,?,?,?)",
                name, type, parent, in.displayStartAt(), in.displayEndAt(), seq, workerId, workerId);
        return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    /** 이름·상위·기간 고치기. 유형은 그대로(★4). 상위를 바꾸면 새 상위의 맨 뒤로 */
    public void updateGroup(long groupId, GroupInput in, long workerId) {
        var g = group(groupId);
        String type = (String) g.get("display_type_code");
        if (in.displayTypeCode() != null && !in.displayTypeCode().equals(type))
            throw ApiException.badRequest("TYPE_NOT_CHANGEABLE", "카테고리와 기획전은 만든 뒤 바꿀 수 없습니다");
        String name = name(in.displayGroupName());
        Long parent = in.parentDisplayGroupId();
        checkPlace(groupId, type, parent);
        checkPeriod(type, in.displayStartAt(), in.displayEndAt());
        Long oldParent = (Long) g.get("parent_display_group_id");
        if (!Objects.equals(oldParent, parent)) {
            Integer seq = jdbc.queryForObject("SELECT COALESCE(MAX(sort_sequence), 0) + 1 FROM display_group WHERE parent_display_group_id <=> ?",
                    Integer.class, parent);
            jdbc.update("UPDATE display_group SET sort_sequence = ? WHERE display_group_id = ?", seq, groupId);
        }
        jdbc.update("UPDATE display_group SET display_group_name = ?, parent_display_group_id = ?, display_start_at = ?, display_end_at = ?, "
                + "updated_at = NOW(), updated_by = ? WHERE display_group_id = ?", name, parent, in.displayStartAt(), in.displayEndAt(), workerId, groupId);
    }

    /** 같은 상위 안에서 한 칸 위(-1)·아래(+1)로. 순번은 1부터 다시 매김(◆) */
    public void moveGroup(long groupId, int direction, long workerId) {
        Rules.check(direction == -1 || direction == 1, "INVALID_DIRECTION", "위나 아래로만 옮길 수 있습니다");
        var g = group(groupId);
        List<Long> ids = new ArrayList<>(jdbc.queryForList("SELECT display_group_id FROM display_group WHERE parent_display_group_id <=> ? "
                + "AND display_type_code = ? ORDER BY sort_sequence, display_group_id FOR UPDATE", Long.class, g.get("parent_display_group_id"), g.get("display_type_code")));
        int i = ids.indexOf(groupId);
        int j = i + direction;
        if (j < 0 || j >= ids.size()) return;
        Collections.swap(ids, i, j);
        for (int k = 0; k < ids.size(); k++)
            jdbc.update("UPDATE display_group SET sort_sequence = ?, updated_at = NOW(), updated_by = ? WHERE display_group_id = ?", k + 1, workerId, ids.get(k));
    }

    /** 하위 묶음·진열 상품·대표 카테고리로 쓰는 상품이 있으면 거절(D27·D48, FK RESTRICT) */
    public void deleteGroup(long groupId) {
        group(groupId);
        if (count("SELECT COUNT(*) FROM display_group WHERE parent_display_group_id = ?", groupId) > 0)
            throw ApiException.conflict("HAS_CHILDREN", "아래 카테고리가 있어 지울 수 없습니다. 아래 카테고리를 먼저 지우거나 옮겨 주세요");
        if (count("SELECT COUNT(*) FROM display_product WHERE display_group_id = ?", groupId) > 0)
            throw ApiException.conflict("HAS_PRODUCTS", "진열한 상품이 있어 지울 수 없습니다. 상품을 먼저 빼 주세요");
        if (count("SELECT COUNT(*) FROM product WHERE representative_display_group_id = ?", groupId) > 0)
            throw ApiException.conflict("IS_REPRESENTATIVE", "대표 카테고리로 쓰는 상품이 있어 지울 수 없습니다");
        jdbc.update("DELETE FROM display_group WHERE display_group_id = ?", groupId);
    }

    /**
     * 놓을 자리 검사: 기획전은 맨 위(상위 없음, 하위도 못 둠), 카테고리의 상위는 카테고리(★3).
     * 자기 아래로는 못 옮기고, 옮긴 뒤 자기 아래 단계까지 합쳐 3단계 안(★4, D34·D258)
     */
    private void checkPlace(Long selfId, String type, Long parent) {
        if (parent == null) return;
        if ("EXH".equals(type)) throw ApiException.badRequest("EXHIBITION_TOP_ONLY", "기획전은 맨 위에만 둡니다");
        var p = group(parent);
        Rules.check("CAT".equals(p.get("display_type_code")), "PARENT_NOT_CATEGORY", "상위는 카테고리만 고를 수 있습니다");
        int parentDepth = 0;
        for (Long id = parent; id != null; id = parentOf(id)) {
            if (id.equals(selfId)) throw ApiException.badRequest("CYCLE", "자기 자신이나 아래 카테고리 밑으로는 옮길 수 없습니다");
            parentDepth++;
        }
        int below = selfId == null ? 0 : height(selfId);
        if (parentDepth + 1 + below > MAX_DEPTH)
            throw ApiException.badRequest("TOO_DEEP", "카테고리는 " + MAX_DEPTH + "단계까지만 만들 수 있습니다");
    }

    /** 자기 아래로 몇 단계가 더 있나(없으면 0) */
    private int height(long groupId) {
        int h = 0;
        for (Long c : jdbc.queryForList("SELECT display_group_id FROM display_group WHERE parent_display_group_id = ?", Long.class, groupId))
            h = Math.max(h, 1 + height(c));
        return h;
    }

    /** 묶음의 상위 묶음 번호를 읽음(없으면 null) */
    private Long parentOf(long id) {
        var l = jdbc.queryForList("SELECT parent_display_group_id FROM display_group WHERE display_group_id = ?", id);
        return l.isEmpty() ? null : (Long) l.get(0).get("parent_display_group_id");
    }

    /** 노출 기간 검사: 카테고리는 기간을 두지 않고, 기획전은 종료가 시작보다 뒤여야 함 */
    private static void checkPeriod(String type, LocalDateTime start, LocalDateTime end) {
        if ("CAT".equals(type)) {
            Rules.check(start == null && end == null, "CATEGORY_NO_PERIOD", "카테고리에는 노출 기간을 두지 않습니다");
            return;
        }
        Rules.check(end == null || start == null || end.isAfter(start), "INVALID_PERIOD", "노출 종료는 시작보다 뒤여야 합니다");
    }

    /** 묶음 이름을 다듬고 비었거나 100자를 넘으면 막음 */
    private static String name(String s) {
        String n = Rules.trimToNull(s);
        Rules.check(n != null && n.length() <= NAME_MAX, "INVALID_NAME", "이름을 " + NAME_MAX + "자 안으로 적어 주세요");
        return n;
    }

    /** 진열 묶음 줄을 FOR UPDATE로 잠그고 돌려줌. 없으면 DISPLAY_GROUP_NOT_FOUND 오류 */
    private Map<String, Object> group(long id) {
        var l = jdbc.queryForList("SELECT * FROM display_group WHERE display_group_id = ? FOR UPDATE", id);
        if (l.isEmpty()) throw ApiException.notFound("DISPLAY_GROUP_NOT_FOUND", "진열 묶음을 찾을 수 없습니다");
        return l.get(0);
    }

    // ───────── 진열 상품 ─────────

    /** 묶음에 바로 진열한 상품(순서대로). 판매 상태와 상관없이 모두 보임 */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> groupProducts(long groupId) {
        group(groupId);
        return jdbc.queryForList("SELECT dp.product_id, dp.display_sequence, p.product_code, p.product_name, p.sale_status_code, "
                + "(SELECT image_url FROM product_image i WHERE i.product_id = p.product_id AND i.image_sequence = 1) AS image_url, "
                + "p.representative_display_group_id = dp.display_group_id AS is_representative "
                + "FROM display_product dp JOIN product p ON p.product_id = dp.product_id WHERE dp.display_group_id = ? "
                + "ORDER BY dp.display_sequence, dp.product_id", groupId);
    }

    /** 상품을 묶음 맨 뒤에 진열(D8, ★5 어느 단계든). 이미 있으면 그대로 */
    public void addProduct(long groupId, long productId, long workerId) {
        group(groupId);
        product(productId);
        if (count("SELECT COUNT(*) FROM display_product WHERE display_group_id = ? AND product_id = ?", groupId, productId) > 0) return;
        Integer seq = jdbc.queryForObject("SELECT COALESCE(MAX(display_sequence), 0) + 1 FROM display_product WHERE display_group_id = ?", Integer.class, groupId);
        jdbc.update("INSERT INTO display_product (display_group_id, product_id, display_sequence, created_by, updated_by) VALUES (?,?,?,?,?)",
                groupId, productId, seq, workerId, workerId);
    }

    /** 진열에서 뺌. 그 상품의 대표 카테고리면 거절(★2) */
    public void removeProduct(long groupId, long productId) {
        if (count("SELECT COUNT(*) FROM product WHERE product_id = ? AND representative_display_group_id = ?", productId, groupId) > 0)
            throw ApiException.conflict("IS_REPRESENTATIVE", "이 상품의 대표 카테고리입니다. 대표 카테고리를 먼저 바꿔 주세요");
        int n = jdbc.update("DELETE FROM display_product WHERE display_group_id = ? AND product_id = ?", groupId, productId);
        if (n == 0) throw ApiException.notFound("DISPLAY_PRODUCT_NOT_FOUND", "진열한 상품이 아닙니다");
        renumber(groupId, null);
    }

    /** 진열 순서 저장: 받은 상품번호 순서대로 1부터(D11). 묶음의 진열 상품과 똑같은 목록이어야 함 */
    public void reorder(long groupId, List<Long> productIds, long workerId) {
        group(groupId);
        List<Long> now = jdbc.queryForList("SELECT product_id FROM display_product WHERE display_group_id = ? FOR UPDATE", Long.class, groupId);
        Rules.check(productIds != null && productIds.size() == now.size() && new HashSet<>(productIds).equals(new HashSet<>(now)),
                "LIST_CHANGED", "진열 상품이 바뀌었습니다. 새로 고친 뒤 다시 해 주세요");
        renumber(groupId, productIds, workerId);
    }

    /** 지금 진열 순서대로 순번을 1부터 다시 매김(진열에서 뺀 뒤 빈 번호를 메움) */
    private void renumber(long groupId, Long workerId) {
        renumber(groupId, jdbc.queryForList("SELECT product_id FROM display_product WHERE display_group_id = ? ORDER BY display_sequence, product_id",
                Long.class, groupId), workerId);
    }

    /** 받은 상품 번호 순서대로 진열 순번을 1부터 매김. workerId가 없으면 수정사용자는 그대로 */
    private void renumber(long groupId, List<Long> ids, Long workerId) {
        for (int i = 0; i < ids.size(); i++)
            jdbc.update("UPDATE display_product SET display_sequence = ?, updated_at = NOW(), updated_by = COALESCE(?, updated_by) "
                    + "WHERE display_group_id = ? AND product_id = ?", i + 1, workerId, groupId, ids.get(i));
    }

    // ───────── 상품 쪽: 진열 위치·대표 카테고리·함께 스타일링 ─────────

    /** 상품 화면의 전시 칸: 진열된 묶음, 대표 카테고리, 함께 스타일링 */
    @Transactional(readOnly = true)
    public Map<String, Object> productDisplay(long productId) {
        var p = product(productId);
        var m = new LinkedHashMap<String, Object>();
        m.put("representativeDisplayGroupId", p.get("representative_display_group_id"));
        m.put("groups", jdbc.queryForList("SELECT g.display_group_id, g.display_group_name, g.display_type_code, g.parent_display_group_id, dp.display_sequence "
                + "FROM display_product dp JOIN display_group g ON g.display_group_id = dp.display_group_id WHERE dp.product_id = ? "
                + "ORDER BY g.display_type_code, g.sort_sequence, g.display_group_id", productId));
        m.put("links", jdbc.queryForList("SELECT pl.linked_product_id, pl.product_link_type_code, pl.link_sequence, p.product_code, p.product_name, p.sale_status_code "
                + "FROM product_link pl JOIN product p ON p.product_id = pl.linked_product_id WHERE pl.product_id = ? "
                + "ORDER BY pl.product_link_type_code, pl.link_sequence", productId));
        return m;
    }

    /** 대표 카테고리: 그 상품이 진열된 카테고리(CAT) 중 하나, 또는 비움(D55) */
    public void setRepresentative(long productId, Long groupId, long workerId) {
        product(productId);
        if (groupId != null && count("SELECT COUNT(*) FROM display_product dp JOIN display_group g ON g.display_group_id = dp.display_group_id "
                + "WHERE dp.product_id = ? AND dp.display_group_id = ? AND g.display_type_code = 'CAT'", productId, groupId) == 0)
            throw ApiException.badRequest("NOT_DISPLAYED_CATEGORY", "이 상품을 진열한 카테고리 중에서 골라 주세요");
        jdbc.update("UPDATE product SET representative_display_group_id = ?, updated_at = NOW(), updated_by = ? WHERE product_id = ?", groupId, workerId, productId);
    }

    /** 함께 스타일링 목록을 통째로 저장. 한 방향, 종류별 순서는 받은 순서대로 1부터, 자기 자신·같은 줄 두 번은 거절(D259, 조건 246) */
    public void saveLinks(long productId, List<LinkInput> rows, long workerId) {
        product(productId);
        List<LinkInput> list = rows == null ? List.of() : rows;
        Map<String, Integer> seq = new HashMap<>();
        Set<String> seen = new HashSet<>();
        jdbc.update("DELETE FROM product_link WHERE product_id = ?", productId);
        for (LinkInput r : list) {
            Rules.check(r != null && r.linkedProductId() != null, "INVALID_LINK", "연결할 상품을 골라 주세요");
            String type = Rules.trimToNull(r.productLinkTypeCode()) == null ? "STYLING" : r.productLinkTypeCode();
            codes.require("PRODUCT_LINK_TYPE", type, "상품연결종류");
            Rules.check(r.linkedProductId() != productId, "LINK_SELF", "자기 자신은 연결할 수 없습니다");
            Rules.check(seen.add(r.linkedProductId() + "/" + type), "DUPLICATE_LINK", "같은 상품을 두 번 연결할 수 없습니다");
            product(r.linkedProductId());
            int s = seq.merge(type, 1, Integer::sum);
            jdbc.update("INSERT INTO product_link (product_id, linked_product_id, product_link_type_code, link_sequence, created_by, updated_by) "
                    + "VALUES (?,?,?,?,?,?)", productId, r.linkedProductId(), type, s, workerId, workerId);
        }
    }

    /** 상품 번호와 대표 카테고리를 읽음. 상품이 없으면 PRODUCT_NOT_FOUND 오류 */
    private Map<String, Object> product(long productId) {
        var l = jdbc.queryForList("SELECT product_id, representative_display_group_id FROM product WHERE product_id = ?", productId);
        if (l.isEmpty()) throw ApiException.notFound("PRODUCT_NOT_FOUND", "상품을 찾을 수 없습니다: " + productId);
        return l.get(0);
    }

    /** COUNT(*) 쿼리를 돌려 개수를 int로 돌려줌(null이면 0) */
    private int count(String sql, Object... args) {
        Integer n = jdbc.queryForObject(sql, Integer.class, args);
        return n == null ? 0 : n;
    }
}
