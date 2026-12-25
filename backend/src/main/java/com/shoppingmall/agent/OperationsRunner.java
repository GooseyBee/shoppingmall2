package com.shoppingmall.agent;

import static com.shoppingmall.agent.Operations.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;
import org.springframework.core.env.Environment;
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
    private final ExecutorService pool = new ThreadPoolExecutor(2,2,0,TimeUnit.SECONDS,new ArrayBlockingQueue<>(16));
    private final ConcurrentMap<Long,CompletableFuture<String>> running = new ConcurrentHashMap<>();

    @PreDestroy void stop() { pool.shutdown(); }
    boolean prod() { return env.matchesProfiles("prod","production"); }

    record Request(Long orderId,Long twinRunId,String scenario,Boolean confirm) {
        void validate(Role role,boolean production) {
            if (orderId!=null && twinRunId!=null || (orderId!=null || twinRunId!=null)
                    && !Set.of(Role.RECONCILE,Role.INCIDENT,Role.RECOVERY).contains(role)
                    || twinRunId!=null && production || role==Role.RECOVERY && twinRunId==null && orderId==null)
                throw ApiException.badRequest("INVALID_TARGET","주문 또는 합성 실행 하나를 선택하세요");
            if (role==Role.TWIN && (!Boolean.TRUE.equals(confirm) || !("NORMAL".equals(scenario) || "LOSS".equals(scenario))))
                throw ApiException.badRequest("CONFIRM_TWIN","합성 시나리오를 확인하세요");
        }
    }

    long submit(Role role,Request request,AdminPrincipal user,Supplier<AdminPrincipal> current) {
        role.check(user,prod());
        request.validate(role,prod());
        if (request.twinRunId!=null && db.queryForList("""
                SELECT agent_run_id FROM agent_run WHERE agent_run_id=? AND created_by=?
                  AND agent_code='TWIN' AND agent_run_status_code='DONE'
                """,Long.class,request.twinRunId,user.adminId()).isEmpty())
            throw ApiException.notFound("TWIN_NOT_FOUND","합성 실행을 찾지 못했습니다");
        db.update("""
            INSERT INTO agent_run(agent_code,agent_run_status_code,order_id,twin_run_id,created_by)
            VALUES (?,'RUNNING',?,?,?)
            """,role.name(),request.orderId,request.twinRunId,user.adminId());
        long run=db.queryForObject("SELECT LAST_INSERT_ID()",Long.class);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() {
                running.put(run,new CompletableFuture<>());
                try {
                    pool.execute(() -> execute(run,role,request,current,user.adminId()));
                } catch (RejectedExecutionException ex) {
                    fail(run);
                }
            }
        });
        return run;
    }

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
                if (!report.evaluations.isEmpty()) db.batchUpdate("""
                    INSERT INTO agent_evaluation(agent_run_id,agent_tool_call_id,agent_evaluation_code,agent_evaluation_result)
                    VALUES (?,?,?,?)
                    """,report.evaluations.stream().map(e -> new Object[]{run,e.callId(),e.rule(),e.result()}).toList());
                db.update("UPDATE agent_run SET agent_run_status_code='DONE',agent_run_result=? WHERE agent_run_id=?",
                        json.writeValueAsString(report),run);
            });
            running.remove(run).complete("DONE");
        } catch (RuntimeException e) {
            org.slf4j.LoggerFactory.getLogger(getClass()).warn("운영 실행 실패 #{} {}",run,e.getClass().getSimpleName());
            fail(run);
        }
    }

    private void fail(long run) {
        try {
            var tx=new TransactionTemplate(manager);
            tx.setPropagationBehavior(TransactionTemplate.PROPAGATION_REQUIRES_NEW);
            tx.executeWithoutResult(s -> db.update("UPDATE agent_run SET agent_run_status_code='FAILED' WHERE agent_run_id=? AND agent_run_status_code='RUNNING'",run));
        } finally {
            running.remove(run).complete("FAILED");
        }
    }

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
                    var rows=orders.inspect(req.orderId,r);
                    if (req.orderId!=null) {
                        target=rows.getFirst();
                        r.facts.put("주문",target);
                        r.facts.put("타임머신",orders.timeline(req.orderId,owner,role==Role.RECOVERY));
                    }
                }
                if (role==Role.RECOVERY) recovery.plan(run,owner,req.twinRunId,target,trial==null?null:trial.providerAmount(),r);
            }
            case SECURITY -> checks.security(r);
            case GOVERNANCE -> audit.run(r);
            case PRIVACY -> checks.lifecycle(r);
            case INCIDENT -> {
                if (trial!=null) OperationalChecks.diagnose(r,0,trial.snapshot().inFlight(),0,0);
                else {
                    checks.incident(r);
                    if (req.orderId!=null) r.facts.put("타임머신",orders.timeline(req.orderId,owner,role==Role.RECOVERY));
                }
            }
            case RELEASE -> AgentLab.compare(r,req.scenario==null?"NORMAL":req.scenario);
            case TWIN -> {
                var result=AgentLab.simulate("LOSS".equals(req.scenario));
                r.facts.put("trial",result);
                result.snapshot().inspect(r);
            }
        }
        return r;
    }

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
