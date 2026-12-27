package com.shoppingmall.agent;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.inquiry.InquiryService;
import com.shoppingmall.order.service.OrderPolicies;
import com.shoppingmall.order.service.OrderService;
import com.shoppingmall.payment.service.PaymentService;
import com.shoppingmall.point.PointService;
import com.shoppingmall.product.service.ProductQueryService;
import com.shoppingmall.search.FaqSearchService;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.JsonNode;

/**
 * 손님 상담 에이전트(shop-customer)의 도구(◆ 도구 목록은 Claude 추천, 점검 때 확인).
 * 신원은 서버 세션의 회원번호만 씀. 도구 입력에 회원번호가 와도 보지 않음(플랜 "도구 입력의 회원번호는 믿지 않음").
 * 결과에는 대답에 필요한 칸만 넣음(◆ 개인정보 줄이기): 이름·주소·전화·계좌번호는 보내지 않음.
 */
@Component
@RequiredArgsConstructor
public class CustomerTools {

    /** 손님 상담 에이전트에 알려 주는 도구 목록(이름, 설명, 입력 칸, 꼭 넣을 칸, 사람 승인 필요 여부) */
    public static final List<ToolSpec> SPECS = List.of(
            new ToolSpec("my_orders", "로그인한 손님의 최근 주문 10건(주문번호, 주문일, 상태, 결제 금액, 첫 상품명)을 봅니다.",
                    Map.of(), List.of(), false),
            new ToolSpec("order_status", "로그인한 손님의 주문 하나의 상품별 상태, 결제 상태, 배송(택배사·송장번호·배송 상태)과 취소 가능 여부를 봅니다.",
                    Map.of("order_number", ToolSpec.text("주문번호")), List.of("order_number"), false),
            new ToolSpec("search_products", "판매 중인 상품을 이름으로 찾아 가격과 색상·사이즈별 품절 여부를 봅니다(최대 5개).",
                    Map.of("keyword", ToolSpec.text("상품 이름에 들어간 낱말(예: 코트, 니트)")), List.of("keyword"), false),
            new ToolSpec("my_points", "로그인한 손님의 적립금 잔액과 최근 변동 5건을 봅니다.", Map.of(), List.of(), false),
            new ToolSpec("shop_policies", "지금 적용 중인 배송비(기본 배송비, 무료 기준 금액)와 반품·교환 기준(단순변심 반품 기간, 반품·교환 배송비)을 봅니다.",
                    Map.of(), List.of(), false),
            new ToolSpec("faq_search", "쇼핑몰 FAQ(자주 묻는 질문)에서 손님 질문과 뜻이 비슷한 질문과 답을 최대 3개 찾습니다. 정책·이용 방법 질문에 먼저 씁니다.",
                    Map.of("question", ToolSpec.text("손님이 물은 말 그대로")), List.of("question"), false),
            new ToolSpec("cancel_unpaid_order", "입금 전인 손님 주문 전체를 취소합니다. 주문이 바뀌는 일이라 손님이 화면에서 승인해야 실행됩니다. 입금 뒤 취소는 하지 않습니다.",
                    Map.of("order_number", ToolSpec.text("취소할 주문번호"), "reason", ToolSpec.text("손님이 말한 취소 사유")),
                    List.of("order_number", "reason"), true),
            new ToolSpec("ask_one_to_one", "손님 대신 1:1 문의를 남깁니다(관리자가 답함). 손님이 화면에서 승인해야 등록됩니다.",
                    Map.of("title", ToolSpec.text("문의 제목"), "content", ToolSpec.text("문의 내용"),
                            "order_number", ToolSpec.text("관련 주문번호(없으면 비움)")),
                    List.of("title", "content"), true));

    private final OrderService orders;
    private final PaymentService payments;
    private final PointService points;
    private final InquiryService inquiries;
    private final ProductQueryService products;
    private final OrderPolicies policies;
    private final JdbcTemplate jdbc;
    private final FaqSearchService faqSearch;

    /** 도구 실행. 결과는 JSON으로 바꿀 값(Map·List) */
    public Object run(String name, JsonNode in, long memberId) {
        return switch (name) {
            case "my_orders" -> orders.myOrders(memberId).stream().limit(10).map(o -> {
                var m = new LinkedHashMap<String, Object>();
                m.put("order_number", o.orderNumber());
                m.put("ordered_at", o.orderedAt().toString());
                m.put("status", o.statusLabel());
                m.put("payment_amount", o.totalPaymentAmount() > 0 ? o.totalPaymentAmount() : o.expectedPaymentAmount());
                m.put("first_product", o.firstProductName());
                m.put("item_count", o.itemCount());
                return m;
            }).toList();
            case "order_status" -> orderStatus(memberId, str(in, "order_number"));
            case "search_products" -> search(str(in, "keyword"));
            case "my_points" -> {
                var h = points.history(memberId, 1);
                @SuppressWarnings("unchecked")
                var rows = (List<Map<String, Object>>) h.getOrDefault("rows", h.getOrDefault("items", List.of()));
                yield Map.of("balance", h.get("balance"), "recent", rows.stream().limit(5).map(r -> {
                    var m = new LinkedHashMap<String, Object>();
                    m.put("type", r.get("typeName"));
                    m.put("amount", r.get("amount"));
                    m.put("changed_at", String.valueOf(r.get("changedAt")));
                    m.put("order_number", r.get("orderNumber"));
                    return m;
                }).toList());
            }
            case "shop_policies" -> policies();
            case "faq_search" -> {
                var r = faqSearch.search(str(in, "question"), 3);
                yield Map.of("mode", r.mode(), "hits", r.hits().stream().map(h -> {
                    var f = (com.shoppingmall.faq.FaqService.Faq) h.get("faq");
                    var m = new LinkedHashMap<String, Object>();
                    m.put("question", f.question());
                    m.put("answer", f.answer());
                    m.put("score", h.get("score"));
                    return m;
                }).toList());
            }
            case "cancel_unpaid_order" -> cancel(memberId, str(in, "order_number"), str(in, "reason"));
            case "ask_one_to_one" -> {
                String on = optStr(in, "order_number");
                Long orderId = on == null ? null : myOrderId(memberId, on);
                long id = inquiries.askOneToOne(memberId, orderId, str(in, "title"), str(in, "content"));
                yield Map.of("registered", true, "consultation_id", id);
            }
            default -> throw ApiException.badRequest("UNKNOWN_TOOL", "없는 도구입니다: " + name);
        };
    }

    /**
     * 승인 카드를 띄우기 전에 실행할 수 없는 요청인지 봄(2026-12-27 사용자 "최대로 보완"). 안 되면 손님에게 보일 이유, 되면 null.
     * 판단만 하고 아무것도 바꾸지 않음. 승인 뒤 실행 때도 같은 규칙을 다시 확인함(그 사이 바뀔 수 있어서)
     */
    public String precheck(String name, JsonNode in, long memberId) {
        try {
            switch (name) {
                case "cancel_unpaid_order" -> {
                    long orderId = myOrderId(memberId, str(in, "order_number"));
                    var live = orders.view(orderId).items().stream().filter(i -> !"CANCELED".equals(i.statusCode())).toList();
                    if (live.isEmpty()) return "이미 취소된 주문입니다";
                    if (!live.stream().allMatch(i -> "PENDING".equals(i.statusCode())))
                        return "입금된 주문은 상담에서 취소하지 않습니다. 주문 상세 화면에서 취소·반품을 신청해 주세요";
                }
                case "ask_one_to_one" -> {
                    int t = str(in, "title").codePointCount(0, str(in, "title").length());
                    int c = str(in, "content").codePointCount(0, str(in, "content").length());
                    if (t < 2 || t > 100) return "문의 제목은 2~100자로 적어 주세요";
                    if (c < 5 || c > 2000) return "문의 내용은 5~2000자로 적어 주세요";
                    String on = optStr(in, "order_number");
                    if (on != null) myOrderId(memberId, on);
                }
                default -> { }
            }
            return null;
        } catch (ApiException e) {
            return e.getMessage();
        }
    }

    /** 내 주문 하나의 상품별 상태, 결제 상태, 배송 정보, 취소 가능 여부를 모아 돌려줌 */
    private Map<String, Object> orderStatus(long memberId, String orderNumber) {
        var v = orders.memberOrder(memberId, myOrderId(memberId, orderNumber));
        var m = new LinkedHashMap<String, Object>();
        m.put("order_number", v.orderNumber());
        m.put("ordered_at", v.orderedAt().toString());
        m.put("payment_status", v.payment() == null ? null : v.payment().paymentStatusName());
        m.put("payment_status_code", v.payment() == null ? null : v.payment().paymentStatusCode());
        m.put("payment_amount", v.totalPaymentAmount() > 0 ? v.totalPaymentAmount() : v.expectedPaymentAmount());
        m.put("cancelable", v.cancelable());
        m.put("items", v.items().stream().map(i -> Map.of("product", i.productName(), "color", String.valueOf(i.colorName()),
                "size", String.valueOf(i.sizeName()), "quantity", i.quantity(), "status", i.statusName())).toList());
        m.put("deliveries", v.deliveries() == null ? List.of() : v.deliveries().stream().map(d -> {
            var x = new LinkedHashMap<String, Object>();
            x.put("reason_code", d.deliveryReasonCode());
            x.put("reason", d.deliveryReasonName());
            x.put("carrier", d.carrierName());
            x.put("tracking_number", d.trackingNumber());
            x.put("status", d.statusName());
            x.put("completed_at", d.completedAt() == null ? null : d.completedAt().toString());
            return x;
        }).toList());
        return m;
    }

    /** 판매 중인 상품을 이름 낱말로 최대 5개 찾아 가격, 품절 여부, 옵션, 상품 화면 주소를 돌려줌. 판매 기간이 아닌 상품은 뺌 */
    private List<Map<String, Object>> search(String keyword) {
        String k = keyword.strip();
        if (k.isEmpty() || k.length() > 50) throw ApiException.badRequest("INVALID_KEYWORD", "찾을 낱말을 50자 안으로 적어 주세요");
        // %·_를 글자 그대로 찾게 바꿈(손님 글이 LIKE 무늬가 되지 않게)
        String like = "%" + k.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        List<Long> ids = jdbc.queryForList("SELECT product_id FROM product WHERE sale_status_code <> 'READY' AND sale_start_at <= NOW() "
                + "AND (product_name LIKE ? OR product_english_name LIKE ?) ORDER BY (sale_status_code = 'ON_SALE') DESC, product_id DESC LIMIT 5",
                Long.class, like, like);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Long id : ids) {
            try {
                var d = products.detail(id);
                var m = new LinkedHashMap<String, Object>();
                m.put("product_id", d.productId());
                m.put("name", d.productName());
                m.put("sale_price", d.price() == null ? null : d.price().salePrice());
                m.put("normal_price", d.price() == null ? null : d.price().normalPrice());
                m.put("sold_out", d.soldOut());
                m.put("options", d.variants().stream().map(v -> v.color().name() + " " + v.size().name() + (v.soldOut() || v.saleStopped() ? " 품절" : "")).toList());
                m.put("page", "/shop/product.html?id=" + d.productId());
                out.add(m);
            } catch (ApiException e) {
                // 판매 기간이 아닌 상품은 뺌
            }
        }
        return out;
    }

    /** 지금 적용 중인 배송비 정책과 반품·교환 정책을 DB에서 읽어 돌려줌 */
    private Map<String, Object> policies() {
        LocalDateTime now = LocalDateTime.now();
        var m = new LinkedHashMap<String, Object>();
        var fee = jdbc.queryForList("SELECT free_delivery_standard_amount, base_delivery_fee_amount FROM delivery_fee_policy "
                + "WHERE policy_start_at <= ? ORDER BY policy_start_at DESC LIMIT 1", now);
        if (!fee.isEmpty()) {
            m.put("base_delivery_fee", fee.get(0).get("base_delivery_fee_amount"));
            m.put("free_delivery_from", fee.get(0).get("free_delivery_standard_amount"));
        }
        var ret = jdbc.queryForList("SELECT change_of_mind_return_day_count, return_delivery_fee_amount, exchange_round_trip_delivery_fee_amount "
                + "FROM return_policy WHERE policy_start_at <= ? ORDER BY policy_start_at DESC LIMIT 1", now);
        if (!ret.isEmpty()) {
            m.put("change_of_mind_return_days", ret.get(0).get("change_of_mind_return_day_count"));
            m.put("return_delivery_fee", ret.get(0).get("return_delivery_fee_amount"));
            m.put("exchange_round_trip_delivery_fee", ret.get(0).get("exchange_round_trip_delivery_fee_amount"));
        }
        m.put("note", "불량, 오배송은 손님 배송비 없음. 자세한 기준은 주문 상세 화면의 반품 신청에서 안내");
        return m;
    }

    /** 입금 전 주문만 전체 취소하고 가상계좌를 무효로 함. 입금된 주문이면 오류 */
    private Map<String, Object> cancel(long memberId, String orderNumber, String reason) {
        long orderId = myOrderId(memberId, orderNumber);
        var live = orders.view(orderId).items().stream().filter(i -> !"CANCELED".equals(i.statusCode())).toList();
        if (live.isEmpty()) throw ApiException.conflict("ALREADY_CANCELED", "이미 취소된 주문입니다");
        if (!live.stream().allMatch(i -> "PENDING".equals(i.statusCode())))
            throw ApiException.badRequest("PAID_ORDER", "입금된 주문은 상담에서 취소하지 않습니다. 주문 상세 화면에서 취소·반품을 신청해 주세요");
        // 손님 취소와 같은 함수(OrderController.cancel 입금 전 갈래). 사유는 '기타' + 손님 말 ◆
        orders.cancelBeforePayment(orderId, "ETC", "AI 상담: " + reason);
        payments.voidVirtualAccounts(orderId);
        return Map.of("canceled", true, "order_number", orderNumber);
    }

    /** 이 회원의 주문만(남의 주문번호면 없다고 함) */
    private long myOrderId(long memberId, String orderNumber) {
        List<Long> id = jdbc.queryForList("SELECT order_id FROM orders WHERE order_number = ? AND member_id = ?", Long.class, orderNumber, memberId);
        if (id.isEmpty()) throw ApiException.notFound("ORDER_NOT_FOUND", "주문을 찾을 수 없습니다");
        return id.get(0);
    }

    /** 입력 JSON에서 글 값을 꺼냄. 비어 있으면 '값이 필요합니다' 오류 */
    static String str(JsonNode in, String field) {
        String v = optStr(in, field);
        if (v == null) throw ApiException.badRequest("TOOL_INPUT_MISSING", field + " 값이 필요합니다");
        return v;
    }

    /** 입력 JSON에서 글 값을 꺼냄. 없거나 비어 있으면 null */
    static String optStr(JsonNode in, String field) {
        JsonNode n = in == null ? null : in.get(field);
        if (n == null || n.isNull()) return null;
        String v = n.asString().strip();
        return v.isEmpty() ? null : v;
    }
}
