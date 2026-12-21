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

    public record IssueRequest(String loginId, String name, List<Long> roleIds) {
    }

    public record RolesRequest(List<Long> roleIds, String reason) {
    }

    public record ReasonRequest(String reason) {
    }

    public record PermissionRequest(List<Long> permissionIds, String reason) {
    }

    public record UsedRequest(boolean used) {
    }

    public record ArchiveRequest(String orderNumber, String reason) {
    }

    // ───────── 계정(전체 관리만) ─────────

    @GetMapping("/accounts")
    @AdminApi(menu = Menu.ADMIN, task = Task.VIEW, fullOnly = true)
    public List<Map<String, Object>> accounts() {
        var list = accounts.list();
        AdminWork.now().lookup("관리자 전체", list.size());
        return list;
    }

    @PostMapping("/accounts")
    @AdminApi(menu = Menu.ADMIN, task = Task.EDIT, fullOnly = true)
    public AdminAccountService.Issued issue(@RequestBody IssueRequest r) {
        return accounts.issue(r.loginId(), r.name(), r.roleIds(), AdminWork.now().admin());
    }

    @PutMapping("/accounts/{id}/roles")
    @AdminApi(menu = Menu.ADMIN, task = Task.EDIT, fullOnly = true)
    public Map<String, Object> changeRoles(@PathVariable long id, @RequestBody RolesRequest r) {
        return Map.of("changed", accounts.changeRoles(id, r.roleIds(), r.reason(), AdminWork.now().admin()));
    }

    @PostMapping("/accounts/{id}/suspend")
    @AdminApi(menu = Menu.ADMIN, task = Task.EDIT, fullOnly = true)
    public Map<String, Object> suspend(@PathVariable long id, @RequestBody ReasonRequest r) {
        accounts.suspend(id, r.reason(), AdminWork.now().admin());
        return Map.of("suspended", true);
    }

    @PostMapping("/accounts/{id}/reactivate")
    @AdminApi(menu = Menu.ADMIN, task = Task.EDIT, fullOnly = true)
    public Map<String, Object> reactivate(@PathVariable long id, @RequestBody ReasonRequest r) {
        accounts.reactivate(id, r.reason(), AdminWork.now().admin());
        return Map.of("reactivated", true);
    }

    @PostMapping("/accounts/{id}/reset-password")
    @AdminApi(menu = Menu.ADMIN, task = Task.EDIT, fullOnly = true)
    public AdminAccountService.Issued resetPassword(@PathVariable long id) {
        return accounts.resetPassword(id, AdminWork.now().subject("ADMIN", id).admin());
    }

    @PostMapping("/accounts/{id}/reset-two-factor")
    @AdminApi(menu = Menu.ADMIN, task = Task.EDIT, fullOnly = true)
    public Map<String, Object> resetTwoFactor(@PathVariable long id) {
        accounts.resetTwoFactor(id, AdminWork.now().subject("ADMIN", id).admin());
        return Map.of("reset", true);
    }

    // ───────── 역할과 권한(보기는 권한 있으면, 바꾸기는 전체 관리만) ─────────

    @GetMapping("/roles")
    @AdminApi(menu = Menu.ADMIN, task = Task.VIEW)
    public Map<String, Object> roles() {
        return roles.all();
    }

    @PutMapping("/roles/{id}/permissions")
    @AdminApi(menu = Menu.ADMIN, task = Task.EDIT, fullOnly = true)
    public Map<String, Object> savePermissions(@PathVariable long id, @RequestBody PermissionRequest r) {
        return Map.of("changed", roles.savePermissions(id, r.permissionIds(), r.reason(), AdminWork.now().admin()));
    }

    @PutMapping("/roles/{id}/used")
    @AdminApi(menu = Menu.ADMIN, task = Task.EDIT, fullOnly = true)
    public Map<String, Object> setUsed(@PathVariable long id, @RequestBody UsedRequest r) {
        roles.setUsed(id, r.used(), AdminWork.now().admin());
        return Map.of("used", r.used());
    }

    // ───────── 기록 조회 ─────────

    @GetMapping("/permission-history")
    @AdminApi(menu = Menu.ADMIN, task = Task.VIEW)
    public Map<String, Object> permissionHistory(@RequestParam LocalDate from, @RequestParam LocalDate to,
                                                 @RequestParam(required = false) String targetLoginId, @RequestParam(defaultValue = "1") int page) {
        return found(records.permissionHistory(from, to, targetLoginId, page), "types", codes.names("PERM_CHANGE_TYPE"));
    }

    @GetMapping("/access-logs")
    @AdminApi(menu = Menu.ADMIN, task = Task.VIEW)
    public Map<String, Object> accessLogs(@RequestParam LocalDate from, @RequestParam LocalDate to, @RequestParam(required = false) String task,
                                          @RequestParam(required = false) String adminLoginId, @RequestParam(required = false) String subjectType,
                                          @RequestParam(required = false) Long subjectId, @RequestParam(defaultValue = "false") boolean deniedOnly,
                                          @RequestParam(defaultValue = "1") int page) {
        return found(records.accessLogs(from, to, task, adminLoginId, subjectType, subjectId, deniedOnly, page),
                "tasks", codes.names("ADMIN_TASK"), "menus", codes.names("ADMIN_MENU"), "subjectTypes", codes.names("DATA_SUBJECT_TYPE"));
    }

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

    @PostMapping("/archived-orders/open")
    @AdminApi(menu = Menu.ORDER, task = Task.VIEW, fullOnly = true)
    public Map<String, Object> openArchive(@RequestBody ArchiveRequest r) {
        String reason = ArchiveViewService.reason(r.reason());
        Map<String, Object> o = archives.open(r.orderNumber());
        AdminWork.now().subject("ARCHIVE", ((Number) o.get("orderId")).longValue()).reason(reason);
        return o;
    }
}
