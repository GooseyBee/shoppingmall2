package com.shoppingmall.admin.web;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.*;

import com.shoppingmall.admin.AdminApi;
import com.shoppingmall.admin.AdminWork;
import com.shoppingmall.admin.Menu;
import com.shoppingmall.admin.Task;
import com.shoppingmall.admin.service.*;
import com.shoppingmall.admin.service.AdminRecordService.Found;
import com.shoppingmall.common.code.CodeService;

import lombok.RequiredArgsConstructor;

/** 관리자 메뉴(화면 2~5): 계정, 역할·권한, 권한변경이력, 접속기록, 분리보관 열기 */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminController {

    private final AdminAccountService accounts;
    private final AdminRoleService roles;
    private final AdminRecordService records;
    private final ArchiveViewService archives;
    private final CodeService codes;

    /** 계정 발급 요청: 아이디, 이름, 맡길 역할 번호들 */
    public record IssueRequest(String loginId, String name, List<Long> roleIds) {
    }

    /** 역할 바꾸기 요청: 맡을 역할 번호 전체와 바꾼 이유 */
    public record RolesRequest(List<Long> roleIds, String reason) {
    }

    /** 이유 한 가지만 받는 요청(중지·다시 사용) */
    public record ReasonRequest(String reason) {
    }

    /** 역할 권한 저장 요청: 켤 권한 번호 전체와 바꾼 이유 */
    public record PermissionRequest(List<Long> permissionIds, String reason) {
    }

    /** 역할 켜기·끄기 요청 */
    public record UsedRequest(boolean used) {
    }

    /** 분리보관 주문 열기 요청: 주문번호와 열람 사유 */
    public record ArchiveRequest(String orderNumber, String reason) {
    }

    // ───────── 계정(전체 관리만) ─────────

    /** 관리자 계정 전체 목록(GET /api/admin/accounts). 몇 명을 봤는지 접속기록에 남긴다 */
    @GetMapping("/accounts")
    @AdminApi(menu = Menu.ADMIN, task = Task.VIEW, fullOnly = true)
    public List<Map<String, Object>> accounts() {
        var list = accounts.list();
        AdminWork.now().lookup("관리자 전체", list.size());
        return list;
    }

    /** 새 관리자 계정을 발급하고 임시 비밀번호를 돌려준다(POST /api/admin/accounts) */
    @PostMapping("/accounts")
    @AdminApi(menu = Menu.ADMIN, task = Task.EDIT, fullOnly = true)
    public AdminAccountService.Issued issue(@RequestBody IssueRequest r) {
        return accounts.issue(r.loginId(), r.name(), r.roleIds(), AdminWork.now().admin());
    }

    /** 관리자의 역할을 바꾸고, 바뀐 개수를 돌려준다 */
    @PutMapping("/accounts/{id}/roles")
    @AdminApi(menu = Menu.ADMIN, task = Task.EDIT, fullOnly = true)
    public Map<String, Object> changeRoles(@PathVariable long id, @RequestBody RolesRequest r) {
        return Map.of("changed", accounts.changeRoles(id, r.roleIds(), r.reason(), AdminWork.now().admin()));
    }

    /** 관리자 계정을 사용 중지한다 */
    @PostMapping("/accounts/{id}/suspend")
    @AdminApi(menu = Menu.ADMIN, task = Task.EDIT, fullOnly = true)
    public Map<String, Object> suspend(@PathVariable long id, @RequestBody ReasonRequest r) {
        accounts.suspend(id, r.reason(), AdminWork.now().admin());
        return Map.of("suspended", true);
    }

    /** 중지된 관리자 계정을 다시 사용으로 바꾼다 */
    @PostMapping("/accounts/{id}/reactivate")
    @AdminApi(menu = Menu.ADMIN, task = Task.EDIT, fullOnly = true)
    public Map<String, Object> reactivate(@PathVariable long id, @RequestBody ReasonRequest r) {
        accounts.reactivate(id, r.reason(), AdminWork.now().admin());
        return Map.of("reactivated", true);
    }

    /** 관리자 비밀번호를 임시 비밀번호로 초기화하고 돌려준다. 대상 관리자를 접속기록에 남긴다 */
    @PostMapping("/accounts/{id}/reset-password")
    @AdminApi(menu = Menu.ADMIN, task = Task.EDIT, fullOnly = true)
    public AdminAccountService.Issued resetPassword(@PathVariable long id) {
        return accounts.resetPassword(id, AdminWork.now().subject("ADMIN", id).admin());
    }

    /** 관리자의 2단계 인증 등록을 지운다(다음 로그인 때 다시 등록). 대상 관리자를 접속기록에 남긴다 */
    @PostMapping("/accounts/{id}/reset-two-factor")
    @AdminApi(menu = Menu.ADMIN, task = Task.EDIT, fullOnly = true)
    public Map<String, Object> resetTwoFactor(@PathVariable long id) {
        accounts.resetTwoFactor(id, AdminWork.now().subject("ADMIN", id).admin());
        return Map.of("reset", true);
    }

    // ───────── 역할과 권한(보기는 권한 있으면, 바꾸기는 전체 관리만) ─────────

    /** 역할 목록과 역할마다 켜진 권한을 돌려준다 */
    @GetMapping("/roles")
    @AdminApi(menu = Menu.ADMIN, task = Task.VIEW)
    public Map<String, Object> roles() {
        return roles.all();
    }

    /** 역할의 권한을 저장하고, 바뀐 개수를 돌려준다 */
    @PutMapping("/roles/{id}/permissions")
    @AdminApi(menu = Menu.ADMIN, task = Task.EDIT, fullOnly = true)
    public Map<String, Object> savePermissions(@PathVariable long id, @RequestBody PermissionRequest r) {
        return Map.of("changed", roles.savePermissions(id, r.permissionIds(), r.reason(), AdminWork.now().admin()));
    }

    /** 역할을 켜거나 끈다 */
    @PutMapping("/roles/{id}/used")
    @AdminApi(menu = Menu.ADMIN, task = Task.EDIT, fullOnly = true)
    public Map<String, Object> setUsed(@PathVariable long id, @RequestBody UsedRequest r) {
        roles.setUsed(id, r.used(), AdminWork.now().admin());
        return Map.of("used", r.used());
    }

    // ───────── 기록 조회 ─────────

    /** 기간·대상 아이디로 권한변경이력을 찾아 한 쪽씩 돌려준다. 변경 종류 이름표도 함께 준다 */
    @GetMapping("/permission-history")
    @AdminApi(menu = Menu.ADMIN, task = Task.VIEW)
    public Map<String, Object> permissionHistory(@RequestParam LocalDate from, @RequestParam LocalDate to,
                                                 @RequestParam(required = false) String targetLoginId, @RequestParam(defaultValue = "1") int page) {
        return found(records.permissionHistory(from, to, targetLoginId, page), "types", codes.names("PERM_CHANGE_TYPE"));
    }

    /** 기간·업무·관리자·대상 등으로 관리자 접속기록을 찾아 한 쪽씩 돌려준다. 업무·메뉴·대상 종류 이름표도 함께 준다 */
    @GetMapping("/access-logs")
    @AdminApi(menu = Menu.ADMIN, task = Task.VIEW)
    public Map<String, Object> accessLogs(@RequestParam LocalDate from, @RequestParam LocalDate to, @RequestParam(required = false) String task,
                                          @RequestParam(required = false) String adminLoginId, @RequestParam(required = false) String subjectType,
                                          @RequestParam(required = false) Long subjectId, @RequestParam(defaultValue = "false") boolean deniedOnly,
                                          @RequestParam(defaultValue = "1") int page) {
        return found(records.accessLogs(from, to, task, adminLoginId, subjectType, subjectId, deniedOnly, page),
                "tasks", codes.names("ADMIN_TASK"), "menus", codes.names("ADMIN_MENU"), "subjectTypes", codes.names("DATA_SUBJECT_TYPE"));
    }

    /** 찾은 결과(Found)를 화면에 줄 모양(전체 수·쪽·쪽 크기·줄 목록 + 이름표들)으로 바꾸고, 조회 조건과 건수를 접속기록에 남긴다 */
    private static Map<String, Object> found(Found f, Object... names) {
        AdminWork.now().lookup(f.condition(), f.rows().size());
        var m = new java.util.LinkedHashMap<String, Object>();
        m.put("total", f.total());
        m.put("page", f.page());
        m.put("pageSize", AdminRecordService.PAGE_SIZE);
        m.put("rows", f.rows());
        for (int i = 0; i < names.length; i += 2) m.put((String) names[i], names[i + 1]);
        return m;
    }

    // ───────── 분리보관 열기(5-7 ★3 전체 관리만, 열람사유 필수) ─────────

    /** 분리보관된 주문을 연다. 열람 사유가 꼭 있어야 하고, 연 주문과 사유를 접속기록에 남긴다 */
    @PostMapping("/archived-orders/open")
    @AdminApi(menu = Menu.ORDER, task = Task.VIEW, fullOnly = true)
    public Map<String, Object> openArchive(@RequestBody ArchiveRequest r) {
        String reason = ArchiveViewService.reason(r.reason());
        Map<String, Object> o = archives.open(r.orderNumber());
        AdminWork.now().subject("ARCHIVE", ((Number) o.get("orderId")).longValue()).reason(reason);
        return o;
    }
}
