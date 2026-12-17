package com.shoppingmall.admin;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

/** 관리자접속기록에 1줄 더하기(D274). 고치거나 지우는 것은 DB 계정이 막는다(TableGrants) */
@Component
@RequiredArgsConstructor
public class AccessLog {

    private final JdbcTemplate jdbc;

    /** 로그인·로그인 실패·로그아웃 */
    public void login(Long adminId, String enteredId, String ip, Task task) {
        write(adminId, enteredId, ip, task, null, null, null, null, null, null);
    }

    void work(AdminWork w, String ip, Menu menu, Task task) {
        write(w.admin().adminId(), w.admin().loginId(), ip, task, menu, w.subjectType, w.subjectId, w.condition, w.quantity, w.reason);
    }

    public void write(Long adminId, String enteredId, String ip, Task task, Menu menu, String subjectType, Long subjectId,
                      String condition, Integer quantity, String reason) {
        jdbc.update("INSERT INTO admin_access_log (admin_id, entered_login_identifier, access_ip_address, admin_task_code, admin_menu_code, "
                        + "data_subject_type_code, data_subject_id, lookup_condition_content, target_quantity, view_reason) VALUES (?,?,?,?,?,?,?,?,?,?)",
                adminId, enteredId, ip, task.name(), menu == null ? null : menu.name(), subjectType, subjectId, condition, quantity, reason);
    }
}
