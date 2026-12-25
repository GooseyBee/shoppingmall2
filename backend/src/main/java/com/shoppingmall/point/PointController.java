package com.shoppingmall.point;

import java.util.Map;

import org.springframework.web.bind.annotation.*;

import com.shoppingmall.admin.AdminApi;
import com.shoppingmall.admin.AdminWork;
import com.shoppingmall.admin.Menu;
import com.shoppingmall.admin.Task;
import com.shoppingmall.common.web.LoginSession;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;

/** 적립금(5-22 ◆): 손님은 내 잔액·이력, 관리자는 회원 상세에서 보기·조정(회원 메뉴 권한) */
@RestController
@RequiredArgsConstructor
public class PointController {

    private final PointService points;

    /** 관리자 적립금 조정 요청: 더하거나 뺄 금액과 사유 */
    public record AdjustRequest(Integer amount, String reason) {
    }

    /** GET /api/members/me/points: 로그인한 회원의 적립금 잔액·이력(쪽 단위) */
    @GetMapping("/api/members/me/points")
    public Map<String, Object> mine(@RequestParam(defaultValue = "1") int page, HttpServletRequest req) {
        return points.history(LoginSession.requireMemberId(req), page);
    }

    /** GET /api/admin/members/{id}/points: 관리자가 회원의 적립금 이력 보기. 접속기록에 그 회원을 남김 */
    @GetMapping("/api/admin/members/{id}/points")
    @AdminApi(menu = Menu.MEMBER, task = Task.VIEW)
    public Map<String, Object> ofMember(@PathVariable long id, @RequestParam(defaultValue = "1") int page) {
        AdminWork.now().subject("MEMBER", id);
        return points.history(id, page);
    }

    /** POST /api/admin/members/{id}/points: 관리자가 회원 적립금 조정. 바뀐 잔액을 돌려줌 */
    @PostMapping("/api/admin/members/{id}/points")
    @AdminApi(menu = Menu.MEMBER, task = Task.EDIT)
    public Map<String, Object> adjust(@PathVariable long id, @RequestBody AdjustRequest r) {
        AdminWork.now().subject("MEMBER", id);
        return Map.of("balance", points.adjust(id, r.amount(), r.reason(), AdminWork.now().admin().adminId()));
    }
}
