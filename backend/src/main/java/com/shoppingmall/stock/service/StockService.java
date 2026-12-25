package com.shoppingmall.stock.service;

import java.time.LocalDateTime;
import java.util.*;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shoppingmall.common.code.CodeService;
import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.member.service.Rules;
import com.shoppingmall.order.service.OrderService;
import com.shoppingmall.payment.service.PaymentService;

import lombok.RequiredArgsConstructor;

/**
 * 재고(5-13): 입고·불량·폐기·실사조정(INV-03, 조건 242), 모자랄 때 재고대기(조건 241, INV-07, D254·D257), 알림 기준(INV-06), 정기 점검(D30·D253).
 * 모자란 주문상품은 저장하지 않고 볼 때마다 셈(★1 A): 창고 − 묶인 개수를 주문일시가 이른 줄부터 나눠 주고, 못 받은 몫이 '부족'.
 */
@Service
@RequiredArgsConstructor
public class StockService {

    public static final int PAGE_SIZE = 50;

    private final JdbcTemplate jdbc;
    private final CodeService codes;
    private final OrderService orders;
    private final PaymentService payments;
    private final com.shoppingmall.member.service.ActivityService activity;

    /** 주문상품마다 이미 송장에 담은 수량(DeliveryAdminService.SENT와 같은 규칙, 배송 조건 174) */
    private static final String SENT = "(SELECT COALESCE(SUM(di.delivery_quantity), 0) FROM delivery_item di JOIN delivery d ON d.delivery_id = di.delivery_id "
            + "WHERE di.order_item_id = oi.order_item_id AND d.delivery_reason_code IN ('FIRST','RESEND') AND d.delivery_status_code <> 'CANCELED' "
            + "AND NOT EXISTS (SELECT 1 FROM delivery r WHERE r.origin_delivery_id = d.delivery_id AND r.delivery_status_code <> 'CANCELED'))";
    /** 잡아 둔 몫이 있는 주문상품(재고대기 빼고): 아직 송장에 담지 않은 수량. ◆ 입금 전·배송중(일부만 보냄)도 잡아 두므로 넣음 */
    private static final String DEMAND_STATUS = "('PENDING','PREPARING','SHIPPING')";
    private static final String DEMAND_SUM = "(SELECT COALESCE(SUM(oi.order_quantity - " + SENT + "), 0) FROM order_item oi "
            + "WHERE oi.product_variant_id = v.product_variant_id AND oi.order_item_status_code IN " + DEMAND_STATUS + ")";
    private static final String BACK_SUM = "(SELECT COALESCE(SUM(oi.order_quantity - " + SENT + "), 0) FROM order_item oi "
            + "WHERE oi.product_variant_id = v.product_variant_id AND oi.order_item_status_code = 'BACKORDERED')";
    private static final String STOCK_SUM = "(SELECT COALESCE(SUM(h.stock_change_quantity), 0) FROM stock_change_history h WHERE h.product_variant_id = v.product_variant_id)";
    private static final String HELD_SUM = "(SELECT COALESCE(SUM(h.held_change_quantity), 0) FROM stock_change_history h WHERE h.product_variant_id = v.product_variant_id)";

    /** 목록 보기: SHORT 모자람, ALERT 알림 기준 이하, BACKORDERED 재고대기 있음, MISMATCH 이력 합계와 다름(★4 A) */
    private static final Map<String, String> VIEWS = Map.of(
            "SHORT", "x.demand_quantity > x.stock_quantity - x.held_quantity",
            "ALERT", "x.stock_alert_quantity IS NOT NULL AND x.available_quantity <= x.stock_alert_quantity",
            "BACKORDERED", "x.backordered_quantity > 0",
            "MISMATCH", "(x.stock_quantity <> x.stock_sum OR x.held_quantity <> x.held_sum)");

    // ───────── 목록·상세 ─────────

    /** 재고 목록: 단품마다 창고·잡아 둔·묶인·팔 수 있는 개수, 필요 수량, 재고대기, 이력 합계를 보기(view)·검색어로 걸러 쪽 단위로 돌려준다. */
    @Transactional(readOnly = true)
    public Map<String, Object> list(String view, String keyword, int page) {
        List<Object> args = new ArrayList<>();
        StringBuilder where = new StringBuilder("TRUE");
        if (view != null && !view.isBlank()) {
            String w = VIEWS.get(view);
            Rules.check(w != null, "INVALID_VIEW", "보기 조건을 확인해 주세요");
            where.append(" AND ").append(w);
        }
        if (keyword != null && !keyword.isBlank()) {
            where.append(" AND (x.product_name LIKE ? OR x.product_variant_code LIKE ?)");
            String k = "%" + keyword.strip() + "%";
            args.add(k);
            args.add(k);
        }
        String base = "SELECT * FROM (SELECT v.product_variant_id, v.product_id, p.product_name, v.product_variant_code, v.color_code, v.size_code, "
                + "v.stock_quantity, v.reserved_quantity, v.held_quantity, v.stock_quantity - v.reserved_quantity - v.held_quantity AS available_quantity, "
                + "v.stock_alert_quantity, v.is_variant_sale_stopped, " + DEMAND_SUM + " AS demand_quantity, " + BACK_SUM + " AS backordered_quantity, "
                + STOCK_SUM + " AS stock_sum, " + HELD_SUM + " AS held_sum FROM product_variant v JOIN product p ON p.product_id = v.product_id) x WHERE " + where;
        int p = Math.max(1, page);
        Integer total = jdbc.queryForObject("SELECT COUNT(*) FROM (" + base + ") c", Integer.class, args.toArray());
        List<Object> rowArgs = new ArrayList<>(args);
        rowArgs.add(PAGE_SIZE);
        rowArgs.add((p - 1) * PAGE_SIZE);
        var rows = jdbc.queryForList(base + " ORDER BY x.product_id DESC, x.product_variant_id LIMIT ? OFFSET ?", rowArgs.toArray());
        rows.forEach(this::decorate);
        var m = new LinkedHashMap<String, Object>();
        m.put("rows", rows);
        m.put("total", total);
        m.put("page", p);
        m.put("pageSize", PAGE_SIZE);
        return m;
    }

    /** 재고 목록 한 줄에 색상·사이즈 이름, 모자란 수량(short_quantity), 이력 합계와 다른지(mismatch)를 더한다. */
    private void decorate(Map<String, Object> r) {
        r.put("color_name", codes.names("COLR").get((String) r.get("color_code")));
        r.put("size_name", codes.names("SIZE").get((String) r.get("size_code")));
        int free = num(r, "stock_quantity") - num(r, "held_quantity");
        r.put("short_quantity", Math.max(0, num(r, "demand_quantity") - free));
        r.put("mismatch", num(r, "stock_quantity") != num(r, "stock_sum") || num(r, "held_quantity") != num(r, "held_sum"));
    }

    /** 단품 하나: 개수, 모자란 주문상품, 재고대기 주문상품, 재고변동이력(최근부터 쪽 넘김) */
    @Transactional(readOnly = true)
    public Map<String, Object> detail(long variantId, int page) {
        var rows = jdbc.queryForList("SELECT v.product_variant_id, v.product_id, p.product_name, v.product_variant_code, v.color_code, v.size_code, "
                + "v.stock_quantity, v.reserved_quantity, v.held_quantity, v.stock_quantity - v.reserved_quantity - v.held_quantity AS available_quantity, "
                + "v.stock_alert_quantity, v.is_variant_sale_stopped, " + DEMAND_SUM + " AS demand_quantity, " + BACK_SUM + " AS backordered_quantity, "
                + STOCK_SUM + " AS stock_sum, " + HELD_SUM + " AS held_sum FROM product_variant v JOIN product p ON p.product_id = v.product_id "
                + "WHERE v.product_variant_id = ?", variantId);
        if (rows.isEmpty()) throw ApiException.notFound("VARIANT_NOT_FOUND", "단품을 찾을 수 없습니다");
        var v = new LinkedHashMap<String, Object>(rows.get(0));
        decorate(v);
        v.put("shortItems", shortItems(variantId).stream().filter(i -> num(i, "short_quantity") > 0).toList());
        v.put("backorderedItems", backordered(variantId));
        int p = Math.max(1, page);
        Map<String, String> reasonN = codes.names("STCK_CHG_RSN");
        var hist = jdbc.queryForList("SELECT h.stock_change_id, h.stock_change_quantity, h.held_change_quantity, h.stock_change_reason_code, h.stock_changed_at, "
                + "h.order_id, o.order_number, a.admin_login_identifier AS worker_login_id FROM stock_change_history h LEFT JOIN orders o ON o.order_id = h.order_id "
                + "LEFT JOIN admin a ON a.admin_id = h.worker_id WHERE h.product_variant_id = ? ORDER BY h.stock_changed_at DESC, h.stock_change_id DESC LIMIT ? OFFSET ?",
                variantId, PAGE_SIZE, (p - 1) * PAGE_SIZE);
        hist.forEach(h -> h.put("stock_change_reason_name", reasonN.get((String) h.get("stock_change_reason_code"))));
        var hm = new LinkedHashMap<String, Object>();
        hm.put("rows", hist);
        hm.put("total", jdbc.queryForObject("SELECT COUNT(*) FROM stock_change_history WHERE product_variant_id = ?", Integer.class, variantId));
        hm.put("page", p);
        hm.put("pageSize", PAGE_SIZE);
        v.put("history", hm);
        return v;
    }

    /**
     * 잡아 둔 주문상품(재고대기 빼고)에 창고 − 묶인 개수를 주문일시가 이른 줄부터 나눠 줌. 못 받은 몫 = short_quantity(조건 241: 가장 늦게 주문한 줄부터 부족).
     * 재고대기 줄은 기다리는 중이라 나눠 주지 않음(재입고 때 releaseBackorders가 먼저 챙김).
     */
    public List<Map<String, Object>> shortItems(long variantId) {
        var v = jdbc.queryForMap("SELECT stock_quantity, held_quantity FROM product_variant WHERE product_variant_id = ?", variantId);
        int free = num(v, "stock_quantity") - num(v, "held_quantity");
        var items = jdbc.queryForList("SELECT oi.order_item_id, oi.order_id, o.order_number, o.ordered_at, oi.order_item_status_code, oi.order_quantity, "
                + "oi.origin_order_item_id, oi.order_quantity - " + SENT + " AS remaining_quantity FROM order_item oi JOIN orders o ON o.order_id = oi.order_id "
                + "WHERE oi.product_variant_id = ? AND oi.order_item_status_code IN " + DEMAND_STATUS + " ORDER BY o.ordered_at, oi.order_item_id", variantId);
        items.removeIf(i -> num(i, "remaining_quantity") <= 0);
        Map<String, String> statusN = codes.names("ORDER_ITEM_STATUS");
        for (var i : items) {
            int need = num(i, "remaining_quantity");
            int got = Math.max(0, Math.min(need, free));
            free -= got;
            i.put("short_quantity", need - got);
            i.put("order_item_status_name", statusN.get((String) i.get("order_item_status_code")));
        }
        return items;
    }

    /** 재고대기 줄. 재고대기가 된 일시(마지막 상태이력)가 이른 순(D257) */
    private List<Map<String, Object>> backordered(long variantId) {
        return jdbc.queryForList("SELECT oi.order_item_id, oi.order_id, o.order_number, oi.order_quantity - " + SENT + " AS remaining_quantity, "
                + "(SELECT MAX(h.status_changed_at) FROM order_item_status_history h WHERE h.order_item_id = oi.order_item_id) AS backordered_at "
                + "FROM order_item oi JOIN orders o ON o.order_id = oi.order_id WHERE oi.product_variant_id = ? AND oi.order_item_status_code = 'BACKORDERED' "
                + "ORDER BY backordered_at, oi.order_item_id", variantId);
    }

    /** 주문의 모자란 주문상품(손님 주문 화면·관리자 주문 상세) */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> shortagesOfOrder(long orderId) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Long variantId : jdbc.queryForList("SELECT DISTINCT product_variant_id FROM order_item WHERE order_id = ? AND order_item_status_code IN "
                + DEMAND_STATUS, Long.class, orderId))
            for (var i : shortItems(variantId))
                if (((Number) i.get("order_id")).longValue() == orderId && num(i, "short_quantity") > 0)
                    out.add(Map.of("orderItemId", i.get("order_item_id"), "shortQuantity", i.get("short_quantity"),
                            "canWait", "PREPARING".equals(i.get("order_item_status_code"))));
        return out;
    }

    /**
     * 손님이 품절 사유로 취소할 수 있나(조건 241: 모자란 상품의 취소는 사유 OUT_OF_STOCK). 고른 줄이 모두 재고대기이거나, 모자란 수량 안이어야 함.
     * parts가 비면 남은 출고 전 상품 모두. ◆ 품절 사유를 다른 상품에 쓰지 못하게(배송비를 빼지 않으므로)
     */
    @Transactional(readOnly = true)
    public void checkOutOfStockCancel(long orderId, List<com.shoppingmall.payment.service.PaymentService.CancelPart> parts) {
        Map<Long, Integer> shortQ = new HashMap<>();
        for (var s : shortagesOfOrder(orderId)) shortQ.put(((Number) s.get("orderItemId")).longValue(), ((Number) s.get("shortQuantity")).intValue());
        Map<Long, Map<String, Object>> lines = new HashMap<>();
        for (var l : jdbc.queryForList("SELECT order_item_id, order_quantity, order_item_status_code FROM order_item WHERE order_id = ? "
                + "AND order_item_status_code IN ('PREPARING','BACKORDERED')", orderId))
            lines.put(((Number) l.get("order_item_id")).longValue(), l);
        Map<Long, Integer> want = new HashMap<>();
        if (parts == null || parts.isEmpty()) lines.forEach((id, l) -> want.put(id, num(l, "order_quantity")));
        else for (var p : parts) if (p.orderItemId() != null) want.merge(p.orderItemId(), p.quantity() == null ? 0 : p.quantity(), Integer::sum);
        for (var e : want.entrySet()) {
            var l = lines.get(e.getKey());
            boolean ok = l != null && ("BACKORDERED".equals(l.get("order_item_status_code")) || e.getValue() <= shortQ.getOrDefault(e.getKey(), 0));
            if (!ok) throw ApiException.conflict("NOT_OUT_OF_STOCK", "재고가 모자란 상품(재고대기 포함)만 품절 사유로 취소할 수 있습니다");
        }
    }

    // ───────── 재고 바꾸기(INV-03) ─────────

    /**
     * 입고 IN(창고 +), 불량 DFCT(묶인 +), 폐기 DISP(창고 −·묶인 −), 실사조정 ADJ(센 개수로 맞춤). 작업자 = 관리자, 주문번호 빈칸(D98).
     * 창고가 늘면 재고대기 줄을 되돌려 봄(D257). 반환: 바뀐 단품
     */
    @Transactional
    public Map<String, Object> change(long variantId, String type, Integer quantity, long workerId) {
        Rules.check(type != null && Set.of("IN", "DFCT", "DISP", "ADJ").contains(type), "INVALID_CHANGE_TYPE", "입고·불량·폐기·실사 중에서 골라 주세요");
        var v = lock(variantId);
        int stock = num(v, "stock_quantity"), held = num(v, "held_quantity");
        int ds, dh;
        switch (type) {
            case "IN" -> {
                Rules.check(quantity != null && quantity >= 1, "INVALID_QUANTITY", "입고 수량을 1 이상으로 적어 주세요");
                ds = quantity;
                dh = 0;
            }
            case "DFCT" -> {
                Rules.check(quantity != null && quantity >= 1, "INVALID_QUANTITY", "불량 수량을 1 이상으로 적어 주세요");
                if (held + quantity > stock)
                    throw ApiException.conflict("NOT_ENOUGH_STOCK", "창고에 있는 개수(묶인 것 빼고 " + (stock - held) + "개)보다 많이 불량으로 묶을 수 없습니다");
                ds = 0;
                dh = quantity;
            }
            case "DISP" -> {
                Rules.check(quantity != null && quantity >= 1, "INVALID_QUANTITY", "폐기 수량을 1 이상으로 적어 주세요");
                if (quantity > held)
                    throw ApiException.conflict("NOT_ENOUGH_HELD", "묶인 개수(" + held + "개)보다 많이 폐기할 수 없습니다. 먼저 불량으로 묶습니다");
                ds = -quantity;
                dh = -quantity;
            }
            default -> {
                // 실사: quantity = 센 개수. 묶인 개수보다 적으면 막음(★2 A, 설계에_알릴것 61)
                Rules.check(quantity != null && quantity >= 0, "INVALID_QUANTITY", "센 개수를 0 이상으로 적어 주세요");
                if (quantity < held)
                    throw ApiException.conflict("COUNT_BELOW_HELD", "센 개수가 묶인 개수(검수 중 반품·불량 " + held + "개)보다 적습니다. 없어진 불량은 먼저 폐기로 처리합니다");
                ds = quantity - stock;
                dh = 0;
                if (ds == 0) return detail(variantId, 1);   // 맞으면 기록하지 않음 ◆
            }
        }
        jdbc.update("UPDATE product_variant SET stock_quantity = stock_quantity + ?, held_quantity = held_quantity + ?, updated_at = NOW(), updated_by = ? "
                + "WHERE product_variant_id = ?", ds, dh, workerId, variantId);
        jdbc.update("INSERT INTO stock_change_history (product_variant_id, stock_change_quantity, held_change_quantity, stock_change_reason_code, "
                + "stock_changed_at, order_id, worker_id, created_by, updated_by) VALUES (?,?,?,?,NOW(),NULL,?,?,?)",
                variantId, ds, dh, type, workerId, workerId, workerId);
        if (ds > 0) {
            releaseBackorders(variantId);
            activity.notifyRestocked(variantId);   // 재입고 알림(PRD-10): 재고대기를 먼저 채우고 남으면
        }
        return detail(variantId, 1);
    }

    /** 재고알림기준수량. 비우면 알리지 않음(D249) */
    @Transactional
    public void alert(long variantId, Integer quantity, long workerId) {
        Rules.check(quantity == null || quantity >= 0, "INVALID_QUANTITY", "알림 기준은 0 이상이거나 비워 둡니다");
        lock(variantId);
        jdbc.update("UPDATE product_variant SET stock_alert_quantity = ?, updated_at = NOW(), updated_by = ? WHERE product_variant_id = ?", quantity, workerId, variantId);
    }

    // ───────── 재고대기(조건 241·34, D257) ─────────

    /**
     * 모자란 주문상품을 기다리기로(PREPARING → BACKORDERED, 잡아 둔 개수 그대로). 일부만 모자라면 그 수량을 나눈 줄로(조건 37·59).
     * actor CUSTOMER(손님) 또는 ADMIN(전화로 답을 받은 관리자, ★3 A). 반환: 재고대기가 된 주문상품번호
     */
    @Transactional
    public long backorder(long orderId, long itemId, String actor, Long workerId) {
        var line = jdbc.queryForList("SELECT * FROM order_item WHERE order_item_id = ? AND order_id = ? FOR UPDATE", itemId, orderId);
        if (line.isEmpty()) throw ApiException.notFound("ORDER_ITEM_NOT_FOUND", "주문상품을 찾을 수 없습니다");
        var it = line.get(0);
        long variantId = ((Number) it.get("product_variant_id")).longValue();
        lock(variantId);
        if (!"PREPARING".equals(it.get("order_item_status_code")))
            throw ApiException.conflict("NOT_WAITABLE", "배송준비중인 상품만 재고대기로 바꿀 수 있습니다");
        int shortQ = shortItems(variantId).stream().filter(i -> ((Number) i.get("order_item_id")).longValue() == itemId)
                .mapToInt(i -> num(i, "short_quantity")).findFirst().orElse(0);
        if (shortQ <= 0) throw ApiException.conflict("NOT_SHORT", "재고가 모자란 상품이 아닙니다");
        long target = itemId;
        if (shortQ < num(it, "order_quantity")) {
            if (it.get("origin_order_item_id") != null)
                throw ApiException.conflict("NOT_SPLITTABLE", "이미 나눈 상품은 다시 나눌 수 없습니다");
            target = payments.split(it, shortQ, LocalDateTime.now());
        }
        jdbc.update("UPDATE order_item SET order_item_status_code = 'BACKORDERED', updated_at = NOW(), updated_by = ? WHERE order_item_id = ?", workerId, target);
        orders.history(target, "PREPARING", "BACKORDERED", actor, "OUT_OF_STOCK", null, workerId);
        return target;
    }

    /**
     * 재입고 때 재고대기 줄을 되돌림(BACKORDERED → PREPARING, 재고대기가 된 일시가 이른 줄부터, D257). 남는 개수 = 창고 − 묶인 − 다른 잡아 둔 줄.
     * ◆ 앞줄이 안 들어가면 거기서 멈춤(뒷줄이 앞지르지 않게). 시스템이 바꿈(작업자 빈칸). 반환: 되돌린 줄 수
     */
    @Transactional
    public int releaseBackorders(long variantId) {
        var v = lock(variantId);
        int free = num(v, "stock_quantity") - num(v, "held_quantity") - jdbc.queryForObject("SELECT " + DEMAND_SUM.replace("v.product_variant_id", "?"),
                Integer.class, variantId);
        int n = 0;
        for (var b : backordered(variantId)) {
            int need = num(b, "remaining_quantity");
            if (need > free) break;
            free -= need;
            long id = ((Number) b.get("order_item_id")).longValue();
            jdbc.update("UPDATE order_item SET order_item_status_code = 'PREPARING', updated_at = NOW() WHERE order_item_id = ?", id);
            orders.history(id, "BACKORDERED", "PREPARING", "SYSTEM", null, null);
            n++;
        }
        return n;
    }

    /** 단품 줄을 잠그고(FOR UPDATE) 읽어 돌려준다. 없으면 404. */
    private Map<String, Object> lock(long variantId) {
        var v = jdbc.queryForList("SELECT * FROM product_variant WHERE product_variant_id = ? FOR UPDATE", variantId);
        if (v.isEmpty()) throw ApiException.notFound("VARIANT_NOT_FOUND", "단품을 찾을 수 없습니다");
        return v.get(0);
    }

    /** 표 한 줄에서 k 칸 값을 정수로 꺼낸다(없으면 0). */
    private static int num(Map<String, Object> m, String k) {
        Object o = m.get(k);
        return o == null ? 0 : ((Number) o).intValue();
    }
}
