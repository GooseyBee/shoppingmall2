-- V40 관리자 한 사람이 역할 여러 개(D316, 조건 255·257·258·281). 원본: sql/테이블/관리자/07·01·05
-- 순서: 새 표 → 지금 역할 옮김 → admin의 칸 뺌 → 이력 바꿈 → 코드 바꿈

CREATE TABLE admin_role_assignment (
  admin_id BIGINT NOT NULL COMMENT '관리자번호: 역할을 맡은 관리자의 번호',
  admin_role_id BIGINT NOT NULL COMMENT '관리자역할번호: 관리자가 맡은 역할의 번호',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (admin_id, admin_role_id),
  KEY idx_admin_role_assignment_role (admin_role_id),
  CONSTRAINT fk_admin_role_assignment_admin_id FOREIGN KEY (admin_id) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_admin_role_assignment_admin_role_id FOREIGN KEY (admin_role_id) REFERENCES admin_role (admin_role_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_admin_role_assignment_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_admin_role_assignment_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='관리자역할배정: 관리자마다 맡은 역할을 저장한다(한 사람이 여러 역할)';

-- 중지한 관리자도 옮긴다(다시 사용할 때 그대로 씀). 역할을 바꾼 적이 있으면 마지막으로 바꾼 때를 등록일시로
INSERT INTO admin_role_assignment (admin_id, admin_role_id, created_at, created_by, updated_at, updated_by)
SELECT a.admin_id, a.admin_role_id, COALESCE(h.at, a.created_at), COALESCE(h.worker_id, a.created_by), COALESCE(h.at, a.created_at), COALESCE(h.worker_id, a.created_by)
FROM admin a LEFT JOIN (
  SELECT target_admin_id, worker_id, CAST(permission_changed_at AS DATETIME) AS at,
         ROW_NUMBER() OVER (PARTITION BY target_admin_id ORDER BY permission_changed_at DESC, admin_permission_change_history_id DESC) AS n
  FROM admin_permission_change_history WHERE permission_change_type_code = 'ROLE_CHANGE') h ON h.target_admin_id = a.admin_id AND h.n = 1;

ALTER TABLE admin DROP FOREIGN KEY fk_admin_admin_role_id;
ALTER TABLE admin DROP COLUMN admin_role_id, COMMENT='관리자: 관리자 화면에 로그인하는 직원의 계정, 잠금, 2단계 인증을 저장한다';
ALTER TABLE admin_role MODIFY is_used BOOLEAN NOT NULL DEFAULT true COMMENT '사용여부: 관리자에게 새로 맡길 수 있으면 true. 이 역할을 맡은 사용 중인 관리자가 있으면 끌 수 없다';

-- 이력: 역할 변경 1줄 = 새 역할 더함 1줄 + 옛 역할 뺌 1줄
ALTER TABLE admin_permission_change_history DROP CHECK ck_admin_permission_change_history_type_fields;
INSERT INTO admin_permission_change_history (permission_change_type_code, target_admin_id, target_admin_role_id, permission_change_reason, permission_changed_at, worker_id, created_at, created_by, updated_at, updated_by)
SELECT 'ROLE_REMOVE', target_admin_id, previous_admin_role_id, permission_change_reason, permission_changed_at, worker_id, created_at, created_by, updated_at, updated_by
FROM admin_permission_change_history WHERE permission_change_type_code = 'ROLE_CHANGE' ORDER BY admin_permission_change_history_id;
UPDATE admin_permission_change_history SET target_admin_role_id = changed_admin_role_id,
  permission_change_type_code = IF(permission_change_type_code = 'ROLE_CHANGE', 'ROLE_ADD', permission_change_type_code)
WHERE permission_change_type_code IN ('ACCOUNT_CREATE', 'ROLE_CHANGE');
ALTER TABLE admin_permission_change_history DROP FOREIGN KEY fk_admin_permission_change_history_previous_admin_role_id, DROP FOREIGN KEY fk_admin_permission_change_history_changed_admin_role_id;
ALTER TABLE admin_permission_change_history DROP COLUMN previous_admin_role_id, DROP COLUMN changed_admin_role_id,
  MODIFY permission_change_type_code VARCHAR(30) NOT NULL COMMENT '권한변경유형코드: ACCOUNT_CREATE 계정 발급, ROLE_ADD 관리자에게 역할 더함, ROLE_REMOVE 관리자에게서 역할 뺌(D316), SUSPEND 중지, REACTIVATE 다시 사용, PERMISSION_ADD 역할에 권한 더함, PERMISSION_REMOVE 역할에서 권한 뺌',
  MODIFY target_admin_id BIGINT NULL COMMENT '대상관리자번호: 계정에 대한 변경(발급·역할 더함·역할 뺌·중지·다시 사용)이면 그 관리자의 번호. 역할의 권한 변경이면 비어 있다',
  MODIFY target_admin_role_id BIGINT NULL COMMENT '대상관리자역할번호: 계정을 발급할 때 준 역할, 관리자에게 더하거나 뺀 역할, 권한을 더하거나 뺀 역할의 번호. 중지·다시 사용이면 비어 있다(D316)',
  COMMENT='관리자권한변경이력: 계정 발급·역할 더함·뺌·중지와 역할 권한 변경을 누가 언제 했는지 저장한다(3년)';
ALTER TABLE admin_permission_change_history ADD CONSTRAINT ck_admin_permission_change_history_type_fields CHECK ((permission_change_type_code NOT IN ('ACCOUNT_CREATE','ROLE_ADD','ROLE_REMOVE') OR (target_admin_id IS NOT NULL AND target_admin_role_id IS NOT NULL AND admin_permission_id IS NULL)) AND (permission_change_type_code NOT IN ('SUSPEND','REACTIVATE') OR (target_admin_id IS NOT NULL AND target_admin_role_id IS NULL AND admin_permission_id IS NULL)) AND (permission_change_type_code NOT IN ('PERMISSION_ADD','PERMISSION_REMOVE') OR (target_admin_role_id IS NOT NULL AND admin_permission_id IS NOT NULL AND target_admin_id IS NULL))) /* 조건 258 */;

DELETE FROM code WHERE code_group_code = 'PERM_CHANGE_TYPE' AND code = 'ROLE_CHANGE';
UPDATE code SET sort_sequence = sort_sequence + 1 WHERE code_group_code = 'PERM_CHANGE_TYPE' AND sort_sequence >= 3 ORDER BY sort_sequence DESC;
INSERT INTO code (code_group_code, code, code_name, sort_sequence) VALUES
  ('PERM_CHANGE_TYPE', 'ROLE_ADD', '역할더함', 2),
  ('PERM_CHANGE_TYPE', 'ROLE_REMOVE', '역할뺌', 3);
