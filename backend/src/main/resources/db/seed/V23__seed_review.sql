-- V23: 후기 예시 데이터(개발용, D216 10줄 이상). 회원 주문 중 구매확정한 주문상품에서 12개까지, 별점·글은 돌려 씀. 1개는 숨김
INSERT INTO product_review (order_item_id, product_id, member_id, review_rating, review_content, review_written_at, is_review_hidden, review_hidden_reason_content, created_at, updated_at)
SELECT x.order_item_id, x.product_id, x.member_id,
       ELT(1 + MOD(x.n, 5), 5, 4, 5, 3, 2),
       ELT(1 + MOD(x.n, 6), '핏이 예쁘고 생각보다 도톰해서 겨울에도 입기 좋아요.', '색이 사진보다 조금 어둡지만 마음에 들어요. 사이즈는 정사이즈.',
           '두 번째 구매입니다. 세탁해도 늘어나지 않아요.', '소매가 조금 길어요. 키 165에 S 입었습니다.', '배송은 빨랐는데 실밥이 좀 보여서 아쉬워요.',
           '예시: 광고 글이라 숨긴 후기입니다. 이 글은 상품 화면에 보이지 않습니다.'),
       x.confirmed_at + INTERVAL 1 DAY,
       MOD(x.n, 6) = 5, IF(MOD(x.n, 6) = 5, '예시: 광고 글', NULL),
       x.confirmed_at + INTERVAL 1 DAY, x.confirmed_at + INTERVAL 1 DAY
FROM (SELECT oi.order_item_id, v.product_id, o.member_id, ROW_NUMBER() OVER (ORDER BY oi.order_item_id) - 1 AS n,
             (SELECT MAX(h.status_changed_at) FROM order_item_status_history h WHERE h.order_item_id = oi.order_item_id AND h.changed_status_code = 'CONFIRMED') AS confirmed_at
      FROM order_item oi JOIN orders o ON o.order_id = oi.order_id JOIN product_variant v ON v.product_variant_id = oi.product_variant_id
      WHERE oi.order_item_status_code = 'CONFIRMED' AND o.member_id IS NOT NULL) x
WHERE x.confirmed_at IS NOT NULL AND x.n < 12;
