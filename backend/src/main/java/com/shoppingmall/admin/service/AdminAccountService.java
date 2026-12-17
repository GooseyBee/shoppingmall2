package com.shoppingmall.admin.service;

import java.security.SecureRandom;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shoppingmall.admin.AdminPrincipal;
import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.member.service.Rules;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** 관리자 계정 발급·역할 변경·중지·다시 사용·초기화(화면 2). 발급부터 다시 사용까지는 같은 처리 안에서 권한변경이력 1줄(조건 257) */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class AdminAccountService {

    /** 영문 소문자·숫자 4~16자, 손님 아이디와 같음(조건 248, D282) */
    private static final Pattern LOGIN_ID = Rules.LOGIN_ID;
    private static final String LETTERS = "abcdefghjkmnpqrstuvwxyz", DIGITS = "23456789";   // 헷갈리는 글자(i l o 0 1)는 뺌
    private static final SecureRandom RANDOM = new SecureRandom();

    private final JdbcTemplate jdbc;
    private final PasswordEncoder encoder;
    private final PermissionHistory history;

    public record Issued(long adminId, String loginId, String temporaryPassword) {
    }

    private record Target(long id, String loginId, long roleId, String roleCode, String status, boolean removed) {
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> list() {
        return jdbc.queryForList("SELECT a.admin_id AS adminId, a.admin_login_identifier AS loginId, a.admin_name AS name, a.admin_role_id AS roleId, "
                + "r.admin_role_name AS roleName, a.admin_status_code AS statusCode, a.last_login_at AS lastLoginAt, "
                + "COALESCE(a.locked_until_at > NOW(), FALSE) = 1 AS locked, a.two_factor_secret IS NOT NULL AS twoFactorRegistered, "
                + "a.personal_data_removed_at IS NOT NULL AS removed FROM admin a JOIN admin_role r USING (admin_role_id) "
                + "ORDER BY a.admin_status_code, a.admin_id");
    }

    public Issued issue(String loginId, String name, Long roleId, AdminPrincipal by) {
        Rules.check(loginId != null && LOGIN_ID.matcher(loginId).matches(), "INVALID_LOGIN_ID", "아이디는 영문 소문자와 숫자 4~16자입니다");
        String n = Rules.trimToNull(name);
        Rules.check(n != null && n.length() <= 100, "INVALID_NAME", "이름을 입력해 주세요");
        usableRole(roleId);
        if (jdbc.queryForObject("SELECT COUNT(*) FROM admin WHERE admin_login_identifier = ?", Integer.class, loginId) > 0)
            throw ApiException.conflict("DUPLICATE_LOGIN_ID", "이미 쓰는 아이디입니다");
        String pw = temporaryPassword();
        jdbc.update("INSERT INTO admin (admin_login_identifier, admin_name, admin_password_hash, admin_password_changed_at, admin_role_id, "
                + "created_by, updated_by) VALUES (?,?,?,NOW(),?,?,?)", loginId, n, encoder.encode(pw), roleId, by.adminId(), by.adminId());
        long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        history.account("ACCOUNT_CREATE", id, null, roleId, null, by.adminId());
        return new Issued(id, loginId, pw);
    }

    public void changeRole(long adminId, Long roleId, String reason, AdminPrincipal by) {
        Target t = other(adminId, by);
        usableRole(roleId);
        if (t.roleId() == roleId) throw ApiException.conflict("SAME_ROLE", "이미 그 역할입니다");
        keepOneFull(t);
        jdbc.update("UPDATE admin SET admin_role_id = ?, updated_at = NOW(), updated_by = ? WHERE admin_id = ?", roleId, by.adminId(), adminId);
        history.account("ROLE_CHANGE", adminId, t.roleId(), roleId, reason, by.adminId());
    }

    public void suspend(long adminId, String reason, AdminPrincipal by) {
        Target t = other(adminId, by);
        if (!t.status().equals("ACTIVE")) throw ApiException.conflict("ALREADY_SUSPENDED", "이미 중지된 계정입니다");
        keepOneFull(t);
        status(adminId, "SUSPENDED", by);
        history.account("SUSPEND", adminId, null, null, reason, by.adminId());
    }

    public void reactivate(long adminId, String reason, AdminPrincipal by) {
        Target t = other(adminId, by);
        if (t.status().equals("ACTIVE")) throw ApiException.conflict("ALREADY_ACTIVE", "이미 사용 중인 계정입니다");
        if (t.removed()) throw ApiException.conflict("NAME_REMOVED", "중지한 지 3년이 지나 이름을 지운 계정입니다. 새 계정을 발급해 주세요");
        usableRole(t.roleId());
        status(adminId, "ACTIVE", by);
        history.account("REACTIVATE", adminId, null, null, reason, by.adminId());
    }

    /** 비밀번호를 잊었을 때(D278). 다음 로그인 때 바꿔야 하고, 잠금도 풀린다(◆) */
    public Issued resetPassword(long adminId, AdminPrincipal by) {
        Target t = activeOther(adminId, by);
        String pw = temporaryPassword();
        jdbc.update("UPDATE admin SET admin_password_hash = ?, admin_password_changed_at = NOW(), is_password_change_required = TRUE, "
                + "login_failure_count = 0, locked_until_at = NULL, updated_at = NOW(), updated_by = ? WHERE admin_id = ?",
                encoder.encode(pw), by.adminId(), adminId);
        log.info("관리자 비밀번호 초기화: {} → {}", by.loginId(), t.loginId());   // 접속기록에 대상 관리자를 적을 칸이 없음(설계에 알릴 것)
        return new Issued(adminId, t.loginId(), pw);
    }

    /** 휴대폰을 잃어버렸을 때(5-7 ★2). 다음 로그인 때 QR을 다시 등록 */
    public void resetTwoFactor(long adminId, AdminPrincipal by) {
        Target t = activeOther(adminId, by);
        jdbc.update("UPDATE admin SET two_factor_secret = NULL, two_factor_created_at = NULL, updated_at = NOW(), updated_by = ? WHERE admin_id = ?",
                by.adminId(), adminId);
        log.info("관리자 2단계 인증 초기화: {} → {}", by.loginId(), t.loginId());
    }

    // ───────── 도우미 ─────────

    private Target other(long adminId, AdminPrincipal by) {
        // FULL 역할 줄을 먼저 잠가서, 관리자 둘이 동시에 서로를 중지해도 한 명씩 차례로 처리한다
        jdbc.queryForList("SELECT admin_role_id FROM admin_role WHERE admin_role_code = 'FULL' FOR UPDATE");
        if (adminId == by.adminId()) throw ApiException.conflict("SELF", "자기 계정은 다른 전체 관리 관리자가 바꿔야 합니다");
        return jdbc.query("SELECT a.admin_login_identifier, a.admin_role_id, r.admin_role_code, a.admin_status_code, a.personal_data_removed_at "
                        + "FROM admin a JOIN admin_role r USING (admin_role_id) WHERE a.admin_id = ? FOR UPDATE OF a",
                (r, i) -> new Target(adminId, r.getString(1), r.getLong(2), r.getString(3), r.getString(4), r.getObject(5) != null), adminId)
                .stream().findFirst().orElseThrow(() -> ApiException.notFound("ADMIN_NOT_FOUND", "관리자를 찾을 수 없습니다"));
    }

    private Target activeOther(long adminId, AdminPrincipal by) {
        Target t = other(adminId, by);
        if (!t.status().equals("ACTIVE")) throw ApiException.conflict("ALREADY_SUSPENDED", "중지된 계정입니다. 먼저 다시 사용으로 바꿔 주세요");
        return t;
    }

    /** 사용 중인 전체 관리 관리자가 늘 1명 이상(조건 255). 다른 처리가 방금 바꾼 것도 보이게 잠그고 읽는다 */
    private void keepOneFull(Target t) {
        if (!t.roleCode().equals(AdminPrincipal.FULL) || !t.status().equals("ACTIVE")) return;
        if (jdbc.queryForList("SELECT admin_id FROM admin WHERE admin_role_id = ? AND admin_status_code = 'ACTIVE' AND admin_id <> ? FOR UPDATE",
                Long.class, t.roleId(), t.id()).isEmpty())
            throw ApiException.conflict("LAST_FULL_ADMIN", "전체 관리 관리자가 적어도 1명은 있어야 합니다");
    }

    private void usableRole(Long roleId) {
        var used = roleId == null ? List.<Boolean>of()
                : jdbc.queryForList("SELECT is_used FROM admin_role WHERE admin_role_id = ? FOR UPDATE", Boolean.class, roleId);
        Rules.check(!used.isEmpty() && used.get(0), "INVALID_ROLE", "역할을 골라 주세요");
    }

    private void status(long adminId, String status, AdminPrincipal by) {
        jdbc.update("UPDATE admin SET admin_status_code = ?, updated_at = NOW(), updated_by = ? WHERE admin_id = ?", status, by.adminId(), adminId);
    }

    /** 영문 8 + 숫자 4, 12자(비밀번호 규칙 10~16자·2종류) */
    static String temporaryPassword() {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < 8; i++) s.append(LETTERS.charAt(RANDOM.nextInt(LETTERS.length())));
        for (int i = 0; i < 4; i++) s.append(DIGITS.charAt(RANDOM.nextInt(DIGITS.length())));
        return s.toString();
    }
}
