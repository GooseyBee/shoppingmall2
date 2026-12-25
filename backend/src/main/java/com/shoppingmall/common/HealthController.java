package com.shoppingmall.common;

import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** 서버와 DB 연결 확인용. GET /api/health */
@RestController
public class HealthController {

    private final JdbcTemplate jdbc;

    /** DB를 확인할 JdbcTemplate을 받는다 */
    public HealthController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** MySQL 버전과 표 개수를 읽어 {status: UP, mysql, tables}로 돌려준다(DB가 안 되면 오류) */
    @GetMapping("/api/health")
    public Map<String, Object> health() {
        String version = jdbc.queryForObject("SELECT VERSION()", String.class);
        Integer tables = jdbc.queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name <> 'flyway_schema_history'",
                Integer.class);
        return Map.of("status", "UP", "mysql", version, "tables", tables);
    }
}
