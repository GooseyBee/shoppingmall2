-- V21: 적립금 예시 데이터(개발용, D216 표마다 10줄 이상). 관리자 조정 12줄, 회원 잔액은 이력 합과 같게
INSERT INTO point_history (member_id, point_change_type_code, point_change_amount, point_balance_after_amount, point_changed_at, order_id, order_item_id, point_change_reason_content, worker_id, created_at, created_by, updated_at, updated_by) VALUES
  (1, 'ADJ', 5000, 5000, '2026-11-10 10:00:00', NULL, NULL, '예시: 가입 이벤트 적립', 1, '2026-11-10 10:00:00', 1, '2026-11-10 10:00:00', 1),
  (1, 'ADJ', 3000, 8000, '2026-11-11 10:00:00', NULL, NULL, '예시: 후기 이벤트 적립', 1, '2026-11-11 10:00:00', 1, '2026-11-11 10:00:00', 1),
  (2, 'ADJ', 2000, 2000, '2026-11-12 10:00:00', NULL, NULL, '예시: 가입 이벤트 적립', 1, '2026-11-12 10:00:00', 1, '2026-11-12 10:00:00', 1),
  (3, 'ADJ', 10000, 10000, '2026-11-13 10:00:00', NULL, NULL, '예시: 고객 불편 보상', 1, '2026-11-13 10:00:00', 1, '2026-11-13 10:00:00', 1),
  (4, 'ADJ', 1500, 1500, '2026-11-14 10:00:00', NULL, NULL, '예시: 가입 이벤트 적립', 1, '2026-11-14 10:00:00', 1, '2026-11-14 10:00:00', 1),
  (5, 'ADJ', 7000, 7000, '2026-11-15 10:00:00', NULL, NULL, '예시: 생일 적립', 1, '2026-11-15 10:00:00', 1, '2026-11-15 10:00:00', 1),
  (7, 'ADJ', 2500, 2500, '2026-12-16 10:00:00', NULL, NULL, '예시: 가입 이벤트 적립', 1, '2026-12-16 10:00:00', 1, '2026-12-16 10:00:00', 1),
  (8, 'ADJ', 4000, 4000, '2026-12-17 10:00:00', NULL, NULL, '예시: 가입 이벤트 적립', 1, '2026-12-17 10:00:00', 1, '2026-12-17 10:00:00', 1),
  (13, 'ADJ', 1000, 1000, '2026-12-18 10:00:00', NULL, NULL, '예시: 가입 이벤트 적립', 1, '2026-12-18 10:00:00', 1, '2026-12-18 10:00:00', 1),
  (14, 'ADJ', 6000, 6000, '2026-12-10 10:00:00', NULL, NULL, '예시: 고객 불편 보상', 1, '2026-12-10 10:00:00', 1, '2026-12-10 10:00:00', 1),
  (15, 'ADJ', 3500, 3500, '2026-12-11 10:00:00', NULL, NULL, '예시: 가입 이벤트 적립', 1, '2026-12-11 10:00:00', 1, '2026-12-11 10:00:00', 1),
  (3, 'ADJ', -2000, 8000, '2026-12-12 10:00:00', NULL, NULL, '예시: 잘못 준 적립금 회수', 1, '2026-12-12 10:00:00', 1, '2026-12-12 10:00:00', 1);

UPDATE member SET point_balance_amount = 8000 WHERE member_id = 1;
UPDATE member SET point_balance_amount = 2000 WHERE member_id = 2;
UPDATE member SET point_balance_amount = 8000 WHERE member_id = 3;
UPDATE member SET point_balance_amount = 1500 WHERE member_id = 4;
UPDATE member SET point_balance_amount = 7000 WHERE member_id = 5;
UPDATE member SET point_balance_amount = 2500 WHERE member_id = 7;
UPDATE member SET point_balance_amount = 4000 WHERE member_id = 8;
UPDATE member SET point_balance_amount = 1000 WHERE member_id = 13;
UPDATE member SET point_balance_amount = 6000 WHERE member_id = 14;
UPDATE member SET point_balance_amount = 3500 WHERE member_id = 15;
