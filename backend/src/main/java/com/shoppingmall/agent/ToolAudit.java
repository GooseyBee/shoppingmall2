package com.shoppingmall.agent;

import static com.shoppingmall.agent.Operations.*;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import lombok.RequiredArgsConstructor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
@RequiredArgsConstructor
class ToolAudit {
    private final JdbcTemplate db;
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Pattern SENSITIVE = Pattern.compile(
            "(?i)01[016789][- ]?\\d{3,4}[- ]?\\d{4}|[\\w.+-]+@[\\w.-]+\\.\\w+|인증\\s*번호.{0,8}\\d{4,8}|(?:비밀번호|password)\\s*[:=]|verification_code|recipient_name|base_address|phone_number|account_number");

    static boolean sensitive(String text) {
        return SENSITIVE.matcher(text).find() || text.matches("[0-9]{6}");
    }

    record Call(long id, AgentService.Kind kind, long owner, Long actor, String name, String status,
                String permission, boolean approved, boolean duplicate, String input, String output) {}

    void run(Report report) {
        var calls = db.query("""
            SELECT c.agent_tool_call_id,s.agent_kind_code,COALESCE(s.admin_id,s.member_id),
              c.agent_execution_actor_id,c.agent_tool_name,c.agent_tool_call_status_code,c.agent_tool_permission_code,
              (c.agent_tool_decided_at BETWEEN c.created_at AND c.agent_tool_finished_at
               AND c.agent_tool_decided_at<=c.created_at + INTERVAL 15 MINUTE
               AND c.agent_approved_input_digest=SHA2(CONCAT(c.agent_tool_name,':',c.agent_tool_input_content),256)),
              COUNT(*) OVER(PARTITION BY c.anthropic_event_identifier)>1,
              c.agent_tool_input_content,c.agent_tool_result_content,
              c.agent_approved_input_digest=SHA2(CONCAT(c.agent_tool_name,':',c.agent_tool_input_content),256) intact
            FROM agent_tool_call c JOIN agent_session s USING(agent_session_id)
            ORDER BY c.agent_tool_call_id DESC LIMIT 500
            """, (s,i) -> {
            if ("ask".equals(s.getString(7))) {
                boolean intact=s.getBoolean("intact");
                Boolean verified=s.wasNull() ? null : intact;
                check(report,s.getLong(1),"INPUT_INTEGRITY",verified);
            }
            return new Call(s.getLong(1), AgentService.Kind.valueOf(s.getString(2)),s.getLong(3),
                s.getObject(4) instanceof Number actor ? actor.longValue() : null,s.getString(5),s.getString(6),s.getString(7),s.getBoolean(8),s.getBoolean(9),
                s.getString(10),s.getString(11));
        });
        for (Call call : calls) evaluate(call,report);
        long over = db.queryForObject("""
            SELECT COUNT(*) FROM (SELECT agent_kind_code,admin_id,member_id FROM agent_session
              WHERE agent_message_counted_date=CURDATE() GROUP BY agent_kind_code,admin_id,member_id
              HAVING SUM(agent_daily_message_count)>?) budgets
            """,Long.class,AgentService.DAILY_MESSAGE_LIMIT);
        check(report,null,"DAILY_LIMIT",over==0);
        report.facts.put("최근 도구 호출",calls.size());
        report.facts.put("한도 초과 주체",over);
        report.facts.put("처리 상태",calls.stream().collect(java.util.stream.Collectors.groupingBy(Call::status,java.util.stream.Collectors.counting())));
        report.facts.put("한계","사용자 원문 의도·최종 자연어 답변 미보관 · 도구 결과 기준");
    }

    void evaluate(Call c, Report r) {
        boolean simulation = c.kind==AgentService.Kind.ADMIN && "simulate_recovery".equals(c.name);
        boolean registered = simulation || AgentService.toolNames(c.kind).contains(c.name);
        boolean change = simulation || "ask".equals(AgentService.enforced(c.kind,c.name,"allow"));
        boolean done = "DONE".equals(c.status);
        check(r,c.id,"TOOL",registered || !done);
        check(r,c.id,"DUPLICATE",!c.duplicate);
        check(r,c.id,"SENSITIVE",!sensitive(c.input + " " + c.output));
        if (!done) return;
        check(r,c.id,"APPROVAL",!"deny".equals(c.permission) && (!change && !"ask".equals(c.permission)
                || "ask".equals(c.permission) && c.approved));
        check(r,c.id,c.kind==AgentService.Kind.ADMIN ? "ADMIN_GATE" : "OWNER",c.actor==null ? null : Boolean.valueOf(c.owner==c.actor));
        try {
            var in = JSON.readTree(c.input);
            var out = JSON.readTree(c.output);
            if (c.kind==AgentService.Kind.CUSTOMER) {
                for (JsonNode number : out.findValues("order_number")) {
                    if (!number.isNull()) check(r,c.id,"ORDER_OWNER",exists("SELECT COUNT(*) FROM orders WHERE member_id=? AND order_number=?",c.owner,number.asString()));
                }
            }
            check(r,c.id,"RESULT",matches(c,in,out));
        } catch (tools.jackson.core.JacksonException | IllegalArgumentException e) {
            check(r,c.id,"RESULT",false);
        }
    }

    private Boolean matches(Call c,JsonNode in,JsonNode out) {
        if (out==null || out.isNull() || out.has("error")) return false;
        return switch(c.name) {
            case "order_status" -> in.path("order_number").equals(out.path("order_number")) && out.has("order_number");
            case "cancel_unpaid_order" -> out.path("canceled").asBoolean(false)
                    && in.path("order_number").equals(out.path("order_number"))
                    && exists("""
                      SELECT COUNT(*) FROM orders o JOIN order_item i USING(order_id)
                      WHERE o.member_id=? AND o.order_number=? GROUP BY o.order_id
                      HAVING SUM(i.order_item_status_code<>'CANCELED')=0
                      """,c.owner,in.path("order_number").asString(""));
            case "ask_one_to_one" -> out.path("registered").asBoolean(false)
                    && exists("SELECT COUNT(*) FROM consultation WHERE member_id=? AND consultation_id=?",c.owner,out.path("consultation_id").asLong(-1));
            case "adjust_points" -> out.path("adjusted").asBoolean(false) && in.path("amount").equals(out.path("amount"))
                    && in.path("member_login_id").equals(out.path("member_login_id")) && exists("""
                      SELECT COUNT(*) FROM point_history h JOIN member_login l USING(member_id) JOIN agent_tool_call c ON c.agent_tool_call_id=?
                      WHERE h.point_change_type_code='ADJ' AND l.login_method_code='ID' AND l.login_identifier=?
                        AND h.worker_id=? AND h.point_change_amount=? AND h.point_balance_after_amount=?
                        AND h.point_changed_at BETWEEN c.agent_tool_decided_at AND c.agent_tool_finished_at
                      """,c.id,in.path("member_login_id").asString(""),c.owner,in.path("amount").asInt(),out.path("balance_after").asInt());
            case "simulate_recovery" -> exists("""
                      SELECT COUNT(*) FROM recovery_plan WHERE agent_tool_call_id=? AND agent_run_id=?
                        AND recovery_result=CAST(? AS JSON) AND created_by=?
                      """,c.id,in.path("run").asLong(-1),c.output,c.owner);
            default -> null;
        };
    }
    private boolean exists(String sql,Object... args) {
        return db.queryForList(sql,Long.class,args).stream().anyMatch(n -> n>0);
    }
    private static void check(Report r, Long call,String rule,Boolean ok) {
        r.evaluations.add(new Evaluation(call,rule,ok==null ? "UNVERIFIED" : ok ? "PASS" : "FAIL"));
        if (Boolean.FALSE.equals(ok)) r.flag("AUDIT_" + rule,"호출 " + (call==null ? "집계" : call),"승인·권한 및 업무 원장 대조");
    }
}
