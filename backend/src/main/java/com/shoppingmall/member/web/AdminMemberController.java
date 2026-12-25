package com.shoppingmall.member.web;

import org.springframework.http.ResponseEntity;
import com.shoppingmall.common.web.Csv;
import java.time.LocalDate;
import java.util.*;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import com.shoppingmall.admin.AdminApi;
import com.shoppingmall.admin.AdminWork;
import com.shoppingmall.admin.Menu;
import com.shoppingmall.admin.Task;
import com.shoppingmall.member.service.AdminMemberService;
import com.shoppingmall.member.service.AdminMemberService.Search;

import lombok.RequiredArgsConstructor;

/** 관리자 회원 메뉴(5-17). 개인정보를 다루므로 정보주체·조회 조건을 접속기록에(ADM-08) */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminMemberController {

    private final AdminMemberService members;

    /** 정지·해제 요청: 사유 */
    public record ReasonRequest(String reason) {
    }

    /** 등급 조정 요청: 바꿀 등급 번호 */
    public record GradeRequest(Long gradeId) {
    }

    /** GET /api/admin/members: 회원 목록 찾기. 찾은 조건(휴대전화 번호는 빼고)과 건수를 접속기록에 남긴다 */
    @GetMapping("/members")
    @AdminApi(menu = Menu.MEMBER, task = Task.VIEW)
    public Map<String, Object> list(@RequestParam(required = false) String loginId, @RequestParam(required = false) String mobilePhone,
                                    @RequestParam(required = false) String status, @RequestParam(required = false) Long gradeId,
                                    @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                    @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                    @RequestParam(defaultValue = "1") int page) {
        var m = members.list(new Search(loginId, mobilePhone, status, gradeId, from, to), page);
        StringBuilder c = new StringBuilder("회원 목록");
        if (loginId != null && !loginId.isBlank()) c.append(" 아이디 ").append(loginId.trim());
        if (mobilePhone != null && !mobilePhone.isBlank()) c.append(" 휴대전화로 찾음");   // 번호 자체는 접속기록에 적지 않음
        if (status != null && !status.isBlank()) c.append(" 상태 ").append(status);
        if (gradeId != null) c.append(" 등급 ").append(gradeId);
        if (from != null || to != null) c.append(" 가입일 ").append(from == null ? "" : from).append("~").append(to == null ? "" : to);
        AdminWork.now().lookup(c.toString(), ((List<?>) m.get("rows")).size());
        return m;
    }

    /** 회원 내려받기(권한 32): 목록과 같은 칸 ◆. 이름·연락처는 목록처럼 넣지 않음 */
    @GetMapping("/members/download")
    @AdminApi(menu = Menu.MEMBER, task = Task.DOWNLOAD)
    public ResponseEntity<byte[]> download(@RequestParam(required = false) String loginId, @RequestParam(required = false) String mobilePhone,
                                           @RequestParam(required = false) String status, @RequestParam(required = false) Long gradeId,
                                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        var rows = Csv.all(p -> list(loginId, mobilePhone, status, gradeId, from, to, p));
        AdminWork.now().lookup(AdminWork.now().condition().replace("회원 목록", "회원 내려받기"), rows.size());
        return Csv.file("회원", List.of(Csv.col("회원번호", "member_id"), Csv.col("로그인", "logins"), Csv.col("등급", "member_grade_name"),
                Csv.col("상태", "member_status_name"), Csv.col("가입일시", "joined_at"), Csv.col("마지막 로그인", "last_login_at"),
                Csv.col("주문 수", "order_count")), rows);
    }

    /** GET /api/admin/members/{id}: 회원 상세(개인정보 포함). 접속기록에 정보주체 MEMBER를 남기고 등급 목록도 함께 돌려준다 */
    @GetMapping("/members/{id}")
    @AdminApi(menu = Menu.MEMBER, task = Task.VIEW)
    public Map<String, Object> detail(@PathVariable long id) {
        var m = members.detail(id);
        AdminWork.now().subject("MEMBER", id);
        m.put("grades", members.grades());
        return m;
    }

    /** POST /api/admin/members/{id}/suspend: 회원 정지(사유 필수) */
    @PostMapping("/members/{id}/suspend")
    @AdminApi(menu = Menu.MEMBER, task = Task.EDIT)
    public Map<String, Object> suspend(@PathVariable long id, @RequestBody ReasonRequest r) {
        AdminWork.now().subject("MEMBER", id);
        members.suspend(id, r.reason(), AdminWork.now().admin().adminId());
        return Map.of("statusCode", "SUSPENDED");
    }

    /** POST /api/admin/members/{id}/reactivate: 정지 해제(사유는 선택) */
    @PostMapping("/members/{id}/reactivate")
    @AdminApi(menu = Menu.MEMBER, task = Task.EDIT)
    public Map<String, Object> reactivate(@PathVariable long id, @RequestBody(required = false) ReasonRequest r) {
        AdminWork.now().subject("MEMBER", id);
        members.reactivate(id, r == null ? null : r.reason(), AdminWork.now().admin().adminId());
        return Map.of("statusCode", "ACTIVE");
    }

    /** PUT /api/admin/members/{id}/grade: 회원 등급을 관리자가 바꾼다. 등급 번호가 없으면 400 */
    @PutMapping("/members/{id}/grade")
    @AdminApi(menu = Menu.MEMBER, task = Task.EDIT)
    public Map<String, Object> grade(@PathVariable long id, @RequestBody GradeRequest r) {
        if (r.gradeId() == null) throw com.shoppingmall.common.web.ApiException.badRequest("GRADE_REQUIRED", "등급을 골라 주세요");
        AdminWork.now().subject("MEMBER", id);
        members.changeGrade(id, r.gradeId(), AdminWork.now().admin().adminId());
        return Map.of("gradeId", r.gradeId());
    }
}
