package com.shoppingmall.agent;

import static com.shoppingmall.agent.Operations.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import com.shoppingmall.admin.AdminPrincipal;
import com.shoppingmall.common.web.ApiException;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import tools.jackson.databind.json.JsonMapper;

/**
 * 운영 점검 에이전트 실행을 맡는 곳. 요청을 검사해 agent_run 줄을 만들고, 저장이 끝난 뒤 작은 작업 줄(동시 2개)에서
 * 역할별 점검을 돌려 발견·평가·결과를 DB에 적음. 진행 상황은 SSE로 알려 줌
 */
@Component
@RequiredArgsConstructor
class OperationsRunner {
    private final JdbcTemplate db;
    private final Environment env;
    private final PlatformTransactionManager manager;
    private final OperationalChecks checks;
    private final ToolAudit audit;
    private final OrderEvidence orders;
    private final RecoverySimulation recovery;
    private final JsonMapper json = JsonMapper.builder().build();
    private final ThreadPoolExecutor pool = new ThreadPoolExecutor(2,2,0,TimeUnit.SECONDS,new ArrayBlockingQueue<>(16));
    private final ConcurrentMap<Long,CompletableFuture<String>> running = new ConcurrentHashMap<>();

    /** 서버가 꺼질 때 작업 줄을 멈춤 */
    @PreDestroy void stop() { pool.shutdown(); }

    /**
     * 서버가 켜졌을 때, 이 서버가 켜지기 전에 만들어져 RUNNING으로 남은 실행을 FAILED로 닫고 사유를 적음.
     * 실행은 이 서버의 메모리 안에서만 돌므로, 켜지기 전 것은 끝낼 수 없음. ◆ 상태값에 INTERRUPTED가 없어 FAILED + 사유로 적음
     */
    @EventListener(ApplicationReadyEvent.class)
    void closeLost() {
        var started=new java.sql.Timestamp(java.lang.management.ManagementFactory.getRuntimeMXBean().getStartTime());
        int n=db.update("UPDATE agent_run SET agent_run_status_code='FAILED',agent_run_result=? WHERE agent_run_status_code='RUNNING' AND created_at<?",
                reason("서버가 꺼져 끝내지 못했습니다"),started);
        if (n>0) org.slf4j.LoggerFactory.getLogger(getClass()).info("끝내지 못한 운영 실행 {}건을 FAILED로 닫음",n);
    }

    /** 실패 사유 한 줄을 보고서와 같은 모양의 JSON으로 만듦(화면이 그대로 그림) */
    private String reason(String text) {
        var r=new Report();
        r.facts.put("실패 사유",text);
        return json.writeValueAsString(r);
    }
    /** 지금 운영(prod·production) 설정으로 켜졌는지 */
    boolean prod() { return env.matchesProfiles("prod","production"); }

    /** 실행 요청: 볼 주문 번호, 합성 실행 번호, 시나리오, 합성 확인 여부 */
    record Request(Long orderId,Long twinRunId,String scenario,Boolean confirm,Integer days) {
        /** 지난 며칠까지 볼지. 안 주면 0(오늘만) */
        int span() { return days==null ? 0 : days; }
        /**
         * 역할에 맞는 요청인지 검사함. 주문과 합성 실행을 같이 고르거나, 대상을 못 받는 역할에 대상을 주거나,
         * 운영에서 합성 실행을 고르거나, 복구에 대상이 없으면 오류. 합성(TWIN)은 확인과 NORMAL·LOSS 시나리오가 있어야 함
         */
        void validate(Role role,boolean production) {
            if (orderId!=null && twinRunId!=null || (orderId!=null || twinRunId!=null)
                    && !Set.of(Role.RECONCILE,Role.INCIDENT,Role.RECOVERY).contains(role)
                    || twinRunId!=null && production || role==Role.RECOVERY && twinRunId==null && orderId==null)
                throw ApiException.badRequest("INVALID_TARGET","주문 또는 합성 실행 하나를 선택하세요");
            if (role==Role.TWIN && (!Boolean.TRUE.equals(confirm) || !AgentLab.FAULTS.containsKey(String.valueOf(scenario))))
                throw ApiException.badRequest("CONFIRM_TWIN","합성 시나리오를 확인하세요");
            // 기간은 대상 없이 돌리는 정합성 점검에만 씀. ◆ 위쪽 끝 3650일은 잘못 넣은 큰 수를 막는 값
            if (days!=null && (days<0 || days>3650 || role!=Role.RECONCILE || orderId!=null || twinRunId!=null))
                throw ApiException.badRequest("INVALID_DAYS","기간은 정합성 점검에서 0~3650일로 적어 주세요");
            // 없는 시나리오는 실행을 만들기 전에 400으로 돌려줌(합성 입력만 쓰는 계산이라 DB를 읽지 않음)
            if (role==Role.RELEASE) AgentLab.compare(new Report(),scenario==null?"NORMAL":scenario);
            if (scenario!=null && role==Role.SECURITY) AgentPresets.security(scenario,new Report());
            if (scenario!=null && role==Role.PRIVACY) AgentPresets.privacy(scenario,new Report());
            if (scenario!=null && role==Role.INCIDENT && orderId==null && twinRunId==null) AgentPresets.incident(scenario,new Report());
        }
    }

    /**
     * 권한과 요청을 검사하고 실행 줄(RUNNING)을 만든 뒤 번호를 돌려줌.
     * DB 저장이 확정된 뒤에 작업 줄에 실행을 넣고, 줄이 꽉 차면 실패로 적음
     */
    long submit(Role role,Request request,AdminPrincipal user,Supplier<AdminPrincipal> current) {
        role.check(user,prod());
        request.validate(role,prod());
        if (request.twinRunId!=null && db.queryForList("""
                SELECT agent_run_id FROM agent_run WHERE agent_run_id=? AND created_by=?
                  AND agent_code='TWIN' AND agent_run_status_code='DONE'
                """,Long.class,request.twinRunId,user.adminId()).isEmpty())
            throw ApiException.notFound("TWIN_NOT_FOUND","합성 실행을 찾지 못했습니다");
        if (request.orderId!=null && db.queryForList("SELECT order_id FROM orders WHERE order_id=?",Long.class,request.orderId).isEmpty())
            throw ApiException.notFound("ORDER_NOT_FOUND","주문을 찾지 못했습니다");
        if (pool.getQueue().remainingCapacity()==0)
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,"OPERATIONS_BUSY","실행이 밀려 있습니다. 잠시 뒤 다시 눌러 주세요");
        db.update("""
            INSERT INTO agent_run(agent_code,agent_run_status_code,order_id,twin_run_id,created_by)
            VALUES (?,'RUNNING',?,?,?)
            """,role.name(),request.orderId,request.twinRunId,user.adminId());
        long run=db.queryForObject("SELECT LAST_INSERT_ID()",Long.class);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            /** DB 저장이 확정되면 실행을 작업 줄에 넣음 */
            @Override public void afterCommit() {
                running.put(run,new CompletableFuture<>());
                try {
                    pool.execute(() -> execute(run,role,request,current,user.adminId()));
                } catch (RejectedExecutionException ex) {
                    fail(run,"실행이 밀려 시작하지 못했습니다");
                }
            }
        });
        return run;
    }

    /**
     * 실행 본체: 같은 관리자가 아직 권한이 있는지 다시 확인하고 점검을 돌린 뒤,
     * 발견·평가를 넣고 결과를 DONE으로 적음. 실패하면 FAILED로 적음
     */
    private void execute(long run,Role role,Request req,Supplier<AdminPrincipal> current,long owner) {
        try {
            var tx=new TransactionTemplate(manager);
            tx.setIsolationLevel(TransactionTemplate.ISOLATION_REPEATABLE_READ);
            tx.executeWithoutResult(status -> {
                var actor=current.get();
                if (actor.adminId()!=owner) throw new IllegalStateException();
                role.check(actor,prod());
                var report=analyze(run,role,req,owner);
                for (var f : report.findings) db.update("""
                    INSERT INTO agent_finding(agent_run_id,order_id,agent_finding_code,agent_severity_code,agent_finding_evidence,agent_recommendation)
                    VALUES (?,?,?,?,?,?)
                    """,run,f.orderId(),f.code(),f.severity(),f.evidence(),f.advice());
                // preset의 합성 호출(번호가 음수)은 실제 도구 호출이 아니라 평가 표에 넣지 않음(보고서 JSON에만 남음)
                var saved=report.evaluations.stream().filter(e -> e.callId()==null || e.callId()>0).toList();
                if (!saved.isEmpty()) db.batchUpdate("""
                    INSERT INTO agent_evaluation(agent_run_id,agent_tool_call_id,agent_evaluation_code,agent_evaluation_result)
                    VALUES (?,?,?,?)
                    """,saved.stream().map(e -> new Object[]{run,e.callId(),e.rule(),e.result()}).toList());
                db.update("UPDATE agent_run SET agent_run_status_code='DONE',agent_run_result=? WHERE agent_run_id=?",
                        json.writeValueAsString(report),run);
            });
            running.remove(run).complete("DONE");
        } catch (RuntimeException e) {
            org.slf4j.LoggerFactory.getLogger(getClass()).warn("운영 실행 실패 #{} {}",run,e.getClass().getSimpleName());
            fail(run,e instanceof ApiException api ? api.getMessage() : "실행 중 오류(" + e.getClass().getSimpleName() + ")");
        }
    }

    /** 실행을 따로 저장(새 트랜잭션)해서 FAILED로 바꾸고 사유를 적고, 기다리는 화면에 FAILED를 알림 */
    private void fail(long run,String why) {
        try {
            var tx=new TransactionTemplate(manager);
            tx.setPropagationBehavior(TransactionTemplate.PROPAGATION_REQUIRES_NEW);
            tx.executeWithoutResult(s -> db.update("UPDATE agent_run SET agent_run_status_code='FAILED',agent_run_result=? WHERE agent_run_id=? AND agent_run_status_code='RUNNING'",reason(why),run));
        } finally {
            running.remove(run).complete("FAILED");
        }
    }

    /**
     * 역할별 점검을 돌려 보고서를 만듦: 주문 대조·복구, 보안, 도구 감사, 개인정보 수명, 장애 진단, 배포 비교, 합성 실행.
     * 합성 실행을 골랐으면 합성 사건과 관측 이력도 보고서에 넣음
     */
    private Report analyze(long run,Role role,Request req,long owner) {
        var r=new Report();
        r.facts.put("방식","로컬 규칙 · 외부 AI 호출 0");
        var trial=req.twinRunId==null ? null : recovery.trial(req.twinRunId,owner);
        if (trial!=null) {
            r.facts.put("합성 사건",trial.timeline());
            r.facts.put("합성 실행",req.twinRunId);
            r.facts.put("관측 이력",db.queryForList("""
                SELECT r.created_at observedAt,r.agent_code agent,c.agent_tool_decided_at decisionAt,
                  c.agent_tool_call_status_code decision,c.agent_tool_finished_at finishedAt
                FROM agent_run r LEFT JOIN recovery_plan p USING(agent_run_id)
                LEFT JOIN agent_tool_call c USING(agent_tool_call_id)
                WHERE r.twin_run_id=? AND r.created_by=? ORDER BY r.agent_run_id
                """,req.twinRunId,owner));
        }
        switch (role) {
            case RECONCILE,RECOVERY -> {
                OrderEvidence.Snapshot target=null;
                if (trial!=null) {
                    target=trial.snapshot();
                    target.inspect(r);
                    r.facts.put("합성 주문",target);
                } else {
                    var rows=orders.inspect(req.orderId,req.span(),r);
                    if (req.orderId!=null) {
                        target=rows.getFirst();
                        r.facts.put("주문",target);
                        r.facts.put("타임머신",orders.timeline(req.orderId,owner,role==Role.RECOVERY));
                    }
                }
                if (role==Role.RECOVERY) recovery.plan(run,owner,req.twinRunId,target,trial==null?null:trial.providerAmount(),r);
            }
            // scenario가 있으면 preset(합성 입력, DB 쓰기 없음), 없으면 실제 기록 점검
            case SECURITY -> { if (req.scenario!=null) AgentPresets.security(req.scenario,r); else checks.security(r); }
            case GOVERNANCE -> { if (req.scenario!=null) AgentPresets.governance(req.scenario,audit,r); else audit.run(r); }
            case PRIVACY -> { if (req.scenario!=null) AgentPresets.privacy(req.scenario,r); else checks.lifecycle(r); }
            case INCIDENT -> {
                if (trial!=null) OperationalChecks.diagnose(r,0,trial.snapshot().inFlight(),0,0);
                else if (req.scenario!=null && req.orderId==null) AgentPresets.incident(req.scenario,r);
                else {
                    checks.incident(r);
                    if (req.orderId!=null) r.facts.put("타임머신",orders.timeline(req.orderId,owner,role==Role.RECOVERY));
                }
            }
            case RELEASE -> AgentLab.compare(r,req.scenario==null?"NORMAL":req.scenario);
            case TWIN -> {
                var result=AgentLab.simulate(req.scenario);
                r.facts.put("trial",result);
                result.snapshot().inspect(r);
            }
        }
        return r;
    }

    /** 실행 번호의 진행 상황을 SSE로 보냄: 지금 상태를 먼저 보내고, 끝나면 done(DONE·FAILED, 서버가 다시 켜져 잃은 실행은 INTERRUPTED)을 보냄 */
    SseEmitter progress(long id,String status) {
        var stream=new SseEmitter(30000L);
        try {
            stream.send(SseEmitter.event().name("progress").data(status));
            var task=running.get(id);
            if (task==null) {
                String latest=db.queryForObject("SELECT agent_run_status_code FROM agent_run WHERE agent_run_id=?",String.class,id);
                task=CompletableFuture.completedFuture("RUNNING".equals(latest)?"INTERRUPTED":latest);
            }
            task.thenAccept(value -> {
                try {
                    stream.send(SseEmitter.event().name("done").data(value));
                    stream.complete();
                } catch (java.io.IOException | IllegalStateException e) { stream.completeWithError(e); }
            });
        } catch (java.io.IOException e) { stream.completeWithError(e); }
        return stream;
    }
}
