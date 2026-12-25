package com.shoppingmall.admin.service;

import java.util.*;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shoppingmall.admin.AdminPrincipal;
import com.shoppingmall.common.code.CodeService;
import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.member.service.Rules;

import lombok.RequiredArgsConstructor;

/** 역할과 권한(화면 3). 역할을 새로 만드는 기능은 없음(5-7 ★4) */
@Service
@RequiredArgsConstructor
@Transactional
public class AdminRoleService {

    private final JdbcTemplate jdbc;
    private final CodeService codes;
    private final PermissionHistory history;

    /** 역할 전체(역할마다 켜진 권한 번호 포함)와 메뉴·작업 이름표, 권한 전체 목록을 돌려준다 */
    @Transactional(readOnly = true)
    public Map<String, Object> all() {
        var roles = jdbc.queryForList("SELECT admin_role_id AS roleId, admin_role_code AS code, admin_role_name AS name, "
                + "admin_role_description AS description, is_used AS used FROM admin_role ORDER BY admin_role_id");
        for (var r : roles) r.put("permissionIds", permissionIds(((Number) r.get("roleId")).longValue()));
        return Map.of("roles", roles, "menus", codes.names("ADMIN_MENU"), "tasks", codes.names("ADMIN_TASK"),
                "permissions", jdbc.queryForList("SELECT admin_permission_id AS permissionId, admin_permission_name AS name, "
                        + "admin_menu_code AS menuCode, admin_task_code AS taskCode FROM admin_permission ORDER BY admin_permission_id"));
    }

    /** 체크한 권한 모두를 받아 달라진 것만 바꾸고 하나마다 이력 1줄(조건 257). 그 역할의 관리자 모두에게 바로 적용 */
    public int savePermissions(long roleId, List<Long> wanted, String reason, AdminPrincipal by) {
        lockEditable(roleId);
        Rules.check(wanted != null && !wanted.contains(null), "INVALID_INPUT", "권한 목록을 보내 주세요");
        Set<Long> before = new TreeSet<>(permissionIds(roleId)), after = new TreeSet<>(wanted);
        Map<Long, String> known = new HashMap<>();
        jdbc.query("SELECT admin_permission_id, CONCAT(admin_menu_code, ':', admin_task_code) FROM admin_permission",
                rs -> { known.put(rs.getLong(1), rs.getString(2)); });
        for (long p : after) {
            String k = known.get(p);
            Rules.check(k != null, "INVALID_PERMISSION", "없는 권한입니다");
            // 받은 사람이 자기 권한을 늘리지 못하게 '관리자' 메뉴는 보기만(◆)
            Rules.check(!k.startsWith("ADMIN:") || k.equals("ADMIN:VIEW"), "FULL_ONLY_PERMISSION", "관리자 메뉴는 보기 권한만 줄 수 있습니다");
        }
        int changed = 0;
        for (long p : after) if (!before.contains(p)) {
            jdbc.update("INSERT INTO admin_role_permission (admin_role_id, admin_permission_id, created_by, updated_by) VALUES (?,?,?,?)",
                    roleId, p, by.adminId(), by.adminId());
            history.permission("PERMISSION_ADD", roleId, p, reason, by.adminId());
            changed++;
        }
        for (long p : before) if (!after.contains(p)) {
            jdbc.update("DELETE FROM admin_role_permission WHERE admin_role_id = ? AND admin_permission_id = ?", roleId, p);
            history.permission("PERMISSION_REMOVE", roleId, p, reason, by.adminId());
            changed++;
        }
        return changed;
    }

    /** 새 관리자에게 줄 수 있는 역할인지. 맡은 사용 중인 관리자가 있으면 끌 수 없음(조건 255) */
    public void setUsed(long roleId, boolean used, AdminPrincipal by) {
        lockEditable(roleId);
        if (!used && !jdbc.queryForList("SELECT a.admin_id FROM admin_role_assignment ra JOIN admin a USING (admin_id) "
                + "WHERE ra.admin_role_id = ? AND a.admin_status_code = 'ACTIVE' FOR UPDATE",
                Long.class, roleId).isEmpty())
            throw ApiException.conflict("ROLE_IN_USE", "이 역할을 맡은 관리자가 있어 끌 수 없습니다");
        jdbc.update("UPDATE admin_role SET is_used = ?, updated_at = NOW(), updated_by = ? WHERE admin_role_id = ?", used, by.adminId(), roleId);
    }

    /** 역할을 잠그고 읽는다. 없으면 "역할을 찾을 수 없음", 전체 관리 역할이면 바꿀 수 없다는 오류 */
    private void lockEditable(long roleId) {
        var code = jdbc.queryForList("SELECT admin_role_code FROM admin_role WHERE admin_role_id = ? FOR UPDATE", String.class, roleId);
        if (code.isEmpty()) throw ApiException.notFound("ROLE_NOT_FOUND", "역할을 찾을 수 없습니다");
        if (code.get(0).equals(AdminPrincipal.FULL)) throw ApiException.conflict("FULL_ROLE", "전체 관리 역할은 바꿀 수 없습니다");
    }

    /** 잠근 뒤의 지금 값을 읽음(같은 역할을 둘이 동시에 저장해도 이력이 어긋나지 않게) */
    private List<Long> permissionIds(long roleId) {
        return jdbc.queryForList("SELECT admin_permission_id FROM admin_role_permission WHERE admin_role_id = ? ORDER BY admin_permission_id FOR SHARE",
                Long.class, roleId);
    }
}
