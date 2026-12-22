-- 개발용 예시 데이터 고침(2026-12-22, 3단계 흐름 점검에서 찾음):
-- 처음 손으로 만든 예시 상품(T1~T10)은 창고·묶인 개수만 넣고 재고변동이력(입고 등)을 다 넣지 않아
-- 관리자 '이력 합계와 다름' 점검에 13개 단품이 걸렸음. 코드 잘못이 아니라 예시 데이터 빈칸.
-- 실제 가게에서 맞추는 방법과 같게, 모자란 만큼 '조정(ADJ)' 이력 한 줄을 처음 시점에 더함(작업자 1 = 처음 관리자).
-- 차이를 그때 계산하므로 어느 DB에서 돌려도 맞는 단품에는 아무것도 더하지 않음.
INSERT INTO stock_change_history (product_variant_id, stock_change_quantity, held_change_quantity, stock_change_reason_code,
                                  stock_changed_at, order_id, worker_id, created_at, created_by, updated_at, updated_by)
SELECT v.product_variant_id, v.stock_quantity - COALESCE(s.stock_sum, 0), v.held_quantity - COALESCE(s.held_sum, 0), 'ADJ',
       '2026-11-24 09:00:00', NULL, 1, '2026-11-24 09:00:00', 1, '2026-11-24 09:00:00', 1
FROM product_variant v
LEFT JOIN (SELECT product_variant_id, SUM(stock_change_quantity) AS stock_sum, SUM(held_change_quantity) AS held_sum
           FROM stock_change_history GROUP BY product_variant_id) s ON s.product_variant_id = v.product_variant_id
WHERE v.stock_quantity <> COALESCE(s.stock_sum, 0) OR v.held_quantity <> COALESCE(s.held_sum, 0);
