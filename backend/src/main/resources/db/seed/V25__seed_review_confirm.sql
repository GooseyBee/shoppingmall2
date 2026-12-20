-- V25: 후기 예시 10줄(D216)을 채우려고, 반품이 없는 회원의 배송완료 주문상품 하나를 손님이 직접 구매확정한 것으로 함(조건 39: 손님 직접 확정 가능).
-- 예시 주문 중 회원이 구매확정한 주문상품이 9개뿐이라 V23·V24로는 9줄. 적립예정금액이 0이라 적립금은 생기지 않음
SET @item = (SELECT oi.order_item_id FROM order_item oi JOIN orders o ON o.order_id = oi.order_id
             WHERE oi.order_item_status_code = 'DELIVERED' AND o.member_id IS NOT NULL
               AND NOT EXISTS (SELECT 1 FROM return_item ri JOIN return_request rr ON rr.return_request_id = ri.return_request_id WHERE ri.order_item_id = oi.order_item_id)
               AND (SELECT COUNT(*) FROM product_review) < 10
             ORDER BY oi.order_item_id LIMIT 1);
SET @at = (SELECT MAX(status_changed_at) + INTERVAL 1 DAY FROM order_item_status_history WHERE order_item_id = @item);
UPDATE order_item SET order_item_status_code = 'CONFIRMED', updated_at = @at WHERE order_item_id = @item;
INSERT INTO order_item_status_history (order_item_id, previous_status_code, changed_status_code, status_changed_at, change_actor_code, created_at, updated_at)
SELECT @item, 'DELIVERED', 'CONFIRMED', @at, 'CUSTOMER', @at, @at FROM DUAL WHERE @item IS NOT NULL;
INSERT INTO product_review (order_item_id, product_id, member_id, review_rating, review_content, review_written_at, created_at, updated_at)
SELECT oi.order_item_id, v.product_id, o.member_id, 5, '받자마자 구매확정했어요. 두께감이 딱 좋아요.', @at + INTERVAL 1 HOUR, @at + INTERVAL 1 HOUR, @at + INTERVAL 1 HOUR
FROM order_item oi JOIN orders o ON o.order_id = oi.order_id JOIN product_variant v ON v.product_variant_id = oi.product_variant_id WHERE oi.order_item_id = @item;
