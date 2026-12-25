package com.shoppingmall.common.code;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.shoppingmall.common.web.ApiException;

import lombok.RequiredArgsConstructor;

/** 코드 칸은 code 테이블 해당 그룹에 등록된(사용 중인) 값만 허용(각 표 무결성 '코드 컬럼' 규칙) */
@Service
@RequiredArgsConstructor
public class CodeService {

    private final JdbcTemplate jdbc;

    /** code 표의 그룹(group)에 사용 중인 코드(code)가 있으면 true */
    public boolean exists(String group, String code) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM code WHERE code_group_code = ? AND code = ? AND is_used = TRUE",
                Integer.class, group, code);
        return n != null && n > 0;
    }

    /** 값이 비어 있으면 통과(선택 칸), 있으면 등록된 코드여야 함 */
    public void require(String group, String code, String what) {
        if (code != null && !exists(group, code))
            throw ApiException.badRequest("INVALID_CODE", what + " 값이 올바르지 않습니다");
    }

    /** 코드 → 화면 이름(code_name). 그룹 하나를 정렬순번 순서로 읽는다 */
    public Map<String, String> names(String group) {
        Map<String, String> m = new LinkedHashMap<>();
        jdbc.query("SELECT code, code_name FROM code WHERE code_group_code = ? ORDER BY sort_sequence",
                rs -> { m.put(rs.getString(1), rs.getString(2)); }, group);
        return m;
    }
}
