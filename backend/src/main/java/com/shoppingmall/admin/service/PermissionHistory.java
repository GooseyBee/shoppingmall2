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

    /** roleId: 발급 때 준 역할, 더하거나 뺀 역할. 중지·다시 사용이면 null(D316) */
    void account(String type, long targetAdminId, Long roleId, String reason, long workerId) {
        write(type, targetAdminId, roleId, null, reason, workerId);
    }

    /** 역할의 권한을 더하거나 뺐을 때 1줄 남긴다(대상 관리자는 없음) */
    void permission(String type, long roleId, long permissionId, String reason, long workerId) {
        write(type, null, roleId, permissionId, reason, workerId);
    }

    /** 사유를 확인(1000자까지)하고 admin_permission_change_history에 1줄 넣는다 */
    private void write(String type, Long admin, Long role, Long permission, String reason, long worker) {
        String why = Rules.trimToNull(reason);
        if (why != null && why.length() > 1000) throw ApiException.badRequest("REASON_TOO_LONG", "사유는 1000자까지 쓸 수 있습니다");
        jdbc.update("INSERT INTO admin_permission_change_history (permission_change_type_code, target_admin_id, target_admin_role_id, "
                + "admin_permission_id, permission_change_reason, worker_id, created_by, updated_by) "
                + "VALUES (?,?,?,?,?,?,?,?)", type, admin, role, permission, why, worker, worker, worker);
    }
}
