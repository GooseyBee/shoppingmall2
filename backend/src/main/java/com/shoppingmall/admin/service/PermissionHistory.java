package com.shoppingmall.admin.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.member.service.Rules;

import lombok.RequiredArgsConstructor;

/** 관리자권한변경이력에 1줄 더하기(조건 257·258, 고시 제5조 3항). 사유는 선택 */
@Component
@RequiredArgsConstructor
class PermissionHistory {

    private final JdbcTemplate jdbc;

    void account(String type, long targetAdminId, Long previousRoleId, Long changedRoleId, String reason, long workerId) {
        write(type, targetAdminId, null, previousRoleId, changedRoleId, null, reason, workerId);
    }

    void permission(String type, long roleId, long permissionId, String reason, long workerId) {
        write(type, null, roleId, null, null, permissionId, reason, workerId);
    }

    private void write(String type, Long admin, Long role, Long previous, Long changed, Long permission, String reason, long worker) {
        String why = Rules.trimToNull(reason);
        if (why != null && why.length() > 1000) throw ApiException.badRequest("REASON_TOO_LONG", "사유는 1000자까지 쓸 수 있습니다");
        jdbc.update("INSERT INTO admin_permission_change_history (permission_change_type_code, target_admin_id, target_admin_role_id, "
                + "previous_admin_role_id, changed_admin_role_id, admin_permission_id, permission_change_reason, worker_id, created_by, updated_by) "
                + "VALUES (?,?,?,?,?,?,?,?,?,?)", type, admin, role, previous, changed, permission, why, worker, worker, worker);
    }
}
