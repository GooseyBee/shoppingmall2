-- 내용확인 ce9289c90d901b26
-- admin_role_assignment 관리자역할배정 (파생 · 교차)
--   관리자마다 맡은 역할. 관리자 × 역할마다 1줄이고 한 사람이 여러 역할을 맡을 수 있다(D316).
--   권한은 맡은 역할이 받은 권한을 모두 합친 것이다.
--   생김: 계정을 발급할 때(1줄 이상), 전체 관리 관리자가 역할을 더할 때.
--   지움: 역할을 뺄 때(기록은 권한변경이력에 남음). 중지한 관리자의 줄은 남겨 다시 사용할 때 그대로 쓴다
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, admin_role
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 역할 수: 281. 사용 중(ACTIVE)인 관리자는 역할이 1개 이상(마지막 역할은 뺄 수 없음). 사용여부가 꺼진 역할은 새로 맡길 수 없음. 권한 확인은 맡은 역할의 권한을 모두 합쳐서 함(애플리케이션, D316)
--   [규칙] 이력: 257. 역할을 더하거나 빼면 같은 처리 안에서 권한변경이력에 1줄(ROLE_ADD·ROLE_REMOVE). 계정을 발급할 때 준 첫 역할은 ACCOUNT_CREATE 줄에 적고, 함께 준 다른 역할은 ROLE_ADD로 적음(고시 제5조 3항, D316)
--   [규칙] 전체 관리: 255. FULL을 맡은 사용 중인 관리자가 늘 1명 이상이도록, 마지막 한 명에게서 FULL을 뺄 수 없음(애플리케이션)
--   [삭제] admin_role_assignment: 역할을 빼면 이 줄을 지움. 관리자·역할은 지우지 않으므로 FK는 RESTRICT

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
