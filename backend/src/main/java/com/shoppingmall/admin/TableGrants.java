package com.shoppingmall.admin;

import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.flywaydb.core.api.callback.Callback;
import org.flywaydb.core.api.callback.Context;
import org.flywaydb.core.api.callback.Event;
import org.springframework.stereotype.Component;

/**
 * 표를 만든 뒤 평소 서버 계정(shop)에게 표마다 권한을 준다(5-7).
 * 접속기록·권한변경이력은 더하기·보기만 줘서 서버가 뚫려도 기록을 고치거나 지울 수 없게 한다(조건 259·263, 고시 제8조 3항).
 * 새 표를 만들면 다음에 켤 때 자동으로 권한이 생긴다. 계정은 db/setup_users.sh가 만든다.
 */
@Component
public class TableGrants implements Callback {

    static final Set<String> RECORDS = Set.of("admin_access_log", "admin_permission_change_history");

    /** Flyway 이벤트 중 표 만들기(마이그레이션)가 끝난 뒤에만 실행한다 */
    @Override
    public boolean supports(Event event, Context context) {
        return event == Event.AFTER_MIGRATE;
    }

    /** 트랜잭션 밖에서 실행한다(GRANT·REVOKE는 트랜잭션으로 묶이지 않음) */
    @Override
    public boolean canHandleInTransaction(Event event, Context context) {
        return false;
    }

    /** 모든 표에 shop 계정 권한을 준다. 기록 표 2개는 보기·더하기만 주고, 삭제는 shop_cleaner 계정에만 준다 */
    @Override
    public void handle(Event event, Context context) {
        try (Statement s = context.getConnection().createStatement()) {
            List<String> tables = new ArrayList<>();
            try (var r = s.executeQuery("SELECT table_name FROM information_schema.tables WHERE table_schema = DATABASE() "
                    + "AND table_type = 'BASE TABLE' AND table_name <> 'flyway_schema_history'")) {
                while (r.next()) tables.add(r.getString(1));
            }
            for (String t : tables) {
                if (RECORDS.contains(t)) {
                    s.execute("REVOKE IF EXISTS ALL PRIVILEGES ON `" + t + "` FROM 'shop'@'%'");
                    s.execute("GRANT SELECT, INSERT ON `" + t + "` TO 'shop'@'%'");
                    s.execute("GRANT SELECT, DELETE ON `" + t + "` TO 'shop_cleaner'@'%'");
                } else {
                    s.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON `" + t + "` TO 'shop'@'%'");
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("DB 계정 권한을 주지 못했습니다. db/setup_users.sh를 실행했는지 확인하세요", e);
        }
    }

    /** Flyway에 알려 줄 이 콜백의 이름 */
    @Override
    public String getCallbackName() {
        return "tableGrants";
    }
}
