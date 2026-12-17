-- V10: 관리자중지일시, 2단계인증최종사용단계, 접속거부여부, 정보주체유형 ADMIN (설계 커밋 51ace2b, D284).
-- 원본: sql/테이블/관리자/01_admin.sql, 06_admin_access_log.sql

ALTER TABLE admin
  ADD COLUMN admin_suspended_at DATETIME NULL COMMENT '관리자중지일시: 중지한 일시. 3년 뒤 이름을 지울 때를 정한다(D279, D284). 다시 사용하면 비운다' AFTER admin_status_code,
  ADD COLUMN two_factor_last_used_step INT NULL COMMENT '2단계인증최종사용단계: 마지막으로 받은 인증번호의 시간 단계(30초 단위). 같거나 앞선 단계의 번호는 다시 받지 않는다(RFC 6238 5.2, D284). 등록 전이면 비어 있다' AFTER two_factor_created_at;

-- 이미 중지된 관리자의 중지일시: 권한변경이력의 마지막 중지. 이력이 지워졌으면 이름을 지운 날의 3년 전, 그것도 없으면 마지막으로 고친 일시
UPDATE admin a
LEFT JOIN (SELECT target_admin_id, MAX(permission_changed_at) AS at FROM admin_permission_change_history
           WHERE permission_change_type_code = 'SUSPEND' GROUP BY target_admin_id) h ON h.target_admin_id = a.admin_id
SET a.admin_suspended_at = COALESCE(h.at, a.personal_data_removed_at - INTERVAL 3 YEAR, a.updated_at)
WHERE a.admin_status_code = 'SUSPENDED';

ALTER TABLE admin
  DROP CHECK ck_admin_two_factor,
  DROP CHECK ck_admin_removed,
  ADD CONSTRAINT ck_admin_two_factor CHECK ((two_factor_secret IS NULL) = (two_factor_created_at IS NULL) AND (two_factor_last_used_step IS NULL OR (two_factor_secret IS NOT NULL AND two_factor_last_used_step >= 0))) /* 조건 250 */,
  ADD CONSTRAINT ck_admin_suspended_at CHECK ((admin_status_code = 'SUSPENDED') = (admin_suspended_at IS NOT NULL)) /* 조건 266 */,
  ADD CONSTRAINT ck_admin_removed CHECK (personal_data_removed_at IS NULL OR (admin_status_code = 'SUSPENDED' AND admin_name = '퇴사자' AND two_factor_secret IS NULL AND two_factor_created_at IS NULL AND two_factor_last_used_step IS NULL)) /* 조건 251 */;

ALTER TABLE admin_access_log
  MODIFY data_subject_type_code VARCHAR(30) NULL COMMENT '정보주체유형코드: 한 사람의 정보를 다뤘으면 그 사람이 누구인지의 종류. MEMBER 회원, ORDER 주문(비회원 주문자·받는 분), ARCHIVE 분리보관, ADMIN 관리자(비밀번호·2단계 인증 초기화 대상, D284). 여러 사람이면 비어 있다(D278)',
  MODIFY data_subject_id BIGINT NULL COMMENT '정보주체번호: 회원번호, 주문번호 또는 관리자번호. 지운 회원도 기록은 남아야 해서 FK가 아니다',
  ADD COLUMN is_access_denied BOOLEAN NOT NULL DEFAULT false COMMENT '접속거부여부: 권한이 없어 거절한 요청이면 true(고시 제6조 1항 2호 유출 시도 탐지, D284)' AFTER target_quantity,
  ADD CONSTRAINT ck_admin_access_log_denied CHECK (NOT is_access_denied OR (admin_task_code IN ('VIEW','EDIT','DELETE','DOWNLOAD') AND admin_menu_code IS NOT NULL)) /* 조건 269 */;

INSERT INTO code (code_group_code, code, code_name, sort_sequence) VALUES ('DATA_SUBJECT_TYPE', 'ADMIN', '관리자', 4);
