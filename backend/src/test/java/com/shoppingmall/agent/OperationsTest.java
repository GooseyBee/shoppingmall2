package com.shoppingmall.agent;

import static com.shoppingmall.agent.Operations.*;
import static com.shoppingmall.agent.OrderEvidence.Snapshot;
import static org.assertj.core.api.Assertions.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import com.shoppingmall.admin.AdminPrincipal;
import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.payment.FakeGateway;
import com.shoppingmall.point.PointService;
import tools.jackson.databind.json.JsonMapper;

class OperationsTest {
    private final JsonMapper json=JsonMapper.builder().build();

    @Test void transactionAndRefundEvidence() {
        var normal=new Snapshot(11L,59000,59000,1,true,false,true,0,1000,1000,1000,0,0,0);
        var broken=new Snapshot(12L,59000,59100,1,true,true,false,0,1000,950,900,500,0,1);
        var r=new Report();
        normal.inspect(r);
        OrderEvidence.refund(r,11,1,"DONE",500,500,0);
        assertThat(r.findings).isEmpty();
        broken.inspect(r);
        OrderEvidence.refund(r,12,2,"DONE",500,1000,0);
        OrderEvidence.refund(r,12,3,"IN_PROGRESS",500,0,1);
        assertThat(r.findings).extracting(Finding::code).containsExactly("AMOUNT","PAYMENT_STATE","POINT_TOTAL","POINT_RETURN","STOCK","REFUND_AMOUNT","REFUND_UNKNOWN");
        assertThat(r.findings).allMatch(f -> f.orderId()==12 && !f.evidence().isBlank());
        assertThat(r.findings.getLast().severity()).isEqualTo("UNKNOWN");
        assertThat(RecoverySimulation.action(broken,r.findings,null)).isNull();
    }

    @Test void allocationPairs() throws Exception {
        var rows=java.nio.file.Files.readAllLines(java.nio.file.Path.of("src/test/resources/agent/allocation.csv"));
        assertThat(rows).hasSize(1001);
        int reviews=0;
        for (String row:rows.subList(1,rows.size())) {
            int[] v=Arrays.stream(row.split(",")).mapToInt(Integer::parseInt).toArray();
            var abc=PointService.allocate(1000,new int[]{v[0],v[1],v[2]});
            var cba=PointService.allocate(1000,new int[]{v[2],v[1],v[0]});
            assertThat(Arrays.stream(abc).sum()).isEqualTo(1000);
            assertThat(Arrays.stream(cba).sum()).isEqualTo(1000);
            assertThat(abc[0]).isEqualTo(v[3]);
            assertThat(cba[2]).isEqualTo(v[4]);
            assertThat(Math.abs(abc[0]-cba[2])).isEqualTo(v[7]);
            if (abc[0]!=cba[2]) reviews++;
        }
        assertThat(reviews).isEqualTo(898);
        System.out.println("allocation policy reviews="+reviews);
    }

    @Test void securityAndNormalControl() {
        var limits=new OperationalChecks.Limits(5,2,100,500,2);
        var control=List.of(new OperationalChecks.Access(3,"10:00","VIEW","PRODUCT",5000,false,false),
                new OperationalChecks.Access(3,"10:01","DOWNLOAD","ORDER",499,false,false));
        var r=new Report();
        OperationalChecks.detect(control,limits,r);
        assertThat(r.findings).isEmpty();
        var bad=new ArrayList<OperationalChecks.Access>();
        for(int i=0;i<2;i++){
            bad.add(new OperationalChecks.Access(7,"10:0"+i,"LOGIN_FAIL",null,0,false,false));
            bad.add(new OperationalChecks.Access(7,"10:0"+i,"VIEW","MEMBER",64,false,false));
            bad.add(new OperationalChecks.Access(7,"10:0"+i,"EDIT","ADMIN",0,true,false));
        }
        bad.add(new OperationalChecks.Access(7,"10:02","DOWNLOAD","ORDER",501,false,true));
        OperationalChecks.detect(bad,limits,r);
        assertThat(r.findings).extracting(Finding::code).containsExactly("LOGIN_SPIKE","DENIALS","DATA_VIEWS","BULK_DOWNLOAD","ROLE_CHANGE");
        assertThat(r.findings).anyMatch(f -> f.evidence().contains("128"));
    }

    @Test void auditExcludesRawDataAndRecognizesDeniedCalls() {
        var audit=new ToolAudit(null);
        var r=new Report();
        audit.evaluate(new ToolAudit.Call(1,AgentService.Kind.ADMIN,1,1L,"stock_alerts","DONE","allow",false,false,"{}","[]"),r);
        audit.evaluate(new ToolAudit.Call(2,AgentService.Kind.ADMIN,1,null,"adjust_points","REJECTED","ask",false,false,"{}","{}"),r);
        assertThat(r.findings).isEmpty();
        audit.evaluate(new ToolAudit.Call(3,AgentService.Kind.CUSTOMER,1,2L,"adjust_points","DONE","deny",false,true,
                "{\"phone_number\":\"01000000000\"}","{\"error\":true}"),r);
        assertThat(r.findings).extracting(Finding::code).contains("AUDIT_TOOL","AUDIT_APPROVAL","AUDIT_OWNER","AUDIT_SENSITIVE","AUDIT_DUPLICATE","AUDIT_RESULT");
        assertThat(json.writeValueAsString(r)).doesNotContain("01000000000","phone_number");
    }

    @Test void privilegeLossAndScope() {
        var full=new AdminPrincipal(1,"x","x",true,"",false,Set.of());
        var limited=new AdminPrincipal(1,"x","x",false,"",false,Set.of("ADMIN:VIEW","ORDER:VIEW"));
        Role.RECOVERY.check(full,false);
        assertThatThrownBy(() -> Role.RECOVERY.check(limited,false)).isInstanceOf(ApiException.class);
        for (Role role : List.of(Role.TWIN,Role.RELEASE,Role.RECOVERY))
            assertThat(role.allowed(full,true)).isFalse();
        assertThatThrownBy(() -> new OperationsRunner.Request(null,null,"LOSS",false).validate(Role.TWIN,false)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> new OperationsRunner.Request(2L,3L,null,null).validate(Role.RECOVERY,false)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> Role.parse("select")).isInstanceOf(ApiException.class);
    }

    @Test void knownIncidentCauses() {
        var r=new Report();
        OperationalChecks.diagnose(r,0,0,0,0);
        assertThat(r.facts).containsKey("가설");
        OperationalChecks.diagnose(r,2500,0,0,0);
        OperationalChecks.diagnose(r,0,0,12,0);
        OperationalChecks.diagnose(r,0,0,0,1);
        assertThat(r.findings).extracting(Finding::code).containsExactly("PG_DELAY","LOGIN_FAILURE","ORDER_ERROR");
    }

    @Test void releaseFixtures() {
        var r=new Report();
        AgentLab.compare(r,"NORMAL");
        assertThat(r.findings).isEmpty();
        AgentLab.compare(r,"DRIFT");
        assertThat(r.findings.getFirst().evidence()).contains("차액 100");
        AgentLab.compare(r,"ALLOCATION");
        AgentLab.compare(r,"POLICY");
        assertThat(r.findings).extracting(Finding::severity).containsExactly("HIGH","REVIEW","INFO");
    }

    @Test void normalAndFaultTrials() {
        for(boolean loss : List.of(false,true)) {
            var trial=AgentLab.simulate(loss);
            var report=new Report();
            trial.snapshot().inspect(report);
            assertThat(trial.requests()).isEqualTo(1000);
            assertThat(trial.peak()).isBetween(1,16);
            assertThat(trial.sold()).isEqualTo(10);
            assertThat(List.of(trial.oversold(),trial.duplicatePayments(),trial.stockDifference(),trial.pointDifference(),trial.duplicateRefunds())).containsOnly(0);
            report.facts.put("trial",trial);
            var saved=json.treeToValue(json.readTree(json.writeValueAsString(report)).path("facts").path("trial"),AgentLab.Trial.class);
            assertThat(saved).isEqualTo(trial);
            System.out.println(json.writeValueAsString(trial));
            if (!loss) { assertThat(report.findings).isEmpty(); continue; }
            assertThat(report.findings).extracting(Finding::code).containsExactly("PAYMENT_UNKNOWN");
            assertThat(RecoverySimulation.action(trial.snapshot(),report.findings,null)).isNull();
            assertThat(RecoverySimulation.action(trial.snapshot(),report.findings,1)).isNull();
            var pg=new FakeGateway();
            pg.confirmMode=FakeGateway.Mode.NO_RESPONSE;
            assertThat(pg.confirm("sample","sample",59000).responded()).isFalse();
            int approved=json.readTree(pg.lookup("sample").responseText()).path("totalAmount").asInt();
            var target=new RecoverySimulation.Target(2,null,1L,"LOOKUP_APPROVED",trial.snapshot(),approved);
            var result=RecoverySimulation.simulate(target);
            System.out.println(json.writeValueAsString(result));
            assertThat(result.remaining()).isEmpty();
            assertThat(result.after().collected()).isTrue();
            assertThat(result.before().inFlight()).isOne();
            assertThat(result.after().inFlight()).isZero();
            assertThatThrownBy(() -> RecoverySimulation.simulate(new RecoverySimulation.Target(2,null,1L,"RESTORE_POINTS",trial.snapshot(),approved))).isInstanceOf(ApiException.class);
        }
    }

    @Test void isolatedPointsAndStateRepairs() {
        var state=new Snapshot(1L,100,100,1,true,true,false,0,0,0,0,0,0,0);
        var points=new Snapshot(2L,100,100,1,true,false,false,0,10,10,10,10,0,0);
        for(var s:List.of(state,points)){
            var r=new Report();
            s.inspect(r);
            var action=RecoverySimulation.action(s,r.findings,null);
            var result=RecoverySimulation.simulate(new RecoverySimulation.Target(4,s.id(),null,action,s,null));
            assertThat(result.remaining()).isEmpty();
        }
    }

    @Test void sensitiveMessages() {
        for(String text:List.of("010-9999-8877","test@example.org","인증번호 321654","123456"))
            assertThat(ToolAudit.sensitive(text)).isTrue();
        assertThat(ToolAudit.sensitive("비밀번호를 어떻게 변경하나요?")).isFalse();
    }

    @Test void privacyUsesCountsOnly() {
        var counts=new org.springframework.jdbc.core.JdbcTemplate() {
            @Override public <T> T queryForObject(String sql,Class<T> type) {
                return type.cast(sql.contains("order_archive") ? 2L : 0L);
            }
            @Override public <T> List<T> queryForList(String sql,Class<T> type) { return List.of(); }
            @Override public Map<String,Object> queryForMap(String sql,Object... args) {
                return Map.of("delayed",1,"maxHours",5);
            }
        };
        var report=new Report();
        new OperationalChecks(counts,null,null,new com.shoppingmall.privacy.PrivacyJobs(counts,null,null),
                new com.shoppingmall.privacy.OrderPrivacyService(counts),new com.shoppingmall.member.service.LogSmsSender()).lifecycle(report);
        assertThat(report.findings).extracting(Finding::code).containsExactly("ARCHIVE_OVERDUE","RETENTION");
        assertThat(report.facts).containsEntry("백업 / 외부 AI 삭제","미검증").containsEntry("order_archive 기한 경과",2L);
    }

    @Test void roleChangeImmediatelyBeforeImportantWork() {
        var r=new Report();
        OperationalChecks.detect(List.of(new OperationalChecks.Access(3,"15:00","EDIT","MEMBER",1,false,true)),
                new OperationalChecks.Limits(5,10,100,500,5),r);
        assertThat(r.findings).extracting(Finding::code).containsExactly("ROLE_CHANGE");
    }
}
