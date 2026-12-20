-- V26: V25가 반품 기록이 하나라도 있는 주문상품을 빼서 고를 것이 없었음(회원 배송완료 3개 모두 반품 기록 있음).
-- 진행 중인 반품(신청·회수·도착·검수)만 빼는 구매확정 규칙(반품 조건 191)대로 골라, 손님이 직접 구매확정한 것으로 하고 후기를 씀. 후기가 10줄이 될 때까지
CREATE TEMPORARY TABLE seed_pick AS
SELECT oi.order_item_id, v.product_id, o.member_id,
       (SELECT MAX(h.status_changed_at) FROM order_item_status_history h WHERE h.order_item_id = oi.order_item_id) + INTERVAL 1 DAY AS at
FROM order_item oi JOIN orders o ON o.order_id = oi.order_id JOIN product_variant v ON v.product_variant_id = oi.product_variant_id
WHERE oi.order_item_status_code = 'DELIVERED' AND o.member_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM return_item ri JOIN return_request rr ON rr.return_request_id = ri.return_request_id
                  WHERE ri.order_item_id = oi.order_item_id AND rr.return_request_status_code IN ('REQUESTED','PICKING_UP','ARRIVED','INSPECTED'))
ORDER BY oi.order_item_id
LIMIT 2;
DELETE FROM seed_pick WHERE (SELECT COUNT(*) FROM product_review) >= 10;

UPDATE order_item oi JOIN seed_pick s ON s.order_item_id = oi.order_item_id SET oi.order_item_status_code = 'CONFIRMED', oi.updated_at = s.at;
INSERT INTO order_item_status_history (order_item_id, previous_status_code, changed_status_code, status_changed_at, change_actor_code, created_at, updated_at)
SELECT order_item_id, 'DELIVERED', 'CONFIRMED', at, 'CUSTOMER', at, at FROM seed_pick;
INSERT INTO product_review (order_item_id, product_id, member_id, review_rating, review_content, review_written_at, created_at, updated_at)
SELECT order_item_id, product_id, member_id, 5, '받자마자 구매확정했어요. 두께감이 딱 좋아요.', at + INTERVAL 1 HOUR, at + INTERVAL 1 HOUR, at + INTERVAL 1 HOUR FROM seed_pick;
DROP TEMPORARY TABLE seed_pick;
