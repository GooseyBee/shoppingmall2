package com.shoppingmall.delivery.web;

import org.springframework.http.ResponseEntity;
import com.shoppingmall.common.web.Csv;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

import org.springframework.web.bind.annotation.*;

import com.shoppingmall.admin.AdminApi;
import com.shoppingmall.admin.AdminWork;
import com.shoppingmall.admin.Menu;
import com.shoppingmall.admin.Task;
import com.shoppingmall.common.code.CodeService;
import com.shoppingmall.delivery.service.CarrierService;
import com.shoppingmall.delivery.service.CarrierService.Carrier;
import com.shoppingmall.delivery.service.DeliveryAdminService;
import com.shoppingmall.delivery.service.DeliveryAdminService.Found;
import com.shoppingmall.delivery.service.DeliveryService;

import com.shoppingmall.member.service.Rules;

import lombok.RequiredArgsConstructor;

/** 관리자 배송 메뉴(5-8): 출고 대상, 송장 뽑기·취소·넘김·배송완료, 택배사 */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminDeliveryController {

    private final DeliveryService deliveries;
    private final DeliveryAdminService views;
    private final CarrierService carriers;
    private final CodeService codes;

    public record PrintRequest(Long orderId, Long carrierId, String trackingNumber, List<DeliveryService.Line> items) {
    }

    public record CancelRequest(String reasonContent) {
    }

    public record HandOverRequest(List<Long> deliveryIds) {
    }

    public record CompleteRequest(List<Long> deliveryIds, LocalDateTime completedAt, String receivePlace) {
    }

    // ───────── 출고 대상 ─────────

    @GetMapping("/shippable-orders")
    @AdminApi(menu = Menu.DELIVERY, task = Task.VIEW)
    public Map<String, Object> shippable(@RequestParam(required = false) String orderNumber, @RequestParam(defaultValue = "1") int page) {
        var m = found(views.shippable(orderNumber, page));
        m.put("heldCount", views.heldCount());
        m.put("yearWithoutHolidays", views.yearWithoutHolidays());
        return m;
    }

    @GetMapping("/shippable-orders/{orderId}")
    @AdminApi(menu = Menu.DELIVERY, task = Task.VIEW)
    public Map<String, Object> forPrint(@PathVariable long orderId) {
        var o = views.forPrint(orderId);
        AdminWork.now().subject("ORDER", orderId);
        return o;
    }

    // ───────── 송장 ─────────

    @PostMapping("/deliveries")
    @AdminApi(menu = Menu.DELIVERY, task = Task.EDIT)
    public Map<String, Object> print(@RequestBody PrintRequest r) {
        Rules.check(r.orderId() != null && r.carrierId() != null, "INVALID_INPUT", "주문과 택배사를 골라 주세요");
        long id = deliveries.print(r.orderId(), r.carrierId(), r.trackingNumber(), r.items(), AdminWork.now().subject("ORDER", r.orderId()).admin().adminId());
        return Map.of("deliveryId", id);
    }

    @GetMapping("/deliveries")
    @AdminApi(menu = Menu.DELIVERY, task = Task.VIEW)
    public Map<String, Object> list(@RequestParam(required = false) String status, @RequestParam(required = false) LocalDate from,
                                    @RequestParam(required = false) LocalDate to, @RequestParam(required = false) String trackingNumber,
                                    @RequestParam(required = false) String orderNumber, @RequestParam(defaultValue = "1") int page) {
        var m = found(views.deliveries(status, from, to, trackingNumber, orderNumber, page));
        m.put("statuses", codes.names("DELIVERY_STATUS"));
        m.put("reasons", codes.names("DELIVERY_RSN"));
        return m;
    }

    /** 배송 내려받기(권한 24): 송장 목록과 같은 칸. 받는 분 이름은 목록에도 있어 넣음 ◆ */
    @GetMapping("/deliveries/download")
    @AdminApi(menu = Menu.DELIVERY, task = Task.DOWNLOAD)
    public ResponseEntity<byte[]> download(@RequestParam(required = false) String status, @RequestParam(required = false) LocalDate from,
                                           @RequestParam(required = false) LocalDate to, @RequestParam(required = false) String trackingNumber,
                                           @RequestParam(required = false) String orderNumber) {
        String[] condition = {null};
        var rows = Csv.all(p -> {
            Found f = views.deliveries(status, from, to, trackingNumber, orderNumber, p);
            condition[0] = f.condition();
            return Map.of("rows", f.rows(), "total", f.total());
        });
        AdminWork.now().lookup("배송 내려받기: " + condition[0], rows.size());
        var statusN = codes.names("DELIVERY_STATUS");
        var reasonN = codes.names("DELIVERY_RSN");
        return Csv.file("배송", List.of(Csv.col("송장번호", "trackingNumber"), Csv.col("택배사", "carrierName"), Csv.col("주문번호", "orderNumber"),
                Csv.col("받는 분", "recipientName"), Csv.col("구분", r -> reasonN.get((String) r.get("reasonCode"))),
                Csv.col("상태", r -> statusN.get((String) r.get("statusCode"))), Csv.yes("분실 문제", "lostIssue"), Csv.col("출력", "printedAt"), Csv.col("넘김", "handedOverAt"),
                Csv.col("도착", "completedAt")), rows);
    }

    @GetMapping("/deliveries/{id}")
    @AdminApi(menu = Menu.DELIVERY, task = Task.VIEW)
    public Map<String, Object> detail(@PathVariable long id) {
        var d = views.detail(id);
        AdminWork.now().subject("ORDER", ((Number) d.get("orderId")).longValue());
        d.put("statusName", codes.names("DELIVERY_STATUS").get(d.get("statusCode")));
        d.put("reasonName", codes.names("DELIVERY_RSN").get(d.get("reasonCode")));
        return d;
    }

    @PostMapping("/deliveries/{id}/cancel")
    @AdminApi(menu = Menu.DELIVERY, task = Task.EDIT)
    public Map<String, Object> cancel(@PathVariable long id, @RequestBody(required = false) CancelRequest r) {
        deliveries.cancel(id, r == null ? null : r.reasonContent(), AdminWork.now().admin().adminId());
        record(List.of(id), "송장 취소");
        return Map.of("canceled", 1);
    }

    @PostMapping("/deliveries/hand-over")
    @AdminApi(menu = Menu.DELIVERY, task = Task.EDIT)
    public Map<String, Object> handOver(@RequestBody HandOverRequest r) {
        deliveries.handOverAll(r.deliveryIds(), AdminWork.now().admin().adminId());
        return Map.of("handedOver", record(r.deliveryIds(), "택배사에 넘김"));
    }

    @PostMapping("/deliveries/complete")
    @AdminApi(menu = Menu.DELIVERY, task = Task.EDIT)
    public Map<String, Object> complete(@RequestBody CompleteRequest r) {
        deliveries.completeAll(r.deliveryIds(), r.completedAt(), r.receivePlace(), AdminWork.now().admin().adminId());
        return Map.of("completed", record(r.deliveryIds(), "배송완료"));
    }

    // ───────── 택배사 ─────────

    @GetMapping("/carriers")
    @AdminApi(menu = Menu.DELIVERY, task = Task.VIEW)
    public List<Map<String, Object>> carriers() {
        return carriers.list();
    }

    @PostMapping("/carriers")
    @AdminApi(menu = Menu.DELIVERY, task = Task.EDIT)
    public Map<String, Object> addCarrier(@RequestBody Carrier c) {
        return Map.of("carrierId", carriers.add(c, AdminWork.now().admin().adminId()));
    }

    @PutMapping("/carriers/{id}")
    @AdminApi(menu = Menu.DELIVERY, task = Task.EDIT)
    public Map<String, Object> changeCarrier(@PathVariable long id, @RequestBody Carrier c) {
        carriers.change(id, c, AdminWork.now().admin().adminId());
        return Map.of("changed", true);
    }

    // ───────── 접속기록 ─────────

    /** 무슨 송장을 처리했는지 남김. 한 주문뿐이면 정보주체도(D278 ★1) */
    private int record(List<Long> deliveryIds, String what) {
        var ids = new TreeSet<>(deliveryIds);
        var orders = views.orderIds(ids);
        if (orders.size() == 1) AdminWork.now().subject("ORDER", orders.iterator().next());
        AdminWork.now().lookup(what + ": 배송번호 " + ids.stream().map(String::valueOf).collect(Collectors.joining(", ")), ids.size());
        return ids.size();
    }

    private static Map<String, Object> found(Found f) {
        AdminWork.now().lookup(f.condition(), f.rows().size());
        var m = new LinkedHashMap<String, Object>();
        m.put("total", f.total());
        m.put("page", f.page());
        m.put("pageSize", DeliveryAdminService.PAGE_SIZE);
        m.put("rows", f.rows());
        return m;
    }
}
