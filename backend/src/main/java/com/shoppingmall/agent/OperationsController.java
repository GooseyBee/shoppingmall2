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

@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class OperationsController {
    private final OperationsRunner runner;
    private final AdminAuthService auth;
    private final OrderEvidence orders;
    private final JdbcTemplate db;
    private final JsonMapper json=JsonMapper.builder().build();

    private AdminPrincipal me() { return AdminWork.now().admin(); }

    @GetMapping("/agents")
    @AdminApi(menu=Menu.ADMIN,task=Task.VIEW)
    public Object agents() {
        return Arrays.stream(Role.values()).map(role -> Map.of("code",role.name(),"name",role.title,
                "enabled",role.allowed(me(),runner.prod()),"experiment",role.experiment())).toList();
    }

    @PostMapping("/agents/{code}/runs")
    @AdminApi(menu=Menu.ADMIN,task=Task.VIEW)
    public Object submit(@PathVariable String code,@RequestBody(required=false) OperationsRunner.Request request,HttpServletRequest req) {
        Role role=Role.parse(code);
        if (request==null) request=new OperationsRunner.Request(null,null,null,null);
        AdminWork.now().lookup("AI 운영 " + role.name(),1);
        return Map.of("id",runner.submit(role,request,me(),auth.forBackgroundWork(req)));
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

    private boolean visible(Map<String,Object> row) {
        return Role.parse((String)row.get("code")).allowed(me(),runner.prod()) && (!runner.prod() || row.get("twinRunId")==null);
    }

    @GetMapping("/agent-runs")
    @AdminApi(menu=Menu.ADMIN,task=Task.VIEW)
    public Object history() {
        return db.queryForList(LIST+" ORDER BY r.agent_run_id DESC LIMIT 100",me().adminId()).stream().filter(this::visible).toList();
    }

    private Map<String,Object> row(long id) {
        return db.queryForList(LIST+" AND r.agent_run_id=?",me().adminId(),id).stream().filter(this::visible).findFirst()
                .orElseThrow(() -> ApiException.notFound("RUN_NOT_FOUND","볼 수 있는 실행이 없습니다"));
    }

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

    @GetMapping(value="/agent-runs/{id}/events",produces="text/event-stream")
    @AdminApi(menu=Menu.ADMIN,task=Task.VIEW)
    public SseEmitter events(@PathVariable long id) {
        return runner.progress(id,(String)row(id).get("status"));
    }

    @GetMapping("/incidents")
    @AdminApi(menu=Menu.ADMIN,task=Task.VIEW)
    public Object incidents() {
        return db.queryForList("""
            SELECT f.agent_run_id id,r.agent_code code,r.twin_run_id twinRunId,f.order_id orderId,
              f.agent_finding_code finding,f.agent_severity_code severity,f.agent_finding_evidence evidence,
              f.agent_recommendation advice,f.created_at observed
            FROM agent_finding f JOIN agent_run r USING(agent_run_id)
            WHERE r.created_by=? ORDER BY agent_finding_id DESC LIMIT 100
            """,me().adminId()).stream().filter(this::visible).toList();
    }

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
