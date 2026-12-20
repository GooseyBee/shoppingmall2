package com.shoppingmall.admin;

/**
 * 관리자 요청 1건. 접속기록에 남길 내용을 API가 여기에 적으면 AdminGate가 1줄로 남긴다(D274·D278).
 * 한 사람의 정보를 다뤘으면 subject, 여러 사람이면 lookup(조회조건과 수), 분리보관이면 reason도.
 */
public final class AdminWork {

    private static final ThreadLocal<AdminWork> NOW = new ThreadLocal<>();

    private final AdminPrincipal admin;
    String subjectType, condition, reason;
    Long subjectId;
    Integer quantity;

    private AdminWork(AdminPrincipal admin) {
        this.admin = admin;
    }

    static AdminWork start(AdminPrincipal admin) {
        AdminWork w = new AdminWork(admin);
        NOW.set(w);
        return w;
    }

    static void end() {
        NOW.remove();
    }

    public static AdminWork now() {
        AdminWork w = NOW.get();
        if (w == null) throw new IllegalStateException("@AdminApi가 붙은 API 안에서만 쓸 수 있습니다");
        return w;
    }

    public AdminPrincipal admin() {
        return admin;
    }

    /** type: MEMBER, ORDER, ARCHIVE(코드 그룹 DATA_SUBJECT_TYPE) */
    public AdminWork subject(String type, long id) {
        subjectType = type;
        subjectId = id;
        return this;
    }

    public AdminWork lookup(String condition, int quantity) {
        this.condition = condition;
        this.quantity = quantity;
        return this;
    }

    /** 목록 API가 적은 조회조건(내려받기가 같은 조건을 다시 쓸 때) */
    public String condition() {
        return condition;
    }

    public AdminWork reason(String reason) {
        this.reason = reason;
        return this;
    }
}
