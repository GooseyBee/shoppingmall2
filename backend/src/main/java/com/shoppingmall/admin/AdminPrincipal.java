package com.shoppingmall.admin;

import java.util.Set;

/** 지금 요청한 관리자. 권한은 맡은 역할의 권한을 모두 합친 것(D316). full은 맡은 역할 중 하나라도 FULL, roleName은 "상담, 출고", permissions는 "ORDER:VIEW" 모양 */
public record AdminPrincipal(long adminId, String loginId, String name, boolean full, String roleName,
                             boolean passwordChangeRequired, Set<String> permissions) {

    public static final String FULL = "FULL";

    /** 이 메뉴에서 이 작업을 할 권한이 있으면 true(FULL이면 늘 true) */
    public boolean can(Menu menu, Task task) {
        return full || permissions.contains(menu + ":" + task);   // FULL은 모든 권한(조건 255)
    }
}
