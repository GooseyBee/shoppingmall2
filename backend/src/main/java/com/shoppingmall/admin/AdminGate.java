package com.shoppingmall.admin;

import java.util.function.Supplier;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.shoppingmall.admin.service.AdminAuthService;
import com.shoppingmall.common.web.ApiException;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;

/**
 * 모든 관리자 API가 지나가는 문: 로그인 확인 → 권한 확인 → 일 → 접속기록 1줄.
 * 한 트랜잭션이라 기록을 남기지 못하면 일도 되돌아간다(D274). 권한이 없어 거절한 요청도 1줄 남긴다(D284).
 */
@Slf4j
@Component
public class AdminGate {

    private final AdminAuthService auth;
    private final AccessLog log_;
    private final TransactionTemplate tx;

    /** 로그인 확인(AdminAuthService), 접속기록(AccessLog), 트랜잭션 도구를 받는다 */
    public AdminGate(AdminAuthService auth, AccessLog accessLog, PlatformTransactionManager tm) {
        this.auth = auth;
        this.log_ = accessLog;
        this.tx = new TransactionTemplate(tm);
    }

    /** @AdminApi 어노테이션에 적힌 메뉴·작업·전체 관리 전용 여부로 아래 run을 부른다 */
    public Object run(AdminApi api, HttpServletRequest req, Supplier<Object> work) {
        return run(api.menu(), api.task(), api.fullOnly(), req, work);
    }

    /** 어노테이션 없이 부를 때(AI 관리자 도우미의 도구 하나 = 이 문 한 번, 에이전트 구현 플랜 4단계 ◆) */
    public Object run(Menu menu, Task task, boolean fullOnly, HttpServletRequest req, Supplier<Object> work) {
        boolean[] denied = {false};
        Object out = tx.execute(st -> {
            AdminPrincipal a = auth.require(req);   // 요청마다 DB에서 읽어 권한 변경·중지가 바로 적용됨(고시 제5조 2항)
            if (fullOnly ? !a.full() : !a.can(menu, task)) {
                log.warn("관리자 권한 없음: {} {} {}", a.loginId(), menu, task);
                log_.denied(a, req.getRemoteAddr(), menu, task);
                return denied[0] = true;   // 여기서 예외를 던지면 거절 기록도 되돌아가므로 끝난 뒤에 던짐
            }
            AdminWork w = AdminWork.start(a);
            try {
                if (task == Task.DOWNLOAD) {
                    // ★4(2026-12-23 사용자 "ㅇ", 고시 제8조 2항): 개인정보를 내려받을 때 사유를 받아 접속기록(view_reason)에 남김
                    String why = req.getParameter("reason") == null ? null : req.getParameter("reason").trim();
                    if (why == null || why.isEmpty()) throw ApiException.badRequest("DOWNLOAD_REASON_REQUIRED", "내려받는 사유를 적어 주세요");
                    w.reason(why);
                }
                Object result = work.get();
                log_.work(w, req.getRemoteAddr(), menu, task);
                return result;
            } finally {
                AdminWork.end();
            }
        });
        if (denied[0]) throw new ApiException(HttpStatus.FORBIDDEN, "NO_PERMISSION", "이 일을 할 권한이 없습니다");
        return out;
    }
}
