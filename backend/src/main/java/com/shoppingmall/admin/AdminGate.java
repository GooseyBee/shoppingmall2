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
 * 한 트랜잭션이라 기록을 남기지 못하면 일도 되돌아간다(D274).
 */
@Slf4j
@Component
public class AdminGate {

    private final AdminAuthService auth;
    private final AccessLog log_;
    private final TransactionTemplate tx;

    public AdminGate(AdminAuthService auth, AccessLog accessLog, PlatformTransactionManager tm) {
        this.auth = auth;
        this.log_ = accessLog;
        this.tx = new TransactionTemplate(tm);
    }

    public Object run(AdminApi api, HttpServletRequest req, Supplier<Object> work) {
        return tx.execute(st -> {
            AdminPrincipal a = auth.require(req);   // 요청마다 DB에서 읽어 권한 변경·중지가 바로 적용됨(고시 제5조 2항)
            if (api.fullOnly() ? !a.full() : !a.can(api.menu(), api.task())) {
                log.warn("관리자 권한 없음: {} {} {}", a.loginId(), api.menu(), api.task());
                throw new ApiException(HttpStatus.FORBIDDEN, "NO_PERMISSION", "이 일을 할 권한이 없습니다");
            }
            AdminWork w = AdminWork.start(a);
            try {
                Object result = work.get();
                log_.work(w, req.getRemoteAddr(), api.menu(), api.task());
                return result;
            } finally {
                AdminWork.end();
            }
        });
    }
}
