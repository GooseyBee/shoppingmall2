package com.shoppingmall.admin.service;

import java.time.LocalDate;
import java.util.*;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shoppingmall.common.code.CodeService;
import com.shoppingmall.member.service.Rules;

import lombok.RequiredArgsConstructor;

/** 권한변경이력(화면 4)·접속기록(화면 5) 조회. 최근 것부터 50줄씩. 고치거나 지우는 기능은 없음(조건 259·263) */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminRecordService {

    public static final int PAGE_SIZE = 50;

    private final JdbcTemplate jdbc;
    private final CodeService codes;

    /** condition은 접속기록에 남길 조회조건 글 */
    public record Found(String condition, long total, int page, List<Map<String, Object>> rows) {
    }

    /** 검색 조건을 모으는 도우미: SQL 조건, 접속기록에 남길 조건 글, ? 자리에 넣을 값을 함께 쌓는다 */
    private static final class Where {
        final List<String> sql = new ArrayList<>(), text = new ArrayList<>();
        final List<Object> args = new ArrayList<>();

        /** 조건 하나를 더한다: SQL 조각(s), 조건 이름(what)과 보여 줄 값(show), ? 자리 값(a) */
        void add(String s, String what, Object show, Object... a) {
            sql.add(s);
            text.add(what + " " + show);
            args.addAll(Arrays.asList(a));
        }

        /** 기간 조건을 더한다. from~to 하루 끝까지 포함하고, 기간이 잘못되면 오류 */
        void period(String column, LocalDate from, LocalDate to) {
            Rules.check(from != null && to != null && !from.isAfter(to), "INVALID_PERIOD", "기간을 확인해 주세요");
            add(column + " >= ? AND " + column + " < ?", "기간", from + "~" + to, from.atStartOfDay(), to.plusDays(1).atStartOfDay());
        }
    }

    /** 기간·대상 관리자 아이디로 권한변경이력을 최근 것부터 찾는다(누가 누구의 어떤 역할·권한을 바꿨는지) */
    public Found permissionHistory(LocalDate from, LocalDate to, String targetLoginId, int page) {
        Where w = new Where();
        w.period("h.permission_changed_at", from, to);
        String id = Rules.trimToNull(targetLoginId);
        if (id != null) w.add("t.admin_login_identifier = ?", "대상 관리자", id, id);
        return find(w, page, "h.permission_changed_at AS changedAt, h.permission_change_type_code AS typeCode, t.admin_login_identifier AS targetLoginId, "
                + "tr.admin_role_name AS targetRoleName, "
                + "p.admin_permission_name AS permissionName, h.permission_change_reason AS reason, k.admin_login_identifier AS workerLoginId",
                "admin_permission_change_history h JOIN admin k ON k.admin_id = h.worker_id LEFT JOIN admin t ON t.admin_id = h.target_admin_id "
                + "LEFT JOIN admin_role tr ON tr.admin_role_id = h.target_admin_role_id "
                + "LEFT JOIN admin_permission p USING (admin_permission_id)",
                "h.permission_changed_at DESC, h.admin_permission_change_history_id DESC");
    }

    /** 기간·작업·관리자·대상 종류·대상 번호·거부만 조건으로 관리자 접속기록을 최근 것부터 찾는다. 없는 코드면 오류 */
    public Found accessLogs(LocalDate from, LocalDate to, String task, String adminLoginId, String subjectType, Long subjectId, boolean deniedOnly, int page) {
        Where w = new Where();
        w.period("l.accessed_at", from, to);
        task = Rules.trimToNull(task);
        subjectType = Rules.trimToNull(subjectType);
        codes.require("ADMIN_TASK", task, "작업");
        codes.require("DATA_SUBJECT_TYPE", subjectType, "누구의 정보");
        Rules.check(subjectId == null || subjectType != null, "INVALID_INPUT", "누구의 정보인지 종류를 골라 주세요");
        if (task != null) w.add("l.admin_task_code = ?", "작업", task, task);
        String id = Rules.trimToNull(adminLoginId);
        if (id != null) w.add("a.admin_login_identifier = ?", "관리자", id, id);
        if (subjectType != null) w.add("l.data_subject_type_code = ?", "누구의 정보", subjectType, subjectType);
        if (subjectId != null) w.add("l.data_subject_id = ?", "번호", subjectId, subjectId);
        if (deniedOnly) w.add("l.is_access_denied = TRUE", "거부만", "예");
        return find(w, page, "l.accessed_at AS accessedAt, a.admin_login_identifier AS adminLoginId, l.entered_login_identifier AS enteredLoginId, "
                + "l.access_ip_address AS ip, l.admin_task_code AS taskCode, l.admin_menu_code AS menuCode, l.data_subject_type_code AS subjectTypeCode, "
                + "l.data_subject_id AS subjectId, l.lookup_condition_content AS lookupCondition, l.target_quantity AS quantity, l.is_access_denied AS denied, l.view_reason AS viewReason",
                "admin_access_log l LEFT JOIN admin a ON a.admin_id = l.admin_id", "l.accessed_at DESC, l.admin_access_log_id DESC");
    }

    /** 모은 조건으로 전체 건수를 세고, 그 쪽의 50줄을 읽어 Found로 돌려준다. 쪽 번호가 잘못되면 오류 */
    private Found find(Where w, int page, String columns, String from, String order) {
        Rules.check(page >= 1 && page <= 1_000_000, "INVALID_PAGE", "쪽 번호를 확인해 주세요");
        String where = " FROM " + from + " WHERE " + String.join(" AND ", w.sql);
        long total = jdbc.queryForObject("SELECT COUNT(*)" + where, Long.class, w.args.toArray());
        var rows = jdbc.queryForList("SELECT " + columns + where + " ORDER BY " + order + " LIMIT " + PAGE_SIZE + " OFFSET " + (page - 1L) * PAGE_SIZE,
                w.args.toArray());
        return new Found(String.join(", ", w.text) + (page > 1 ? ", " + page + "쪽" : ""), total, page, rows);
    }
}
