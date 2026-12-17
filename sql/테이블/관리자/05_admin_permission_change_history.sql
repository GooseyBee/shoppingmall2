-- 내용확인 2d07f0c2369107a9
-- admin_permission_change_history 관리자권한변경이력 (파생 · 이력)
--   권한을 주고 바꾸고 없앤 기록(고시 제5조 3항). 계정 발급·역할 변경·중지·다시 사용과 역할에 권한을 더하고 뺀 일마다 1줄.
--   누가 했는지는 작업자번호.
--   생김: 위 일이 일어날 때 같은 처리 안에서(조건 257).
--   고치지 않고 더하기만 하며 3년 뒤 지운다
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, admin_permission, admin_role
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 보관: 259. 더하기만 하고 고치거나 지우지 않음(앱이 쓰는 DB 계정은 INSERT·SELECT만). 3년이 지나면 삭제 작업으로 지움(고시 제5조 3항). 삭제 작업은 따로 만든 DB 계정(이 표의 SELECT·DELETE만, WHERE로 줄을 고르려면 SELECT가 필요)으로(D282, D284)
--   [규칙] 코드 컬럼: 265. permission_change_type_code는 code 테이블 PERM_CHANGE_TYPE 값만(애플리케이션에서 검증)
--   [삭제] admin_permission_change_history: 3년 지난 줄만 삭제 작업이 지움. 가리키는 관리자·역할·권한은 지우지 않으므로 FK는 RESTRICT

CREATE TABLE admin_permission_change_history (
  admin_permission_change_history_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '관리자권한변경이력번호: 권한 변경 1건을 식별하는 일련번호. DB가 자동으로 부여한다',
  permission_change_type_code VARCHAR(30) NOT NULL COMMENT '권한변경유형코드: ACCOUNT_CREATE 계정 발급, ROLE_CHANGE 역할 변경, SUSPEND 중지, REACTIVATE 다시 사용, PERMISSION_ADD 역할에 권한 더함, PERMISSION_REMOVE 역할에서 권한 뺌',
  target_admin_id BIGINT NULL COMMENT '대상관리자번호: 계정에 대한 변경이면 그 관리자의 번호. 역할의 권한 변경이면 비어 있다',
  target_admin_role_id BIGINT NULL COMMENT '대상관리자역할번호: 역할에 권한을 더하거나 뺐으면 그 역할의 번호. 아니면 비어 있다',
  previous_admin_role_id BIGINT NULL COMMENT '이전관리자역할번호: 역할 변경 전 역할의 번호. ROLE_CHANGE일 때만 있다',
  changed_admin_role_id BIGINT NULL COMMENT '이후관리자역할번호: 역할 변경 뒤 역할, 또는 계정을 발급할 때 준 역할의 번호',
  admin_permission_id BIGINT NULL COMMENT '관리자권한번호: 더하거나 뺀 권한의 번호. PERMISSION_ADD·PERMISSION_REMOVE일 때만 있다',
  permission_change_reason TEXT NULL COMMENT '권한변경사유: 바꾼 까닭(예: 퇴사, 업무 변경). 없으면 비어 있다',
  permission_changed_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '권한변경일시: 바꾼 일시',
  worker_id BIGINT NOT NULL COMMENT '작업자번호: 바꾼 관리자의 번호(전체 관리 역할)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (admin_permission_change_history_id),
  KEY idx_admin_permission_change_history_target (target_admin_id, permission_changed_at),
  KEY idx_admin_permission_change_history_changed_at (permission_changed_at),
  CONSTRAINT fk_admin_permission_change_history_target_admin_id FOREIGN KEY (target_admin_id) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_admin_permission_change_history_target_admin_role_id FOREIGN KEY (target_admin_role_id) REFERENCES admin_role (admin_role_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_admin_permission_change_history_previous_admin_role_id FOREIGN KEY (previous_admin_role_id) REFERENCES admin_role (admin_role_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_admin_permission_change_history_changed_admin_role_id FOREIGN KEY (changed_admin_role_id) REFERENCES admin_role (admin_role_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_admin_permission_change_history_admin_permission_id FOREIGN KEY (admin_permission_id) REFERENCES admin_permission (admin_permission_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_admin_permission_change_history_worker_id FOREIGN KEY (worker_id) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_admin_permission_change_history_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_admin_permission_change_history_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_admin_permission_change_history_type_fields CHECK ((permission_change_type_code NOT IN ('ACCOUNT_CREATE','ROLE_CHANGE','SUSPEND','REACTIVATE') OR (target_admin_id IS NOT NULL AND target_admin_role_id IS NULL AND admin_permission_id IS NULL)) AND (permission_change_type_code <> 'ACCOUNT_CREATE' OR changed_admin_role_id IS NOT NULL) AND (permission_change_type_code = 'ROLE_CHANGE') = (previous_admin_role_id IS NOT NULL) AND (permission_change_type_code <> 'ROLE_CHANGE' OR (changed_admin_role_id IS NOT NULL AND previous_admin_role_id <> changed_admin_role_id)) AND (permission_change_type_code NOT IN ('PERMISSION_ADD','PERMISSION_REMOVE') OR (target_admin_role_id IS NOT NULL AND admin_permission_id IS NOT NULL AND target_admin_id IS NULL AND changed_admin_role_id IS NULL))) /* 조건 258 */,
  CONSTRAINT ck_admin_permission_change_history_reason_text CHECK ((permission_change_reason IS NULL OR permission_change_reason REGEXP '[^[:space:]]')) /* 조건 258 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='관리자권한변경이력: 계정 발급·역할 변경·중지와 역할 권한 변경을 누가 언제 했는지 저장한다(3년)';
