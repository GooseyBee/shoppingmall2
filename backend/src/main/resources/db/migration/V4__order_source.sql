-- D260 주문출처코드(설계 커밋 c0abfa0): 결제를 마치거나 가상계좌가 발급되면 CART 주문만 장바구니에서 주문한 줄을 지운다(주문 조건 10).
-- 코드 그룹 ORDER_SOURCE: CART 장바구니, DIRECT 바로구매(설계_기록.md 표준코드)

INSERT INTO code_group (code_group_code, code_group_name, is_used, created_at, updated_at)
VALUES ('ORDER_SOURCE', '주문출처', 1, '2020-01-01 00:00:00', '2020-01-01 00:00:00');

INSERT INTO code (code_group_code, code, code_name, sort_sequence, is_used, created_at, updated_at) VALUES
('ORDER_SOURCE', 'CART', '장바구니', 1, 1, '2020-01-01 00:00:00', '2020-01-01 00:00:00'),
('ORDER_SOURCE', 'DIRECT', '바로구매', 2, 1, '2020-01-01 00:00:00', '2020-01-01 00:00:00');

-- 이미 있는 주문은 설계 예시 데이터와 같게 채움(example_data.py: 4번째마다 DIRECT, 나머지 CART). 그 뒤 기본값 없이 필수
ALTER TABLE orders ADD COLUMN order_source_code VARCHAR(30) COLLATE utf8mb4_0900_as_cs NOT NULL DEFAULT 'CART'
  COMMENT '주문출처코드: 주문을 시작한 곳. CART 장바구니, DIRECT 바로구매 중 하나. 결제를 마치거나 가상계좌가 발급되면 CART 주문만 장바구니에서 주문한 줄을 지운다(조건 10, D260)'
  AFTER order_channel_code;
UPDATE orders SET order_source_code = IF(order_id % 4 = 0, 'DIRECT', 'CART');
ALTER TABLE orders ALTER COLUMN order_source_code DROP DEFAULT;
