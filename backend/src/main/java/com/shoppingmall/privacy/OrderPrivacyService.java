package com.shoppingmall.privacy;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

/**
 * 주문에 딸린 개인정보를 분리보관으로 옮기거나 비움(주문·결제·배송에 걸친 일이라 따로 둔다).
 * 주문 내역과 금액은 남긴다. 대조표: docs/implementation/checks/설계_구현_대조_5-6_분리보관.md
 */
@Service
@RequiredArgsConstructor
public class OrderPrivacyService {

    public static final String WITHDRAWN = "WITHDRAWN", CONSENT_REVOKED = "CONSENT_REVOKED";
    /** 주문이 끝난 뒤 보존하는 햇수(order_archive.retention_until_date, 조건 54) */
    static final int RETENTION_YEARS = 5;
    /** 사람이 쓴 글을 바꿀 말(조건 73·76·131·228) */
    static final String ERASED = "(개인정보 파기)";

    /** 이 주문의 결제들 */
    private static final String PAYMENTS = "(SELECT p.payment_id FROM payment p JOIN payment_collection pc "
            + "ON pc.payment_collection_id = p.payment_collection_id WHERE pc.order_id = ?)";
    private static final String DELIVERIES = "(SELECT d.delivery_id FROM delivery d WHERE d.order_id = ?)";
    private static final String RETURNS = "(SELECT r.return_request_id FROM return_request r WHERE r.order_id = ?)";
    private static final String ITEMS = "(SELECT oi.order_item_id FROM order_item oi WHERE oi.order_id = ?)";

    private final JdbcTemplate jdbc;

    // ───────── 주문이 끝났는지(조건 227) ─────────

    /**
     * 주문이 끝난 일시. 아직 끝나지 않았으면 null.
     * 조건 227: 주문상품이 모두 구매확정·취소·반품·교환, 반품요청이 모두 완료·철회·거절, 결제수납 대기 없음, 교환품은 배송완료.
     * 5-6 ★1: 돈을 다 돌려주지 못했으면(환불·결제취소가 남았거나, 모두 취소했는데 받은 돈이 남음) 끝난 것으로 보지 않는다.
     * 끝난 때는 그 일들 가운데 가장 늦은 일시(◆).
     */
    public LocalDateTime endedAt(long orderId) {
        Integer open = jdbc.queryForObject("SELECT "
                + "(SELECT COUNT(*) FROM order_item WHERE order_id = o.order_id "
                + "   AND order_item_status_code NOT IN ('CONFIRMED','CANCELED','RETURNED','EXCHANGED')) "
                + "+ (SELECT COUNT(*) FROM return_request WHERE order_id = o.order_id "
                + "   AND return_request_status_code NOT IN ('COMPLETED','REVOKED','REJECTED')) "
                + "+ (SELECT COUNT(*) FROM payment_collection WHERE order_id = o.order_id AND collection_status_code = 'PENDING') "
                // 교환한 상품마다 배송완료된 교환품 송장(또는 그것을 다시 보낸 송장)이 있어야 함
                + "+ (SELECT COUNT(*) FROM order_item oi WHERE oi.order_id = o.order_id AND oi.order_item_status_code = 'EXCHANGED' "
                + "   AND NOT EXISTS (SELECT 1 FROM return_item ri JOIN delivery d ON d.return_request_id = ri.return_request_id "
                + "     AND d.delivery_reason_code = 'EXCHANGE' WHERE ri.order_item_id = oi.order_item_id "
                + "     AND (d.delivery_status_code = 'DELIVERED' OR EXISTS (SELECT 1 FROM delivery re WHERE re.origin_delivery_id = d.delivery_id "
                + "       AND re.delivery_reason_code = 'RESEND' AND re.delivery_status_code = 'DELIVERED')))) "
                + "+ (SELECT COUNT(*) FROM refund WHERE order_id = o.order_id AND refund_status_code <> 'DONE') "
                + "+ (SELECT COUNT(*) FROM payment_cancel c JOIN payment p ON p.payment_id = c.payment_id JOIN payment_collection pc "
                + "   ON pc.payment_collection_id = p.payment_collection_id WHERE pc.order_id = o.order_id AND (c.cancel_status_code = 'REQUESTED' "
                // 가상계좌 환불이 처리중이거나(1시간마다 재조회로 끝남, 결제 조건 271) 대행사가 고객 계좌로 보내지 못함(D287)
                + "   OR c.virtual_account_refund_status_code IN ('PENDING','FAILED','PARTIAL_FAILED'))) "
                + "+ (SELECT COUNT(*) FROM payment p JOIN payment_collection pc ON pc.payment_collection_id = p.payment_collection_id "
                + "   WHERE pc.order_id = o.order_id AND p.payment_status_code IN ('PAID','PARTIAL_CANCELED') "
                + "   AND NOT EXISTS (SELECT 1 FROM order_item oi WHERE oi.order_id = o.order_id AND oi.order_item_status_code <> 'CANCELED')) "
                + "FROM orders o WHERE o.order_id = ?", Integer.class, orderId);
        if (open == null || open > 0) return null;
        return jdbc.queryForObject("SELECT MAX(t.at) FROM ("
                + "SELECT ordered_at AS at FROM orders WHERE order_id = ? "
                + "UNION ALL SELECT h.status_changed_at FROM order_item_status_history h WHERE h.order_item_id IN " + ITEMS
                + " UNION ALL SELECT h.status_changed_at FROM return_request_status_history h WHERE h.return_request_id IN " + RETURNS
                + " UNION ALL SELECT COALESCE(collection_completed_at, collection_canceled_at) FROM payment_collection WHERE order_id = ? "
                + "UNION ALL SELECT delivery_completed_at FROM delivery WHERE order_id = ? AND (delivery_reason_code = 'EXCHANGE' "
                + "   OR origin_delivery_id IN (SELECT x.delivery_id FROM delivery x WHERE x.order_id = ? AND x.delivery_reason_code = 'EXCHANGE')) "
                + "UNION ALL SELECT refund_completed_at FROM refund WHERE order_id = ? "
                + "UNION ALL SELECT cancel_completed_at FROM payment_cancel WHERE payment_id IN " + PAYMENTS
                + ") t", LocalDateTime.class, orderId, orderId, orderId, orderId, orderId, orderId, orderId, orderId);
    }

    /** 결제 없이 취소된 주문. 적립금으로 전액 낸 주문(낼 돈 0원)은 미결제로 보지 않는다(◆) */
    private boolean unpaid(long orderId) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM orders o WHERE o.order_id = ? AND o.expected_payment_amount > 0 "
                + "AND NOT EXISTS (SELECT 1 FROM order_item oi WHERE oi.order_id = o.order_id AND oi.order_item_status_code <> 'CANCELED') "
                + "AND NOT EXISTS (SELECT 1 FROM payment_collection pc WHERE pc.order_id = o.order_id AND pc.collection_status_code = 'PAID')",
                Integer.class, orderId);
        return n != null && n > 0;
    }

    // ───────── 분리보관(조건 41·79·129·183) ─────────

    /**
     * 끝난 주문의 개인정보를 보관 표 3개로 옮기고 원래 칸을 비움. 미결제로 취소됐거나 끝나고 5년이 지난 주문은 옮기지 않고 비움(조건 79).
     * 회원 주문의 주문자는 회원 표에서 읽으므로 회원을 비우기 전에 불러야 한다(D231). 암호문은 그대로 복사한다.
     *
     * @return 이미 비웠거나 이번에 처리했으면 true, 아직 끝나지 않았으면 false
     */
    @Transactional
    public boolean archive(long orderId, String reason) {
        if (removedAfterLock(orderId)) return true;
        LocalDateTime ended = endedAt(orderId);
        if (ended == null) return false;
        LocalDate until = ended.toLocalDate().plusYears(RETENTION_YEARS);
        if (!unpaid(orderId) && until.isAfter(LocalDate.now())) copyToArchive(orderId, reason, until);
        erase(orderId);
        return true;
    }

    /** 주문자·받는 분, 가상계좌 번호·입금자명, 배송 받는 곳을 보관 표(order_archive·payment_archive·delivery_archive)로 복사한다. 보존기한은 until. */
    private void copyToArchive(long orderId, String reason, LocalDate until) {
        // 이름 없는 회원은 받는 분 이름(조건 47). 배송메시지는 옮기지 않음(D227)
        int n = jdbc.update("INSERT INTO order_archive (order_id, archive_reason_code, retention_until_date, orderer_name, "
                + "orderer_mobile_phone_number, orderer_mobile_phone_hash, orderer_email, recipient_name, recipient_mobile_phone_number, "
                + "recipient_phone_number, postal_code, base_address, detail_address) "
                + "SELECT o.order_id, ?, ?, COALESCE(g.orderer_name, m.member_name, a.recipient_name), "
                + "COALESCE(g.orderer_mobile_phone_number, m.mobile_phone_number), COALESCE(g.orderer_mobile_phone_hash, m.mobile_phone_hash), "
                + "COALESCE(g.orderer_email, m.email), a.recipient_name, a.recipient_mobile_phone_number, a.recipient_phone_number, "
                + "a.postal_code, a.base_address, a.detail_address "
                + "FROM orders o JOIN order_address a ON a.order_id = o.order_id LEFT JOIN guest_order g ON g.order_id = o.order_id "
                + "LEFT JOIN member m ON m.member_id = o.member_id WHERE o.order_id = ?", reason, until, orderId);
        if (n != 1) throw new IllegalStateException("분리보관할 주문배송지가 없습니다: 주문 " + orderId);
        jdbc.update("INSERT INTO payment_archive (payment_id, archive_reason_code, retention_until_date, virtual_account_number, depositor_name) "
                + "SELECT payment_id, ?, ?, virtual_account_number, depositor_name FROM payment_virtual_account "
                + "WHERE virtual_account_number IS NOT NULL AND payment_id IN " + PAYMENTS, reason, until, orderId);
        archiveDeliveries(orderId, reason, until);
    }

    /** 이 주문의 배송 받는 곳(받는 분이 적힌 송장만)을 delivery_archive 보관 표로 복사한다. */
    private void archiveDeliveries(long orderId, String reason, LocalDate until) {
        jdbc.update("INSERT INTO delivery_archive (delivery_id, archive_reason_code, retention_until_date, recipient_name, "
                + "recipient_mobile_phone_number, recipient_phone_number, postal_code, base_address, detail_address) "
                + "SELECT delivery_id, ?, ?, recipient_name, recipient_mobile_phone_number, recipient_phone_number, postal_code, "
                + "base_address, detail_address FROM delivery WHERE order_id = ? AND recipient_name IS NOT NULL", reason, until, orderId);
    }

    /**
     * 옮긴 주문에서 불량 반품을 받았다가 끝나면(조건 280, D315): 새 송장의 받는 곳을 보관 표로 옮기고, 새로 적은 회수지·글을 다시 비우고,
     * 보관 표 3개의 보존기한일자를 다시 끝난 날 + 5년으로 늘림. 거절·철회로 끝나도 같음(◆).
     *
     * @return 끝나서 처리했으면 true
     */
    @Transactional
    public boolean closeAgain(long orderId) {
        if (!removedAfterLock(orderId)) return false;
        LocalDateTime ended = endedAt(orderId);
        if (ended == null) return false;
        LocalDate until = ended.toLocalDate().plusYears(RETENTION_YEARS);
        for (String reason : jdbc.queryForList("SELECT archive_reason_code FROM order_archive WHERE order_id = ?", String.class, orderId)) {
            archiveDeliveries(orderId, reason, until);
            for (var w : Map.of("order_archive", "order_id = ?", "payment_archive", "payment_id IN " + PAYMENTS, "delivery_archive", "delivery_id IN " + DELIVERIES).entrySet())
                jdbc.update("UPDATE " + w.getKey() + " SET retention_until_date = GREATEST(retention_until_date, ?), updated_at = NOW() WHERE " + w.getValue(), until, orderId);
        }
        erase(orderId);
        return true;
    }

    // ───────── 기한 뒤 파기(조건 53·54) ─────────

    /**
     * 탈퇴·철회와 상관없이 기한이 지난 주문을 비움. 결제 없이 취소된 주문은 주문일시 정책의 미결제주문보관일수(처음 30일, 손님이 직접
     * 취소한 것도 같음 — 5-6 ★2), 나머지는 끝난 날 + 5년이 지난 다음 날부터.
     */
    @Transactional
    public boolean eraseIfDue(long orderId) {
        if (removedAfterLock(orderId) || !isErasureDue(orderId)) return false;
        erase(orderId);
        return true;
    }

    /** 운영센터에서도 동일한 보관 정책을 읽기 전용으로 검사한다. */
    public boolean isErasureDue(long orderId) { return isErasureDueAt(orderId, LocalDateTime.now()); }

    /** 같은 보관 정책을 '그 시각에 이미 기한이 지났는가'로 물음. 점검이 "작업이 한 번 돌 기회가 있었는데도 남았나"를 가릴 때 씀 */
    public boolean isErasureDueAt(long orderId, LocalDateTime at) {
        LocalDateTime ended = endedAt(orderId);
        if (ended == null) return false;
        boolean due;
        if (unpaid(orderId)) {
            Integer days = jdbc.queryForObject("SELECT p.unpaid_order_keep_day_count FROM order_policy p JOIN orders o ON o.order_id = ? "
                    + "WHERE p.policy_start_at <= o.ordered_at ORDER BY p.policy_start_at DESC LIMIT 1", Integer.class, orderId);
            due = !ended.plusDays(days).isAfter(at);
        } else {
            due = ended.toLocalDate().plusYears(RETENTION_YEARS).isBefore(at.toLocalDate());
        }
        return due;
    }

    /** 보존기한일자가 지난 보관 줄을 지움. 5년을 꽉 채우고 다음 날부터(◆) */
    @Transactional
    public int deleteExpiredArchives() {
        int n = 0;
        for (String t : List.of("delivery_archive", "payment_archive", "order_archive"))
            n += jdbc.update("DELETE FROM " + t + " WHERE retention_until_date < CURDATE()");
        return n;
    }

    // ───────── 비우기 ─────────

    /** 주문 줄을 잠그고 이미 비운 주문인지 봄 */
    private boolean removedAfterLock(long orderId) {
        return jdbc.queryForMap("SELECT personal_data_removed_at FROM orders WHERE order_id = ? FOR UPDATE", orderId)
                .get("personal_data_removed_at") != null;
    }

    /** 주문에 딸린 개인정보를 비운다: 비회원주문·주문배송지 줄 삭제, 결제·배송·반품의 개인정보 칸 비우기, 사람이 쓴 글 바꾸기, 끝에 개인정보 제거일시 적기. */
    void erase(long orderId) {
        // 주문: 비회원주문·주문배송지 줄 삭제(조건 41·67·226)
        jdbc.update("DELETE FROM guest_order WHERE order_id = ?", orderId);
        jdbc.update("DELETE FROM order_address WHERE order_id = ?", orderId);
        // 결제: 계좌번호·입금자명(조건 129·132), 가린 번호의 숫자(조건 145), IP·원문(조건 124·238)
        jdbc.update("UPDATE payment_virtual_account SET virtual_account_number = NULL, depositor_name = NULL, updated_at = NOW() "
                + "WHERE payment_id IN " + PAYMENTS, orderId);
        jdbc.update("UPDATE payment_card SET masked_card_number = REGEXP_REPLACE(masked_card_number, '[0-9]', '*'), updated_at = NOW() "
                + "WHERE payment_id IN " + PAYMENTS, orderId);
        jdbc.update("UPDATE cash_receipt SET masked_issue_number = REGEXP_REPLACE(masked_issue_number, '[0-9]', '*'), updated_at = NOW() "
                + "WHERE payment_id IN " + PAYMENTS, orderId);
        clearPaymentTraces(orderId);
        // 배송: 수령인 칸·배송메시지(조건 183·54), 수령장소(5-6 ★4). 반품: 회수지(조건 205), 사진 줄(조건 229)
        jdbc.update("UPDATE delivery SET recipient_name = NULL, recipient_mobile_phone_number = NULL, recipient_phone_number = NULL, "
                + "postal_code = NULL, base_address = NULL, detail_address = NULL, delivery_message = NULL, receive_place = NULL, "
                + "updated_at = NOW() WHERE order_id = ?", orderId);
        jdbc.update("UPDATE return_request SET pickup_recipient_name = NULL, pickup_recipient_mobile_phone_number = NULL, "
                + "pickup_recipient_phone_number = NULL, pickup_postal_code = NULL, pickup_base_address = NULL, pickup_detail_address = NULL, "
                + "updated_at = NOW() WHERE order_id = ?", orderId);
        jdbc.update("DELETE FROM return_image WHERE return_request_id IN " + RETURNS, orderId);
        // 사람이 쓴 글(조건 73·76·131·228)
        eraseText("order_item_status_history", "change_reason_content", "order_item_id IN " + ITEMS, orderId);
        eraseText("order_memo", "memo_content", "order_id = ?", orderId);
        eraseText("payment", "payment_failure_content", "payment_collection_id IN "
                + "(SELECT pc.payment_collection_id FROM payment_collection pc WHERE pc.order_id = ?)", orderId);
        for (var c : Map.of("cancel_reason_content", "payment_cancel", "cancel_failure_content", "payment_cancel",
                "hold_reason_content", "payment_hold", "release_reason_content", "payment_hold",
                "process_failure_content", "payment_provider_notification", "issue_failure_content", "cash_receipt").entrySet())
            eraseText(c.getValue(), c.getKey(), "payment_id IN " + PAYMENTS, orderId);
        eraseText("escrow_delivery", "request_failure_content", "delivery_id IN " + DELIVERIES, orderId);
        eraseText("delivery_issue", "handling_content", "delivery_id IN " + DELIVERIES, orderId);
        eraseText("delivery_issue", "carrier_check_content", "delivery_id IN " + DELIVERIES, orderId);
        eraseText("return_request", "return_reason_content", "order_id = ?", orderId);
        eraseText("return_item", "inspection_reject_reason_content", "return_request_id IN " + RETURNS, orderId);
        eraseText("return_request_status_history", "change_reason_content", "return_request_id IN " + RETURNS, orderId);
        // 제거일시는 주문일시·회원연결일시보다 뒤여야 함(조건 49·221). 같은 초에 일어나도 1초 뒤로
        jdbc.update("UPDATE orders SET personal_data_removed_at = GREATEST(NOW(), ordered_at + INTERVAL 1 SECOND, "
                + "COALESCE(member_linked_at, ordered_at) + INTERVAL 1 SECOND), updated_at = NOW() WHERE order_id = ?", orderId);
    }

    /** 적은 글만 바꾸고 빈칸은 그대로 둠 */
    private void eraseText(String table, String column, String where, long orderId) {
        jdbc.update("UPDATE " + table + " SET " + column + " = ?, updated_at = NOW() WHERE " + column + " IS NOT NULL AND " + where,
                ERASED, orderId);
    }

    /** 결제 IP와 대행사 요청·통지 원문을 비움. 탈퇴·동의 철회하면 주문이 끝나지 않았어도 바로(조건 124·238) */
    @Transactional
    public void clearPaymentTraces(long orderId) {
        jdbc.update("UPDATE payment SET payment_ip_address = NULL, updated_at = NOW() WHERE payment_ip_address IS NOT NULL "
                + "AND payment_collection_id IN (SELECT pc.payment_collection_id FROM payment_collection pc WHERE pc.order_id = ?)", orderId);
        jdbc.update("UPDATE payment_provider_request SET provider_request_raw_text = NULL, provider_response_raw_text = NULL, updated_at = NOW() "
                + "WHERE payment_id IN " + PAYMENTS, orderId);
        jdbc.update("UPDATE payment_provider_notification SET notification_raw_text = NULL, updated_at = NOW() "
                + "WHERE payment_id IN " + PAYMENTS, orderId);
    }
}
