package com.shoppingmall.inquiry;

import java.util.*;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import com.shoppingmall.admin.AdminApi;
import com.shoppingmall.admin.AdminWork;
import com.shoppingmall.admin.Menu;
import com.shoppingmall.admin.Task;
import com.shoppingmall.common.web.LoginSession;
import com.shoppingmall.inquiry.InquiryService.*;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;

/** 문의(5-24 ◆): 상품 문의, 1:1 문의, 관리자(상담 메뉴) 답변·상담 기록 */
@RestController
@RequiredArgsConstructor
public class InquiryController {

    private final InquiryService inquiries;

    /** 1:1 문의 요청 본문(관련 주문 ID, 제목, 내용). */
    public record OneToOne(Long orderId, String title, String content) {
    }

    /** 답변 요청 본문(답변 글). */
    public record AnswerText(String answer) {
    }

    /** GET /api/products/{productId}/inquiries: 상품 문의 목록을 쪽 단위로 돌려준다(로그인했으면 회원 ID를 함께 넘김). */
    @GetMapping("/api/products/{productId}/inquiries")
    public Map<String, Object> ofProduct(@PathVariable long productId, @RequestParam(defaultValue = "1") int page, HttpServletRequest req) {
        return inquiries.forProduct(productId, LoginSession.memberIdOrNull(req), page);
    }

    /** POST /api/products/{productId}/inquiries: 회원이 상품 문의를 남기고 새 문의 ID를 돌려준다. */
    @PostMapping("/api/products/{productId}/inquiries")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> ask(@PathVariable long productId, @RequestBody Ask a, HttpServletRequest req) {
        return Map.of("inquiryId", inquiries.ask(LoginSession.requireMemberId(req), productId, a));
    }

    /** PUT /api/members/me/inquiries/{inquiryId}: 회원이 자기 상품 문의를 고친다. */
    @PutMapping("/api/members/me/inquiries/{inquiryId}")
    public Map<String, Object> edit(@PathVariable long inquiryId, @RequestBody Ask a, HttpServletRequest req) {
        inquiries.editAsk(LoginSession.requireMemberId(req), inquiryId, a);
        return Map.of("inquiryId", inquiryId);
    }

    /** DELETE /api/members/me/inquiries/{inquiryId}: 회원이 자기 상품 문의를 지운다. */
    @DeleteMapping("/api/members/me/inquiries/{inquiryId}")
    public Map<String, Object> delete(@PathVariable long inquiryId, HttpServletRequest req) {
        inquiries.deleteAsk(LoginSession.requireMemberId(req), inquiryId);
        return Map.of("deleted", true);
    }

    /** GET /api/members/me/consultations: 로그인한 회원의 1:1 문의(상담) 목록을 돌려준다. */
    @GetMapping("/api/members/me/consultations")
    public List<Map<String, Object>> mine(HttpServletRequest req) {
        return inquiries.mine(LoginSession.requireMemberId(req));
    }

    /** POST /api/members/me/consultations: 회원이 1:1 문의를 남기고 새 상담 ID를 돌려준다. */
    @PostMapping("/api/members/me/consultations")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> askOneToOne(@RequestBody OneToOne o, HttpServletRequest req) {
        return Map.of("consultationId", inquiries.askOneToOne(LoginSession.requireMemberId(req), o.orderId(), o.title(), o.content()));
    }

    // ───────── 관리자 ─────────

    /** GET /api/admin/inquiries: 관리자 상품 문의 목록을 돌려주고 조회 기록을 남긴다(상담 보기 권한). */
    @GetMapping("/api/admin/inquiries")
    @AdminApi(menu = Menu.INQUIRY, task = Task.VIEW)
    public Map<String, Object> adminInquiries(@RequestParam(required = false) String view, @RequestParam(defaultValue = "1") int page) {
        var m = inquiries.adminInquiries(view, page);
        AdminWork.now().lookup("상품 문의 목록" + (view == null || view.isBlank() ? "" : " " + view), ((List<?>) m.get("rows")).size());
        return m;
    }

    /** POST /api/admin/inquiries/{inquiryId}/answer: 관리자가 상품 문의에 답하고 작업 대상 회원을 기록한다(상담 고치기 권한). */
    @PostMapping("/api/admin/inquiries/{inquiryId}/answer")
    @AdminApi(menu = Menu.INQUIRY, task = Task.EDIT)
    public Map<String, Object> answerInquiry(@PathVariable long inquiryId, @RequestBody AnswerText a) {
        AdminWork.now().subject("MEMBER", inquiries.answerInquiry(inquiryId, a.answer(), AdminWork.now().admin().adminId()));
        return Map.of("inquiryId", inquiryId);
    }

    /** GET /api/admin/consultations: 관리자 상담 목록을 상태·방법·회원·주문으로 걸러 돌려주고 조회 조건을 기록한다(상담 보기 권한). */
    @GetMapping("/api/admin/consultations")
    @AdminApi(menu = Menu.INQUIRY, task = Task.VIEW)
    public Map<String, Object> adminConsultations(@RequestParam(required = false) String status, @RequestParam(required = false) String method,
                                                  @RequestParam(required = false) Long memberId, @RequestParam(required = false) Long orderId,
                                                  @RequestParam(defaultValue = "1") int page) {
        var m = inquiries.adminConsultations(status, method, memberId, orderId, page);
        StringBuilder cond = new StringBuilder("상담 목록");
        if (status != null && !status.isBlank()) cond.append(" ").append(status);
        if (method != null && !method.isBlank()) cond.append(" ").append(method);
        if (memberId != null) cond.append(" 회원 ").append(memberId);
        if (orderId != null) cond.append(" 주문 ").append(orderId);
        AdminWork.now().lookup(cond.toString(), ((List<?>) m.get("rows")).size());
        return m;
    }

    /** POST /api/admin/consultations: 관리자가 상담 기록을 새로 남긴다(상담 고치기 권한). */
    @PostMapping("/api/admin/consultations")
    @AdminApi(menu = Menu.INQUIRY, task = Task.EDIT)
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> record(@RequestBody Consult c) {
        long id = inquiries.record(c, AdminWork.now().admin().adminId());
        if (c.memberId() != null) AdminWork.now().subject("MEMBER", c.memberId());
        return Map.of("consultationId", id);
    }

    /** POST /api/admin/consultations/{consultationId}/answer: 관리자가 상담에 답한다(상담 고치기 권한). */
    @PostMapping("/api/admin/consultations/{consultationId}/answer")
    @AdminApi(menu = Menu.INQUIRY, task = Task.EDIT)
    public Map<String, Object> answer(@PathVariable long consultationId, @RequestBody Answer a) {
        Long member = inquiries.answerConsultation(consultationId, a, AdminWork.now().admin().adminId());
        if (member != null) AdminWork.now().subject("MEMBER", member);
        return Map.of("consultationId", consultationId);
    }
}
