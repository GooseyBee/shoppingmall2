package com.shoppingmall.agent;

import static com.shoppingmall.agent.Operations.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import com.shoppingmall.admin.*;
import com.shoppingmall.admin.service.AdminAuthService;
import com.shoppingmall.common.web.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import tools.jackson.databind.json.JsonMapper;

/** AI 운영 에이전트 화면용 API. 에이전트 목록·실행 요청·실행 기록·진행 상황·발견 목록·행동 평가·주문 사건 순서를 돌려줌. */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class OperationsController {
    private final OperationsRunner runner;
    private final AdminAuthService auth;
    private final OrderEvidence orders;
    private final OpsWatch watch;
    private final JdbcTemplate db;
    private final JsonMapper json=JsonMapper.builder().build();

    /** 지금 요청을 보낸 관리자 정보를 돌려줌. */
    private AdminPrincipal me() { return AdminWork.now().admin(); }

    /** 운영 에이전트 종류마다 이름·지금 관리자가 쓸 수 있는지·실험용인지를 목록으로 돌려줌. */
    @GetMapping("/agents")
    @AdminApi(menu=Menu.ADMIN,task=Task.VIEW)
    public Object agents() {
        return Arrays.stream(Role.values()).map(role -> Map.of("code",role.name(),"name",role.title,
                "enabled",role.allowed(me(),runner.prod()),"experiment",role.experiment())).toList();
    }

    /** 에이전트 종류(code)로 실행을 하나 맡기고 실행 번호를 돌려줌. 요청 내용이 없으면 빈 요청으로 실행함. */
    @PostMapping("/agents/{code}/runs")
    @AdminApi(menu=Menu.ADMIN,task=Task.VIEW)
    public Object submit(@PathVariable String code,@RequestBody(required=false) OperationsRunner.Request request,HttpServletRequest req) {
        Role role=Role.parse(code);
        if (request==null) request=new OperationsRunner.Request(null,null,null,null,null);
        AdminWork.now().lookup("AI 운영 " + role.name(),1);
        return Map.of("id",runner.submit(role,request,me(),auth.forBackgroundWork(req)));
    }

    /**
     * 스스로 도는 점검의 가장 최근 결과. 지금 관리자가 볼 수 있는 점검만, 발견은 점검마다 5개까지.
     * 서버 메모리에 있는 값이라 서버를 켠 뒤 첫 점검 전에는 WAITING
     */
    @GetMapping("/ops-watch")
    @AdminApi(menu=Menu.ADMIN,task=Task.VIEW)
    public Object watch() {
        return Map.of("enabled",watch.enabled(),"checks",watch.view(me(),runner.prod(),5));
    }

    private static final String LIST="""
        SELECT r.agent_run_id id,r.agent_code code,r.agent_run_status_code status,r.created_at started,
          r.order_id orderId,r.twin_run_id twinRunId,c.anthropic_event_identifier eventId,
          CASE
            WHEN c.agent_tool_call_status_code='ASKED' AND (c.agent_approved_input_digest IS NULL OR
              c.agent_approved_input_digest<>SHA2(CONCAT(c.agent_tool_name,':',c.agent_tool_input_content),256)) THEN 'INVALID'
            WHEN c.agent_tool_call_status_code='ASKED' AND p.recovery_expires_at<=NOW(6) THEN 'EXPIRED'
            WHEN c.agent_tool_call_status_code='ASKED' AND r.twin_run_id IS NOT NULL AND EXISTS (
              SELECT 1 FROM agent_run previous JOIN recovery_plan completed USING(agent_run_id)
              WHERE previous.twin_run_id=r.twin_run_id AND previous.created_by=r.created_by AND completed.recovery_result IS NOT NULL
            ) THEN 'STALE'
            ELSE c.agent_tool_call_status_code END approval,
          p.recovery_action_code action,p.recovery_expires_at expires
        FROM agent_run r LEFT JOIN recovery_plan p USING(agent_run_id)
        LEFT JOIN agent_tool_call c USING(agent_tool_call_id) WHERE r.created_by=?
        """;

    /** 실행 기록 한 줄을 지금 관리자가 볼 수 있는지 확인함(권한이 맞고, 운영 환경에서는 디지털 트윈 실행이 아닌 것만). */
    private boolean visible(Map<String,Object> row) {
        return Role.parse((String)row.get("code")).allowed(me(),runner.prod()) && (!runner.prod() || row.get("twinRunId")==null);
    }

    /** 지금 관리자가 맡긴 실행 기록을 최근 100개까지, 볼 수 있는 것만 돌려줌. */
    @GetMapping("/agent-runs")
    @AdminApi(menu=Menu.ADMIN,task=Task.VIEW)
    public Object history() {
        return db.queryForList(LIST+" ORDER BY r.agent_run_id DESC LIMIT 100",me().adminId()).stream().filter(this::visible).toList();
    }

    /** 실행 번호로 지금 관리자가 볼 수 있는 실행 한 줄을 찾음. 없으면 404 오류를 냄. */
    private Map<String,Object> row(long id) {
        return db.queryForList(LIST+" AND r.agent_run_id=?",me().adminId(),id).stream().filter(this::visible).findFirst()
                .orElseThrow(() -> ApiException.notFound("RUN_NOT_FOUND","볼 수 있는 실행이 없습니다"));
    }

    /** 실행 하나의 자세한 내용(목록 칸 + 보고서·복구 결과 JSON)을 돌려줌. */
    @GetMapping("/agent-runs/{id}")
    @AdminApi(menu=Menu.ADMIN,task=Task.VIEW)
    public Object detail(@PathVariable long id) {
        var result=row(id);
        var data=db.queryForMap("""
            SELECT r.agent_run_result report,p.recovery_result recovery FROM agent_run r
            LEFT JOIN recovery_plan p USING(agent_run_id) WHERE r.agent_run_id=?
            """,id);
        data.forEach((key,value) -> { if (value!=null) result.put(key,json.readTree(value.toString())); });
        return result;
    }

    /** 실행 하나의 진행 상황을 화면으로 흘려보내는 통로(SSE)를 엶. */
    @GetMapping(value="/agent-runs/{id}/events",produces="text/event-stream")
    @AdminApi(menu=Menu.ADMIN,task=Task.VIEW)
    public SseEmitter events(@PathVariable long id) {
        return runner.progress(id,(String)row(id).get("status"));
    }

    /** 지금 관리자가 맡긴 실행에서 나온 발견(문제)을 최근 100개까지 돌려줌. 같은 발견이 여러 실행에서 나오면 한 줄로 묶고 횟수(times)를 붙임. */
    @GetMapping("/incidents")
    @AdminApi(menu=Menu.ADMIN,task=Task.VIEW)
    public Object incidents() {
        return db.queryForList("""
            SELECT MAX(f.agent_run_id) id,r.agent_code code,r.twin_run_id twinRunId,f.order_id orderId,
              f.agent_finding_code finding,f.agent_severity_code severity,f.agent_finding_evidence evidence,
              f.agent_recommendation advice,MAX(f.created_at) observed,MIN(f.created_at) firstObserved,COUNT(*) times
            FROM agent_finding f JOIN agent_run r USING(agent_run_id)
            WHERE r.created_by=?
            GROUP BY r.agent_code,r.twin_run_id,f.order_id,f.agent_finding_code,f.agent_severity_code,
              f.agent_finding_evidence,f.agent_recommendation
            ORDER BY MAX(f.agent_finding_id) DESC LIMIT 100
            """,me().adminId()).stream().filter(this::visible).toList();
    }

    /** AI 행동 감사 평가 결과를 실행·규칙·결과별 개수로 묶어 돌려줌. AI 행동 감사관 권한이 있어야 함. */
    @GetMapping("/agent-evaluations")
    @AdminApi(menu=Menu.ADMIN,task=Task.VIEW)
    public Object evaluations() {
        Role.GOVERNANCE.check(me(),runner.prod());
        return db.queryForList("""
            SELECT e.agent_run_id id,e.agent_evaluation_code ruleCode,e.agent_evaluation_result outcome,COUNT(*) quantity
            FROM agent_evaluation e JOIN agent_run r USING(agent_run_id) WHERE r.created_by=?
            GROUP BY e.agent_run_id,e.agent_evaluation_code,e.agent_evaluation_result ORDER BY e.agent_run_id DESC LIMIT 100
            """,me().adminId());
    }

    /** 주문 하나의 사건 순서를 돌려줌. 관리자 권한에 맞는 사건만 남기고, 복원할 수 없는 부분은 안내 글로 알림. */
    @GetMapping("/orders/{id}/timeline")
    @AdminApi(menu=Menu.ORDER,task=Task.VIEW)
    public Object timeline(@PathVariable long id) {
        AdminWork.now().subject("ORDER",id);
        var user=me();
        var events=orders.timeline(id,user.adminId(),Role.RECOVERY.allowed(user,runner.prod())).stream().filter(e -> {
            if ("OBSERVED".equals(e.get("source"))) return Role.RECONCILE.allowed(user,runner.prod());
            return user.can(Menu.valueOf((String)e.get("requiredMenu")),Task.VIEW);
        }).toList();
        return Map.of("events",events,"limit","기록된 사건만 표시 · 같은 시각의 순서와 과거 전체 상태는 복원할 수 없습니다");
    }
}
