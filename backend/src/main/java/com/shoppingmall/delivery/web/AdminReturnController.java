package com.shoppingmall.delivery.web;

import org.springframework.http.ResponseEntity;
import com.shoppingmall.common.web.Csv;
import java.time.LocalDateTime;
import java.util.*;

import org.springframework.web.bind.annotation.*;

import com.shoppingmall.admin.AdminApi;
import com.shoppingmall.admin.AdminWork;
import com.shoppingmall.admin.Menu;
import com.shoppingmall.admin.Task;
import com.shoppingmall.delivery.service.ReturnService;
import com.shoppingmall.delivery.service.ReturnService.Inspect;

import lombok.RequiredArgsConstructor;

/** 관리자 반품 메뉴(5-20): 반품·교환 목록·상세, 회수·도착·검수·마침, 거절 */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminReturnController {

    private final ReturnService returns;

    /** 회수 접수 요청 본문(택배사 ID, 회수 송장번호). */
    public record AcceptRequest(Long carrierId, String trackingNumber) {
    }

    /** 거절 요청 본문(거절 사유). */
    public record RejectRequest(String reason) {
    }

    /** 물건 도착 요청 본문(도착 일시, 비우면 서비스가 정함). */
    public record ArrivedRequest(LocalDateTime arrivedAt) {
    }

    /** 검수 결과 요청 본문(상품별 검수 결과 목록). */
    public record InspectRequest(List<Inspect> items) {
    }

    /** 마침 요청 본문(택배사 ID, 교환품 송장번호, 되돌려 보내는 물건 송장번호). */
    public record CompleteRequest(Long carrierId, String exchangeTrackingNumber, String backTrackingNumber) {
    }

    /** 지금 로그인한 관리자 ID를 돌려준다. */
    private static long me() {
        return AdminWork.now().admin().adminId();
    }

    /** GET /api/admin/returns: 반품·교환 목록을 상태로 걸러 쪽 단위로 돌려주고 조회 기록을 남긴다. */
    @GetMapping("/returns")
    @AdminApi(menu = Menu.RETURN, task = Task.VIEW)
    public Map<String, Object> list(@RequestParam(required = false) String status, @RequestParam(defaultValue = "1") int page) {
        var m = returns.list(status, page);
        AdminWork.now().lookup("반품·교환 목록" + (status == null || status.isBlank() ? "" : " " + status), ((List<?>) m.get("rows")).size());
        return m;
    }

    /** 반품 내려받기(권한 28): 목록과 같은 칸. 회수지는 넣지 않음 ◆ */
    @GetMapping("/returns/download")
    @AdminApi(menu = Menu.RETURN, task = Task.DOWNLOAD)
    @SuppressWarnings("unchecked")
    public ResponseEntity<byte[]> download(@RequestParam(required = false) String status) {
        Map<String, Map<String, String>>[] codes = new Map[1];
        var rows = Csv.all(p -> {
            var m = returns.list(status, p);
            codes[0] = (Map<String, Map<String, String>>) m.get("codes");
            return m;
        });
        AdminWork.now().lookup("반품·교환 내려받기" + (status == null || status.isBlank() ? "" : " " + status), rows.size());
        var c = codes[0];
        return Csv.file("반품교환", List.of(Csv.col("신청일시", "return_requested_at"), Csv.col("주문번호", "order_number"),
                Csv.col("종류", r -> c.get("type").get(r.get("return_request_type_code"))), Csv.col("사유", r -> c.get("reason").get(r.get("return_reason_code"))),
                Csv.col("책임", r -> c.get("responsibility").get(r.get("responsibility_code"))), Csv.col("상품", "item_summary"),
                Csv.col("상태", r -> c.get("status").get(r.get("return_request_status_code"))), Csv.col("도착", "return_arrived_at")), rows);
    }

    /** 상세에는 회수지(개인정보)가 있어 접속기록에 주문을 남김 */
    @GetMapping("/returns/{id}")
    @AdminApi(menu = Menu.RETURN, task = Task.VIEW)
    public Map<String, Object> detail(@PathVariable long id) {
        var m = returns.detail(id);
        AdminWork.now().subject("ORDER", ((Number) m.get("order_id")).longValue());
        return m;
    }

    /** 고객센터에서 대신 접수할 때 고를 상품과 기준(D315 ◆). 주문배송지가 들어 있어 접속기록에 주문을 남김 */
    @GetMapping("/orders/{orderId}/return-options")
    @AdminApi(menu = Menu.RETURN, task = Task.EDIT)
    public Map<String, Object> options(@PathVariable long orderId) {
        AdminWork.now().subject("ORDER", orderId);
        return returns.options(orderId);
    }

    /** 대신 접수. 분리보관한 주문은 회수지를 고객에게 새로 물어 적음(조건 280) */
    @PostMapping("/orders/{orderId}/returns")
    @AdminApi(menu = Menu.RETURN, task = Task.EDIT)
    public Map<String, Object> request(@PathVariable long orderId, @RequestBody ReturnService.Request r) {
        AdminWork.now().subject("ORDER", orderId);
        return Map.of("returnRequestId", returns.request(orderId, r, "ADMIN", me()));
    }

    /** POST /api/admin/returns/{id}/accept: 택배사·송장번호로 회수를 접수하고 바뀐 상세를 돌려준다. 택배사가 없으면 400. */
    @PostMapping("/returns/{id}/accept")
    @AdminApi(menu = Menu.RETURN, task = Task.EDIT)
    public Map<String, Object> accept(@PathVariable long id, @RequestBody AcceptRequest r) {
        if (r.carrierId() == null) throw com.shoppingmall.common.web.ApiException.badRequest("INVALID_CARRIER", "택배사를 골라 주세요");
        returns.accept(id, r.carrierId(), r.trackingNumber(), me());
        return returns.detail(id);
    }

    /** POST /api/admin/returns/{id}/reject: 반품·교환 신청을 사유와 함께 거절하고 바뀐 상세를 돌려준다. */
    @PostMapping("/returns/{id}/reject")
    @AdminApi(menu = Menu.RETURN, task = Task.EDIT)
    public Map<String, Object> reject(@PathVariable long id, @RequestBody RejectRequest r) {
        returns.reject(id, r.reason(), me());
        return returns.detail(id);
    }

    /** POST /api/admin/returns/{id}/arrived: 회수한 물건이 도착했다고 적고 바뀐 상세를 돌려준다. */
    @PostMapping("/returns/{id}/arrived")
    @AdminApi(menu = Menu.RETURN, task = Task.EDIT)
    public Map<String, Object> arrived(@PathVariable long id, @RequestBody(required = false) ArrivedRequest r) {
        returns.arrived(id, r == null ? null : r.arrivedAt(), me());
        return returns.detail(id);
    }

    /** POST /api/admin/returns/{id}/inspect: 상품별 검수 결과를 적고 바뀐 상세를 돌려준다. */
    @PostMapping("/returns/{id}/inspect")
    @AdminApi(menu = Menu.RETURN, task = Task.EDIT)
    public Map<String, Object> inspect(@PathVariable long id, @RequestBody InspectRequest r) {
        returns.inspect(id, r.items(), me());
        return returns.detail(id);
    }

    /** POST /api/admin/returns/{id}/complete: 반품·교환을 마치고(교환품·되돌려 보낼 송장 포함) 상세와 처리 결과를 함께 돌려준다. */
    @PostMapping("/returns/{id}/complete")
    @AdminApi(menu = Menu.RETURN, task = Task.EDIT)
    public Map<String, Object> complete(@PathVariable long id, @RequestBody CompleteRequest r) {
        var out = returns.complete(id, r.carrierId(), r.exchangeTrackingNumber(), r.backTrackingNumber(), me());
        var m = new LinkedHashMap<String, Object>(returns.detail(id));
        m.put("result", out);
        return m;
    }
}
