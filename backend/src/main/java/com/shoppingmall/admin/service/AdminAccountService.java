package com.shoppingmall.admin.service;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shoppingmall.admin.AdminPrincipal;
import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.member.service.Rules;

import lombok.RequiredArgsConstructor;

/** 관리자 계정 발급·역할 더하기·빼기·중지·다시 사용·초기화(화면 2). 발급부터 다시 사용까지는 같은 처리 안에서 권한변경이력을 남김(조건 257) */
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

    /** 계정 발급·비밀번호 초기화 결과: 관리자 번호, 아이디, 한 번만 보여 줄 임시 비밀번호 */
    public record Issued(long adminId, String loginId, String temporaryPassword) {
    }

    /** roles: 맡은 역할번호 → 역할코드 */
    private record Target(long id, String loginId, SortedMap<Long, String> roles, String status, boolean removed) {
    }

    /** 관리자 계정 전체 목록을 돌려준다. 계정마다 맡은 역할·잠금 여부·2단계 인증 등록 여부·이름 지움 여부를 붙인다 */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> list() {
        var roles = new HashMap<Long, List<Map<String, Object>>>();
        for (var r : jdbc.queryForList("SELECT ra.admin_id AS adminId, r.admin_role_id AS roleId, r.admin_role_name AS name FROM admin_role_assignment ra "
                + "JOIN admin_role r USING (admin_role_id) ORDER BY r.admin_role_id"))
            roles.computeIfAbsent((Long) r.remove("adminId"), k -> new ArrayList<>()).add(r);
        var list = jdbc.queryForList("SELECT a.admin_id AS adminId, a.admin_login_identifier AS loginId, a.admin_name AS name, "
                + "a.admin_status_code AS statusCode, a.last_login_at AS lastLoginAt, "
                + "COALESCE(a.locked_until_at > NOW(), FALSE) = 1 AS locked, a.two_factor_secret IS NOT NULL AS twoFactorRegistered, "
                + "a.personal_data_removed_at IS NOT NULL AS removed FROM admin a ORDER BY a.admin_status_code, a.admin_id");
        for (var a : list) a.put("roles", roles.getOrDefault((Long) a.get("adminId"), List.of()));
        return list;
    }

    /** 역할 1개 이상(조건 281). 첫 역할은 ACCOUNT_CREATE 줄에, 함께 준 다른 역할은 ROLE_ADD 줄에 적음(조건 257) */
    public Issued issue(String loginId, String name, List<Long> roleIds, AdminPrincipal by) {
        Rules.check(loginId != null && LOGIN_ID.matcher(loginId).matches(), "INVALID_LOGIN_ID", "아이디는 영문 소문자와 숫자 4~16자입니다");
        String n = Rules.trimToNull(name);
        Rules.check(n != null && n.length() <= 100, "INVALID_NAME", "이름을 입력해 주세요");
        var wanted = wantedRoles(roleIds);
        wanted.forEach(this::usableRole);
        if (jdbc.queryForObject("SELECT COUNT(*) FROM admin WHERE admin_login_identifier = ?", Integer.class, loginId) > 0)
            throw ApiException.conflict("DUPLICATE_LOGIN_ID", "이미 쓰는 아이디입니다");
        String pw = temporaryPassword();
        jdbc.update("INSERT INTO admin (admin_login_identifier, admin_name, admin_password_hash, admin_password_changed_at, "
                + "created_by, updated_by) VALUES (?,?,?,NOW(),?,?)", loginId, n, encoder.encode(pw), by.adminId(), by.adminId());
        long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        String type = "ACCOUNT_CREATE";
        for (long role : wanted) {
            assign(id, role, by);
            history.account(type, id, role, null, by.adminId());
            type = "ROLE_ADD";
        }
        return new Issued(id, loginId, pw);
    }

    /** 맡을 역할 모두를 받아 달라진 것만 더하고 빼며, 하나마다 이력 1줄(조건 257). 로그인해 있어도 바로 적용 */
    public int changeRoles(long adminId, List<Long> roleIds, String reason, AdminPrincipal by) {
        Target t = other(adminId, by);
        var after = wantedRoles(roleIds);
        var before = t.roles().keySet();
        if (after.equals(before)) throw ApiException.conflict("SAME_ROLE", "바뀐 역할이 없습니다");
        if (after.stream().noneMatch(r -> AdminPrincipal.FULL.equals(t.roles().get(r)))) keepOneFull(t);
        int changed = 0;
        for (long role : after) if (!before.contains(role)) {
            usableRole(role);
            assign(adminId, role, by);
            history.account("ROLE_ADD", adminId, role, reason, by.adminId());
            changed++;
        }
        for (long role : before) if (!after.contains(role)) {
            jdbc.update("DELETE FROM admin_role_assignment WHERE admin_id = ? AND admin_role_id = ?", adminId, role);
            history.account("ROLE_REMOVE", adminId, role, reason, by.adminId());
            changed++;
        }
        return changed;
    }

    /** 다른 관리자 계정을 사용 중지한다. 마지막 전체 관리 관리자는 중지할 수 없고, 권한변경이력에 SUSPEND를 남긴다 */
    public void suspend(long adminId, String reason, AdminPrincipal by) {
        Target t = other(adminId, by);
        if (!t.status().equals("ACTIVE")) throw ApiException.conflict("ALREADY_SUSPENDED", "이미 중지된 계정입니다");
        keepOneFull(t);
        status(adminId, "SUSPENDED", by);
        history.account("SUSPEND", adminId, null, reason, by.adminId());
    }

    /** 중지된 계정을 다시 사용으로 바꾼다. 이름을 지운 계정이나 꺼진 역할이 있으면 거절하고, 이력에 REACTIVATE를 남긴다 */
    public void reactivate(long adminId, String reason, AdminPrincipal by) {
        Target t = other(adminId, by);
        if (t.status().equals("ACTIVE")) throw ApiException.conflict("ALREADY_ACTIVE", "이미 사용 중인 계정입니다");
        if (t.removed()) throw ApiException.conflict("NAME_REMOVED", "중지한 지 3년이 지나 이름을 지운 계정입니다. 새 계정을 발급해 주세요");
        wantedRoles(t.roles().keySet()).forEach(this::usableRole);
        status(adminId, "ACTIVE", by);
        history.account("REACTIVATE", adminId, null, reason, by.adminId());
    }

    /** 비밀번호를 잊었을 때(D278). 다음 로그인 때 바꿔야 하고, 잠금도 풀린다(조건 268) */
    public Issued resetPassword(long adminId, AdminPrincipal by) {
        Target t = activeOther(adminId, by);
        String pw = temporaryPassword();
        jdbc.update("UPDATE admin SET admin_password_hash = ?, admin_password_changed_at = NOW(), is_password_change_required = TRUE, "
                + "login_failure_count = 0, locked_until_at = NULL, updated_at = NOW(), updated_by = ? WHERE admin_id = ?",
                encoder.encode(pw), by.adminId(), adminId);
        return new Issued(adminId, t.loginId(), pw);
    }

    /** 휴대폰을 잃어버렸을 때(5-7 ★2). 다음 로그인 때 QR을 다시 등록하고, 잠금도 풀린다(조건 268) */
    public void resetTwoFactor(long adminId, AdminPrincipal by) {
        activeOther(adminId, by);
        jdbc.update("UPDATE admin SET two_factor_secret = NULL, two_factor_created_at = NULL, two_factor_last_used_step = NULL, "
                + "login_failure_count = 0, locked_until_at = NULL, updated_at = NOW(), updated_by = ? WHERE admin_id = ?",
                by.adminId(), adminId);
    }

    // ───────── 도우미 ─────────

    /** 바꿀 대상 관리자를 잠그고 읽는다. 자기 계정이면 거절하고, 없으면 "관리자를 찾을 수 없음" 오류 */
    private Target other(long adminId, AdminPrincipal by) {
        // FULL 역할 줄을 먼저 잠가서, 관리자 둘이 동시에 서로를 중지해도 한 명씩 차례로 처리한다
        jdbc.queryForList("SELECT admin_role_id FROM admin_role WHERE admin_role_code = 'FULL' FOR UPDATE");
        if (adminId == by.adminId()) throw ApiException.conflict("SELF", "자기 계정은 다른 전체 관리 관리자가 바꿔야 합니다");
        var roles = new TreeMap<Long, String>();
        jdbc.query("SELECT r.admin_role_id, r.admin_role_code FROM admin_role_assignment ra JOIN admin_role r USING (admin_role_id) WHERE ra.admin_id = ? FOR UPDATE OF ra",
                rs -> { roles.put(rs.getLong(1), rs.getString(2)); }, adminId);
        return jdbc.query("SELECT admin_login_identifier, admin_status_code, personal_data_removed_at FROM admin WHERE admin_id = ? FOR UPDATE",
                (r, i) -> new Target(adminId, r.getString(1), roles, r.getString(2), r.getObject(3) != null), adminId)
                .stream().findFirst().orElseThrow(() -> ApiException.notFound("ADMIN_NOT_FOUND", "관리자를 찾을 수 없습니다"));
    }

    /** 바꿀 대상이 사용 중인 계정일 때만 돌려준다(중지된 계정이면 오류) */
    private Target activeOther(long adminId, AdminPrincipal by) {
        Target t = other(adminId, by);
        if (!t.status().equals("ACTIVE")) throw ApiException.conflict("ALREADY_SUSPENDED", "중지된 계정입니다. 먼저 다시 사용으로 바꿔 주세요");
        return t;
    }

    /** 사용 중인 전체 관리 관리자가 늘 1명 이상(조건 255). 다른 처리가 방금 바꾼 것도 보이게 잠그고 읽는다 */
    private void keepOneFull(Target t) {
        if (!t.roles().containsValue(AdminPrincipal.FULL) || !t.status().equals("ACTIVE")) return;
        if (jdbc.queryForList("SELECT a.admin_id FROM admin a JOIN admin_role_assignment ra USING (admin_id) JOIN admin_role r USING (admin_role_id) "
                + "WHERE r.admin_role_code = ? AND a.admin_status_code = 'ACTIVE' AND a.admin_id <> ? FOR UPDATE",
                Long.class, AdminPrincipal.FULL, t.id()).isEmpty())
            throw ApiException.conflict("LAST_FULL_ADMIN", "전체 관리 관리자가 적어도 1명은 있어야 합니다");
    }

    /** 번호 순서로(둘이 동시에 바꿔도 같은 순서로 잠그게). 사용 중인 관리자는 역할이 1개 이상(조건 281) */
    private static TreeSet<Long> wantedRoles(Collection<Long> roleIds) {
        Rules.check(roleIds != null && !roleIds.isEmpty() && roleIds.stream().noneMatch(Objects::isNull), "INVALID_ROLE", "역할을 1개 이상 골라 주세요");
        return new TreeSet<>(roleIds);
    }

    /** 관리자에게 역할 하나를 맡긴다(admin_role_assignment에 한 줄 넣음) */
    private void assign(long adminId, long roleId, AdminPrincipal by) {
        jdbc.update("INSERT INTO admin_role_assignment (admin_id, admin_role_id, created_by, updated_by) VALUES (?,?,?,?)", adminId, roleId, by.adminId(), by.adminId());
    }

    /** 역할이 있고 켜져 있는지 확인한다. 없거나 꺼진 역할이면 오류 */
    private void usableRole(long roleId) {
        var used = jdbc.queryForList("SELECT is_used FROM admin_role WHERE admin_role_id = ? FOR UPDATE", Boolean.class, roleId);
        Rules.check(!used.isEmpty() && used.get(0), "INVALID_ROLE", "없거나 꺼진 역할은 맡길 수 없습니다");
    }

    /** 관리자 상태(ACTIVE·SUSPENDED)를 바꾼다. 중지면 중지 시각을 적고, 다시 사용이면 비운다 */
    private void status(long adminId, String status, AdminPrincipal by) {
        jdbc.update("UPDATE admin SET admin_status_code = ?, admin_suspended_at = IF(? = 'SUSPENDED', NOW(), NULL), updated_at = NOW(), updated_by = ? "
                + "WHERE admin_id = ?", status, status, by.adminId(), adminId);
    }

    /** 영문 8 + 숫자 4, 12자(비밀번호 규칙 10~16자·2종류) */
    static String temporaryPassword() {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < 8; i++) s.append(LETTERS.charAt(RANDOM.nextInt(LETTERS.length())));
        for (int i = 0; i < 4; i++) s.append(DIGITS.charAt(RANDOM.nextInt(DIGITS.length())));
        return s.toString();
    }
}
