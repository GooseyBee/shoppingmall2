package com.shoppingmall.admin;

import java.lang.annotation.*;

/**
 * 관리자 API 하나에 필요한 권한(메뉴 × 작업, D277). 붙이면 AdminGate가 로그인·권한을 검사하고 접속기록을 남긴다.
 * /api/admin 아래에서 이것을 안 붙인 API는 열리지 않는다(AdminWebConfig).
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface AdminApi {

    /** 필요한 메뉴 */
    Menu menu();

    /** 필요한 작업(VIEW·EDIT·DELETE·DOWNLOAD) */
    Task task();

    /** 전체 관리(FULL) 역할만 */
    boolean fullOnly() default false;
}
