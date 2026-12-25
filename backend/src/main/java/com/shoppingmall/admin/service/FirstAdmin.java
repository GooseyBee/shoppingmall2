package com.shoppingmall.admin.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.shoppingmall.admin.AdminPrincipal;
import com.shoppingmall.member.service.Rules;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 관리자가 한 명도 없는 새 DB에서만 .env의 ADMIN_INIT_* 값으로 전체 관리 관리자 1명을 만든다(조건 267).
 * 발급한 사람이 없어서 이력의 작업자는 자기 자신으로 적는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FirstAdmin implements ApplicationRunner {

    private final JdbcTemplate jdbc;
    private final PasswordEncoder encoder;
    private final PermissionHistory history;
    @Value("${admin.init-login-id}")
    private String loginId;
    @Value("${admin.init-name}")
    private String name;
    @Value("${admin.init-password}")
    private String password;

    /** 서버가 켜진 뒤 한 번: 관리자가 없고 ADMIN_INIT_LOGIN_ID가 있으면, 아이디·비밀번호를 확인하고 전체 관리 역할의 첫 관리자를 만든다 */
    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (loginId.isBlank() || jdbc.queryForObject("SELECT COUNT(*) FROM admin", Integer.class) > 0) return;
        Rules.check(Rules.LOGIN_ID.matcher(loginId).matches(), "INVALID_LOGIN_ID", "ADMIN_INIT_LOGIN_ID는 영문 소문자와 숫자 4~16자입니다");
        Rules.password(password);
        long role = jdbc.queryForObject("SELECT admin_role_id FROM admin_role WHERE admin_role_code = ?", Long.class, AdminPrincipal.FULL);
        jdbc.update("INSERT INTO admin (admin_login_identifier, admin_name, admin_password_hash, admin_password_changed_at) "
                + "VALUES (?,?,?,NOW())", loginId, name, encoder.encode(password));
        long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        jdbc.update("INSERT INTO admin_role_assignment (admin_id, admin_role_id) VALUES (?,?)", id, role);
        history.account("ACCOUNT_CREATE", id, role, "첫 관리자", id);
        log.info("첫 전체 관리 관리자 {}를 만들었습니다. 로그인해서 2단계 인증을 등록하고 비밀번호를 바꾸세요", loginId);
    }
}
