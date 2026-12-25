package com.shoppingmall.member.web;

import java.time.LocalDateTime;
import java.util.*;

import org.springframework.web.bind.annotation.*;

import com.shoppingmall.admin.AdminApi;
import com.shoppingmall.admin.AdminWork;
import com.shoppingmall.admin.Menu;
import com.shoppingmall.admin.Task;
import com.shoppingmall.member.service.GradeService;
import com.shoppingmall.member.service.GradeService.GradeEdit;

import lombok.RequiredArgsConstructor;

/** 회원 등급 기준(5-25 ◆, CUS-06): 보기·추가·고치기, 지금 산정, 회원 한 명 산정 결과 */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class GradeController {

    private final GradeService grades;

    /** GET /api/admin/member-grades: 등급 목록(등급마다 회원 수). 건수를 접속기록에 남긴다 */
    @GetMapping("/member-grades")
    @AdminApi(menu = Menu.MEMBER, task = Task.VIEW)
    public List<Map<String, Object>> list() {
        var l = grades.list();
        AdminWork.now().lookup("회원 등급 기준", l.size());
        return l;
    }

    /** POST /api/admin/member-grades: 등급 추가. 새 등급 번호를 돌려준다 */
    @PostMapping("/member-grades")
    @AdminApi(menu = Menu.MEMBER, task = Task.EDIT)
    public Map<String, Object> add(@RequestBody GradeEdit e) {
        return Map.of("gradeId", grades.save(null, e, AdminWork.now().admin().adminId()));
    }

    /** PUT /api/admin/member-grades/{id}: 등급 고치기 */
    @PutMapping("/member-grades/{id}")
    @AdminApi(menu = Menu.MEMBER, task = Task.EDIT)
    public Map<String, Object> edit(@PathVariable long id, @RequestBody GradeEdit e) {
        return Map.of("gradeId", grades.save(id, e, AdminWork.now().admin().adminId()));
    }

    /** 다음 정기 산정을 기다리지 않고 지금 산정(기준을 바꾼 뒤 등) */
    @PostMapping("/member-grades/calculate")
    @AdminApi(menu = Menu.MEMBER, task = Task.EDIT)
    public Map<String, Object> calculate() {
        return grades.calculate(LocalDateTime.now().withNano(0));
    }

    /** GET /api/admin/members/{id}/grade-check: 회원 한 명의 지금 기준 등급 산정 결과. 접속기록에 정보주체 MEMBER를 남긴다 */
    @GetMapping("/members/{id}/grade-check")
    @AdminApi(menu = Menu.MEMBER, task = Task.VIEW)
    public Map<String, Object> check(@PathVariable long id) {
        AdminWork.now().subject("MEMBER", id);
        return grades.check(id, LocalDateTime.now().withNano(0));
    }
}
