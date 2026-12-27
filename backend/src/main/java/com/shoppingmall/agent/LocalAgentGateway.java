package com.shoppingmall.agent;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * 요금 없는 연습용 에이전트(◆ 2026-12-24 사용자 "요금이 안드는 방법으로"). agent.mode=local일 때 씀.
 * 바깥(Anthropic)으로 아무것도 보내지 않고, 우리 서버 안에서 낱말을 보고 도구를 고르는 아주 단순한 규칙으로 대답함.
 * 진짜 Managed Agents와 같은 순서로 일을 냄(글 → 도구 호출 → requires_action 멈춤 → 결과를 받으면 정리 글 → end_turn,
 * 바꾸는 도구는 ask → 승인 메아리 → 실행). 그래서 AgentService·도구·승인 카드·화면은 진짜와 같은 길을 지남.
 * 똑똑함은 없음: 화면과 서버 흐름 확인·면접 시연용. 운영(prod)에서는 쓰지 못하게 ProdSettingsCheck가 막음.
 */
public class LocalAgentGateway implements AgentGateway {

    private static final Pattern ORDER_NUMBER = Pattern.compile("\\d{8}-[A-Z0-9]{6}");
    private static final Pattern LOGIN_AND_AMOUNT = Pattern.compile("([a-z][a-z0-9_]{2,19})\\D{0,20}?(-?\\d[\\d,]*)\\s*원");

    /** 연습용 세션 하나: 보낼 일을 쌓는 줄, 호출 번호별 도구 이름, 어느 에이전트로 열었는지 */
    private record Session(Deque<AgentEvent> queue, Map<String, String> toolNames, String agentId) {
    }

    private final Map<String, Session> sessions = new ConcurrentHashMap<>();
    /** 주문번호 없이 "배송"을 물은 세션: 주문 목록을 받은 뒤 최근 주문의 배송 조회를 한 번 더 함 */
    private final java.util.Set<String> followDelivery = ConcurrentHashMap.newKeySet();
    private final AtomicLong seq = new AtomicLong();
    private final JsonMapper json = JsonMapper.builder().build();
    private final String adminAgentId;

    /** adminAgentId: 이 번호로 연 세션은 관리자 도구를, 나머지는 손님 도구를 고름 */
    public LocalAgentGateway(String adminAgentId) {
        this.adminAgentId = adminAgentId;
    }

    /** 연습용 세션 번호(sesn_local_…)를 새로 만들어 빈 세션을 넣고 그 번호를 돌려줌 */
    @Override
    public String startSession(String agentId, String title) {
        String id = "sesn_local_" + UUID.randomUUID().toString().replace("-", "");
        sessions.put(id, new Session(new ArrayDeque<>(), new ConcurrentHashMap<>(), agentId));
        return id;
    }

    /** 서버를 다시 켜서 기억이 없어진 세션은 처음 쓸 때 빈 세션으로 다시 만듦(이때는 손님용으로 봄. 연습용이라 ◆) */
    private Session session(String id) {
        return sessions.computeIfAbsent(id, k -> new Session(new ArrayDeque<>(), new ConcurrentHashMap<>(), null));
    }

    /** afterOpen(말·결과 보내기)을 먼저 하고, 줄에 쌓인 일을 하나씩 onEvent에 넘김. 줄이 비거나 onEvent가 false면 멈춤 */
    @Override
    public void follow(String sessionId, Runnable afterOpen, Predicate<AgentEvent> onEvent) {
        Session s = session(sessionId);
        afterOpen.run();
        while (true) {
            AgentEvent e;
            synchronized (s) {
                e = s.queue().poll();
            }
            if (e == null || !onEvent.test(e)) return;   // onEvent 안에서 결과를 보내면 줄에 다음 일이 더해짐
        }
    }

    /**
     * 손님·관리자 말을 낱말 규칙으로 보고 쓸 도구를 고름. 고르지 못하면 안내 글로 끝내고,
     * 고르면 안내 글 → 도구 호출(바꾸는 도구는 ask) → requires_action 멈춤 순서로 줄에 쌓음
     */
    @Override
    public void sendUserMessage(String sessionId, String text) {
        Session s = session(sessionId);
        boolean admin = adminAgentId != null && adminAgentId.equals(s.agentId());
        Plan p = admin ? adminPlan(text) : customerPlan(text);
        if (p == null) {
            push(s, AgentEvent.message(id(), admin
                    ? "요청을 정확히 알아듣지 못했습니다. \"오늘 할 일\", \"재고 부족\", \"주문 20261125-7K3F9Q\", \"user05 적립금 1000원\"처럼 입력해 주세요."
                    : "말씀하신 내용을 정확히 이해하지 못했어요. \"내 주문\", \"주문번호 배송 조회\", \"코트 찾아줘\", \"적립금\", \"반품 기준\"처럼 다시 물어봐 주세요. 해결되지 않으면 아래 1:1 문의로 남겨 주세요."));
            push(s, AgentEvent.idle(id(), "end_turn"));
            return;
        }
        if (!admin && "my_orders".equals(p.tool()) && text.contains("배송")) followDelivery.add(sessionId);
        else followDelivery.remove(sessionId);
        boolean ask = (admin ? AdminTools.SPECS : CustomerTools.SPECS).stream().anyMatch(t -> t.name().equals(p.tool()) && t.needsApproval());
        String callId = id();
        s.toolNames().put(callId, p.tool());
        push(s, AgentEvent.message(id(), ask ? "요청을 확인해 볼게요. 바뀌는 일이라 실행 전에 승인을 받습니다." : "확인해 볼게요."));
        push(s, AgentEvent.toolUse(callId, p.tool(), json.writeValueAsString(p.input()), ask ? "ask" : "allow"));
        push(s, AgentEvent.idle(id(), "requires_action"));
    }

    /**
     * 도구 결과를 받아 정리 글을 줄에 쌓고 end_turn으로 끝냄.
     * 주문번호 없이 배송을 물었으면 최근 주문의 배송 조회(order_status)를 한 번 더 이어 감
     */
    @Override
    public void sendToolResult(String sessionId, String toolUseEventId, String resultText, boolean isError) {
        Session s = session(sessionId);
        String tool = s.toolNames().getOrDefault(toolUseEventId, "");
        push(s, AgentEvent.message(id(), isError ? errorText(resultText) : summary(tool, resultText)));
        String next = !isError && "my_orders".equals(tool) && followDelivery.remove(sessionId) ? latestOpenOrder(resultText) : null;
        if (next != null) {   // 진짜 에이전트처럼 목록을 본 뒤 주문 하나의 배송을 이어서 조회
            String callId = id();
            s.toolNames().put(callId, "order_status");
            push(s, AgentEvent.message(id(), "가장 최근 주문 " + next + "의 배송을 확인해 볼게요."));
            push(s, AgentEvent.toolUse(callId, "order_status", json.writeValueAsString(plan("order_status", "order_number", next).input()), "allow"));
            push(s, AgentEvent.idle(id(), "requires_action"));
            return;
        }
        push(s, AgentEvent.idle(id(), "end_turn"));
    }

    /** 승인 답을 받으면 '처리된 승인' 메아리를 쌓음. 거절이면 '진행하지 않았습니다' 글로 끝냄 */
    @Override
    public void confirmTool(String sessionId, String toolUseEventId, boolean allow) {
        Session s = session(sessionId);
        push(s, AgentEvent.confirmation(id(), toolUseEventId, allow, true));   // 진짜처럼 처리된 승인 메아리
        if (!allow) {
            push(s, AgentEvent.message(id(), "알겠습니다. 진행하지 않았습니다."));
            push(s, AgentEvent.idle(id(), "end_turn"));
        }
    }

    /** 세션을 기억에서 지움 */
    @Override
    public void deleteSession(String sessionId) {
        sessions.remove(sessionId);
    }

    // ───────── 고르기 ─────────

    /** 고른 도구 이름과 그 도구에 넣을 입력 */
    record Plan(String tool, ObjectNode input) {
    }

    /**
     * 손님 말에서 도구를 고름: 주문번호(+취소), 적립금, 반품·교환, 문의, 주문·배송, 상품 찾기 순으로 봄.
     * 어디에도 안 맞고 4글자 이상이면 FAQ 찾기, 아니면 null
     */
    Plan customerPlan(String text) {
        String t = text.strip();
        Matcher on = ORDER_NUMBER.matcher(t);
        if (on.find()) {
            if (t.contains("취소")) return plan("cancel_unpaid_order", "order_number", on.group(), "reason", t);
            return plan("order_status", "order_number", on.group());
        }
        if (t.contains("적립금") || t.contains("포인트")) return plan("my_points");
        if (t.contains("반품") || t.contains("교환") || t.contains("환불") || t.contains("배송비")) return plan("shop_policies");
        if (t.contains("문의")) {
            String title = t.length() > 30 ? t.substring(0, 30) : t;
            return plan("ask_one_to_one", "title", title, "content", t);
        }
        if (t.contains("주문") || t.contains("배송")) return plan("my_orders");
        String keyword = keyword(t);
        if (keyword != null) return plan("search_products", "keyword", keyword);
        return t.codePointCount(0, t.length()) >= 4 ? plan("faq_search", "question", t) : null;   // 모르는 말은 FAQ에서 뜻이 비슷한 것을 찾아 봄
    }

    /** 관리자 말에서 도구를 고름: 아이디+금액 적립금 조정, 재고, 주문번호, 입금 전 주문, 오늘 할 일 순. 안 맞으면 null */
    Plan adminPlan(String text) {
        String t = text.strip();
        Matcher la = LOGIN_AND_AMOUNT.matcher(t);
        if ((t.contains("적립금") || t.contains("포인트")) && la.find()) {
            ObjectNode in = json.createObjectNode();
            in.put("member_login_id", la.group(1));
            in.put("amount", Integer.parseInt(la.group(2).replace(",", "")));
            in.put("reason", t);
            return new Plan("adjust_points", in);
        }
        if (t.contains("재고")) return plan("stock_alerts", "view", t.contains("알림") ? "ALERT" : "SHORT");
        Matcher on = ORDER_NUMBER.matcher(t);
        if (on.find()) return plan("find_orders", "order_number", on.group());
        if (t.contains("입금") && t.contains("주문")) return plan("find_orders", "item_status", "PENDING");
        if (t.contains("할 일") || t.contains("할일") || t.contains("요약") || t.contains("오늘")) return plan("work_summary");
        return null;
    }

    /** "검정 코트 찾아줘" → "코트": 찾기 말 앞의 마지막 낱말 */
    static String keyword(String t) {
        Matcher m = Pattern.compile("(\\S+?)(?:을|를|은|는|이|가)?\\s*(?:찾아|있어|있나|있나요|검색|보여)").matcher(t);
        return m.find() ? m.group(1) : null;
    }

    /** 도구 이름과 "이름, 값, 이름, 값…" 짝을 받아 입력 JSON을 만들어 Plan으로 돌려줌 */
    private Plan plan(String tool, String... kv) {
        ObjectNode in = json.createObjectNode();
        for (int i = 0; i + 1 < kv.length; i += 2) in.put(kv[i], kv[i + 1]);
        return new Plan(tool, in);
    }

    /** 주문 목록(최근 순)에서 전체 취소가 아닌 첫 주문번호. 없으면 null */
    String latestOpenOrder(String myOrdersResult) {
        for (JsonNode o : read(myOrdersResult)) {
            String st = o.path("status").asString("");
            if (!st.strip().equals("취소")) return o.path("order_number").asString(null);
        }
        return null;
    }

    // ───────── 정리 글 ─────────

    /** 오류 결과에서 error 설명을 꺼냄. 없으면 '처리하지 못했습니다' */
    private String errorText(String result) {
        JsonNode n = read(result);
        String why = n.path("error").asString("");
        return why.isBlank() ? "처리하지 못했습니다." : why;
    }

    /** 도구 이름과 결과 JSON을 받아, 도구마다 사람이 읽을 정리 글을 만들어 돌려줌. 민감정보를 가린 결과면 숨겼다고 알림 */
    String summary(String tool, String result) {
        JsonNode n = read(result);
        if (n.path("redacted").asBoolean(false)) return "도구 실행 후 민감정보가 포함된 결과를 숨겼습니다. 상세 화면에서 확인하세요.";
        StringBuilder b = new StringBuilder();
        switch (tool) {
            case "my_orders" -> {
                if (n.isEmpty()) return "주문 내역이 없습니다.";
                b.append("최근 주문입니다.");
                for (JsonNode o : n) b.append("\n- ").append(o.path("order_number").asString()).append(" ").append(o.path("first_product").asString())
                        .append(", ").append(o.path("status").asString()).append(", ").append(won(o.path("payment_amount")));
            }
            case "order_status" -> {
                String pay = n.path("payment_status").asString("");
                b.append("주문 ").append(n.path("order_number").asString()).append(" (").append(pay.isBlank() ? "결제 정보 없음" : "결제 " + pay).append(")");
                for (JsonNode i : n.path("items")) b.append("\n- ").append(i.path("product").asString()).append(" ").append(i.path("color").asString())
                        .append("/").append(i.path("size").asString()).append(" ").append(i.path("quantity").asInt()).append("개: ").append(i.path("status").asString());
                if (n.path("deliveries").isEmpty()) b.append("\n배송: 아직 송장이 없습니다(출고 전).");
                for (JsonNode d : n.path("deliveries")) {
                    String why = "FIRST".equals(d.path("reason_code").asString("")) ? "" : d.path("reason").asString("");   // 처음 배송은 사유 생략
                    b.append("\n배송").append(why.isBlank() ? "" : "(" + why + ")").append(": ").append(d.path("carrier").asString()).append(" ")
                            .append(d.path("tracking_number").asString()).append(", ").append(d.path("status").asString());
                }
                if (n.path("cancelable").asBoolean()) {   // 상담에서 취소하는 건 입금 전 주문뿐(cancel_unpaid_order)
                    String code = n.path("payment_status_code").asString("");
                    boolean paid = code.equals("PAID") || code.equals("PARTIAL_CANCELED");
                    b.append(paid ? "\n마이페이지 주문 상세에서 취소할 수 있습니다." : "\n입금 전이라 상담에서 바로 취소할 수 있습니다.");
                }
            }
            case "search_products" -> {
                if (n.isEmpty()) return "맞는 상품을 찾지 못했습니다.";
                b.append("찾은 상품입니다.");
                for (JsonNode p : n) b.append("\n- ").append(p.path("name").asString()).append(" ").append(won(p.path("sale_price")))
                        .append(p.path("sold_out").asBoolean() ? " (품절)" : "");
            }
            case "my_points" -> {
                b.append("적립금 잔액은 ").append(won(n.path("balance"))).append("입니다.");
                for (JsonNode r : n.path("recent")) b.append("\n- ").append(r.path("type").asString()).append(" ").append(won(r.path("amount")));
            }
            case "shop_policies" -> b.append("기본 배송비 ").append(won(n.path("base_delivery_fee"))).append(", ")
                    .append(won(n.path("free_delivery_from"))).append(" 이상 무료입니다.\n단순변심 반품은 받은 뒤 ")
                    .append(n.path("change_of_mind_return_days").asString("?")).append("일 안에, 반품 배송비 ").append(won(n.path("return_delivery_fee")))
                    .append(", 교환 왕복 배송비 ").append(won(n.path("exchange_round_trip_delivery_fee"))).append("입니다.\n")
                    .append(n.path("note").asString(""));
            case "faq_search" -> {
                JsonNode hits = n.path("hits");
                if (hits.isEmpty()) return "FAQ에서 비슷한 질문을 찾지 못했습니다. \"내 주문\", \"적립금\", \"반품 기준\"처럼 물어보시거나 1:1 문의를 남겨 주세요.";
                JsonNode top = hits.get(0);
                b.append("FAQ에서 찾은 답입니다.\nQ. ").append(top.path("question").asString()).append("\n").append(top.path("answer").asString());
                if (hits.size() > 1) {
                    b.append("\n\n비슷한 질문:");
                    for (int i = 1; i < hits.size(); i++) b.append("\n- ").append(hits.get(i).path("question").asString());
                }
            }
            case "cancel_unpaid_order" -> b.append("주문 ").append(n.path("order_number").asString()).append("을 취소했습니다.");
            case "ask_one_to_one" -> b.append("1:1 문의를 남겼습니다. 답이 오면 1:1 문의 화면에서 볼 수 있습니다.");
            case "work_summary" -> {
                b.append("오늘 할 일입니다.");
                label(b, n, "today_orders", "오늘 주문");
                label(b, n, "new_return_requests", "새 반품 신청");
                label(b, n, "returns_to_inspect", "검수할 반품");
                label(b, n, "short_variants", "재고 부족 옵션");
                label(b, n, "alert_variants", "재고 알림 옵션");
                if (n.isEmpty()) b.append("\n맡은 메뉴에서 볼 숫자가 없습니다.");
            }
            case "find_orders" -> {
                b.append("주문 ").append(n.path("total").asString("0")).append("건입니다.");
                for (JsonNode o : n.path("orders")) b.append("\n- ").append(o.path("order_number").asString()).append(" ")
                        .append(o.path("member_login_id").asString("비회원")).append(", ").append(o.path("status").asString()).append(", ")
                        .append(won(o.path("total_payment_amount")));
            }
            case "stock_alerts" -> {
                b.append("해당 옵션 ").append(n.path("total").asString("0")).append("개입니다.");
                for (JsonNode v : n.path("items")) b.append("\n- ").append(v.path("product").asString()).append(" ").append(v.path("color").asString())
                        .append("/").append(v.path("size").asString()).append(": 남은 수량 ").append(v.path("available").asString());
            }
            case "adjust_points" -> b.append(n.path("member_login_id").asString()).append("님 적립금을 ").append(won(n.path("amount")))
                    .append(" 조정했습니다. 잔액 ").append(won(n.path("balance_after"))).append(".");
            default -> b.append("처리했습니다.");
        }
        return b.toString();
    }

    /** 결과에 그 칸이 있을 때만 "- 이름: 값" 한 줄을 더함 */
    private static void label(StringBuilder b, JsonNode n, String key, String name) {
        if (n.has(key)) b.append("\n- ").append(name).append(": ").append(n.get(key).asString());
    }

    /** 숫자를 "1,000원"처럼 바꿈. 값이 없으면 "?원" */
    private static String won(JsonNode v) {
        if (v == null || v.isMissingNode() || v.isNull()) return "?원";
        if (!v.canConvertToLong()) return v.asString() + "원";
        return String.format("%,d원", v.asLong());
    }

    /** 글을 JSON으로 읽음. 읽지 못하면 빈 JSON */
    private JsonNode read(String s) {
        try {
            return json.readTree(s == null ? "{}" : s);
        } catch (RuntimeException e) {
            return json.createObjectNode();
        }
    }

    /** 세션 줄 끝에 일 하나를 쌓음(여러 곳에서 동시에 쌓아도 안전하게) */
    private void push(Session s, AgentEvent e) {
        synchronized (s) {
            s.queue().add(e);
        }
    }

    /** 연습용 이벤트 번호(sevt_local_…)를 새로 만듦 */
    private String id() {
        return "sevt_local_" + UUID.randomUUID().toString().substring(0, 8) + "_" + seq.incrementAndGet();
    }

    /** 시험용: 지금 줄에 남은 일 수 */
    int queued(String sessionId) {
        Session s = sessions.get(sessionId);
        return s == null ? 0 : s.queue().size();
    }

    /** 연습용 상담에서 물어볼 수 있는 예시 말 목록 */
    static List<String> examples() {
        return List.of("내 주문", "코트 찾아줘", "적립금", "반품 기준", "구매 확정은 언제 돼요", "오늘 할 일");
    }
}
