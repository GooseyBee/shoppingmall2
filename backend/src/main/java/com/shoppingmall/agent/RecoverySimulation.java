package com.shoppingmall.agent;

import static com.shoppingmall.agent.Operations.*;
import static com.shoppingmall.agent.OrderEvidence.Snapshot;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.core.env.Environment;
import com.shoppingmall.admin.*;
import com.shoppingmall.common.web.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import tools.jackson.databind.json.JsonMapper;

/**
 * 승인 기반 모의 복구. 주문(또는 합성 실행) 상태를 보고 안전한 복구 동작 하나를 계획으로 남기고,
 * 관리자가 승인하면 상태가 그대로인지 다시 확인한 뒤 복구 결과를 계산만 해서(복제본) 기록함
 */
@Component
@RequiredArgsConstructor
class RecoverySimulation {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final JdbcTemplate db;
    private final OrderEvidence orders;
    private final AdminGate gate;
    private final Environment env;

    /** 승인 대상: 실행 번호, 주문 번호, 합성 실행 번호, 복구 동작, 복구 전 상태, 결제사 금액 */
    record Target(long run, Long order, Long twin, String action, Snapshot before, Integer provider) {}
    /** 모의 복구 결과: 복구 전·후 상태, 복구 뒤에도 남은 발견, 계산에 걸린 시간(마이크로초) */
    record Result(Snapshot before,Snapshot after,List<Finding> remaining,long simulationMicros) {}

    /**
     * 내가 만든 완료된 합성 실행(TWIN)의 결과를 읽어 돌려줌. 이미 모의 복구를 했으면
     * 마지막 복구 뒤 상태로 바꿔서 돌려줌. 없으면 '찾지 못함' 오류
     */
    AgentLab.Trial trial(long id,long owner) {
        var source = db.queryForList("""
            SELECT agent_run_result FROM agent_run WHERE agent_run_id=? AND created_by=?
            AND agent_code='TWIN' AND agent_run_status_code='DONE'
            """,String.class,id,owner);
        if (source.isEmpty()) throw ApiException.notFound("TWIN_NOT_FOUND","합성 실행을 찾지 못했습니다");
        var trial=JSON.treeToValue(JSON.readTree(source.getFirst()).path("facts").path("trial"),AgentLab.Trial.class);
        var results=db.queryForList("""
            SELECT p.recovery_result FROM recovery_plan p JOIN agent_run r USING(agent_run_id)
            WHERE r.twin_run_id=? AND p.created_by=? AND p.recovery_result IS NOT NULL
            ORDER BY p.recovery_plan_id DESC LIMIT 1
            """,String.class,id,owner);
        if (results.isEmpty()) return trial;
        var restored=JSON.readValue(results.getFirst(),Result.class);
        return new AgentLab.Trial(trial.requests(),trial.peak(),trial.sold(),trial.remaining(),trial.oversold(),
                trial.duplicatePayments(),trial.stockDifference(),trial.pointDifference(),trial.duplicateRefunds(),
                trial.requestsPerSecond(),trial.p95Micros(),trial.p99Micros(),trial.detectionMicros(),
                restored.after(),trial.providerAmount(),trial.timeline());
    }

    /**
     * 발견이 딱 하나이고 상태가 조건에 맞을 때만 복구 동작을 고름: 결제 모름 → LOOKUP_APPROVED,
     * 결제 상태 어긋남 → SYNC_PAID, 적립금 덜 돌려줌 → RESTORE_POINTS. 안 맞으면 null(사람이 봐야 함)
     */
    static String action(Snapshot s,List<Finding> findings,Integer provider) {
        if (findings.size()!=1) return null;
        return switch(findings.getFirst().code()) {
            case "PAYMENT_UNKNOWN" -> s.inFlight()==1 && s.pending() && !s.fulfilled() && s.approvals()==0
                    && !s.collected() && provider!=null && provider==s.expected() ? "LOOKUP_APPROVED" : null;
            case "PAYMENT_STATE" -> s.pending() && !s.fulfilled() && s.approvals()==1 && s.inFlight()==0
                    && s.expected()==s.approved() ? "SYNC_PAID" : null;
            case "POINT_RETURN" -> s.due()>s.restored() && s.due()<=s.used() ? "RESTORE_POINTS" : null;
            default -> null;
        };
    }

    /**
     * 승인 대상의 복구 전 상태를 다시 점검해 같은 동작이 나오는지 확인한 뒤, 복구 뒤 상태를 계산하고
     * 그 상태를 다시 점검해 남은 발견과 함께 돌려줌. 동작이 달라졌으면 '상태가 바뀜' 오류
     */
    static Result simulate(Target t) {
        long start=System.nanoTime();
        var s=t.before;
        var audit=new Report();
        s.inspect(audit);
        String action=action(s,audit.findings,t.provider);
        if (action==null || !action.equals(t.action)) throw stale();
        boolean payment=!action.equals("RESTORE_POINTS");
        var after=new Snapshot(s.id(),s.expected(),payment?s.expected():s.approved(),payment?1:s.approvals(),
                payment || s.collected(),!payment && s.pending(),payment || s.fulfilled(),payment?0:s.inFlight(),
                s.points(),s.allocated(),s.used(),s.due(),payment?s.restored():s.due(),s.stockDifferences());
        var verify=new Report();
        after.inspect(verify);
        return new Result(s,after,verify.findings,(System.nanoTime()-start)/1000);
    }

    /**
     * 고를 복구 동작이 있으면 승인 카드용 세션·도구 호출(ASKED)·복구 계획(15분 유효)을 DB에 만들고 보고서에 적음.
     * 없으면 '복구 불필요' 또는 '수동 검토'만 적음
     */
    void plan(long run,long owner,Long twin,Snapshot s,Integer provider,Report r) {
        String action=action(s,r.findings,provider);
        if (action==null) {
            r.facts.put("계획",r.findings.isEmpty() ? "복구 불필요" : "수동 검토 · 재조회 근거 또는 단일 안전 전이 부족");
            return;
        }
        String event="ops-" + UUID.randomUUID();
        String input=JSON.writeValueAsString(new Target(run,s.id(),twin,action,s,provider));
        db.update("""
            INSERT INTO agent_session(anthropic_session_identifier,agent_kind_code,admin_id,agent_consented_at,agent_session_last_used_at)
            VALUES (?,'ADMIN',?,NULL,NOW())
            """,event,owner);
        long session=db.queryForObject("SELECT LAST_INSERT_ID()",Long.class);
        db.update("UPDATE agent_run SET agent_session_id=? WHERE agent_run_id=?",session,run);
        db.update("""
            INSERT INTO agent_tool_call(agent_session_id,anthropic_event_identifier,agent_tool_name,agent_tool_input_content,
              agent_tool_permission_code,agent_tool_call_status_code,agent_approved_input_digest)
            VALUES (?,?,'simulate_recovery',?,'ask','ASKED',SHA2(CONCAT('simulate_recovery:',?),256))
            """,session,event,input,input);
        long call=db.queryForObject("SELECT LAST_INSERT_ID()",Long.class);
        db.update("""
            INSERT INTO recovery_plan(agent_run_id,agent_tool_call_id,recovery_action_code,recovery_expires_at,created_by)
            VALUES (?,?,?,NOW(6)+INTERVAL 15 MINUTE,?)
            """,run,call,action,owner);
        r.facts.put("계획",action + " · 승인 후 복제본만 변경");
        r.facts.put("승인 대상",s);
    }

    /** 계획이 낡았거나 만료됐다는 충돌 오류를 만듦 */
    private static ApiException stale() { return ApiException.conflict("STALE_PLAN","상태가 바뀌었거나 만료되었습니다. 계획을 다시 만드세요"); }

    /**
     * 복구 계획의 승인·거절을 처리함(결제 메뉴 편집 권한 필요). 줄을 잠그고 입력이 바뀌지 않았는지, 계획이 유효한지,
     * 주문·합성 상태가 계획 때와 같은지 확인한 뒤 승인이면 모의 복구 결과를 적고 돌려줌. 같은 답을 다시 보내면 앞 결과를 돌려줌
     */
    Object decide(HttpServletRequest req,String event,boolean allow) {
        return gate.run(Menu.PAYMENT,Task.EDIT,false,req,() -> {
            var admin=AdminWork.now().admin();
            Role.RECOVERY.check(admin,env.matchesProfiles("prod","production"));
            long owner=admin.adminId();
            var rows=db.queryForList("""
                SELECT p.agent_run_id,p.recovery_action_code,p.recovery_result,p.recovery_expires_at>NOW(6) valid_plan,
                  c.agent_tool_call_id,c.agent_tool_input_content,c.agent_tool_call_status_code,r.order_id,r.twin_run_id,
                  c.agent_approved_input_digest=SHA2(CONCAT(c.agent_tool_name,':',c.agent_tool_input_content),256) intact
                FROM recovery_plan p JOIN agent_run r USING(agent_run_id) JOIN agent_tool_call c USING(agent_tool_call_id)
                JOIN agent_session s ON s.agent_session_id=c.agent_session_id AND s.agent_session_id=r.agent_session_id
                WHERE c.anthropic_event_identifier=? AND c.agent_tool_name='simulate_recovery' AND c.agent_tool_permission_code='ask'
                  AND s.admin_id=? AND p.created_by=? AND r.created_by=? AND s.agent_session_deleted_at IS NULL
                FOR UPDATE
                """,event,owner,owner,owner);
            if (rows.isEmpty()) throw stale();
            var row=rows.getFirst();
            var status=row.get("agent_tool_call_status_code");
            if ("DONE".equals(status) && allow) return JSON.readTree((String)row.get("recovery_result"));
            if ("REJECTED".equals(status) && !allow) return Map.of("rejected",true);
            if (!"ASKED".equals(status) || !yes(row.get("valid_plan")) || !yes(row.get("intact"))) throw stale();
            long call=((Number)row.get("agent_tool_call_id")).longValue();
            if (!allow) {
                db.update("UPDATE agent_tool_call SET agent_tool_call_status_code='REJECTED',agent_tool_decided_at=NOW(),updated_at=NOW(),updated_by=? WHERE agent_tool_call_id=?",owner,call);
                return Map.of("rejected",true);
            }
            var t=JSON.readValue((String)row.get("agent_tool_input_content"),Target.class);
            if (!matchesId(t.run,row.get("agent_run_id")) || !matchesId(t.twin,row.get("twin_run_id"))
                    || !matchesId(t.order,row.get("order_id")) || !t.action.equals(row.get("recovery_action_code"))) throw stale();
            var check=new Report();
            if (t.twin!=null) {
                db.queryForObject("SELECT agent_run_id FROM agent_run WHERE agent_run_id=? FOR UPDATE",Long.class,t.twin);
                var source=trial(t.twin,owner);
                if (!t.before.equals(source.snapshot()) || !Objects.equals(t.provider,source.providerAmount())) throw stale();
            } else {
                db.queryForObject("SELECT order_id FROM orders WHERE order_id=? FOR UPDATE",Long.class,t.order);
                if (!t.before.equals(orders.inspect(t.order,check).getFirst()) || !t.action.equals(action(t.before,check.findings,null))) throw stale();
            }
            if (db.update("""
                UPDATE agent_tool_call SET agent_tool_call_status_code='APPROVED',agent_tool_decided_at=NOW(),updated_by=?
                WHERE agent_tool_call_id=? AND agent_tool_call_status_code='ASKED' AND created_at>=NOW()-INTERVAL 15 MINUTE
                """,owner,call)!=1) throw stale();
            Result result=simulate(t);
            String json=JSON.writeValueAsString(result);
            db.update("UPDATE recovery_plan SET recovery_result=?,updated_by=? WHERE agent_tool_call_id=?",json,owner,call);
            db.update("""
                UPDATE agent_tool_call SET agent_tool_call_status_code='DONE',agent_tool_result_content=?,agent_tool_finished_at=NOW(),
                  agent_execution_actor_id=?,updated_at=NOW() WHERE agent_tool_call_id=?
                """,json,owner,call);
            return result;
        });
    }

    /** 기대한 번호와 DB 값이 같은지(둘 다 비었으면 같음) */
    private static boolean matchesId(Long expected,Object value) {
        return expected == null ? value == null : value instanceof Number n && expected == n.longValue();
    }

    /** DB 값이 참(true 또는 1)인지 */
    private static boolean yes(Object value) { return Boolean.TRUE.equals(value) || value instanceof Number n && n.intValue()==1; }
}
