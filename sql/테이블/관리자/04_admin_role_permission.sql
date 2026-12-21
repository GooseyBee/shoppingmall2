-- 내용확인 c1862a0a56149991
-- admin_role_permission 관리자역할권한 (파생 · 교차)
--   역할마다 받은 권한. 역할 × 권한마다 1줄(D275).
--   역할의 권한을 바꾸면 그 역할을 맡은 관리자 모두에게 바로 적용된다(고시 제5조 2항).
--   생김: 전체 관리 관리자가 역할에 권한을 더할 때.
--   지움: 권한을 뺄 때(기록은 권한변경이력에 남음)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, admin_permission, admin_role
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 이력: 257. 권한을 더하거나 빼면 같은 처리 안에서 권한변경이력에 1줄(PERMISSION_ADD·PERMISSION_REMOVE, 고시 제5조 3항)
--   [삭제] admin_role_permission: 권한을 빼면 이 줄을 지움. 역할·권한은 지우지 않으므로 FK는 RESTRICT

CREATE TABLE admin_role_permission (
  admin_role_id BIGINT NOT NULL COMMENT '관리자역할번호: 권한을 받은 역할의 번호',
  admin_permission_id BIGINT NOT NULL COMMENT '관리자권한번호: 역할이 받은 권한의 번호',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (admin_role_id, admin_permission_id),
  CONSTRAINT fk_admin_role_permission_admin_role_id FOREIGN KEY (admin_role_id) REFERENCES admin_role (admin_role_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_admin_role_permission_admin_permission_id FOREIGN KEY (admin_permission_id) REFERENCES admin_permission (admin_permission_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_admin_role_permission_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_admin_role_permission_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='관리자역할권한: 역할마다 받은 권한을 저장한다';
