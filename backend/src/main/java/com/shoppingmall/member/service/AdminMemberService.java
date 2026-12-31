package com.shoppingmall.member.service;

import java.time.LocalDate;
import java.util.*;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shoppingmall.common.code.CodeService;
import com.shoppingmall.common.crypto.CryptoService;
import com.shoppingmall.common.web.ApiException;

import lombok.RequiredArgsConstructor;

/**
 * 관리자 회원 메뉴(5-17): 회원 찾기·보기, 정지·해제와 사유(CUS-07), 등급 조정(CUS-06, 사유 MANUAL), 로그인 기록으로 도용 확인(CUS-10).
 * 규칙은 docs/implementation/checks/설계_구현_대조_5-17_회원관리.md.
 * 목록에는 이름·연락처를 넣지 않고(아이디만) 상세에서만 복호화해 보여 줌(주문 목록과 같은 방식 ◆).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminMemberService {

    public static final int PAGE_SIZE = 50;
    static final int REASON_MAX = 1000;

    private final JdbcTemplate jdbc;
    private final CodeService codes;
    private final CryptoService crypto;

    /** 관리자 회원 목록의 찾기 조건: 아이디(앞부분), 휴대전화(전체), 상태, 등급, 가입일 범위 */
    public record Search(String loginId, String mobilePhone, String status, Long gradeId, LocalDate joinedFrom, LocalDate joinedTo) {
    }

    /** 회원 목록. 최근 가입부터 50명씩 */
    public Map<String, Object> list(Search q, int page) {
        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        String loginId = Rules.trimToNull(q.loginId());
        if (loginId != null) {
            where.append(" AND EXISTS (SELECT 1 FROM member_login ml WHERE ml.member_id = m.member_id AND ml.login_identifier LIKE ?)");
            args.add(loginId.replace("%", "").replace("_", "\\_") + "%");
        }
        String phone = Rules.trimToNull(q.mobilePhone());
        if (phone != null) {
            // 휴대전화는 암호문이라 해시로만 찾음(D76). 번호 전체가 맞아야 찾힘
            where.append(" AND m.mobile_phone_hash = ?");
            args.add(crypto.phoneHash(phone.replace("-", "")));
        }
        if (Rules.trimToNull(q.status()) != null) {
            where.append(" AND m.member_status_code = ?");
            args.add(q.status());
        }
        if (q.gradeId() != null) {
            where.append(" AND m.member_grade_id = ?");
            args.add(q.gradeId());
        }
        if (q.joinedFrom() != null) {
            where.append(" AND m.joined_at >= ?");
            args.add(q.joinedFrom().atStartOfDay());
        }
        if (q.joinedTo() != null) {
            where.append(" AND m.joined_at < ?");
            args.add(q.joinedTo().plusDays(1).atStartOfDay());
        }
        int p = Math.max(1, page);
        Integer total = jdbc.queryForObject("SELECT COUNT(*) FROM member m" + where, Integer.class, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(PAGE_SIZE);
        pageArgs.add((p - 1) * PAGE_SIZE);
        Map<String, String> statusN = codes.names("MEMBER_STATUS");
        var rows = jdbc.queryForList("SELECT m.member_id, m.member_status_code, m.joined_at, m.last_login_at, g.member_grade_name, "
                + "(SELECT GROUP_CONCAT(CASE WHEN ml.login_method_code = 'ID' THEN ml.login_identifier ELSE ml.login_method_code END ORDER BY ml.member_login_id SEPARATOR ', ') "
                + "  FROM member_login ml WHERE ml.member_id = m.member_id) AS logins, "
                + "(SELECT COUNT(*) FROM orders o WHERE o.member_id = m.member_id) AS order_count "
                + "FROM member m JOIN member_grade g ON g.member_grade_id = m.member_grade_id" + where
                + " ORDER BY m.joined_at DESC, m.member_id DESC LIMIT ? OFFSET ?", pageArgs.toArray());
        rows.forEach(r -> r.put("member_status_name", statusN.get((String) r.get("member_status_code"))));
        return Map.of("rows", rows, "total", total, "page", p, "pageSize", PAGE_SIZE, "statuses", statusN, "grades", grades());
    }

    /** 쓰는 등급(낮은 것부터) */
    public List<Map<String, Object>> grades() {
        return jdbc.queryForList("SELECT member_grade_id, member_grade_name, minimum_purchase_amount, calculation_month_count, extra_point_rate, is_used "
                + "FROM member_grade ORDER BY sort_sequence, member_grade_id");
    }

    /** 회원 상세. 개인정보는 여기서만 복호화(접속기록에 정보주체 MEMBER를 남기는 것은 컨트롤러) */
    public Map<String, Object> detail(long id) {
        var m = jdbc.queryForList("SELECT m.*, g.member_grade_name FROM member m JOIN member_grade g ON g.member_grade_id = m.member_grade_id WHERE m.member_id = ?", id)
                .stream().findFirst().orElseThrow(() -> ApiException.notFound("MEMBER_NOT_FOUND", "회원을 찾을 수 없습니다"));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("memberId", id);
        out.put("statusCode", m.get("member_status_code"));
        out.put("statusName", codes.names("MEMBER_STATUS").get((String) m.get("member_status_code")));
        out.put("gradeId", m.get("member_grade_id"));
        out.put("gradeName", m.get("member_grade_name"));
        out.put("name", dec(m.get("member_name")));
        out.put("mobilePhone", dec(m.get("mobile_phone_number")));
        out.put("email", dec(m.get("email")));
        out.put("birthDate", m.get("birth_date") == null ? null : m.get("birth_date").toString());   // DATE를 날짜 글자로(시간대가 붙지 않게)
        out.put("genderCode", m.get("gender_code"));
        out.put("joinedAt", m.get("joined_at"));
        out.put("lastLoginAt", m.get("last_login_at"));
        out.put("withdrawnAt", m.get("withdrawn_at"));
        out.put("personalDataRemovedAt", m.get("personal_data_removed_at"));
        Map<String, String> methodN = codes.names("LOGIN_METHOD");
        var logins = jdbc.queryForList("SELECT login_method_code, login_identifier, linked_at FROM member_login WHERE member_id = ? ORDER BY member_login_id", id);
        logins.forEach(r -> {
            r.put("login_method_name", methodN.get((String) r.get("login_method_code")));
            if (!"ID".equals(r.get("login_method_code"))) r.remove("login_identifier");   // 소셜 고유번호는 보여 줄 까닭이 없음(◆)
        });
        out.put("logins", logins);
        Map<String, String> statusN = codes.names("MEMBER_STATUS");
        var statusHistory = jdbc.queryForList("SELECT h.status_changed_at, h.previous_status_code, h.changed_status_code, h.status_change_reason, a.admin_name AS changed_by_name "
                + "FROM member_status_history h LEFT JOIN admin a ON a.admin_id = h.created_by WHERE h.member_id = ? ORDER BY h.status_changed_at DESC", id);
        statusHistory.forEach(r -> {
            r.put("previous_status_name", statusN.get((String) r.get("previous_status_code")));
            r.put("changed_status_name", statusN.get((String) r.get("changed_status_code")));
        });
        out.put("statusHistory", statusHistory);
        Map<String, String> reasonN = codes.names("GRADE_CHG_RSN");
        var gradeHistory = jdbc.queryForList("SELECT h.grade_start_at, h.grade_end_at, g.member_grade_name, h.grade_change_reason_code, a.admin_name AS changed_by_name "
                + "FROM member_grade_history h JOIN member_grade g ON g.member_grade_id = h.member_grade_id LEFT JOIN admin a ON a.admin_id = h.created_by "
                + "WHERE h.member_id = ? ORDER BY h.grade_start_at DESC", id);
        gradeHistory.forEach(r -> r.put("grade_change_reason_name", reasonN.get((String) r.get("grade_change_reason_code"))));
        out.put("gradeHistory", gradeHistory);
        // 도용 확인(CUS-10): 최근 30번. 로그인이력은 3개월 뒤 지움(D266)
        out.put("loginHistory", jdbc.queryForList("SELECT login_at, login_method_code, is_success, ip_address, user_agent FROM login_history "
                + "WHERE member_id = ? ORDER BY login_at DESC, login_history_id DESC LIMIT 30", id));
        out.put("orders", jdbc.queryForList("SELECT o.order_id, o.order_number, o.ordered_at, o.expected_payment_amount FROM orders o "
                + "WHERE o.member_id = ? ORDER BY o.ordered_at DESC, o.order_id DESC LIMIT 10", id));
        out.put("orderCount", jdbc.queryForObject("SELECT COUNT(*) FROM orders WHERE member_id = ?", Integer.class, id));
        return out;
    }

    /** DB에 암호문으로 저장된 값을 풀어서 돌려준다. 비어 있으면 null */
    private String dec(Object stored) {
        return stored == null ? null : crypto.decrypt((String) stored);
    }

    /** 정지: 정상 회원만, 사유 필수(개인정보 적지 않음 — 화면 안내). 정지하면 로그인할 수 없음(AuthService) */
    @Transactional
    public void suspend(long id, String reason, long by) {
        String r = Rules.trimToNull(reason);
        Rules.check(r != null, "REASON_REQUIRED", "정지 사유를 적어 주세요");
        Rules.check(r.length() <= REASON_MAX, "REASON_TOO_LONG", "사유는 " + REASON_MAX + "자까지 적을 수 있습니다");
        changeStatus(id, "ACTIVE", "SUSPENDED", r, by);
    }

    /** 해제: 정지 회원만. 사유는 적지 않아도 됨 */
    @Transactional
    public void reactivate(long id, String reason, long by) {
        String r = Rules.trimToNull(reason);
        if (r != null) Rules.check(r.length() <= REASON_MAX, "REASON_TOO_LONG", "사유는 " + REASON_MAX + "자까지 적을 수 있습니다");
        changeStatus(id, "SUSPENDED", "ACTIVE", r, by);
    }

    /** 회원 상태를 from에서 to로 바꾸고 상태 이력에 한 줄 남긴다. 지금 상태가 from이 아니면(이미 정지, 탈퇴 등) 오류 */
    private void changeStatus(long id, String from, String to, String reason, long by) {
        String now = lockStatus(id);
        if (!from.equals(now)) {
            if ("WITHDRAWN".equals(now)) throw ApiException.conflict("MEMBER_WITHDRAWN", "탈퇴한 회원입니다");
            throw ApiException.conflict("SUSPENDED".equals(to) ? "ALREADY_SUSPENDED" : "NOT_SUSPENDED",
                    "SUSPENDED".equals(to) ? "이미 정지된 회원입니다" : "정지된 회원이 아닙니다");
        }
        jdbc.update("UPDATE member SET member_status_code = ?, updated_at = NOW(), updated_by = ? WHERE member_id = ?", to, by, id);
        jdbc.update("INSERT INTO member_status_history (member_id, status_changed_at, previous_status_code, changed_status_code, status_change_reason, created_by, updated_by) "
                + "VALUES (?, NOW(6), ?, ?, ?, ?, ?)", id, from, to, reason, by, by);
    }

    /** 회원 줄을 잠그고(FOR UPDATE) 지금 회원 상태 코드를 읽는다. 회원이 없으면 404 */
    private String lockStatus(long id) {
        return jdbc.query("SELECT member_status_code FROM member WHERE member_id = ? FOR UPDATE", (rs, i) -> rs.getString(1), id)
                .stream().findFirst().orElseThrow(() -> ApiException.notFound("MEMBER_NOT_FOUND", "회원을 찾을 수 없습니다"));
    }

    /** 등급 조정(사유 MANUAL, 조정한 관리자는 created_by). 지금 등급 줄을 끝내고 새 줄. 탈퇴 회원은 못 함 */
    @Transactional
    public void changeGrade(long id, long gradeId, long by) {
        String status = lockStatus(id);
        if ("WITHDRAWN".equals(status)) throw ApiException.conflict("MEMBER_WITHDRAWN", "탈퇴한 회원입니다");
        Boolean used = jdbc.query("SELECT is_used FROM member_grade WHERE member_grade_id = ?", (rs, i) -> rs.getBoolean(1), gradeId)
                .stream().findFirst().orElseThrow(() -> ApiException.notFound("GRADE_NOT_FOUND", "등급을 찾을 수 없습니다"));
        if (!used) throw ApiException.conflict("GRADE_NOT_USED", "쓰지 않는 등급입니다");
        Long current = jdbc.queryForObject("SELECT member_grade_id FROM member WHERE member_id = ?", Long.class, id);
        if (current == gradeId) throw ApiException.conflict("SAME_GRADE", "지금과 같은 등급입니다");
        // 끝 시각과 새 시작 시각을 같게(선분 이력, 이 시각 전까지 적용)
        java.sql.Timestamp at = jdbc.queryForObject("SELECT NOW(6)", java.sql.Timestamp.class);
        jdbc.update("UPDATE member_grade_history SET grade_end_at = ?, updated_at = NOW(), updated_by = ? WHERE member_id = ? AND grade_end_at IS NULL", at, by, id);
        jdbc.update("INSERT INTO member_grade_history (member_id, grade_start_at, member_grade_id, grade_change_reason_code, created_by, updated_by) VALUES (?, ?, ?, 'MANUAL', ?, ?)",
                id, at, gradeId, by, by);
        jdbc.update("UPDATE member SET member_grade_id = ?, updated_at = NOW(), updated_by = ? WHERE member_id = ?", gradeId, by, id);
    }
}
