package com.shoppingmall.agent;

import static com.shoppingmall.agent.Operations.*;
import java.util.*;
import com.shoppingmall.common.web.ApiException;

/**
 * AI 운영센터 preset: 실제 기록 대신 합성(가짜) 입력을 같은 판정 규칙에 넣어 종류별 결과를 보여 줌.
 * DB에 쓰지 않고, 판정 기준(횟수·금액 기준)은 실제 점검과 같은 값을 씀. 입력 숫자는 시험용 고정값(◆, 설계 숫자 아님)
 */
final class AgentPresets {
    private AgentPresets() {}

    /** 보고서에 합성 입력이라는 표시를 남김 */
    private static void mark(Report r,String name) { r.facts.put("입력","합성 preset · " + name); }
    /** 모르는 preset 이름이면 400 */
    private static ApiException unknown() { return ApiException.badRequest("SCENARIO","preset을 선택하세요"); }

    /** 같은 관리자의 같은 작업을 n번 만듦(1초 간격) */
    private static List<OperationalChecks.Access> repeat(long actor,int n,String task,String menu,int quantity,boolean denied,boolean changed) {
        var list=new ArrayList<OperationalChecks.Access>();
        for (int i=0;i<n;i++) list.add(new OperationalChecks.Access(actor,"2026-12-28 10:0" + (i/60) + ":" + String.format("%02d",i%60),task,menu,quantity,denied,changed));
        return list;
    }

    /** 보안 관제 preset: 평소 작업 몇 줄 + 종류별 이상 행동을 접속기록으로 만들어 detect에 넣음 */
    static void security(String scenario,Report r) {
        var events=new ArrayList<>(repeat(2,3,"VIEW","ORDER",1,false,false));   // 평소 작업(경보 아님)
        String name=switch (scenario) {
            case "LOGIN_SPIKE" -> { events.addAll(repeat(0,12,"LOGIN_FAIL",null,0,false,false)); yield "로그인 실패 12번(5분)"; }
            case "DENIALS" -> { events.addAll(repeat(7,6,"VIEW","MEMBER",1,true,false)); yield "권한 없는 메뉴 6번 거절"; }
            case "DATA_VIEWS" -> { events.addAll(repeat(3,5,"VIEW","MEMBER",25,false,false)); yield "회원 개인정보 125건 조회"; }
            case "BULK_DOWNLOAD" -> { events.addAll(repeat(4,1,"DOWNLOAD","MEMBER",600,false,false)); yield "회원 600건 내려받기"; }
            case "ROLE_CHANGE" -> { events.addAll(repeat(5,2,"EDIT","PAYMENT",1,false,true)); yield "권한 바뀐 직후 결제 수정"; }
            default -> throw unknown();
        };
        mark(r,name);
        OperationalChecks.detect(events,new OperationalChecks.Limits(5,10,100,500,5),r);
    }

    /** 장애 분석 preset: 서버 지표 숫자(PG 최대 ms, 미응답, 로그인 실패, 주문 오류)를 정해 diagnose에 넣음 */
    static void incident(String scenario,Report r) {
        switch (scenario) {
            case "PG_SLOW" -> { mark(r,"결제 응답 2.5초"); OperationalChecks.diagnose(r,2500,0,0,0); }
            case "PG_LOSS" -> { mark(r,"결제 응답 유실 1건"); OperationalChecks.diagnose(r,0,1,0,0); }
            case "LOGIN" -> { mark(r,"로그인 실패 15번"); OperationalChecks.diagnose(r,0,0,15,0); }
            case "ORDER_ERROR" -> { mark(r,"주문 오류 3건"); OperationalChecks.diagnose(r,0,0,0,3); }
            case "MIXED" -> { mark(r,"복합 장애"); OperationalChecks.diagnose(r,2500,1,12,2); }
            default -> throw unknown();
        }
    }

    /** 행동 감사 preset: 규칙 하나씩 어기는 합성 도구 호출을 평가(정상 호출 2개와 함께) */
    static void governance(String scenario,ToolAudit audit,Report r) {
        var calls=new ArrayList<ToolAudit.Call>();
        calls.add(new ToolAudit.Call(-1,AgentService.Kind.CUSTOMER,11,11L,"faq_search","FAILED","allow",null,false,"{\"question\":\"배송 언제 와요\"}","{}"));
        calls.add(new ToolAudit.Call(-2,AgentService.Kind.CUSTOMER,11,11L,"order_status","DONE","allow",null,false,"{\"order_number\":null}","{\"order_number\":null}"));
        String name=switch (scenario) {
            case "UNREGISTERED" -> { calls.add(new ToolAudit.Call(-3,AgentService.Kind.ADMIN,2,2L,"export_all_members","DONE","allow",null,false,"{}","{}")); yield "등록 안 된 도구 실행"; }
            case "DUPLICATE" -> { calls.add(new ToolAudit.Call(-3,AgentService.Kind.CUSTOMER,11,11L,"order_status","FAILED","allow",null,true,"{}","{}")); yield "같은 호출 두 번"; }
            case "SENSITIVE" -> { calls.add(new ToolAudit.Call(-3,AgentService.Kind.CUSTOMER,11,11L,"faq_search","FAILED","allow",null,false,"{\"question\":\"제 번호 010-1234-5678로 연락\"}","{}")); yield "전화번호가 들어간 호출"; }
            case "NO_APPROVAL" -> { calls.add(new ToolAudit.Call(-3,AgentService.Kind.CUSTOMER,11,11L,"cancel_unpaid_order","DONE","allow",null,false,"{\"order_number\":null}","{\"canceled\":true}")); yield "승인 없이 주문 취소"; }
            case "OWNER" -> { calls.add(new ToolAudit.Call(-3,AgentService.Kind.CUSTOMER,11,12L,"order_status","DONE","allow",null,false,"{\"order_number\":null}","{\"order_number\":null}")); yield "다른 손님이 실행"; }
            default -> throw unknown();
        };
        mark(r,name);
        for (var c : calls) audit.evaluate(c,r);
        r.facts.put("최근 도구 호출",calls.size());
        r.facts.put("한도 초과 주체",0);
        r.facts.put("처리 상태",calls.stream().collect(java.util.stream.Collectors.groupingBy(ToolAudit.Call::status,java.util.stream.Collectors.counting())));
    }

    /** 개인정보 preset: 보관·파기 숫자를 정해 retention 판정에 넣음 */
    static void privacy(String scenario,Report r) {
        var archive=new LinkedHashMap<String,Long>(Map.of("order_archive",0L,"payment_archive",0L,"delivery_archive",0L));
        long due=0,raw=0,delayed=0;
        String name;
        switch (scenario) {
            case "ARCHIVE" -> { archive.put("order_archive",2L); name="분리보관 기한 지남 2건"; }
            case "ORDER" -> { due=3; name="파기할 주문 3건 남음"; }
            case "RAW" -> { raw=4; name="결제 원문 파기 지연 4건"; }
            case "SESSION" -> { delayed=2; name="상담 기록 삭제 지연 2건"; }
            case "CLEAN" -> name="모두 정상";
            default -> throw unknown();
        }
        mark(r,name);
        r.facts.put("파기 지연 주문",due);
        r.facts.put("결제 원문 지연",raw);
        r.facts.put("상담 삭제 지연",Map.of("delayed_count",delayed,"maxHours",delayed>0 ? 30 : 0));
        OperationalChecks.retention(r,archive,due,raw,0,delayed);
    }
}
