package com.shoppingmall.common;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Savepoint;
import java.util.Collection;
import java.util.function.Predicate;

import javax.sql.DataSource;

import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import lombok.extern.slf4j.Slf4j;

/**
 * 저절로 도는 일을 한 건씩 따로 처리(6단계 3, 2026-12-23 ◆). 그전에는 여러 건을 한 트랜잭션으로 묶어서, 한 건이 오류를 내면
 * 모두 되돌아가고 1분마다 같은 데서 또 멈췄음(예: 입금 기한 지난 주문이 하나라도 막히면 모든 주문의 잡아 둔 재고가 안 풀림).
 * 실패한 건은 로그를 남기고 다음 건을 계속함. 각 건의 처리는 스스로 주문을 잠그고 상태를 다시 확인해야 함(고른 뒤 바뀌었을 수 있음).
 * - 평소(일정으로 돌 때, 트랜잭션 밖): 한 건마다 새 트랜잭션
 * - 이미 트랜잭션 안(시험이 한 트랜잭션으로 부를 때): 한 건마다 DB 저장점. 이 JPA 설정은 스프링의 NESTED 저장점을 못 써서 연결에서 직접 만듦
 */
@Slf4j
@Component
public class JobSteps {

    private final TransactionTemplate tx;
    private final DataSource dataSource;

    /** 트랜잭션 관리자와 DB 연결을 받아, 한 건마다 쓸 트랜잭션 도구를 만든다 */
    public JobSteps(PlatformTransactionManager tm, DataSource dataSource) {
        this.tx = new TransactionTemplate(tm);
        this.dataSource = dataSource;
    }

    /** 처리해서 참을 돌려준 건 수 */
    public <T> int each(String job, Collection<T> items, Predicate<T> step) {
        int n = 0;
        for (T item : items) {
            try {
                if (TransactionSynchronizationManager.isActualTransactionActive() ? inSavepoint(item, step) : Boolean.TRUE.equals(tx.execute(s -> step.test(item)))) n++;
            } catch (RuntimeException e) {
                log.error("{}: {} 처리 실패, 이 건만 건너뛰고 다음 건을 계속함", job, item, e);
            }
        }
        return n;
    }

    /** 이미 있는 트랜잭션 안에서 한 건을 DB 저장점으로 감싸 처리한다. 실패하면 그 건만 저장점까지 되돌리고 오류를 다시 던진다 */
    private <T> boolean inSavepoint(T item, Predicate<T> step) {
        Connection con = DataSourceUtils.getConnection(dataSource);   // 지금 트랜잭션의 연결
        Savepoint sp;
        try {
            sp = con.setSavepoint();
        } catch (SQLException e) {
            throw new IllegalStateException("저장점을 만들지 못했습니다", e);
        }
        try {
            boolean done = step.test(item);
            con.releaseSavepoint(sp);
            return done;
        } catch (RuntimeException e) {
            try {
                con.rollback(sp);
            } catch (SQLException r) {
                e.addSuppressed(r);
            }
            throw e;
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }
}
