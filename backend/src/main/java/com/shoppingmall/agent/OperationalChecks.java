package com.shoppingmall.agent;

import static com.shoppingmall.agent.Operations.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import com.shoppingmall.member.service.*;
import com.shoppingmall.privacy.*;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;

/** 운영 점검 모음: 관리자 접속기록 이상 탐지(보안), 개인정보 보관·파기 상태(수명), 서버 지표로 장애 가설 세우기(장애) */
@Component
@RequiredArgsConstructor
class OperationalChecks {
    private final JdbcTemplate db;
    private final Environment env;
    private final MeterRegistry metrics;
    private final PrivacyJobs jobs;
    private final OrderPrivacyService privacy;
    private final SmsSender sms;

    /** 관리자 접속기록 한 줄: 누가, 언제, 무슨 작업, 어느 메뉴, 몇 건, 거절됐는지, 직전에 권한이 바뀌었는지 */
    record Access(long actor, String at, String task, String menu, int quantity, boolean denied, boolean changed) {}
    /** 이상 탐지 기준: 몇 분 동안 볼지, 로그인 실패·개인정보 조회·다운로드·거절 횟수 기준 */
    record Limits(int minutes, int failures, int views, int downloads, int denials) {}

    /** 설정(operations.security.이름)에서 기준값을 읽음. 없으면 기본값, 1보다 작으면 1 */
    private int limit(String key, int fallback) {
        return Math.max(1,env.getProperty("operations.security." + key,Integer.class,fallback));
    }

    /** 기준값을 읽고 최근 몇 분의 관리자 접속기록을 불러와 이상 탐지(detect)를 돌림 */
    void security(Report r) {
        var limits = new Limits(limit("minutes",5),limit("failures",10),limit("views",100),
                limit("downloads",500),limit("denials",5));
        var events = db.query("""
            SELECT COALESCE(l.admin_id,0),l.accessed_at,l.admin_task_code,l.admin_menu_code,
              COALESCE(l.target_quantity,IF(l.data_subject_id IS NULL,0,1)),l.is_access_denied,
              EXISTS (SELECT 1 FROM admin_permission_change_history h
                WHERE h.target_admin_id=l.admin_id AND h.permission_changed_at BETWEEN
                  l.accessed_at - INTERVAL ? MINUTE AND l.accessed_at)
            FROM admin_access_log l WHERE l.accessed_at >= NOW(6) - INTERVAL ? MINUTE
            ORDER BY l.accessed_at,l.admin_access_log_id
            """, (s,n) -> new Access(s.getLong(1),s.getString(2),s.getString(3),s.getString(4),
                s.getInt(5),s.getBoolean(6),s.getBoolean(7)),limits.minutes,limits.minutes);
        detect(events,limits,r);
    }

    /**
     * 접속기록을 관리자마다 묶어 로그인 실패 급증, 거절 반복, 개인정보 대량 조회, 대량 다운로드, 권한 변경 직후 작업을 찾아
     * 보고서에 발견으로 적음. 발견이 있으면 그 관리자의 최근 기록 30줄도 붙임
     */
    static void detect(List<Access> events, Limits limits, Report r) {
        r.facts.put("탐지 기준",limits);
        r.facts.put("접속 기록 수",events.size());
        var groups = new LinkedHashMap<Long,List<Access>>();
        for (Access e : events) groups.computeIfAbsent(e.actor,k -> new ArrayList<>()).add(e);
        for (var entry : groups.entrySet()) {
            var list = entry.getValue();
            long failed = 0, denied = 0, views = 0, downloads = 0, changed = 0;
            for (var e : list) {
                if (e.denied) { denied++; continue; }
                if ("LOGIN_FAIL".equals(e.task)) failed++;
                if ("VIEW".equals(e.task) && e.menu != null && Set.of("MEMBER","ORDER","RETURN","DELIVERY","INQUIRY").contains(e.menu))
                    views += e.quantity;
                if ("DOWNLOAD".equals(e.task)) downloads += e.quantity;
                if (e.changed && Set.of("EDIT","DELETE","DOWNLOAD").contains(e.task)) changed++;
            }
            int before = r.findings.size();
            String actor = entry.getKey()==0 ? "미식별 합계" : "ADMIN-" + entry.getKey();
            String scope = actor + " · " + list.getFirst().at + " ~ " + list.getLast().at + " · ";
            if (failed >= limits.failures) r.flag("LOGIN_SPIKE",scope + failed + "회","로그인 실패 출처 및 계정 잠금 확인");
            if (denied >= limits.denials) r.flag("DENIALS",scope + denied + "회","역할과 거절 메뉴 검토");
            if (views >= limits.views) r.flag("DATA_VIEWS",scope + views + "건","조회 목적·세션 확인 후 기록 보존");
            if (downloads >= limits.downloads) r.flag("BULK_DOWNLOAD",scope + downloads + "건","다운로드 사유와 접근 범위 검토");
            if (changed > 0) r.flag("ROLE_CHANGE",scope + changed + "회","직전 권한 변경 승인자와 작업 대조");
            if (r.findings.size()>before) r.facts.put(actor + " 최근 기록",list.subList(Math.max(0,list.size()-30),list.size()));
        }
    }

    /**
     * 개인정보 수명 점검: 보관 기한이 지난 분리보관 줄, 파기가 늦은 주문, 탈퇴·상담 삭제 현황, 결제 원문 파기 지연,
     * 분리·파기 작업 실패 수를 세어 보고서에 적고, 지연·실패가 있으면 RETENTION 발견을 남김
     */
    void lifecycle(Report r) {
        var archive = new LinkedHashMap<String,Long>();
        for (var table : List.of("order_archive","payment_archive","delivery_archive"))
            archive.put(table,count("SELECT COUNT(*) FROM " + table + " WHERE retention_until_date<CURDATE()"));
        // 파기 작업은 하루에 한 번(새벽 4시 10분) 돎. 오늘 기한이 된 주문은 다음 작업이 지울 차례라 '지연'이 아님.
        // 하루 전에 이미 기한이 지났는데도 남아 있는 것만 지연으로 셈(작업이 적어도 한 번 돌 기회가 있었음)
        var now = java.time.LocalDateTime.now();
        var reached = db.queryForList("""
            SELECT order_id FROM orders o WHERE personal_data_removed_at IS NULL AND
             (ordered_at<NOW()-INTERVAL 5 YEAR OR NOT EXISTS
              (SELECT 1 FROM order_item i WHERE i.order_id=o.order_id AND order_item_status_code<>'CANCELED'))
            """,Long.class).stream().filter(id -> privacy.isErasureDueAt(id,now)).toList();
        long due = reached.stream().filter(id -> privacy.isErasureDueAt(id,now.minusDays(1))).count();
        r.facts.put("파기 지연 주문",due);
        r.facts.put("다음 파기 작업이 지울 주문",reached.size()-due);
        r.facts.put("주문 비움 완료",count("SELECT COUNT(*) FROM orders WHERE personal_data_removed_at IS NOT NULL"));
        r.facts.put("탈퇴 처리 대기 · 미종결 주문 포함",count("SELECT COUNT(*) FROM member WHERE withdrawn_at IS NOT NULL AND personal_data_removed_at IS NULL"));
        r.facts.put("탈퇴 처리 완료",count("SELECT COUNT(*) FROM member WHERE withdrawn_at IS NOT NULL AND personal_data_removed_at IS NOT NULL"));
        r.facts.put("상담 삭제 완료",count("SELECT COUNT(*) FROM agent_session WHERE agent_session_deleted_at IS NOT NULL"));
        var delayed = db.queryForMap("""
            SELECT COUNT(*) delayed_count,COALESCE(MAX(TIMESTAMPDIFF(HOUR,agent_session_last_used_at + INTERVAL ? DAY,NOW())),0) maxHours
            FROM agent_session WHERE agent_session_deleted_at IS NULL AND agent_session_last_used_at<NOW()-INTERVAL ? DAY
            """, AgentJobs.KEEP_DAYS,AgentJobs.KEEP_DAYS);
        r.facts.put("상담 삭제 지연",delayed);
        long raw = count("SELECT COUNT(*) FROM payment_provider_request WHERE raw_text_destroy_due_at<NOW() AND (provider_request_raw_text IS NOT NULL OR provider_response_raw_text IS NOT NULL)");
        r.facts.put("결제 원문 지연",raw);
        retention(r,archive,due,raw,jobs.failuresSinceStartup(),((Number)delayed.get("delayed_count")).longValue());
        r.facts.put("백업 / 외부 AI 삭제","미검증");
        r.facts.put("개발 문자",sms instanceof LogSmsSender ? "모의 발송 · 본문 로그 제외" : "외부 구현 확인 필요");
        r.facts.put("SQL 바인딩 로그",org.slf4j.LoggerFactory.getLogger("org.hibernate.orm.jdbc.bind").isTraceEnabled());
    }

    /**
     * 보관·파기 판정(실제 점검과 preset이 같이 씀): 분리보관 표마다 기한 지난 줄이 있으면 ARCHIVE_OVERDUE,
     * 파기 지연 주문·결제 원문 지연·처리 실패·상담 삭제 지연의 합이 0보다 크면 RETENTION
     */
    static void retention(Report r,Map<String,Long> archive,long due,long raw,long failures,long delayedSessions) {
        archive.forEach((table,overdue) -> {
            r.facts.put(table + " 기한 경과",overdue);
            if (overdue>0) r.flag("ARCHIVE_OVERDUE",table + " " + overdue,"파기 배치 결과 확인");
        });
        r.facts.put("분리·파기 개별 처리 실패 · 기동 이후",failures);
        if (due+raw+failures+delayedSessions>0)
            r.flag("RETENTION","지연 또는 처리 실패 집계 참조","보관 정책과 작업 실패 이력 확인");
    }

    /** 숫자 하나를 돌려주는 SQL을 돌려 그 수를 돌려줌 */
    private long count(String sql) { return db.queryForObject(sql,Long.class); }

    /** 서버 지표(HTTP·결제 대기·로그인·주문·DB 연결)를 모아 보고서에 적고 장애 가설(diagnose)을 세움 */
    void incident(Report r) {
        var gateway = metrics.find("shop.payment.gateway").timers();
        var http = metrics.find("http.server.requests").timers();
        long requests = http.stream().mapToLong(t -> t.count()).sum();
        long errors = http.stream().filter(t -> String.valueOf(t.getId().getTag("status")).startsWith("5")).mapToLong(t -> t.count()).sum();
        double pg = gateway.stream().mapToDouble(t -> t.max(TimeUnit.MILLISECONDS)).max().orElse(0);
        long lost = gateway.stream().filter(t -> "NO_RESPONSE".equals(t.getId().getTag("result"))).mapToLong(t -> t.count()).sum();
        // 잠긴 뒤의 시도(LOCKED)도 실패로 셈: 몇 번 틀리면 잠겨서, 빼면 기준에 닿지 못함
        long failures = counter("shop.member.login","WRONG_PASSWORD") + counter("shop.member.login","NO_ACCOUNT")
                + counter("shop.member.login","LOCKED");
        long orders = counter("shop.order.place","ERROR"), success = counter("shop.order.place","PLACED");
        var active = metrics.find("hikaricp.connections.active").gauge();
        r.facts.put("관측 범위","현재 JVM 누적 카운터와 타이머 최근 최댓값");
        r.facts.put("HTTP 5xx 비율",requests==0 ? "미검증" : (double)errors/requests);
        r.facts.put("HTTP 최대 ms",http.stream().mapToDouble(t -> t.max(TimeUnit.MILLISECONDS)).max().orElse(0));
        r.facts.put("DB 사용 연결",active == null ? "미검증" : active.value());
        r.facts.put("주문 성공률 · 성공/오류 기준",success+orders==0 ? "미검증" : (double)success/(success+orders));
        r.facts.put("배포 버전",env.getProperty("operations.version","미검증"));
        r.facts.put("배포 시각",env.getProperty("operations.deployed-at","미검증"));
        diagnose(r,pg,lost,failures,orders);
    }

    /** 이름과 결과 태그가 맞는 카운터의 합계를 돌려줌 */
    private long counter(String name,String result) {
        return metrics.find(name).tag("result",result).counters().stream().mapToLong(c -> (long)c.count()).sum();
    }

    /** 결제 지연·미응답, 로그인 실패, 주문 오류 숫자를 보고 기준을 넘으면 가설 발견을 남김. 없으면 '판단 불가'로 적음 */
    static void diagnose(Report r,double pg,long lost,long login,long errors) {
        r.facts.put("관측",Map.of("PG 최대 ms",pg,"미응답",lost,"로그인 실패",login,"주문 오류",errors));
        if (pg>=2000 || lost>0) r.flag("PG_DELAY","가설 · 결제 응답 지연 또는 유실","미응답 결제와 DB 대기 시간 확인");
        if (login>=10) r.flag("LOGIN_FAILURE","가설 · 인증 실패 집중","시간대별 실패율과 로그인 경보 대조");
        if (errors>0) r.flag("ORDER_ERROR","가설 · 주문 처리 장애","배포 시각과 주문 오류 로그 대조");
        if (r.findings.isEmpty()) r.facts.put("가설","판단 불가 · 추가 시계열 필요");
    }
}
