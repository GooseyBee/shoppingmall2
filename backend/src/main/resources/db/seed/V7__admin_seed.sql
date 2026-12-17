-- V7(개발용 예시): 관리자 11명, 권한변경이력 12줄, 접속기록 15줄. 원본: docs/generator/admin_example.py
-- 비밀번호는 모두 Test12345!. 2단계 인증 값은 예시가 자리만 보이는 글자라 쓸 수 없어 비움 → 첫 로그인 때 QR 등록(5-7 ◆)

INSERT INTO admin (admin_id, admin_login_identifier, admin_name, admin_password_hash, admin_password_changed_at, is_password_change_required, admin_role_id, admin_status_code, login_failure_count, locked_until_at, two_factor_secret, two_factor_created_at, last_login_at, personal_data_removed_at, created_at, created_by, updated_at, updated_by) VALUES
  (1, 'owner', '한대표', '$2y$10$kfMM1zcWT2HTbsQJmoFECOZdk2caJBES3oFC7xaTJV7dDLb4jNwo6', '2026-06-01 09:00', false, 1, 'ACTIVE', 0, NULL, NULL, NULL, '2026-12-16 09:00:01', NULL, '2019-12-01 09:00', NULL, '2026-12-16 09:00', NULL),
  (2, 'product02', '윤상품', '$2y$10$kfMM1zcWT2HTbsQJmoFECOZdk2caJBES3oFC7xaTJV7dDLb4jNwo6', '2026-03-02 10:00', false, 2, 'ACTIVE', 0, NULL, NULL, NULL, '2026-12-15 10:00', NULL, '2020-03-02 09:30', 1, '2026-12-15 10:00', NULL),
  (3, 'manager03', '서운영', '$2y$10$kfMM1zcWT2HTbsQJmoFECOZdk2caJBES3oFC7xaTJV7dDLb4jNwo6', '2026-09-01 09:00', false, 1, 'ACTIVE', 0, NULL, NULL, NULL, '2026-12-16 09:30:00', NULL, '2019-12-15 09:00', 1, '2026-12-16 09:30', NULL),
  (4, 'shipping04', '고출고', '$2y$10$kfMM1zcWT2HTbsQJmoFECOZdk2caJBES3oFC7xaTJV7dDLb4jNwo6', '2026-02-01 09:00', false, 4, 'ACTIVE', 0, NULL, NULL, NULL, '2026-12-16 11:00:00', NULL, '2021-02-01 08:50', 1, '2026-12-16 11:00', NULL),
  (5, 'cs05', '배상담', '$2y$10$kfMM1zcWT2HTbsQJmoFECOZdk2caJBES3oFC7xaTJV7dDLb4jNwo6', '2026-04-01 09:00', false, 3, 'ACTIVE', 0, NULL, NULL, NULL, '2026-12-16 10:10:00', NULL, '2022-04-01 08:50', 1, '2026-12-16 10:10', NULL),
  (6, 'product06', '임진열', '$2y$10$kfMM1zcWT2HTbsQJmoFECOZdk2caJBES3oFC7xaTJV7dDLb4jNwo6', '2026-06-01 09:00', false, 2, 'ACTIVE', 0, NULL, NULL, NULL, '2026-12-14 14:00', NULL, '2023-06-01 08:50', 1, '2024-03-04 10:00', 1),
  (7, 'shipping07', '신포장', '$2y$10$kfMM1zcWT2HTbsQJmoFECOZdk2caJBES3oFC7xaTJV7dDLb4jNwo6', '2026-06-01 09:00', false, 4, 'ACTIVE', 2, NULL, NULL, NULL, '2026-12-13 17:00', NULL, '2024-01-02 08:50', 1, '2026-12-16 10:01', NULL),
  (8, 'cs08', '노문의', '$2y$10$kfMM1zcWT2HTbsQJmoFECOZdk2caJBES3oFC7xaTJV7dDLb4jNwo6', '2026-09-02 09:00', false, 3, 'ACTIVE', 0, NULL, NULL, NULL, '2026-12-16 10:40:00', NULL, '2024-09-02 08:50', 1, '2026-12-16 10:40', NULL),
  (9, 'cs09', '황퇴사', '$2y$10$kfMM1zcWT2HTbsQJmoFECOZdk2caJBES3oFC7xaTJV7dDLb4jNwo6', '2025-06-01 09:00', false, 3, 'SUSPENDED', 0, NULL, NULL, NULL, '2025-12-30 18:00', NULL, '2023-01-02 08:50', 1, '2025-12-31 18:00', 1),
  (10, 'shipping10', '퇴사자', '$2y$10$kfMM1zcWT2HTbsQJmoFECOZdk2caJBES3oFC7xaTJV7dDLb4jNwo6', '2021-06-01 09:00', false, 4, 'SUSPENDED', 0, NULL, NULL, NULL, '2022-06-29 18:00', '2025-07-01 03:00', '2020-06-01 08:50', 1, '2025-07-01 03:00', NULL),
  (11, 'product11', '조신입', '$2y$10$kfMM1zcWT2HTbsQJmoFECOZdk2caJBES3oFC7xaTJV7dDLb4jNwo6', '2026-12-15 14:00', true, 2, 'ACTIVE', 0, NULL, NULL, NULL, NULL, NULL, '2026-12-15 14:00', 3, '2026-12-15 14:00', 3);

INSERT INTO admin_permission_change_history (admin_permission_change_history_id, permission_change_type_code, target_admin_id, target_admin_role_id, previous_admin_role_id, changed_admin_role_id, admin_permission_id, permission_change_reason, permission_changed_at, worker_id, created_at, created_by, updated_at, updated_by) VALUES
  (1, 'PERMISSION_ADD', NULL, 3, NULL, NULL, 35, '스팸 문의 삭제 업무를 상담에 맡김', '2023-12-20 10:00:00', 1, '2023-12-20 10:00:00', 1, '2023-12-20 10:00:00', NULL),
  (2, 'ACCOUNT_CREATE', 7, NULL, NULL, 4, NULL, NULL, '2024-01-02 08:50:00', 1, '2024-01-02 08:50:00', 1, '2024-01-02 08:50:00', NULL),
  (3, 'ROLE_CHANGE', 6, NULL, 4, 2, NULL, '출고에서 상품 등록으로 업무 변경', '2024-03-04 10:00:00', 1, '2024-03-04 10:00:00', 1, '2024-03-04 10:00:00', NULL),
  (4, 'ACCOUNT_CREATE', 8, NULL, NULL, 3, NULL, NULL, '2024-09-02 08:50:00', 1, '2024-09-02 08:50:00', 1, '2024-09-02 08:50:00', NULL),
  (5, 'PERMISSION_ADD', NULL, 4, NULL, NULL, 24, '송장 목록을 택배사에 넘기려고 내려받기', '2025-02-03 10:00:00', 1, '2025-02-03 10:00:00', 1, '2025-02-03 10:00:00', NULL),
  (6, 'PERMISSION_REMOVE', NULL, 2, NULL, NULL, 11, '재고 기록은 지우지 않으므로 뺌', '2025-05-12 10:00:00', 1, '2025-05-12 10:00:00', 1, '2025-05-12 10:00:00', NULL),
  (7, 'SUSPEND', 9, NULL, NULL, NULL, NULL, '퇴사', '2025-12-31 18:00:00', 1, '2025-12-31 18:00:00', 1, '2025-12-31 18:00:00', NULL),
  (8, 'SUSPEND', 7, NULL, NULL, NULL, NULL, '3개월 휴직', '2026-03-03 09:00:00', 1, '2026-03-03 09:00:00', 1, '2026-03-03 09:00:00', NULL),
  (9, 'REACTIVATE', 7, NULL, NULL, NULL, NULL, '복직', '2026-06-01 09:00:00', 1, '2026-06-01 09:00:00', 1, '2026-06-01 09:00:00', NULL),
  (10, 'PERMISSION_ADD', NULL, 3, NULL, NULL, 17, '결제 문의 답변에 결제 상태 확인 필요', '2026-08-10 10:00:00', 1, '2026-08-10 10:00:00', 1, '2026-08-10 10:00:00', NULL),
  (11, 'PERMISSION_REMOVE', NULL, 3, NULL, NULL, 31, '회원 삭제는 전체 관리만', '2026-09-01 10:00:00', 1, '2026-09-01 10:00:00', 1, '2026-09-01 10:00:00', NULL),
  (12, 'ACCOUNT_CREATE', 11, NULL, NULL, 2, NULL, NULL, '2026-12-15 14:00:00', 3, '2026-12-15 14:00:00', 3, '2026-12-15 14:00:00', NULL);

INSERT INTO admin_access_log (admin_access_log_id, admin_id, entered_login_identifier, accessed_at, access_ip_address, admin_task_code, admin_menu_code, data_subject_type_code, data_subject_id, lookup_condition_content, target_quantity, view_reason, created_at, created_by, updated_at, updated_by) VALUES
  (1, 9, 'cs09', '2025-03-02 09:00:00', '203.0.113.21', 'LOGIN', NULL, NULL, NULL, NULL, NULL, NULL, '2025-03-02 09:00:00', NULL, '2025-03-02 09:00:00', NULL),
  (2, 3, 'manager03', '2026-12-15 13:58:00', '203.0.113.13', 'LOGIN', NULL, NULL, NULL, NULL, NULL, NULL, '2026-12-15 13:58:00', NULL, '2026-12-15 13:58:00', NULL),
  (3, 3, 'manager03', '2026-12-15 14:00:00', '203.0.113.13', 'EDIT', 'ADMIN', NULL, NULL, NULL, NULL, NULL, '2026-12-15 14:00:00', NULL, '2026-12-15 14:00:00', NULL),
  (4, 1, 'owner', '2026-12-16 09:00:01', '203.0.113.10', 'LOGIN', NULL, NULL, NULL, NULL, NULL, NULL, '2026-12-16 09:00:01', NULL, '2026-12-16 09:00:01', NULL),
  (5, 1, 'owner', '2026-12-16 09:05:00', '203.0.113.10', 'VIEW', 'MEMBER', 'MEMBER', 3, NULL, NULL, NULL, '2026-12-16 09:05:00', NULL, '2026-12-16 09:05:00', NULL),
  (6, 1, 'owner', '2026-12-16 09:20:00', '203.0.113.10', 'DOWNLOAD', 'ORDER', NULL, NULL, '주문일 2026-12-01~2026-12-15, 상태 배송준비중', 42, NULL, '2026-12-16 09:20:00', NULL, '2026-12-16 09:20:00', NULL),
  (7, 3, 'manager03', '2026-12-16 09:30:00', '203.0.113.13', 'LOGIN', NULL, NULL, NULL, NULL, NULL, NULL, '2026-12-16 09:30:00', NULL, '2026-12-16 09:30:00', NULL),
  (8, 3, 'manager03', '2026-12-16 09:31:00', '203.0.113.13', 'VIEW', 'ORDER', 'ARCHIVE', 8, NULL, NULL, '분쟁 문의로 분리보관한 주문 기록 확인', '2026-12-16 09:31:00', NULL, '2026-12-16 09:31:00', NULL),
  (9, NULL, 'shiping07', '2026-12-16 10:00:00', '203.0.113.17', 'LOGIN_FAIL', NULL, NULL, NULL, NULL, NULL, NULL, '2026-12-16 10:00:00', NULL, '2026-12-16 10:00:00', NULL),
  (10, 7, 'shipping07', '2026-12-16 10:01:00', '203.0.113.17', 'LOGIN_FAIL', NULL, NULL, NULL, NULL, NULL, NULL, '2026-12-16 10:01:00', NULL, '2026-12-16 10:01:00', NULL),
  (11, 5, 'cs05', '2026-12-16 10:10:00', '203.0.113.15', 'VIEW', 'ORDER', 'ORDER', 2, NULL, NULL, NULL, '2026-12-16 10:10:00', NULL, '2026-12-16 10:10:00', NULL),
  (12, 5, 'cs05', '2026-12-16 10:12:00', '203.0.113.15', 'EDIT', 'ORDER', 'ORDER', 2, NULL, NULL, NULL, '2026-12-16 10:12:00', NULL, '2026-12-16 10:12:00', NULL),
  (13, 8, 'cs08', '2026-12-16 10:40:00', '203.0.113.18', 'VIEW', 'MEMBER', NULL, NULL, '이름에 ''김'' 포함', 12, NULL, '2026-12-16 10:40:00', NULL, '2026-12-16 10:40:00', NULL),
  (14, 4, 'shipping04', '2026-12-16 11:05:00', '203.0.113.14', 'DOWNLOAD', 'DELIVERY', NULL, NULL, '송장출력일 2026-12-16', 18, NULL, '2026-12-16 11:05:00', NULL, '2026-12-16 11:05:00', NULL),
  (15, 1, 'owner', '2026-12-16 18:00:00', '203.0.113.10', 'LOGOUT', NULL, NULL, NULL, NULL, NULL, NULL, '2026-12-16 18:00:00', NULL, '2026-12-16 18:00:00', NULL);
