package com.shoppingmall.agent;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.shoppingmall.admin.AdminGate;
import com.shoppingmall.admin.AdminWork;
import com.shoppingmall.admin.Menu;
import com.shoppingmall.admin.Task;
import com.shoppingmall.admin.service.AdminAuthService;
import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.delivery.service.ReturnService;
import com.shoppingmall.order.service.AdminOrderService;
import com.shoppingmall.point.PointService;
import com.shoppingmall.stock.service.StockService;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import tools.jackson.databind.JsonNode;

/**
 * 관리자 도우미 에이전트(shop-admin)의 도구(◆ 도구 목록은 Claude 추천, 점검 때 확인).
 * 도구 한 번 = AdminGate 한 번: 그 관리자의 메뉴·작업 권한을 DB에서 다시 확인하고, 권한이 없으면 거절 1줄, 있으면 일 1줄을
 * 접속기록에 남김(D274·D284와 같은 규칙). 결과에는 이름·전화·주소를 넣지 않음(◆ 개인정보 줄이기, 회원은 아이디만).
 */
@Component
@RequiredArgsConstructor
public class AdminTools {

    /** 관리자 도우미 에이전트에 알려 주는 도구 목록(이름, 설명, 입력 칸, 꼭 넣을 칸, 사람 승인 필요 여부) */
    public static final List<ToolSpec> SPECS = List.of(
            new ToolSpec("work_summary", "오늘 처리할 일의 건수(오늘 들어온 주문, 새 반품·교환 신청, 검수할 반품, 주문보다 모자란 단품, 알림 수량 아래 단품)를 봅니다. 권한 있는 메뉴만 셉니다.",
                    Map.of(), List.of(), false),
            new ToolSpec("find_orders", "주문을 찾습니다(주문번호, 회원 아이디, 주문상품 상태 중 아는 것으로). 최대 10건, 주문번호·주문일·회원 아이디·상태·금액만 보입니다.",
                    Map.of("order_number", ToolSpec.text("주문번호(일부도 됨)"), "member_login_id", ToolSpec.text("회원 아이디"),
                            "item_status", ToolSpec.text("주문상품 상태 코드(예: PENDING, PAID, PREPARING, SHIPPING, DELIVERED)")),
                    List.of(), false),
            new ToolSpec("stock_alerts", "재고 확인이 필요한 단품을 봅니다. view: SHORT(주문보다 모자람), ALERT(알림 수량 아래), BACKORDERED(입고 기다리는 주문). 최대 10건.",
                    Map.of("view", ToolSpec.text("SHORT, ALERT, BACKORDERED 중 하나")), List.of("view"), false),
            new ToolSpec("adjust_points", "회원 적립금을 더하거나 뺍니다(관리자 조정). 돈과 같은 값이 바뀌므로 관리자가 화면에서 승인해야 실행됩니다.",
                    Map.of("member_login_id", ToolSpec.text("회원 아이디"), "amount", ToolSpec.integer("더할 금액(빼려면 음수)"),
                            "reason", ToolSpec.text("조정 사유(회원 적립금 이력에 남음)")),
                    List.of("member_login_id", "amount", "reason"), true));

    private final AdminGate gate;
    private final AdminAuthService auth;
    private final AdminOrderService orders;
    private final StockService stock;
    private final ReturnService returns;
    private final PointService points;
    private final JdbcTemplate jdbc;

    /** 지금 로그인한 관리자가 상담을 연 관리자와 같은지 먼저 확인하고(다르면 충돌 오류) 도구를 실행함 */
    public Object run(String name, JsonNode in, HttpServletRequest req, long expectedAdmin) {
        if (auth.require(req).adminId()!=expectedAdmin)
            throw ApiException.conflict("ACTOR_CHANGED","로그인 계정이 변경되었습니다");
        return run(name,in,req);
    }

    /**
     * 도구 이름에 따라 실행함: 오늘 할 일, 주문 찾기(최대 10건), 재고 확인(최대 10건), 적립금 조정.
     * 각 도구는 맞는 메뉴·작업 권한 문(AdminGate)을 지나야 함. 결과는 JSON으로 바꿀 값(Map)
     */
    public Object run(String name, JsonNode in, HttpServletRequest req) {
        return switch (name) {
            case "work_summary" -> summary(req);
            case "find_orders" -> gated(Menu.ORDER, Task.VIEW, req, () -> {
                var r = orders.list(new AdminOrderService.Search(CustomerTools.optStr(in, "order_number"), null, null,
                        CustomerTools.optStr(in, "item_status"), CustomerTools.optStr(in, "member_login_id"), false), 1);
                @SuppressWarnings("unchecked") var rows = (List<Map<String, Object>>) r.get("rows");
                AdminWork.now().lookup("AI 도우미 find_orders", rows.size());
                return Map.of("total", r.get("total"), "orders", rows.stream().limit(10).map(o -> {
                    var m = new LinkedHashMap<String, Object>();
                    m.put("order_number", o.get("order_number"));
                    m.put("ordered_at", String.valueOf(o.get("ordered_at")));
                    m.put("member_login_id", o.get("member_login_id"));
                    m.put("status", o.get("item_status_names"));
                    m.put("payment_status", o.get("payment_status_name"));
                    m.put("total_payment_amount", o.get("total_payment_amount"));
                    m.put("first_product", o.get("first_product"));
                    return m;
                }).toList());
            });
            case "stock_alerts" -> {
                String view = CustomerTools.str(in, "view");
                if (!List.of("SHORT", "ALERT", "BACKORDERED").contains(view)) throw ApiException.badRequest("INVALID_VIEW", "view는 SHORT, ALERT, BACKORDERED 중 하나");
                yield gated(Menu.STOCK, Task.VIEW, req, () -> {
                    var r = stock.list(view, null, 1);
                    @SuppressWarnings("unchecked") var rows = (List<Map<String, Object>>) r.get("rows");
                    return Map.of("total", r.get("total"), "items", rows.stream().limit(10).map(v -> {
                        var m = new LinkedHashMap<String, Object>();
                        m.put("product", v.get("product_name"));
                        m.put("variant_code", v.get("product_variant_code"));
                        m.put("color", v.get("color_name"));
                        m.put("size", v.get("size_name"));
                        m.put("available", v.get("available_quantity"));
                        m.put("short", v.get("short_quantity"));
                        m.put("alert_at", v.get("stock_alert_quantity"));
                        return m;
                    }).toList());
                });
            }
            case "adjust_points" -> gated(Menu.MEMBER, Task.EDIT, req, () -> {
                String login = CustomerTools.str(in, "member_login_id");
                List<Long> ids = jdbc.queryForList("SELECT member_id FROM member_login WHERE login_method_code = 'ID' AND login_identifier = ?", Long.class, login);
                if (ids.isEmpty()) throw ApiException.notFound("MEMBER_NOT_FOUND", "회원을 찾을 수 없습니다");
                JsonNode a = in.get("amount");
                Integer amount = a == null || !a.canConvertToInt() ? null : a.asInt();
                AdminWork w = AdminWork.now().subject("MEMBER", ids.get(0));
                int balance = points.adjust(ids.get(0), amount, CustomerTools.str(in, "reason"), w.admin().adminId());
                return Map.of("adjusted", true, "member_login_id", login, "amount", amount, "balance_after", balance);
            });
            default -> throw ApiException.badRequest("UNKNOWN_TOOL", "없는 도구입니다: " + name);
        };
    }

    /** 오늘 할 일(관리자 첫 화면과 같은 숫자 일부). 권한 있는 메뉴만 문을 지나 셈 */
    private Map<String, Object> summary(HttpServletRequest req) {
        var out = new LinkedHashMap<String, Object>();
        String today = LocalDate.now().toString();
        tryGated(out, "today_orders", Menu.ORDER, req, () -> orders.list(new AdminOrderService.Search(null, LocalDate.parse(today), LocalDate.parse(today), null, null, false), 1).get("total"));
        tryGated(out, "new_return_requests", Menu.RETURN, req, () -> returns.list("REQUESTED", 1).get("total"));
        tryGated(out, "returns_to_inspect", Menu.RETURN, req, () -> returns.list("ARRIVED", 1).get("total"));
        tryGated(out, "short_variants", Menu.STOCK, req, () -> stock.list("SHORT", null, 1).get("total"));
        tryGated(out, "alert_variants", Menu.STOCK, req, () -> stock.list("ALERT", null, 1).get("total"));
        return out;
    }

    /** 그 메뉴 보기 권한이 있을 때만 숫자를 세어 결과에 넣음. 문에서 거절되면 '권한 없음'을 넣음 */
    private void tryGated(Map<String, Object> out, String key, Menu menu, HttpServletRequest req, Supplier<Object> work) {
        // 맡지 않은 메뉴는 묻지 않음(첫 화면처럼). 권한이 없는데 부르면 거절 기록만 쌓이므로 ◆
        if (!auth.require(req).can(menu, Task.VIEW)) return;
        try {
            out.put(key, gated(menu, Task.VIEW, req, work));
        } catch (ApiException e) {
            out.put(key, "권한 없음");
        }
    }

    /**
     * 승인 카드를 띄우기 전에 이 관리자가 그 일을 할 권한이 있는지 봄(제7차 점검 문제 13: 권한이 없는데 카드가 뜨고 누르면 막혔음).
     * 판단만 하고 기록은 남기지 않음. 실제 실행 때는 여전히 AdminGate를 지남
     */
    boolean permitted(String tool, HttpServletRequest req) {
        return switch (tool) {
            case "adjust_points" -> auth.require(req).can(Menu.MEMBER, Task.EDIT);
            default -> true;
        };
    }

    /**
     * 권한은 있지만 실행해도 실패할 요청인지 승인 카드 전에 봄(2026-12-27 "최대로 보완"). 안 되면 이유, 되면 null.
     * 규칙은 PointService.adjust와 같음(금액 0 안 됨, 한 번에 1천만 원까지, 사유 필수, 탈퇴·없는 회원 안 됨). 판단만 하고 기록은 남기지 않음
     */
    String precheck(String tool, JsonNode in) {
        if (!"adjust_points".equals(tool)) return null;
        String login = CustomerTools.optStr(in, "member_login_id");
        if (login == null) return "적립금을 조정할 회원 아이디를 알려 주세요";
        JsonNode a = in == null ? null : in.get("amount");
        if (a != null && a.isIntegralNumber() && a.canConvertToLong() && Math.abs(a.asLong()) > 10_000_000) return "적립금은 한 번에 1천만 원까지 조정할 수 있습니다";
        if (a == null || !a.isIntegralNumber() || !a.canConvertToInt() || a.asInt() == 0) return "더하거나 뺄 금액을 적어 주세요(0원은 안 됨)";
        String reason = CustomerTools.optStr(in, "reason");
        if (reason == null) return "조정 사유를 적어 주세요";
        if (reason.length() > 500) return "사유는 500자까지 쓸 수 있습니다";
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM member_login l JOIN member m ON m.member_id = l.member_id "
                + "WHERE l.login_method_code = 'ID' AND l.login_identifier = ? AND m.member_status_code <> 'WITHDRAWN'", Integer.class, login);
        if (n == null || n == 0) return "회원 " + login + "을(를) 찾을 수 없습니다(탈퇴 회원은 조정할 수 없음)";
        return null;
    }

    /** 메뉴·작업 권한 문(AdminGate)을 지나 일을 하고 그 결과를 돌려줌 */
    private Object gated(Menu menu, Task task, HttpServletRequest req, Supplier<Object> work) {
        return gate.run(menu, task, false, req, work);
    }
}
