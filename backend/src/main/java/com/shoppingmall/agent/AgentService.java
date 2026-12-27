package com.shoppingmall.agent;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.shoppingmall.common.web.ApiException;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * AI 상담 한 차례를 돌림(에이전트 구현 플랜 2~4단계). 흐름:
 * 말 보내기 → 스트림의 일을 하나씩: 글은 화면으로, allow 도구는 바로 실행해 결과를 돌려줌, ask 도구는 승인 카드를 화면에 보이고 멈춤,
 * deny 도구는 실행도 답도 안 함 → 사람이 승인하면 승인을 보내고, 서버가 그 승인을 처리했다고 스트림에 다시 보인 뒤에야 실행.
 * 같은 호출을 두 번 실행하지 않게 이벤트 번호에 UNIQUE와 상태 바꾸기(UPDATE … WHERE 상태)를 씀.
 */
@Slf4j
@Service
public class AgentService {

    /** 화면으로 보내는 곳(SSE) */
    public interface Sink {
        /** 이벤트 이름과 내용을 받아 화면으로 한 건 보냄 */
        void send(String event, Object data);
    }

    /** 상담 종류: 손님 상담(CUSTOMER)인지 관리자 도우미(ADMIN)인지 */
    public enum Kind { CUSTOMER, ADMIN }

    /** 누가 쓰나. memberId·adminId는 서버 세션에서만 옴. req는 관리자 도구가 AdminGate를 지날 때 씀 */
    public record Actor(Kind kind, Long memberId, Long adminId, HttpServletRequest req) {

        /** 이 종류의 대화 번호를 브라우저 세션에 넣어 둘 때 쓰는 이름(종류마다 따로) */
        String sessionKey() { return "AGENT_SESSION_" + kind; }
    }

    /** 열려 있는 상담 한 건: 우리 DB의 대화 번호, Anthropic 세션 번호, 누가 쓰는지 */
    public record SessionRow(long id, String anthropicId, Actor actor) {
    }

    /** ◆ 하루 사용 한도(사람마다 보낸 말 수). 비용 한도 ★5의 추천값 */
    public static final int DAILY_MESSAGE_LIMIT = 30;
    /** ◆ 말 한 번의 길이 */
    public static final int MAX_MESSAGE_LENGTH = 1000;

    private final AgentGateway gateway;
    private final AgentConfig.AgentSettings settings;
    private final CustomerTools customerTools;
    private final AdminTools adminTools;
    private final JdbcTemplate jdbc;
    private final JsonMapper json = JsonMapper.builder().build();
    /** 한 대화에 동시에 두 차례가 돌지 않게(두 탭에서 동시에 보내기 등). 서버 1대 기준 ◆ */
    private final java.util.Set<Long> busy = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** 필요한 부품(에이전트 연결, 설정, 손님·관리자 도구, DB)을 받아 서비스를 만듦 */
    public AgentService(AgentGateway gateway, AgentConfig.AgentSettings settings, CustomerTools customerTools, AdminTools adminTools, JdbcTemplate jdbc) {
        this.gateway = gateway;
        this.settings = settings;
        this.customerTools = customerTools;
        this.adminTools = adminTools;
        this.jdbc = jdbc;
    }

    /** AI 상담을 켰는지(꺼진 연결 DisabledAgentGateway가 아니면 켜진 것) */
    public boolean enabled() { return !(gateway instanceof DisabledAgentGateway); }

    /** 연습용(요금 없음, 바깥으로 보내지 않음)인지. 화면이 동의 문구와 제목을 바꿈 */
    public boolean local() { return gateway instanceof LocalAgentGateway; }

    /** AI 상담이 꺼져 있으면 '지금 쓸 수 없음' 오류를 냄 */
    private void requireEnabled() {
        if (!enabled()) throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AGENT_OFF", "AI 상담을 지금은 쓸 수 없습니다");
    }

    // ───────── 말 보내기 ─────────

    /** 스트림을 열기 전 검사(실패하면 보통 JSON 오류로 답함): 스위치, 글 길이, 하루 한도, 동의, 세션 */
    public SessionRow begin(Actor a, String text, boolean consent) {
        requireEnabled();
        String t = text == null ? "" : text.strip();
        if (t.isEmpty() || t.length() > MAX_MESSAGE_LENGTH)
            throw ApiException.badRequest("INVALID_MESSAGE", "메시지를 " + MAX_MESSAGE_LENGTH + "자 안으로 적어 주세요");
        if (ToolAudit.sensitive(t))
            throw ApiException.badRequest("SENSITIVE_MESSAGE", "연락처와 인증정보를 빼고 다시 적어 주세요");
        // 한 서버에서 같은 계정이 여러 탭으로 한도를 동시에 통과하지 않도록 한다.
        synchronized (quotaLocks[Math.floorMod(ownerId(a).hashCode(), quotaLocks.length)]) {
            return reserve(a, consent);
        }
    }

    /** 하루 한도 검사를 사람마다 줄 세우는 자물쇠 128개(계정 번호로 하나를 고름) */
    private final Object[] quotaLocks = java.util.stream.Stream.generate(Object::new).limit(128).toArray();

    /**
     * 오늘 보낸 말 수가 하루 한도 안인지 보고, 대화가 없으면 동의를 확인해 새로 연 뒤 보낸 말 수를 1 늘림.
     * 돌려주는 값은 이번 말을 보낼 대화
     */
    private SessionRow reserve(Actor a, boolean consent) {
        // 말을 보낸 날로 셈(어제 연 세션으로 오늘 보낸 말도 셈, 설계창 검토 ◆)
        Integer used = jdbc.queryForObject("SELECT COALESCE(SUM(agent_daily_message_count),0) FROM agent_session WHERE "
                + owner(a) + " AND agent_message_counted_date = ?", Integer.class, ownerId(a), LocalDate.now());
        if (used != null && used >= DAILY_MESSAGE_LIMIT)
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "AGENT_DAILY_LIMIT", "오늘은 AI 상담을 " + DAILY_MESSAGE_LIMIT + "번까지 쓸 수 있습니다. 1:1 문의를 이용해 주세요");
        SessionRow s = current(a);
        if (s == null) {
            if (!consent) throw ApiException.badRequest("AGENT_CONSENT_REQUIRED", "대화 내용이 Anthropic(미국)으로 전송되는 것에 동의해 주세요");
            s = open(a);
        }
        jdbc.update("UPDATE agent_session SET agent_message_count = agent_message_count + 1, "
                + "agent_daily_message_count = IF(agent_message_counted_date = ?, agent_daily_message_count + 1, 1), agent_message_counted_date = ?, "
                + "agent_session_last_used_at = NOW(), updated_at = NOW() WHERE agent_session_id = ?", LocalDate.now(), LocalDate.now(), s.id());
        return s;
    }

    /** 말을 보내고 이번 차례가 끝나거나 승인을 기다릴 때까지 화면으로 흘려보냄 */
    public void converse(SessionRow s, String text, Sink out) {
        exclusive(s, () -> gateway.follow(s.anthropicId(), () -> gateway.sendUserMessage(s.anthropicId(), text.strip()), e -> handle(s, e, out)));
    }

    /** 한 대화에서 일이 하나만 돌게 함. 이미 돌고 있으면 '기다리는 중' 오류, 아니면 일을 돌린 뒤 표시를 풂 */
    private void exclusive(SessionRow s, Runnable work) {
        if (!busy.add(s.id())) throw ApiException.conflict("AGENT_BUSY", "앞의 답을 기다리는 중입니다. 답이 끝난 뒤 보내 주세요");
        try {
            work.run();
        } finally {
            busy.remove(s.id());
        }
    }

    // ───────── 승인 ─────────

    /** 승인 카드에서 고른 답. 답을 먼저 적고(누가 언제), 보낸 뒤 서버가 처리한 것을 보고 실행(handle의 CONFIRMATION) */
    public SessionRow decide(Actor a, String eventId, boolean allow) {
        requireEnabled();
        SessionRow s = current(a);
        if (s == null) throw ApiException.notFound("AGENT_SESSION_NOT_FOUND", "대화가 끝났습니다. 새로 시작해 주세요");
        int n = jdbc.update("UPDATE agent_tool_call SET agent_tool_call_status_code = ?, agent_tool_decided_at = NOW(), updated_at = NOW() "
                + "WHERE anthropic_event_identifier = ? AND agent_session_id = ? AND agent_tool_call_status_code = 'ASKED' AND created_at>=NOW()-INTERVAL 15 MINUTE "
                + "AND agent_approved_input_digest=SHA2(CONCAT(agent_tool_name,':',agent_tool_input_content),256)",
                allow ? "APPROVED" : "REJECTED", eventId, s.id());
        if (n == 0) throw ApiException.conflict("AGENT_CALL_NOT_WAITING", "이미 처리했거나 기다리는 요청이 아닙니다");
        jdbc.update("UPDATE agent_session SET agent_session_last_used_at = NOW(), updated_at = NOW() WHERE agent_session_id = ?", s.id());
        return s;
    }

    /** 승인·거절을 적은 뒤, 그 답을 에이전트에 이어 보내고 다음 일을 화면으로 흘려보냄(한 대화에 하나씩) */
    public void followDecision(SessionRow s, String eventId, boolean allow, Sink out) {
        exclusive(s, () -> followDecisionNow(s, eventId, allow, out));
    }

    /**
     * 승인 답을 실제로 이어 가는 곳. Anthropic도 승인을 기다렸으면 승인 답을 보내고,
     * 우리만 승인 카드를 띄웠으면 허락은 바로 실행, 거절은 '실행하지 않음' 결과를 돌려줌
     */
    private void followDecisionNow(SessionRow s, String eventId, boolean allow, Sink out) {
        String remote = jdbc.queryForObject("SELECT agent_tool_remote_permission_code FROM agent_tool_call WHERE anthropic_event_identifier = ? AND agent_session_id = ?",
                String.class, eventId, s.id());
        if ("ask".equals(remote)) {
            // Anthropic도 승인을 기다림 → 답을 보내고, 처리됐다는 메아리를 본 뒤 실행(handle의 CONFIRMATION)
            gateway.follow(s.anthropicId(), () -> gateway.confirmTool(s.anthropicId(), eventId, allow), e -> handle(s, e, out));
            return;
        }
        // Anthropic은 결과를 기다리는데 우리가 승인 카드를 띄운 경우: 허락이면 우리가 바로 실행, 거절이면 실행하지 않았다는 결과를 돌려줌
        gateway.follow(s.anthropicId(), () -> {
            if (allow) runApproved(s, eventId, out);
            else refuse(s, eventId, out);
        }, e -> handle(s, e, out));
    }

    /** 거절된 호출에 '사람이 승인하지 않아 실행하지 않았습니다' 결과를 적고 에이전트에 오류 결과로 돌려줌 */
    private void refuse(SessionRow s, String eventId, Sink out) {
        String result = json.writeValueAsString(Map.of("error", "사람이 승인하지 않아 실행하지 않았습니다"));
        jdbc.update("UPDATE agent_tool_call SET agent_tool_result_content = ?, agent_tool_finished_at = NOW(), updated_at = NOW() "
                + "WHERE anthropic_event_identifier = ? AND agent_session_id = ? AND agent_tool_call_status_code = 'REJECTED'", result, eventId, s.id());
        gateway.sendToolResult(s.anthropicId(), eventId, result, true);
    }

    /** 화면을 다시 열었을 때 승인을 기다리는 호출 */
    public List<Map<String, Object>> pending(Actor a) {
        SessionRow s = enabled() ? current(a) : null;
        if (s == null) return List.of();
        return jdbc.queryForList("SELECT anthropic_event_identifier, agent_tool_name, agent_tool_input_content FROM agent_tool_call "
                + "WHERE agent_session_id = ? AND agent_tool_call_status_code = 'ASKED' AND agent_approved_input_digest=SHA2(CONCAT(agent_tool_name,':',agent_tool_input_content),256) AND created_at>=NOW()-INTERVAL 15 MINUTE ORDER BY agent_tool_call_id", s.id()).stream()
                .map(r -> approvalCard((String) r.get("anthropic_event_identifier"), (String) r.get("agent_tool_name"), (String) r.get("agent_tool_input_content")))
                .toList();
    }

    /** 대화 끝내기: 이 브라우저 세션에서 떼어 냄(Anthropic 세션은 보관 기간 뒤 지움) */
    public void end(Actor a) {
        a.req().getSession(true).removeAttribute(a.sessionKey());
    }

    // ───────── 스트림의 일 하나 ─────────

    /** false를 돌려주면 이번 스트림을 닫음 */
    boolean handle(SessionRow s, AgentEvent e, Sink out) {
        switch (e.kind()) {
            case MESSAGE -> {
                if (e.text() != null && !e.text().isBlank()) out.send("message", Map.of("text", e.text()));
            }
            case TOOL_USE -> onToolUse(s, e, out);
            case CONFIRMATION -> {
                if (e.processed() && "allow".equals(e.text())) runApproved(s, e.targetId(), out);
            }
            case ERROR -> out.send("error", Map.of("message", "AI 상담 중 문제가 생겼습니다. 잠시 뒤 다시 시도해 주세요"));
            case IDLE -> {
                if (e.waitingForUs()) {
                    Integer asked = jdbc.queryForObject("SELECT COUNT(*) FROM agent_tool_call WHERE agent_session_id = ? AND agent_tool_call_status_code = 'ASKED' AND created_at>=NOW()-INTERVAL 15 MINUTE",
                            Integer.class, s.id());
                    if (asked != null && asked > 0) {
                        out.send("waiting", Map.of("message", "승인을 기다리고 있습니다"));
                        return false;
                    }
                    return true;   // 우리가 보낸 결과·승인이 처리되면 다시 돎
                }
                out.send("done", Map.of("reason", e.text()));
                return false;
            }
            case TERMINATED -> {
                out.send("done", Map.of("reason", "terminated"));
                return false;
            }
            default -> { }
        }
        return true;
    }

    /**
     * 우리가 지킬 권한. Anthropic 값에만 맡기지 않음(설계창 검토 ◆): Console 설정이 바뀌거나 예전 버전·다른 에이전트를 쓰거나 값이 빠져도
     * 바꾸는 도구는 늘 사람 승인. deny는 늘 실행 안 함. 없거나 모르는 값은 allow로 보지 않고 승인을 받음
     */
    static String enforced(Kind kind, String tool, String remote) {
        if ("deny".equals(remote)) return "deny";
        boolean needsApproval = (kind == Kind.CUSTOMER ? CustomerTools.SPECS : AdminTools.SPECS).stream()
                .anyMatch(t -> t.name().equals(tool) && t.needsApproval());
        if (needsApproval || !"allow".equals(remote)) return "ask";
        return "allow";
    }

    /**
     * 에이전트가 도구를 쓰려 할 때: 민감정보가 있으면 deny, 아니면 우리 권한 규칙(enforced)으로 정함.
     * 처음 본 호출만 기록한 뒤 ask는 승인 카드, deny는 안내만, allow는 바로 실행
     */
    private void onToolUse(SessionRow s, AgentEvent e, Sink out) {
        boolean sensitive = e.toolInput() != null && ToolAudit.sensitive(e.toolInput());
        String permission = sensitive ? "deny" : enforced(s.actor().kind(), e.toolName(), e.permission());
        // 관리자에게 그 일의 권한이 없으면 승인 카드를 띄우지 않고 거절함(제7차 점검 문제 13)
        boolean noRight = "ask".equals(permission) && s.actor().kind() == Kind.ADMIN && !adminTools.permitted(e.toolName(), s.actor().req());
        // 권한이 있어도 실행하면 실패할 요청(입금된 주문 취소, 0원 조정, 없는 회원 등)은 카드를 띄우지 않음(2026-12-27)
        String blocked = noRight ? "이 일을 할 권한이 없어 승인 요청을 만들지 않았습니다. 권한이 있는 관리자에게 요청해 주세요"
                : "ask".equals(permission) ? precheck(s, e.toolName(), e.toolInput()) : null;
        if (blocked != null) { noRight = true; permission = "deny"; }
        String input = sensitive || e.toolInput() == null ? "{}" : e.toolInput();
        String status = switch (permission) {
            case "ask" -> "ASKED";
            case "deny" -> "DENIED";
            default -> "RUNNING";
        };
        String remote = e.permission() != null && List.of("allow", "ask", "deny").contains(e.permission()) ? e.permission() : null;
        // 처음 본 호출만(다시 연결해 같은 일을 또 받아도 두 번 실행 안 함)
        int inserted = jdbc.update("INSERT IGNORE INTO agent_tool_call (agent_session_id, anthropic_event_identifier, agent_tool_name, agent_tool_input_content, "
                + "agent_tool_permission_code, agent_tool_remote_permission_code, agent_tool_call_status_code,agent_approved_input_digest) "
                + "VALUES (?,?,?,?,?,?,?,SHA2(CONCAT(?,':',?),256))",
                s.id(), e.eventId(), e.toolName(), input, permission, remote, status, e.toolName(), input);
        if (inserted == 0) return;
        if (noRight) { refuseNoRight(s, e.eventId(), remote, blocked, out); return; }
        switch (status) {
            case "ASKED" -> out.send("approval", approvalCard(e.eventId(), e.toolName(), e.toolInput()));
            case "DENIED" -> out.send("tool", Map.of("name", e.toolName(), "status", "DENIED"));   // 실행도 결과도 보내지 않음(안내)
            default -> execute(s, e.eventId(), e.toolName(), e.toolInput(), out);
        }
    }

    /** 승인 카드 전에 실행할 수 없다고 본 요청의 이유. 되면 null. 입력을 읽지 못하면 그 이유 */
    private String precheck(SessionRow s, String tool, String input) {
        JsonNode in;
        try {
            in = json.readTree(input == null ? "{}" : input);
        } catch (RuntimeException ex) {
            return "요청 내용을 읽지 못해 승인 요청을 만들지 않았습니다";
        }
        String why = s.actor().kind() == Kind.CUSTOMER ? customerTools.precheck(tool, in, s.actor().memberId()) : adminTools.precheck(tool, in);
        return why == null ? null : why + " (승인 요청을 만들지 않았습니다)";
    }

    /** 승인 카드를 만들지 않은 호출(권한 없음·실행 불가): 결과를 적고, 화면에 이유를 보이고, 에이전트에는 거절(승인 대기면) 또는 오류 결과를 보냄 */
    private void refuseNoRight(SessionRow s, String eventId, String remote, String msg, Sink out) {
        String result = json.writeValueAsString(Map.of("error", msg));
        jdbc.update("UPDATE agent_tool_call SET agent_tool_result_content = ?, agent_tool_finished_at = NOW(), updated_at = NOW() "
                + "WHERE anthropic_event_identifier = ? AND agent_session_id = ?", result, eventId, s.id());
        out.send("message", Map.of("text", msg));
        if ("ask".equals(remote)) gateway.confirmTool(s.anthropicId(), eventId, false);
        else gateway.sendToolResult(s.anthropicId(), eventId, result, true);
    }

    /** 서버가 허락을 처리한 호출만, 한 번만 실행 */
    private void runApproved(SessionRow s, String eventId, Sink out) {
        var row = jdbc.queryForList("SELECT agent_tool_name, agent_tool_input_content FROM agent_tool_call WHERE anthropic_event_identifier = ? AND agent_session_id = ?",
                eventId, s.id());
        if (row.isEmpty()) return;
        int n = jdbc.update("UPDATE agent_tool_call SET agent_tool_call_status_code = 'RUNNING', updated_at = NOW() "
                + "WHERE anthropic_event_identifier = ? AND agent_session_id = ? AND agent_tool_call_status_code = 'APPROVED' "
                + "AND agent_tool_decided_at>=NOW()-INTERVAL 15 MINUTE AND agent_approved_input_digest=SHA2(CONCAT(agent_tool_name,':',agent_tool_input_content),256) "
                + "AND agent_tool_name=? AND agent_tool_input_content=?", eventId, s.id(), row.get(0).get("agent_tool_name"), row.get(0).get("agent_tool_input_content"));
        if (n == 0) return;   // 우리가 허락한 적이 없거나 이미 실행함
        execute(s, eventId, (String) row.get(0).get("agent_tool_name"), (String) row.get(0).get("agent_tool_input_content"), out);
    }

    /** 실행 → 결과를 적고 돌려줌. 우리 쪽 오류(ApiException)는 그 설명을, 그 밖의 오류는 일반 문구를 에이전트에 줌 */
    private void execute(SessionRow s, String eventId, String name, String input, Sink out) {
        String result;
        boolean error = false;
        try {
            if (!toolNames(s.actor().kind()).contains(name)) throw ApiException.badRequest("UNKNOWN_TOOL", "이 상담에서 쓸 수 없는 도구입니다: " + name);
            JsonNode in = json.readTree(input == null ? "{}" : input);
            Object value = s.actor().kind() == Kind.CUSTOMER
                    ? customerTools.run(name, in, s.actor().memberId())
                    : adminTools.run(name, in, s.actor().req(), s.actor().adminId());
            result = json.writeValueAsString(value);
            if (ToolAudit.sensitive(result))
                result = json.writeValueAsString(Map.of("redacted", true, "message", "민감정보를 제외했습니다"));
        } catch (ApiException ex) {
            result = json.writeValueAsString(Map.of("error", ex.getMessage()));
            error = true;
        } catch (RuntimeException ex) {
            log.error("AI 도구 실행 실패: {}", ex.getClass().getSimpleName());
            result = json.writeValueAsString(Map.of("error", "처리 중 오류가 났습니다"));
            error = true;
        }
        jdbc.update("UPDATE agent_tool_call SET agent_tool_call_status_code = ?, agent_tool_result_content = ?, agent_tool_finished_at = NOW(), updated_at = NOW(), agent_execution_actor_id=? "
                + "WHERE anthropic_event_identifier = ?", error ? "FAILED" : "DONE", result, error ? null : ownerId(s.actor()), eventId);
        gateway.sendToolResult(s.anthropicId(), eventId, result, error);
        out.send("tool", Map.of("name", name, "status", error ? "FAILED" : "DONE"));
    }

    // ───────── 세션 ─────────

    /** 브라우저 세션에 적힌 대화 번호로, 지우지 않은 내 대화를 찾음. 없으면 null */
    private SessionRow current(Actor a) {
        Object id = a.req().getSession(true).getAttribute(a.sessionKey());
        if (!(id instanceof Long sid)) return null;
        var rows = jdbc.queryForList("SELECT anthropic_session_identifier FROM agent_session WHERE agent_session_id = ? AND " + owner(a)
                + " AND agent_session_deleted_at IS NULL", sid, ownerId(a));
        return rows.isEmpty() ? null : new SessionRow(sid, (String) rows.get(0).get("anthropic_session_identifier"), a);
    }

    /** 에이전트 번호를 골라 Anthropic 세션을 새로 열고, 대화 줄을 DB에 넣고 세션에 번호를 적은 뒤 돌려줌 */
    private SessionRow open(Actor a) {
        String agentId = a.kind() == Kind.CUSTOMER ? settings.customerAgentId() : settings.adminAgentId();
        if (agentId == null || agentId.isBlank()) throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AGENT_NOT_CONFIGURED", "AI 상담 설정이 끝나지 않았습니다");
        // 세션 제목에 개인정보를 넣지 않음 ◆
        String anthropicId = gateway.startSession(agentId, a.kind() == Kind.CUSTOMER ? "ORAE 손님 상담" : "ORAE 관리자 도우미");
        LocalDateTime now = LocalDateTime.now().withNano(0);
        jdbc.update("INSERT INTO agent_session (anthropic_session_identifier, agent_kind_code, member_id, admin_id, agent_consented_at, agent_session_last_used_at) VALUES (?,?,?,?,?,?)",
                anthropicId, a.kind().name(), a.memberId(), a.adminId(), now, now);
        Long id = jdbc.queryForObject("SELECT agent_session_id FROM agent_session WHERE anthropic_session_identifier = ?", Long.class, anthropicId);
        a.req().getSession(true).setAttribute(a.sessionKey(), id);
        return new SessionRow(id, anthropicId, a);
    }

    /** 손님이면 member_id, 관리자면 admin_id로 내 대화를 고르는 SQL 조건 글 */
    private static String owner(Actor a) { return a.kind() == Kind.CUSTOMER ? "member_id = ?" : "admin_id = ?"; }

    /** 손님이면 회원 번호, 관리자면 관리자 번호 */
    private static Long ownerId(Actor a) { return a.kind() == Kind.CUSTOMER ? a.memberId() : a.adminId(); }

    /** 이 상담 종류에서 쓸 수 있는 도구 이름 모음 */
    static Set<String> toolNames(Kind k) {
        return (k == Kind.CUSTOMER ? CustomerTools.SPECS : AdminTools.SPECS).stream().map(ToolSpec::name).collect(Collectors.toSet());
    }

    /** 승인 카드: 무엇을 바꾸는지 사람이 읽을 수 있는 글 + 입력 원문 */
    Map<String, Object> approvalCard(String eventId, String name, String input) {
        JsonNode in;
        try {
            in = json.readTree(input == null ? "{}" : input);
        } catch (RuntimeException ex) {
            in = json.createObjectNode();
        }
        String what = switch (name) {
            case "cancel_unpaid_order" -> "주문 " + CustomerTools.optStr(in, "order_number") + " 전체를 취소합니다(사유: " + CustomerTools.optStr(in, "reason") + ")";
            case "ask_one_to_one" -> "1:1 문의를 남깁니다: " + CustomerTools.optStr(in, "title");
            case "adjust_points" -> "회원 " + CustomerTools.optStr(in, "member_login_id") + "의 적립금을 " + (in.get("amount") == null ? "?" : in.get("amount").asString())
                    + "원 조정합니다(사유: " + CustomerTools.optStr(in, "reason") + ")";
            default -> name + " 도구를 실행합니다";
        };
        var m = new LinkedHashMap<String, Object>();
        m.put("eventId", eventId);
        m.put("tool", name);
        m.put("what", what);
        m.put("input", input);
        return m;
    }
}
