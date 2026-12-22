-- 조건 182(D187): 주소오류·부재·수취거부로 되돌아온 물건을 다시 보낼 때 왕복 배송비는 고객 부담.
-- 2026-12-23 사용자 "ㅇ"(점검 5단계 ★): 금액 = 기준 배송비 × 2, 다시 보내기 전에 추가 결제로 받음(추가배송비·교환 배송비와 같은 방식).
-- 받는 까닭 코드를 더함. 반품요청번호는 비우고 납부기한은 채우므로 ck_payment_collection_reason(조건 212)은 그대로 맞음.
INSERT INTO code (code_group_code, code, code_name, sort_sequence, is_used, created_at, updated_at) VALUES
('COLLECT_REASON', 'RESEND_DELIVERY', '되돌아온 물건 왕복 배송비', 4, 1, '2026-12-23 00:00:00', '2026-12-23 00:00:00');
