package com.shoppingmall.admin;

/** 관리자 작업(코드 그룹 ADMIN_TASK). 권한에는 앞의 4개만 쓰고(조건 256) 나머지는 접속기록에만 쓴다 */
public enum Task {
    VIEW, EDIT, DELETE, DOWNLOAD, LOGIN, LOGIN_FAIL, LOGOUT
}
