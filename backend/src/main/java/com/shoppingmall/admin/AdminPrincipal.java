package com.shoppingmall.admin;

import java.util.Set;

/** 지금 요청한 관리자. permissions는 "ORDER:VIEW" 모양 */
public record AdminPrincipal(long adminId, String loginId, String name, long roleId, String roleCode, String roleName,
                             boolean passwordChangeRequired, Set<String> permissions) {

    public static final String FULL = "FULL";

    public boolean full() {
        return FULL.equals(roleCode);
    }

    public boolean can(Menu menu, Task task) {
        return full() || permissions.contains(menu + ":" + task);   // FULL은 모든 권한(조건 255)
    }
}
