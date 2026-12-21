-- V41(개발용 예시): 5번 배상담(cs05)이 연말에 출고도 맡아 역할이 2개(D316). 원본: docs/generator/admin_example.py
INSERT INTO admin_role_assignment (admin_id, admin_role_id, created_at, created_by, updated_at, updated_by)
VALUES (5, 4, '2026-12-01 09:00:00', 1, '2026-12-01 09:00:00', 1);
INSERT INTO admin_permission_change_history (permission_change_type_code, target_admin_id, target_admin_role_id, permission_change_reason, permission_changed_at, worker_id, created_at, created_by, updated_at, updated_by)
VALUES ('ROLE_ADD', 5, 4, '연말에 출고 일도 함께 맡음', '2026-12-01 09:00:00', 1, '2026-12-01 09:00:00', 1, '2026-12-01 09:00:00', NULL);
