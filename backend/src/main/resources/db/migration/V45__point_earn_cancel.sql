-- ★1(2026-12-23 사용자 "ㅇ", 4단계 확인 목록): 구매확정 뒤 반품(불량은 3개월까지, D315)이 되면
-- 확정 때 준 적립금 중 반품된 상품 몫을 되돌림. 새 변동유형 '적립 취소'(EARN_CNCL, 금액은 늘 −).
-- 적립처럼 주문상품을 꼭 적고, 주문상품마다 한 번만(uk_point_history_earn = 주문상품 + 유형).
ALTER TABLE point_history DROP CHECK ck_point_history_type;
ALTER TABLE point_history ADD CONSTRAINT ck_point_history_type CHECK (point_change_type_code IN ('EARN','USE','USE_CNCL','ADJ','EARN_CNCL'));
ALTER TABLE point_history DROP CHECK ck_point_history_sign;
ALTER TABLE point_history ADD CONSTRAINT ck_point_history_sign CHECK (point_change_amount <> 0
    AND (point_change_type_code NOT IN ('EARN','USE_CNCL') OR point_change_amount > 0)
    AND (point_change_type_code NOT IN ('USE','EARN_CNCL') OR point_change_amount < 0));
ALTER TABLE point_history DROP CHECK ck_point_history_earn_item;
ALTER TABLE point_history ADD CONSTRAINT ck_point_history_earn_item CHECK ((point_change_type_code IN ('EARN','EARN_CNCL')) = (order_item_id IS NOT NULL));

INSERT INTO code (code_group_code, code, code_name, sort_sequence, is_used, created_at, updated_at) VALUES
('POINT_CHANGE_TYPE', 'EARN_CNCL', '적립 취소(반품)', 5, 1, '2026-12-23 00:00:00', '2026-12-23 00:00:00');
