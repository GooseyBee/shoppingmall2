-- V24: 후기 예시 데이터 보충. V23은 구매확정 이력이 있는 주문상품만 골라 9줄이 되어 D216(10줄 이상)에 모자람.
-- 구매확정 이력이 없는 예시 주문상품은 주문상품 수정일시를 쓴 날로 삼아 모두 12줄까지 채움
INSERT INTO product_review (order_item_id, product_id, member_id, review_rating, review_content, review_written_at, created_at, updated_at)
SELECT x.order_item_id, x.product_id, x.member_id, ELT(1 + MOD(x.n, 3), 4, 5, 3),
       ELT(1 + MOD(x.n, 3), '선물했는데 받는 사람이 좋아했어요. 포장도 깔끔.', '재질이 부드럽고 보풀이 안 생겨요.', '무난해요. 다음엔 한 치수 크게 살게요.'),
       x.at, x.at, x.at
FROM (SELECT oi.order_item_id, v.product_id, o.member_id, oi.updated_at + INTERVAL 1 DAY AS at, ROW_NUMBER() OVER (ORDER BY oi.order_item_id) - 1 AS n
      FROM order_item oi JOIN orders o ON o.order_id = oi.order_id JOIN product_variant v ON v.product_variant_id = oi.product_variant_id
      WHERE oi.order_item_status_code = 'CONFIRMED' AND o.member_id IS NOT NULL
        AND NOT EXISTS (SELECT 1 FROM product_review r WHERE r.order_item_id = oi.order_item_id)) x
WHERE x.n < 12 - (SELECT COUNT(*) FROM product_review);
