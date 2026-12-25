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

    /** AdminWork.start로만 만든다 */
    private AdminWork(AdminPrincipal admin) {
        this.admin = admin;
    }

    /** 요청 하나를 시작할 때 AdminGate가 부른다. 새 AdminWork를 지금 스레드에 걸어 둔다 */
    static AdminWork start(AdminPrincipal admin) {
        AdminWork w = new AdminWork(admin);
        NOW.set(w);
        return w;
    }

    /** 요청이 끝나면 AdminGate가 부른다. 지금 스레드에 걸어 둔 AdminWork를 뗀다 */
    static void end() {
        NOW.remove();
    }

    /** 지금 요청의 AdminWork를 꺼낸다. @AdminApi 밖에서 부르면 오류 */
    public static AdminWork now() {
        AdminWork w = NOW.get();
        if (w == null) throw new IllegalStateException("@AdminApi가 붙은 API 안에서만 쓸 수 있습니다");
        return w;
    }

    /** 지금 요청을 한 관리자 */
    public AdminPrincipal admin() {
        return admin;
    }

    /** type: MEMBER, ORDER, ARCHIVE(코드 그룹 DATA_SUBJECT_TYPE) */
    public AdminWork subject(String type, long id) {
        subjectType = type;
        subjectId = id;
        return this;
    }

    /** 여러 사람의 정보를 봤을 때: 조회조건 글과 건수를 적는다 */
    public AdminWork lookup(String condition, int quantity) {
        this.condition = condition;
        this.quantity = quantity;
        return this;
    }

    /** 목록 API가 적은 조회조건(내려받기가 같은 조건을 다시 쓸 때) */
    public String condition() {
        return condition;
    }

    /** 열람 사유를 적는다(분리보관 열기·내려받기) */
    public AdminWork reason(String reason) {
        this.reason = reason;
        return this;
    }
}
