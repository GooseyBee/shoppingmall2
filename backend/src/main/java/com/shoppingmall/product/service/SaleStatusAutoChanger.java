package com.shoppingmall.product.service;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 판매 상태 자동 전환(product 무결성 '자동 전환', D61).
 * - 판매시작일시가 되면 READY → ON_SALE
 * - 판매종료일시가 되면 ON_SALE·PAUSE → END
 * - 바꿀 때마다 판매상태이력(sale_status_history)에 작업자 없이 1줄
 * 1분마다 돈다. 작업이 돌기 전 사이에도 화면·구매는 시각으로 판단한다(ProductQueryService, D65).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SaleStatusAutoChanger {

    private final JdbcTemplate jdbc;

    /** 상태를 바꿀 상품 하나(상품 ID, 바꾸기 전 판매상태). */
    private record Target(long productId, String from) {
    }

    /** 1분마다 도는 작업. 시작일시가 된 READY 상품은 ON_SALE로, 종료일시가 된 ON_SALE·PAUSE 상품은 END로 바꾸고 바꾼 건수를 돌려준다. */
    @Scheduled(fixedDelay = 60_000, initialDelay = 10_000)
    @Transactional
    public int run() {
        int n = change("SELECT product_id, sale_status_code FROM product "
                + "WHERE sale_status_code = 'READY' AND sale_start_at IS NOT NULL AND sale_start_at <= NOW() FOR UPDATE", "ON_SALE");
        // 시작과 종료가 둘 다 지난 상품은 위에서 판매중이 된 뒤 여기서 판매종료가 된다(이력 2줄)
        n += change("SELECT product_id, sale_status_code FROM product "
                + "WHERE sale_status_code IN ('ON_SALE','PAUSE') AND sale_end_at IS NOT NULL AND sale_end_at <= NOW() FOR UPDATE", "END");
        if (n > 0) log.info("판매 상태 자동 전환 {}건", n);
        return n;
    }

    /** select로 고른 상품들의 판매상태를 to로 바꾸고 판매상태이력에 1줄씩 남긴다. 바꾼 건수를 돌려준다. */
    private int change(String select, String to) {
        List<Target> targets = jdbc.query(select, (rs, i) -> new Target(rs.getLong(1), rs.getString(2)));
        for (Target t : targets) {
            jdbc.update("UPDATE product SET sale_status_code = ?, updated_at = NOW(), updated_by = NULL WHERE product_id = ?",
                    to, t.productId());
            // 이력의 기본키는 (상품, 변경일시 마이크로초). 같은 상품이 한 번에 두 번 바뀌어도 겹치지 않게 앞 줄보다 뒤로 둔다
            LocalDateTime at = LocalDateTime.now();
            LocalDateTime last = jdbc.queryForObject("SELECT MAX(sale_status_changed_at) FROM sale_status_history WHERE product_id = ?",
                    LocalDateTime.class, t.productId());
            if (last != null && !at.isAfter(last)) at = last.plusNanos(1_000);
            jdbc.update("INSERT INTO sale_status_history (product_id, sale_status_changed_at, previous_sale_status_code, "
                    + "changed_sale_status_code, worker_id, created_at, created_by, updated_at, updated_by) "
                    + "VALUES (?, ?, ?, ?, NULL, NOW(), NULL, NOW(), NULL)", t.productId(), at, t.from(), to);
        }
        return targets.size();
    }
}
