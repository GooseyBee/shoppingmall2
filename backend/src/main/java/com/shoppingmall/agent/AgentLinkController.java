package com.shoppingmall.agent;

import java.nio.file.Files;
import java.sql.Timestamp;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import com.shoppingmall.admin.*;
import lombok.RequiredArgsConstructor;

/**
 * 관제 화면의 'AI 연결' 그림에 쓰는 한 장: 채팅 두 개(손님 상담·관리자 도우미)가 지금 무엇으로 도는지(진짜 AI·연습용·꺼짐),
 * 도구마다 지난 24시간에 몇 번 불렸는지, 방금 부른 도구, 요금 장부, 스스로 도는 규칙 점검.
 * 읽기만 함. 도구에 넣은 값·돌려준 값·누가 불렀는지는 싣지 않음(이름·시각·상태만).
 */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AgentLinkController {
    private final JdbcTemplate db;
    private final AgentConfig.AgentSettings settings;
    private final AgentConfig.BudgetSettings budget;
    private final OpsWatch watch;
    private final OperationsRunner runner;

    /** 지금 연결 모습 한 장. 화면이 3초마다 읽음 */
    @GetMapping("/agent-link")
    @AdminApi(menu=Menu.ADMIN,task=Task.VIEW)
    public Map<String,Object> link() {
        var out=new LinkedHashMap<String,Object>();
        out.put("now",java.time.LocalDateTime.now().toString());
        out.put("enabled",settings.enabled());
        out.put("mode",settings.local() ? "local" : "anthropic");
        out.put("model",AgentSetup.MODEL);
        out.put("budget",budget());

        // 도구마다 지난 24시간 호출 수와 마지막 시각
        var calls=new HashMap<String,Object[]>();
        db.query("""
            SELECT s.agent_kind_code,c.agent_tool_name,COUNT(*),MAX(c.created_at)
            FROM agent_tool_call c JOIN agent_session s USING(agent_session_id)
            WHERE c.created_at>=NOW()-INTERVAL 24 HOUR GROUP BY 1,2""",
            r -> { calls.put(r.getString(1)+"|"+r.getString(2),new Object[]{r.getLong(3),text(r.getTimestamp(4))}); });
        // 채팅마다 오늘 쓰인 대화 수·오늘 받은 말 수·마지막으로 쓰인 시각
        var used=new HashMap<String,Object[]>();
        db.query("""
            SELECT agent_kind_code,COALESCE(SUM(agent_session_last_used_at>=CURDATE()),0),
              COALESCE(SUM(IF(agent_message_counted_date=CURDATE(),agent_daily_message_count,0)),0),MAX(agent_session_last_used_at)
            FROM agent_session GROUP BY 1""",
            r -> { used.put(r.getString(1),new Object[]{r.getLong(2),r.getLong(3),text(r.getTimestamp(4))}); });
        out.put("assistants",List.of(assistant("CUSTOMER","손님 상담",CustomerTools.SPECS,calls,used),
                assistant("ADMIN","관리자 도우미",AdminTools.SPECS,calls,used)));

        out.put("recent",db.query("""
            SELECT c.agent_tool_call_id,c.created_at,s.agent_kind_code,c.agent_tool_name,c.agent_tool_call_status_code
            FROM agent_tool_call c JOIN agent_session s USING(agent_session_id)
            ORDER BY c.agent_tool_call_id DESC LIMIT 12""",(r,i) -> {
                var m=new LinkedHashMap<String,Object>();
                m.put("id",r.getLong(1));
                m.put("at",text(r.getTimestamp(2)));
                m.put("kind",r.getString(3));
                m.put("tool",r.getString(4));
                m.put("status",r.getString(5));
                return m;
            }));
        // 규칙 점검은 지금 관리자가 볼 수 있는 것만(발견 내용은 빼고 상태와 수만)
        out.put("checks",watch.view(AdminWork.now().admin(),runner.prod(),0).stream().map(c -> {
            var m=new LinkedHashMap<String,Object>(c);
            m.remove("findings");
            return m;
        }).toList());
        out.put("watchEnabled",watch.enabled());
        return out;
    }

    private static Map<String,Object> assistant(String kind,String name,List<ToolSpec> specs,Map<String,Object[]> calls,Map<String,Object[]> used) {
        var m=new LinkedHashMap<String,Object>();
        var u=used.getOrDefault(kind,new Object[]{0L,0L,null});
        m.put("kind",kind);
        m.put("name",name);
        m.put("sessionsToday",u[0]);
        m.put("messagesToday",u[1]);
        m.put("lastUsedAt",u[2]);
        m.put("tools",specs.stream().map(t -> {
            var x=new LinkedHashMap<String,Object>();
            var c=calls.getOrDefault(kind+"|"+t.name(),new Object[]{0L,null});
            x.put("name",t.name());
            x.put("approval",t.needsApproval());
            x.put("calls24h",c[0]);
            x.put("lastAt",c[1]);
            return x;
        }).toList());
        return m;
    }

    /** 요금 장부(읽기만). 장부가 아직 없으면 0, 못 읽으면 null → 화면은 "자료 없음" */
    private Map<String,Object> budget() {
        try {
            if (!Files.exists(budget.path())) return Map.of("usedUsd",0.0,"todayUsd",0.0,
                    "limitUsd",Math.min(budget.totalUsd(),AgentBudget.HARD_TOTAL_MICROS/1e6),
                    "dailyLimitUsd",Math.min(budget.dailyUsd(),AgentBudget.HARD_DAILY_MICROS/1e6),"blocked",false);
            var s=AgentBudget.peek(budget.path(),budget.totalMicros(),budget.dailyMicros(),budget.sessionMicros());
            return Map.of("usedUsd",s.totalMicros()/1e6,"todayUsd",s.todayMicros()/1e6,"limitUsd",s.totalLimitMicros()/1e6,
                    "dailyLimitUsd",s.dailyLimitMicros()/1e6,"blocked",s.blocked());
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String text(Timestamp t) { return t==null ? null : t.toLocalDateTime().toString(); }
}
