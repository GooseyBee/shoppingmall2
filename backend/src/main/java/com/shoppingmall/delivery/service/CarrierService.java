package com.shoppingmall.delivery.service;

import java.util.List;
import java.util.Map;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.member.service.Rules;

import lombok.RequiredArgsConstructor;

/** 택배사 등록·수정·사용 중지(DLV-13). 송장이 있는 택배사는 지우면 안 되므로(조건 171) 지우는 기능은 없다 */
@Service
@RequiredArgsConstructor
@Transactional
public class CarrierService {

    static final String PLACE = "{tracking_number}";   // 조회 주소에서 송장번호가 들어갈 자리

    private final JdbcTemplate jdbc;

    /** 택배사 등록·수정 입력: 이름·대행사 택배사 코드·조회 주소({tracking_number} 자리 포함)·사용 여부 */
    public record Carrier(String name, String providerCode, String lookupUrl, Boolean used) {
    }

    /** 택배사 목록: 쓰는 택배사 먼저, 번호 순 */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> list() {
        return jdbc.queryForList("SELECT carrier_id AS carrierId, carrier_name AS name, provider_carrier_code AS providerCode, "
                + "delivery_lookup_url AS lookupUrl, is_used AS used FROM carrier ORDER BY is_used DESC, carrier_id");
    }

    /** 택배사 등록: 입력을 검사해 넣고 새 택배사 번호를 돌려줌. 대행사 택배사 코드가 겹치면 오류 */
    public long add(Carrier c, long workerId) {
        c = checked(c);
        try {
            jdbc.update("INSERT INTO carrier (carrier_name, provider_carrier_code, delivery_lookup_url, is_used, created_by, updated_by) VALUES (?,?,?,?,?,?)",
                    c.name(), c.providerCode(), c.lookupUrl(), c.used(), workerId, workerId);
        } catch (DuplicateKeyException e) {
            throw duplicate();
        }
        return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    /** 택배사 정보 고치기. 없으면 CARRIER_NOT_FOUND, 대행사 택배사 코드가 겹치면 오류 */
    public void change(long carrierId, Carrier c, long workerId) {
        c = checked(c);
        try {
            if (jdbc.update("UPDATE carrier SET carrier_name = ?, provider_carrier_code = ?, delivery_lookup_url = ?, is_used = ?, updated_at = NOW(), updated_by = ? "
                    + "WHERE carrier_id = ?", c.name(), c.providerCode(), c.lookupUrl(), c.used(), workerId, carrierId) == 0)
                throw ApiException.notFound("CARRIER_NOT_FOUND", "택배사를 찾을 수 없습니다");
        } catch (DuplicateKeyException e) {
            throw duplicate();
        }
    }

    /** 택배사 입력 검사: 이름 100자·코드 200자 안, 조회 주소는 http(s) 주소이고 {tracking_number} 자리가 있어야 함. 사용 여부를 비우면 사용으로 */
    private static Carrier checked(Carrier c) {
        String name = Rules.trimToNull(c.name()), code = Rules.trimToNull(c.providerCode()), url = Rules.trimToNull(c.lookupUrl());
        Rules.check(name != null && name.length() <= 100, "INVALID_CARRIER_NAME", "택배사 이름을 100자 안으로 적어 주세요");
        Rules.check(code != null && code.length() <= 200, "INVALID_PROVIDER_CODE", "대행사 택배사 코드를 적어 주세요");
        // 손님 화면에 링크로 나가므로 웹 주소만 받음(◆)
        Rules.check(url == null || url.length() <= 500 && url.matches("https?://\\S+") && url.contains(PLACE), "INVALID_LOOKUP_URL",
                "조회 주소는 https://로 시작하고, 송장번호 자리에 " + PLACE + "를 넣어 주세요");
        return new Carrier(name, code, url, c.used() == null || c.used());
    }

    /** 대행사 택배사 코드가 이미 있을 때의 DUPLICATE_PROVIDER_CODE 오류를 만듦 */
    private static ApiException duplicate() {
        return ApiException.conflict("DUPLICATE_PROVIDER_CODE", "이미 등록된 대행사 택배사 코드입니다");
    }
}
