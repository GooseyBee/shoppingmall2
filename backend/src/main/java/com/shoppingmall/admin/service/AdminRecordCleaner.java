package com.shoppingmall.admin.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import lombok.extern.slf4j.Slf4j;

/**
 * 매일 새벽 3시 20분: 중지일시에서 3년 지난 관리자 이름 지우기(D279·D284) → 2년 지난 접속기록(D273)·3년 지난 권한변경이력 삭제(조건 259).
 * 삭제는 평소 서버 계정으로는 할 수 없어서 삭제용 계정(shop_cleaner)으로 한다.
 */
@Slf4j
@Component
public class AdminRecordCleaner {

    static final int ACCESS_LOG_YEARS = 2, PERMISSION_HISTORY_YEARS = 3, NAME_YEARS = 3;
    static final String REMOVED_NAME = "퇴사자";

    private final JdbcTemplate jdbc;
    private final JdbcTemplate cleaner;

    /** 평소 DB 연결(jdbc)과, 삭제용 계정 shop_cleaner로 접속하는 연결(cleaner)을 만든다 */
    public AdminRecordCleaner(JdbcTemplate jdbc, @Value("${spring.datasource.url}") String url, @Value("${admin.cleaner-password}") String password) {
        this.jdbc = jdbc;
        this.cleaner = new JdbcTemplate(new DriverManagerDataSource(url, "shop_cleaner", password));   // 하루 한 번이라 연결을 쌓아 두지 않음
    }

    /** 매일 3시 20분에 실행: 이름 지우기와 기한 지난 기록 삭제를 하고, 바뀐 것이 있으면 로그를 남긴다 */
    @Scheduled(cron = "0 20 3 * * *", zone = "Asia/Seoul")
    public void run() {
        int names = removeNames(), rows = deleteExpired(cleaner);
        if (names + rows > 0) log.info("관리자 기록 정리: 이름 {}명, 기한 지난 기록 {}줄", names, rows);
    }

    /** 중지한 지 3년 지난 관리자의 이름을 "퇴사자"로 바꾸고 2단계 인증 값을 지운다. 바꾼 사람 수를 돌려준다 */
    int removeNames() {
        return jdbc.update("UPDATE admin SET admin_name = ?, two_factor_secret = NULL, two_factor_created_at = NULL, two_factor_last_used_step = NULL, "
                + "personal_data_removed_at = NOW(), updated_at = NOW(), updated_by = NULL WHERE admin_status_code = 'SUSPENDED' "
                + "AND personal_data_removed_at IS NULL AND admin_suspended_at < NOW() - INTERVAL ? YEAR", REMOVED_NAME, NAME_YEARS);
    }

    /** 2년 지난 접속기록과 3년 지난 권한변경이력을 지우고, 지운 줄 수를 돌려준다 */
    static int deleteExpired(JdbcTemplate db) {
        return db.update("DELETE FROM admin_access_log WHERE accessed_at < NOW() - INTERVAL ? YEAR", ACCESS_LOG_YEARS)
                + db.update("DELETE FROM admin_permission_change_history WHERE permission_changed_at < NOW() - INTERVAL ? YEAR", PERMISSION_HISTORY_YEARS);
    }
}
