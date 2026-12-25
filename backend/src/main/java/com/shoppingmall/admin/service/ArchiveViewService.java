package com.shoppingmall.admin.service;

import java.util.*;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shoppingmall.common.crypto.CryptoService;
import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.member.service.Rules;

import lombok.RequiredArgsConstructor;

/** 분리보관한 주문 1건 열기(조건 262). 전체 관리만(5-7 ★3), 열람사유 필수 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ArchiveViewService {

    private static final Set<String> ENCRYPTED = Set.of("ordererName", "ordererMobilePhone", "ordererEmail", "recipientName", "recipientMobilePhone",
            "recipientPhone", "baseAddress", "detailAddress", "virtualAccountNumber", "depositorName");

    private final JdbcTemplate jdbc;
    private final CryptoService crypto;

    /** 열람 사유의 앞뒤 공백을 지우고 확인한다. 비었거나 1000자를 넘으면 오류 */
    public static String reason(String reason) {
        String r = Rules.trimToNull(reason);
        Rules.check(r != null && r.length() <= 1000, "VIEW_REASON_REQUIRED", "열람사유를 적어 주세요(1000자까지)");
        return r;
    }

    /** 주문번호로 분리보관한 주문 1건을 찾아, 주문자·받는 사람·결제(가상계좌)·배송 정보를 풀어서 돌려준다. 없으면 오류 */
    public Map<String, Object> open(String orderNumber) {
        var found = rows("SELECT o.order_id AS orderId, o.order_number AS orderNumber, o.ordered_at AS orderedAt, "
                + "o.expected_payment_amount AS paymentAmount, a.archive_reason_code AS archiveReasonCode, a.archived_at AS archivedAt, "
                + "CAST(a.retention_until_date AS CHAR) AS retentionUntilDate, a.orderer_name AS ordererName, a.orderer_mobile_phone_number AS ordererMobilePhone, "
                + "a.orderer_email AS ordererEmail, a.recipient_name AS recipientName, a.recipient_mobile_phone_number AS recipientMobilePhone, "
                + "a.recipient_phone_number AS recipientPhone, a.postal_code AS postalCode, a.base_address AS baseAddress, a.detail_address AS detailAddress "
                + "FROM order_archive a JOIN orders o USING (order_id) WHERE o.order_number = ?", orderNumber == null ? "" : orderNumber.trim());
        if (found.isEmpty()) throw ApiException.notFound("ARCHIVE_NOT_FOUND", "분리보관한 주문이 없습니다. 주문번호를 확인해 주세요");
        Map<String, Object> o = found.get(0);
        Object id = o.get("orderId");
        o.put("payments", rows("SELECT a.payment_id AS paymentId, a.virtual_account_number AS virtualAccountNumber, a.depositor_name AS depositorName "
                + "FROM payment_archive a JOIN payment p USING (payment_id) JOIN payment_collection c USING (payment_collection_id) WHERE c.order_id = ?", id));
        o.put("deliveries", rows("SELECT a.delivery_id AS deliveryId, d.tracking_number AS trackingNumber, a.recipient_name AS recipientName, "
                + "a.recipient_mobile_phone_number AS recipientMobilePhone, a.recipient_phone_number AS recipientPhone, a.postal_code AS postalCode, "
                + "a.base_address AS baseAddress, a.detail_address AS detailAddress FROM delivery_archive a JOIN delivery d USING (delivery_id) "
                + "WHERE d.order_id = ?", id));
        return o;
    }

    /** SQL로 줄들을 읽고, 암호화된 칸(ENCRYPTED)은 풀어서 돌려준다 */
    private List<Map<String, Object>> rows(String sql, Object arg) {
        var rows = jdbc.queryForList(sql, arg);
        for (var r : rows) for (String k : ENCRYPTED) r.computeIfPresent(k, (x, v) -> crypto.decrypt((String) v));
        return rows;
    }
}
