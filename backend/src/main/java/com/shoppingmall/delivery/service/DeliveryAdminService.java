package com.shoppingmall.delivery.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shoppingmall.common.code.CodeService;
import com.shoppingmall.common.crypto.CryptoService;
import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.member.service.Rules;
import com.shoppingmall.payment.service.BusinessDays;

import lombok.RequiredArgsConstructor;

/** 관리자 송장 화면의 조회(5-8): 출고 대상, 송장 목록·상세. 목록에는 받는 분 이름을 가리고 상세에서만 모두 보여 준다(◆) */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DeliveryAdminService {

    public static final int PAGE_SIZE = 50;
    static final int SHIP_BUSINESS_DAYS = 3;   // 대금을 받은 날부터 3영업일(DLV-01, 법 제15조 1항)

    /** 주문상품마다 이미 송장에 담은 수량. DeliveryService.sentQuantity와 같은 규칙(조건 174) */
    private static final String SENT = "(SELECT COALESCE(SUM(di.delivery_quantity), 0) FROM delivery_item di JOIN delivery d ON d.delivery_id = di.delivery_id "
            + "WHERE di.order_item_id = oi.order_item_id AND d.delivery_reason_code IN ('FIRST','RESEND') AND d.delivery_status_code <> 'CANCELED' "
            + "AND NOT EXISTS (SELECT 1 FROM delivery r WHERE r.origin_delivery_id = d.delivery_id AND r.delivery_status_code <> 'CANCELED'))";
    /** 아직 보낼 수량이 남은 주문상품. 재고대기(BACKORDERED)는 빠진다(D257) */
    private static final String WAITING = "oi.order_item_status_code IN ('PREPARING','SHIPPING') AND oi.order_quantity > " + SENT;
    private static final String HELD = "EXISTS (SELECT 1 FROM payment_hold h JOIN payment p ON p.payment_id = h.payment_id "
            + "JOIN payment_collection pc ON pc.payment_collection_id = p.payment_collection_id WHERE pc.order_id = o.order_id AND h.hold_released_at IS NULL)";
    /** 대금을 받은 일시. 적립금으로만 낸 주문은 결제 승인이 없어서 주문일시(◆) */
    private static final String PAID_AT = "COALESCE((SELECT MIN(p.payment_approved_at) FROM payment p JOIN payment_collection pc "
            + "ON pc.payment_collection_id = p.payment_collection_id WHERE pc.order_id = o.order_id AND pc.collection_reason_code = 'ORDER' "
            + "AND p.payment_status_code IN ('PAID','PARTIAL_CANCELED')), o.ordered_at)";

    private final JdbcTemplate jdbc;
    private final CodeService codes;
    private final CryptoService crypto;
    private final BusinessDays businessDays;

    /** condition은 접속기록에 남길 조회조건 글 */
    public record Found(String condition, long total, int page, List<Map<String, Object>> rows) {
    }

    // ───────── 출고 대상 ─────────

    /** 결제를 마치고 보류가 아니며 보낼 것이 남은 주문. 출고 기한이 이른 순서(DLV-01).
     *  onlyLate: 출고 기한이 지난 주문만(스마트스토어 '발송기한 초과 조회' 참고, 2026-12-27 ◆). 기한은 영업일로 자바에서 계산하므로
     *  그때는 대상 전체를 읽어 거른 뒤 쪽을 나눈다(출고 대상은 보낼 것이 남은 주문뿐이라 많지 않음) */
    public Found shippable(String orderNumber, boolean onlyLate, int page) {
        checkPage(page);
        String number = Rules.trimToNull(orderNumber);
        List<Object> args = new ArrayList<>();
        String from = " FROM order_item oi JOIN orders o ON o.order_id = oi.order_id WHERE " + WAITING + " AND NOT " + HELD;
        if (number != null) {
            from += " AND o.order_number = ?";
            args.add(number);
        }
        String select = "SELECT o.order_id AS orderId, o.order_number AS orderNumber, o.ordered_at AS orderedAt, " + PAID_AT + " AS paidAt, "
                + "MIN(oi.product_name) AS productName, COUNT(*) AS itemCount, SUM(oi.order_quantity - " + SENT + ") AS remaining, "
                + "MAX(oi.order_item_status_code = 'SHIPPING') = 1 AS partlySent" + from + " GROUP BY o.order_id ORDER BY paidAt, o.order_id";
        long total;
        List<Map<String, Object>> rows;
        if (onlyLate) {
            rows = jdbc.queryForList(select, args.toArray());
            mark(rows);
            rows.removeIf(r -> !Boolean.TRUE.equals(r.get("late")));
            total = rows.size();
            int start = (int) Math.min(rows.size(), (page - 1L) * PAGE_SIZE);
            rows = new ArrayList<>(rows.subList(start, Math.min(rows.size(), start + PAGE_SIZE)));
        } else {
            total = jdbc.queryForObject("SELECT COUNT(DISTINCT o.order_id)" + from, Long.class, args.toArray());
            rows = jdbc.queryForList(select + " LIMIT " + PAGE_SIZE + " OFFSET " + (page - 1L) * PAGE_SIZE, args.toArray());
            mark(rows);
        }
        return new Found("출고 대상" + (onlyLate ? ", 기한 지난 것만" : "") + (number == null ? "" : ", 주문번호 " + number) + (page > 1 ? ", " + page + "쪽" : ""), total, page, rows);
    }

    /** 줄마다 출고 기한(결제일 + 영업일)과 지남 여부를 붙인다 */
    private void mark(List<Map<String, Object>> rows) {
        LocalDate today = LocalDate.now();
        for (var r : rows) {
            LocalDate due = businessDays.plus((LocalDateTime) r.get("paidAt"), SHIP_BUSINESS_DAYS).toLocalDate();
            r.put("dueDate", due.toString());
            r.put("late", due.isBefore(today));
            r.put("partlySent", yes(r.get("partlySent")));
        }
    }

    /** 결제보류로 목록에서 빠진 주문 수(◆) */
    public long heldCount() {
        return jdbc.queryForObject("SELECT COUNT(DISTINCT o.order_id) FROM order_item oi JOIN orders o ON o.order_id = oi.order_id WHERE " + WAITING + " AND " + HELD, Long.class);
    }

    /** 2주 뒤까지의 해 가운데 휴일 표에 하루도 없는 해. 있으면 출고 기한이 틀릴 수 있다(◆). 없으면 null */
    public Integer yearWithoutHolidays() {
        int year = LocalDate.now().plusDays(14).getYear();
        return jdbc.queryForObject("SELECT COUNT(*) FROM holiday WHERE holiday_date BETWEEN ? AND ?", Integer.class,
                LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31)) > 0 ? null : year;
    }

    /** 송장을 뽑을 주문 하나: 남은 상품과 받는 곳 */
    public Map<String, Object> forPrint(long orderId) {
        var o = one("SELECT o.order_id AS orderId, o.order_number AS orderNumber, o.ordered_at AS orderedAt, " + PAID_AT + " AS paidAt, " + HELD + " = 1 AS held, "
                + "a.recipient_name, a.recipient_mobile_phone_number, a.recipient_phone_number, a.postal_code, a.base_address, a.detail_address, a.delivery_message "
                + "FROM orders o LEFT JOIN order_address a ON a.order_id = o.order_id WHERE o.order_id = ?", orderId, "ORDER_NOT_FOUND", "주문을 찾을 수 없습니다");
        recipient(o);
        o.put("held", yes(o.get("held")));
        o.put("items", jdbc.queryForList("SELECT oi.order_item_id AS orderItemId, oi.product_name AS productName, oi.color_name AS colorName, oi.size_name AS sizeName, "
                + "oi.product_variant_code AS variantCode, oi.order_quantity AS quantity, oi.order_quantity - " + SENT + " AS remaining "
                + "FROM order_item oi WHERE oi.order_id = ? AND " + WAITING + " ORDER BY oi.order_item_id", orderId));
        return o;
    }

    // ───────── 송장 ─────────

    /**
     * 관리자 송장 목록: 상태·출력일 기간·송장번호·주문번호로 걸러 최근 출력한 것부터 한 쪽(50개)씩.
     * 받는 분 이름은 가리고, 분실로 적은 송장인지(lostIssue)도 함께 돌려줌
     */
    public Found deliveries(String status, LocalDate from, LocalDate to, String trackingNumber, String orderNumber, int page) {
        checkPage(page);
        status = Rules.trimToNull(status);
        codes.require("DELIVERY_STATUS", status, "상태");
        Rules.check(from == null || to == null || !from.isAfter(to), "INVALID_PERIOD", "기간을 확인해 주세요");
        List<String> sql = new ArrayList<>(), text = new ArrayList<>();
        List<Object> args = new ArrayList<>();
        if (status != null) add(sql, text, args, "d.delivery_status_code = ?", "상태 " + status, status);
        if (from != null) add(sql, text, args, "d.tracking_printed_at >= ?", "출력일 " + from + "부터", from.atStartOfDay());
        if (to != null) add(sql, text, args, "d.tracking_printed_at < ?", "출력일 " + to + "까지", to.plusDays(1).atStartOfDay());
        String tracking = Rules.trimToNull(trackingNumber), number = Rules.trimToNull(orderNumber);
        if (tracking != null) {
            tracking = DeliveryService.normalizeTracking(tracking);
            add(sql, text, args, "d.tracking_number = ?", "송장번호 " + tracking, tracking);
        }
        if (number != null) add(sql, text, args, "o.order_number = ?", "주문번호 " + number, number);
        String where = " FROM delivery d JOIN orders o ON o.order_id = d.order_id JOIN carrier c ON c.carrier_id = d.carrier_id"
                + (sql.isEmpty() ? "" : " WHERE " + String.join(" AND ", sql));
        long total = jdbc.queryForObject("SELECT COUNT(*)" + where, Long.class, args.toArray());
        var rows = jdbc.queryForList("SELECT d.delivery_id AS deliveryId, o.order_number AS orderNumber, c.carrier_name AS carrierName, d.tracking_number AS trackingNumber, "
                + "d.delivery_reason_code AS reasonCode, d.delivery_status_code AS statusCode, d.recipient_name AS recipientName, d.tracking_printed_at AS printedAt, "
                + "d.carrier_handover_at AS handedOverAt, d.delivery_completed_at AS completedAt, "
                + "EXISTS (SELECT 1 FROM delivery_issue i WHERE i.delivery_id = d.delivery_id AND i.issue_type_code = 'LOST') AS lostIssue" + where
                + " ORDER BY d.tracking_printed_at DESC, d.delivery_id DESC LIMIT " + PAGE_SIZE + " OFFSET " + (page - 1L) * PAGE_SIZE, args.toArray());
        for (var r : rows) {
            r.put("recipientName", mask(crypto.decrypt((String) r.get("recipientName"))));
            r.put("lostIssue", yes(r.get("lostIssue")));   // 배송완료인데 분실로 적은 송장이 받은 것처럼 보이지 않게(D309)
        }
        return new Found("송장" + (text.isEmpty() ? " 전체" : " " + String.join(", ", text)) + (page > 1 ? ", " + page + "쪽" : ""), total, page, rows);
    }

    /** 송장 1장. orderId는 접속기록의 정보주체로 쓴다 */
    public Map<String, Object> detail(long deliveryId) {
        var d = one("SELECT d.delivery_id AS deliveryId, d.order_id AS orderId, o.order_number AS orderNumber, c.carrier_name AS carrierName, c.delivery_lookup_url, "
                + "d.tracking_number AS trackingNumber, d.delivery_reason_code AS reasonCode, d.delivery_status_code AS statusCode, d.tracking_printed_at AS printedAt, "
                + "d.carrier_handover_at AS handedOverAt, d.delivery_completed_at AS completedAt, d.delivery_canceled_at AS canceledAt, d.delivery_cancel_reason_content AS cancelReason, d.receive_place AS receivePlace, "
                + "w.admin_login_identifier AS workerLoginId, d.recipient_name, d.recipient_mobile_phone_number, d.recipient_phone_number, d.postal_code, "
                + "d.base_address, d.detail_address, d.delivery_message FROM delivery d JOIN orders o ON o.order_id = d.order_id "
                + "JOIN carrier c ON c.carrier_id = d.carrier_id LEFT JOIN admin w ON w.admin_id = d.worker_id WHERE d.delivery_id = ?",
                deliveryId, "DELIVERY_NOT_FOUND", "송장을 찾을 수 없습니다");
        recipient(d);
        String url = (String) d.remove("delivery_lookup_url");
        d.put("lookupUrl", url == null ? null : url.replace(CarrierService.PLACE, (String) d.get("trackingNumber")));
        d.put("items", jdbc.queryForList("SELECT di.order_item_id AS orderItemId, oi.product_name AS productName, oi.color_name AS colorName, oi.size_name AS sizeName, v.product_variant_code AS variantCode, "
                + "di.delivery_quantity AS quantity FROM delivery_item di JOIN order_item oi ON oi.order_item_id = di.order_item_id "
                + "JOIN product_variant v ON v.product_variant_id = di.sent_product_variant_id WHERE di.delivery_id = ? ORDER BY di.order_item_id", deliveryId));
        // 다시 보냄으로 이어진 송장(5-18)
        d.put("origin", jdbc.queryForList("SELECT o.delivery_id AS deliveryId, o.tracking_number AS trackingNumber FROM delivery d JOIN delivery o ON o.delivery_id = d.origin_delivery_id WHERE d.delivery_id = ?", deliveryId)
                .stream().findFirst().orElse(null));
        d.put("resends", jdbc.queryForList("SELECT delivery_id AS deliveryId, tracking_number AS trackingNumber, delivery_status_code AS statusCode FROM delivery "
                + "WHERE origin_delivery_id = ? ORDER BY delivery_id", deliveryId));
        return d;
    }

    /** 송장들의 주문번호(order_id). 한 주문뿐이면 접속기록에 정보주체로 남긴다 */
    public Set<Long> orderIds(Collection<Long> deliveryIds) {
        return new TreeSet<>(jdbc.queryForList("SELECT DISTINCT order_id FROM delivery WHERE delivery_id IN ("
                + String.join(",", Collections.nCopies(deliveryIds.size(), "?")) + ")", Long.class, deliveryIds.toArray()));
    }

    // ───────── 도우미 ─────────

    /** 검색 조건 하나를 SQL 조각·접속기록용 글·인자 목록에 함께 더함 */
    private static void add(List<String> sql, List<String> text, List<Object> args, String s, String t, Object a) {
        sql.add(s);
        text.add(t);
        args.add(a);
    }

    /** DB의 0/1(또는 true/false 숫자) 값을 boolean으로 바꿈 */
    private static boolean yes(Object n) {
        return ((Number) n).intValue() != 0;
    }

    /** 쪽 번호가 1~1,000,000 안인지 검사 */
    private static void checkPage(int page) {
        Rules.check(page >= 1 && page <= 1_000_000, "INVALID_PAGE", "쪽 번호를 확인해 주세요");
    }

    /** 번호로 한 줄을 조회해 돌려줌. 없으면 code·message로 찾을 수 없음 오류 */
    private Map<String, Object> one(String sql, long id, String code, String message) {
        return jdbc.queryForList(sql, id).stream().findFirst().orElseThrow(() -> ApiException.notFound(code, message));
    }

    /** 암호문 칸을 풀어 화면 이름으로 바꿈. 개인정보를 비운 주문이면 모두 null */
    private void recipient(Map<String, Object> m) {
        m.put("recipientName", crypto.decrypt((String) m.remove("recipient_name")));
        m.put("recipientMobilePhone", crypto.decrypt((String) m.remove("recipient_mobile_phone_number")));
        m.put("recipientPhone", crypto.decrypt((String) m.remove("recipient_phone_number")));
        m.put("postalCode", m.remove("postal_code"));
        m.put("baseAddress", crypto.decrypt((String) m.remove("base_address")));
        m.put("detailAddress", crypto.decrypt((String) m.remove("detail_address")));
        m.put("deliveryMessage", crypto.decrypt((String) m.remove("delivery_message")));
    }

    /** 홍길동 → 홍*동, 김철 → 김* */
    static String mask(String name) {
        if (name == null) return null;
        int[] c = name.codePoints().toArray();
        if (c.length <= 1) return "*";
        String first = new String(c, 0, 1);
        return c.length == 2 ? first + "*" : first + "*".repeat(c.length - 2) + new String(c, c.length - 1, 1);
    }
}
