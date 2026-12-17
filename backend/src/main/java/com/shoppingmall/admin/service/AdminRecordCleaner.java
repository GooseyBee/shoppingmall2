package com.shoppingmall.admin.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import lombok.extern.slf4j.Slf4j;

/**
 * 매일 새벽 3시 20분: 중지 3년 지난 관리자 이름 지우기(D279) → 2년 지난 접속기록(D273)·3년 지난 권한변경이력 삭제(조건 259).
 * 중지한 날이 권한변경이력에만 있어서 이름을 먼저 지우고, 이름을 아직 안 지운 사람의 중지 이력은 남긴다.
 * 삭제는 평소 서버 계정으로는 할 수 없어서 삭제용 계정(shop_cleaner)으로 한다.
 */
@Slf4j
@Component
public class AdminRecordCleaner {

    static final int ACCESS_LOG_YEARS = 2, PERMISSION_HISTORY_YEARS = 3, NAME_YEARS = 3;
    static final String REMOVED_NAME = "퇴사자";

    private final JdbcTemplate jdbc;
    private final JdbcTemplate cleaner;

    public AdminRecordCleaner(JdbcTemplate jdbc, @Value("${spring.datasource.url}") String url, @Value("${admin.cleaner-password}") String password) {
        this.jdbc = jdbc;
        this.cleaner = new JdbcTemplate(new DriverManagerDataSource(url, "shop_cleaner", password));   // 하루 한 번이라 연결을 쌓아 두지 않음
    }

    @Scheduled(cron = "0 20 3 * * *", zone = "Asia/Seoul")
    public void run() {
        int names = removeNames(), rows = deleteExpired(cleaner);
        if (names + rows > 0) log.info("관리자 기록 정리: 이름 {}명, 기한 지난 기록 {}줄", names, rows);
    }

    int removeNames() {
        return jdbc.update("UPDATE admin a JOIN (SELECT target_admin_id, MAX(permission_changed_at) AS suspended_at FROM admin_permission_change_history "
                + "WHERE permission_change_type_code = 'SUSPEND' GROUP BY target_admin_id) h ON h.target_admin_id = a.admin_id "
                + "SET a.admin_name = ?, a.two_factor_secret = NULL, a.two_factor_created_at = NULL, a.personal_data_removed_at = NOW(), "
                + "a.updated_at = NOW(), a.updated_by = NULL WHERE a.admin_status_code = 'SUSPENDED' AND a.personal_data_removed_at IS NULL "
                + "AND h.suspended_at < NOW() - INTERVAL ? YEAR", REMOVED_NAME, NAME_YEARS);
    }

    static int deleteExpired(JdbcTemplate db) {
        return db.update("DELETE FROM admin_access_log WHERE accessed_at < NOW() - INTERVAL ? YEAR", ACCESS_LOG_YEARS)
                + db.update("DELETE h FROM admin_permission_change_history h WHERE h.permission_changed_at < NOW() - INTERVAL ? YEAR "
                + "AND NOT (h.permission_change_type_code = 'SUSPEND' AND EXISTS (SELECT 1 FROM admin a WHERE a.admin_id = h.target_admin_id "
                + "AND a.admin_status_code = 'SUSPENDED' AND a.personal_data_removed_at IS NULL))", PERMISSION_HISTORY_YEARS);
    }
}
