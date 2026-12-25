package com.shoppingmall.faq;

import java.util.*;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import com.shoppingmall.admin.AdminApi;
import com.shoppingmall.admin.AdminWork;
import com.shoppingmall.admin.Menu;
import com.shoppingmall.admin.Task;
import com.shoppingmall.faq.FaqService.*;
import com.shoppingmall.search.FaqSearchService;

import lombok.RequiredArgsConstructor;

/** FAQ(◆ 2026-12-24): 손님 보기, 관리자(상담 메뉴 INQUIRY) 쓰기·고치기·숨기기 */
@RestController
@RequiredArgsConstructor
public class FaqController {

    private final FaqService faqs;
    private final FaqSearchService search;

    /** GET /api/faqs: 손님에게 보이는 FAQ 목록(category로 거를 수 있음)과 분류 목록 */
    @GetMapping("/api/faqs")
    public Map<String, Object> shown(@RequestParam(required = false) String category) {
        return Map.of("categories", FaqService.CATEGORIES, "faqs", faqs.shown(category));
    }

    /** 뜻이 비슷한 FAQ 3개(임베딩이 꺼져 있으면 낱말 검색). mode = VECTOR / KEYWORD */
    @GetMapping("/api/faqs/search")
    public FaqSearchService.Result find(@RequestParam(required = false) String q) {
        return search.search(q, 3);
    }

    /** GET /api/admin/faqs: 관리자 FAQ 전체 목록(숨긴 것 포함)과 분류·정책 값. 접속기록에 남김 */
    @GetMapping("/api/admin/faqs")
    @AdminApi(menu = Menu.INQUIRY, task = Task.VIEW)
    public Map<String, Object> all() {
        var l = faqs.all();
        AdminWork.now().lookup("FAQ 목록", l.size());
        return Map.of("categories", FaqService.CATEGORIES, "slots", faqs.policyValues(), "faqs", l);
    }

    /** POST /api/admin/faqs: FAQ 새로 쓰기. 새 FAQ 번호를 돌려줌 */
    @PostMapping("/api/admin/faqs")
    @AdminApi(menu = Menu.INQUIRY, task = Task.EDIT)
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> create(@RequestBody Edit e) {
        return Map.of("faqId", faqs.create(e, AdminWork.now().admin().adminId()));
    }

    /** PUT /api/admin/faqs/{faqId}: FAQ 고치기 */
    @PutMapping("/api/admin/faqs/{faqId}")
    @AdminApi(menu = Menu.INQUIRY, task = Task.EDIT)
    public Map<String, Object> update(@PathVariable long faqId, @RequestBody Edit e) {
        faqs.update(faqId, e, AdminWork.now().admin().adminId());
        return Map.of("faqId", faqId);
    }
}
