package com.shoppingmall.common.crypto;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * V2 예시 데이터는 평문으로 들어가므로, 서버가 처음 켜질 때 이 컴퓨터의 키로 한 번 암호화한다.
 * (컴퓨터마다 키가 달라서 미리 암호화한 예시 데이터는 다른 컴퓨터에서 풀 수 없기 때문)
 * 1) 해시 칸을 평문에서 다시 계산  2) db/encrypted-columns.txt의 칸을 암호화.
 * 운영 DB처럼 빈 테이블이면 아무것도 바뀌지 않는다. 이미 "v1:"로 시작하는 값은 건너뛴다.
 * Spring 빈이라야 키를 받을 수 있어서 db/migration 폴더가 아닌 여기에 둔다(Spring Boot가 Flyway에 넘김).
 */
@Component
public class V3__encrypt_personal_data extends BaseJavaMigration {

    /** 해시 칸 ← 평문 칸. 예시 데이터의 해시는 자리표시(mh02 등)라 다시 계산한다 */
    private static final String[][] PHONE_HASH = {
            {"member", "mobile_phone_hash", "mobile_phone_number"},
            {"guest_order", "orderer_mobile_phone_hash", "orderer_mobile_phone_number"},
            {"order_archive", "orderer_mobile_phone_hash", "orderer_mobile_phone_number"},
    };

    private final CryptoService crypto;

    /** 암호화·해시에 쓸 CryptoService를 받는다 */
    public V3__encrypt_personal_data(CryptoService crypto) {
        this.crypto = crypto;
    }

    /** Flyway가 한 번 부르는 본체: 전화·이메일 해시를 평문에서 다시 계산하고, 탈퇴 회원 해시를 고친 뒤, 목록의 칸을 암호화한다 */
    @Override
    public void migrate(Context context) throws Exception {
        Connection con = context.getConnection();
        for (String[] h : PHONE_HASH) {
            update(con, "UPDATE " + h[0] + " SET " + h[1] + " = ? WHERE " + h[2] + " = ?", h[2], h[0], crypto::phoneHash);
        }
        update(con, "UPDATE member SET email_hash = ? WHERE email = ?", "email", "member", crypto::emailHash);
        // 탈퇴 회원은 번호가 지워져서 예시 값 'hmac-tel-번호'에서 번호를 꺼내 계산
        try (PreparedStatement s = con.prepareStatement(
                "UPDATE member SET withdrawn_phone_hash = ? WHERE withdrawn_phone_hash = ?");
             ResultSet r = con.createStatement().executeQuery(
                     "SELECT DISTINCT withdrawn_phone_hash FROM member WHERE withdrawn_phone_hash LIKE 'hmac-tel-%'")) {
            while (r.next()) {
                String old = r.getString(1);
                s.setString(1, crypto.phoneHash(old.substring("hmac-tel-".length())));
                s.setString(2, old);
                s.executeUpdate();
            }
        }
        for (Map.Entry<String, List<String>> e : columns().entrySet()) {
            encryptTable(con, e.getKey(), e.getValue());
        }
    }

    /** table의 col 값마다 f로 계산한 값을 구해 sql(UPDATE)로 넣는다(값이 같은 줄을 한 번에 바꿈) */
    private void update(Connection con, String sql, String col, String table, java.util.function.UnaryOperator<String> f) throws Exception {
        try (PreparedStatement s = con.prepareStatement(sql);
             ResultSet r = con.createStatement().executeQuery(
                     "SELECT DISTINCT " + col + " FROM " + table + " WHERE " + col + " IS NOT NULL")) {
            while (r.next()) {
                s.setString(1, f.apply(r.getString(1)));
                s.setString(2, r.getString(1));
                s.executeUpdate();
            }
        }
    }

    /** 표 하나에서 기본키로 줄을 찾아, 아직 암호화 안 된 칸(cols)만 암호화해 다시 저장한다 */
    private void encryptTable(Connection con, String table, List<String> cols) throws Exception {
        List<String> pk = new ArrayList<>();
        try (PreparedStatement s = con.prepareStatement(
                "SELECT column_name FROM information_schema.key_column_usage WHERE table_schema = DATABASE() "
                        + "AND table_name = ? AND constraint_name = 'PRIMARY' ORDER BY ordinal_position")) {
            s.setString(1, table);
            try (ResultSet r = s.executeQuery()) {
                while (r.next()) pk.add(r.getString(1));
            }
        }
        String select = "SELECT " + String.join(", ", pk) + ", " + String.join(", ", cols) + " FROM " + table;
        String update = "UPDATE " + table + " SET " + String.join(", ", cols.stream().map(c -> c + " = ?").toList())
                + " WHERE " + String.join(" AND ", pk.stream().map(c -> c + " = ?").toList());
        try (ResultSet r = con.createStatement().executeQuery(select);
             PreparedStatement u = con.prepareStatement(update)) {
            while (r.next()) {
                int i = 1;
                boolean changed = false;
                for (String c : cols) {
                    String v = r.getString(c);
                    if (v != null && !crypto.isEncrypted(v)) {
                        v = crypto.encrypt(v);
                        changed = true;
                    }
                    u.setString(i++, v);
                }
                for (String k : pk) u.setObject(i++, r.getObject(k));
                if (changed) u.executeUpdate();
            }
        }
    }

    /** db/encrypted-columns.txt(생성기가 만든 목록)를 테이블별로 묶는다 */
    private static Map<String, List<String>> columns() throws Exception {
        Map<String, List<String>> m = new LinkedHashMap<>();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(
                new ClassPathResource("db/encrypted-columns.txt").getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                String[] tc = line.split("\\.");
                m.computeIfAbsent(tc[0], k -> new ArrayList<>()).add(tc[1]);
            }
        }
        return m;
    }
}
