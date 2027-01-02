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

/** AI 운영센터 점검 도구(Operations 등)를 DB 없이 바로 불러 보는 단위 시험. */
class OperationsTest {
    private final JsonMapper json=JsonMapper.builder().build();

    /**
     * 정상 주문 증거에는 문제가 없고, 금액·결제 상태·적립금·재고·환불이 어긋난 주문에서는 문제 코드 7개가 나오며
     * 결과를 모르는 문제(UNKNOWN)가 있으면 복구 동작을 고르지 않는지 검사한다.
     */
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

    /**
     * allocation.csv의 1000줄마다 적립금 1000원을 세 상품에 나눴을 때 합이 1000이고 기대값과 같은지,
     * 상품 순서를 뒤집으면 몫이 달라지는 경우(검토 대상)가 898건인지 검사한다.
     */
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

    /**
     * 정상 관리자 접속 기록에는 문제가 없고, 로그인 실패 급증·거부·개인정보 조회·대량 다운로드·권한 변경이 있으면
     * 그 문제 코드가 나오는지 검사한다.
     */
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

    /** 도구 호출 감사는 원문 개인정보(전화번호)를 결과에 남기지 않고, 거부·승인 필요·남의 것·민감정보·중복·결과 오류를 찾는지 검사한다. */
    @Test void auditExcludesRawDataAndRecognizesDeniedCalls() {
        var audit=new ToolAudit(null);
        var r=new Report();
        audit.evaluate(new ToolAudit.Call(1,AgentService.Kind.ADMIN,1,1L,"stock_alerts","DONE","allow",false,false,"{}","[]"),r);
        audit.evaluate(new ToolAudit.Call(2,AgentService.Kind.ADMIN,1,null,"adjust_points","REJECTED","ask",false,false,"{}","{}"),r);
        assertThat(r.findings).isEmpty();
        // 승인 지문이 없던 V67 전 승인 기록: 위반이 아니라 "확인 못 함"(제7차 점검 문제 2)
        audit.evaluate(new ToolAudit.Call(4,AgentService.Kind.ADMIN,1,1L,"adjust_points","DONE","ask",null,false,"{}","{}"),r);
        assertThat(r.findings).extracting(Finding::code).doesNotContain("AUDIT_APPROVAL");
        assertThat(r.evaluations).anySatisfy(e -> assertThat(e).hasToString(new Evaluation(4L,"APPROVAL","UNVERIFIED").toString()));
        r=new Report();
        audit.evaluate(new ToolAudit.Call(3,AgentService.Kind.CUSTOMER,1,2L,"adjust_points","DONE","deny",false,true,
                "{\"phone_number\":\"01000000000\"}","{\"error\":true}"),r);
        assertThat(r.findings).extracting(Finding::code).contains("AUDIT_TOOL","AUDIT_APPROVAL","AUDIT_OWNER","AUDIT_SENSITIVE","AUDIT_DUPLICATE","AUDIT_RESULT");
        assertThat(json.writeValueAsString(r)).doesNotContain("01000000000","phone_number");
    }

    /**
     * 전체 관리자만 복구 역할을 쓸 수 있고, 잃어버림(loss) 상황에서는 어느 역할도 허용되지 않으며
     * 요청 값이 빠졌거나 모르는 역할 이름이면 막는지 검사한다.
     */
    @Test void privilegeLossAndScope() {
        var full=new AdminPrincipal(1,"x","x",true,"",false,Set.of());
        var limited=new AdminPrincipal(1,"x","x",false,"",false,Set.of("ADMIN:VIEW","ORDER:VIEW"));
        Role.RECOVERY.check(full,false);
        assertThatThrownBy(() -> Role.RECOVERY.check(limited,false)).isInstanceOf(ApiException.class);
        for (Role role : List.of(Role.TWIN,Role.RELEASE,Role.RECOVERY))
            assertThat(role.allowed(full,true)).isFalse();
        assertThatThrownBy(() -> new OperationsRunner.Request(null,null,"LOSS",false,null).validate(Role.TWIN,false)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> new OperationsRunner.Request(2L,3L,null,null,null).validate(Role.RECOVERY,false)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> Role.parse("select")).isInstanceOf(ApiException.class);
    }

    /** 알려진 장애 원인(결제 대행사 지연·로그인 실패·주문 오류)을 숫자로 진단하고, 아무 이상 없으면 가설만 남기는지 검사한다. */
    @Test void knownIncidentCauses() {
        var r=new Report();
        OperationalChecks.diagnose(r,0,0,0,0);
        assertThat(r.facts).containsKey("가설");
        OperationalChecks.diagnose(r,2500,0,0,0);
        OperationalChecks.diagnose(r,0,0,12,0);
        OperationalChecks.diagnose(r,0,0,0,1);
        assertThat(r.findings).extracting(Finding::code).containsExactly("PG_DELAY","LOGIN_FAILURE","ORDER_ERROR");
    }

    /** 배포 전후 비교 예시(NORMAL·DRIFT·ALLOCATION·POLICY)에서 정상은 문제 없음, 나머지는 정해진 심각도로 나오는지 검사한다. */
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

    /**
     * 1000건 동시 주문 모의 시험을 정상·결제 응답 끊김 두 번 돌려, 초과 판매·중복 결제 등이 0이고 결과가 JSON으로 그대로 저장되는지 검사한다.
     * 응답이 끊긴 경우엔 재조회 승인으로 모의 복구하면 남은 문제가 없고, 맞지 않는 복구 동작은 막는지도 본다.
     */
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

    /** 결제 상태만 어긋난 주문과 적립금만 어긋난 주문을 각각 모의 복구하면 남은 문제가 없는지 검사한다. */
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

    /** 전화번호·이메일·인증번호·6자리 숫자는 민감한 글로 보고, 평범한 질문은 아니라고 보는지 검사한다. */
    @Test void sensitiveMessages() {
        for(String text:List.of("010-9999-8877","test@example.org","인증번호 321654","123456"))
            assertThat(ToolAudit.sensitive(text)).isTrue();
        assertThat(ToolAudit.sensitive("비밀번호를 어떻게 변경하나요?")).isFalse();
    }

    /** 개인정보 수명 점검은 개수만 세어 보고하고, 보관 기한 지난 줄·보존 문제를 찾으며 백업·외부 AI 삭제는 "미검증"으로 남기는지 검사한다. */
    @Test void privacyUsesCountsOnly() {
        var counts=new org.springframework.jdbc.core.JdbcTemplate() {
            /** 시험용 가짜 DB: order_archive를 세면 2, 나머지는 0을 돌려준다. */
            @Override public <T> T queryForObject(String sql,Class<T> type) {
                return type.cast(sql.contains("order_archive") ? 2L : 0L);
            }
            /** 시험용 가짜 DB: 목록 조회는 늘 빈 목록을 돌려준다. */
            @Override public <T> List<T> queryForList(String sql,Class<T> type) { return List.of(); }
            /** 시험용 가짜 DB: 한 줄 조회는 늘 지연 1건·최대 5시간을 돌려준다. */
            @Override public Map<String,Object> queryForMap(String sql,Object... args) {
                return Map.of("delayed_count",1,"maxHours",5);
            }
        };
        var report=new Report();
        new OperationalChecks(counts,null,null,new com.shoppingmall.privacy.PrivacyJobs(counts,null,null),
                new com.shoppingmall.privacy.OrderPrivacyService(counts),new com.shoppingmall.member.service.LogSmsSender()).lifecycle(report);
        assertThat(report.findings).extracting(Finding::code).containsExactly("ARCHIVE_OVERDUE","RETENTION");
        assertThat(report.facts).containsEntry("백업 / 외부 AI 삭제","미검증").containsEntry("order_archive 기한 경과",2L);
    }

    /** 중요한 일 바로 앞에 권한이 바뀐 접속 기록이 하나만 있어도 ROLE_CHANGE 문제가 나오는지 검사한다. */
    @Test void roleChangeImmediatelyBeforeImportantWork() {
        var r=new Report();
        OperationalChecks.detect(List.of(new OperationalChecks.Access(3,"15:00","EDIT","MEMBER",1,false,true)),
                new OperationalChecks.Limits(5,10,100,500,5),r);
        assertThat(r.findings).extracting(Finding::code).containsExactly("ROLE_CHANGE");
    }

    /**
     * AI 운영센터 preset(합성 입력, DB 없이): 종류마다 기대한 발견 코드가 나오고, 주문 복구는 종류마다 맞는 복구 동작을 고르는지 검사한다.
     */
    @Test void presetsGiveExpectedFindings() {
        Map<String,List<String>> twin=Map.of("NORMAL",List.of(),"LOSS",List.of("PAYMENT_UNKNOWN"),"DOUBLE",List.of("MULTIPLE_APPROVALS"),
                "AMOUNT",List.of("AMOUNT"),"POINT",List.of("POINT_RETURN"),"STOCK",List.of("STOCK"),"STATE",List.of("PAYMENT_STATE"));
        Map<String,String> action=Map.of("LOSS","LOOKUP_APPROVED","STATE","SYNC_PAID","POINT","RESTORE_POINTS");
        twin.forEach((kind,codes) -> {
            var s=AgentLab.faultSnapshot(kind,59000,1000);
            var r=new Report();
            s.inspect(r);
            assertThat(r.findings).as(kind).extracting(Finding::code).containsExactlyElementsOf(codes);
            assertThat(RecoverySimulation.action(s,r.findings,59000)).as(kind).isEqualTo(action.get(kind));
        });
        Map<String,String> security=Map.of("LOGIN_SPIKE","LOGIN_SPIKE","DENIALS","DENIALS","DATA_VIEWS","DATA_VIEWS","BULK_DOWNLOAD","BULK_DOWNLOAD","ROLE_CHANGE","ROLE_CHANGE");
        security.forEach((p,code) -> { var r=new Report(); AgentPresets.security(p,r); assertThat(r.findings).as(p).extracting(Finding::code).containsExactly(code); });
        Map<String,List<String>> incident=Map.of("PG_SLOW",List.of("PG_DELAY"),"PG_LOSS",List.of("PG_DELAY"),"LOGIN",List.of("LOGIN_FAILURE"),
                "ORDER_ERROR",List.of("ORDER_ERROR"),"MIXED",List.of("PG_DELAY","LOGIN_FAILURE","ORDER_ERROR"));
        incident.forEach((p,codes) -> { var r=new Report(); AgentPresets.incident(p,r); assertThat(r.findings).as(p).extracting(Finding::code).containsExactlyElementsOf(codes); });
        Map<String,List<String>> privacy=Map.of("ARCHIVE",List.of("ARCHIVE_OVERDUE"),"ORDER",List.of("RETENTION"),"RAW",List.of("RETENTION"),"SESSION",List.of("RETENTION"),"CLEAN",List.of());
        privacy.forEach((p,codes) -> { var r=new Report(); AgentPresets.privacy(p,r); assertThat(r.findings).as(p).extracting(Finding::code).containsExactlyElementsOf(codes); });
        var audit=new ToolAudit(null);
        Map<String,List<String>> governance=Map.of("UNREGISTERED",List.of("AUDIT_TOOL"),"DUPLICATE",List.of("AUDIT_DUPLICATE"),"SENSITIVE",List.of("AUDIT_SENSITIVE"),
                "NO_APPROVAL",List.of("AUDIT_APPROVAL","AUDIT_RESULT"),"OWNER",List.of("AUDIT_OWNER"));
        governance.forEach((p,codes) -> { var r=new Report(); AgentPresets.governance(p,audit,r); assertThat(r.findings).as(p).extracting(Finding::code).containsExactlyElementsOf(codes); });
        Map<String,List<String>> release=Map.of("SHIPPING",List.of("SHIPPING","TOTAL"),"STATUS",List.of("STATUS"));
        release.forEach((p,codes) -> { var r=new Report(); AgentLab.compare(r,p); assertThat(r.findings).as(p).extracting(Finding::code).containsExactlyElementsOf(codes); });
        assertThatThrownBy(() -> AgentPresets.security("NOPE",new Report())).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> AgentLab.simulate("NOPE")).isInstanceOf(ApiException.class);
    }
}
