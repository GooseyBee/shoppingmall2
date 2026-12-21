-- 내용확인 f2312b3f20d1a105
-- admin_role 관리자역할 (핵심 · 유형·분류)
--   같은 권한을 받는 관리자 묶음. FULL 전체 관리, PRODUCT 상품, CS 상담, SHIPPING 출고(D272).
--   역할이 받은 권한은 관리자역할권한에, 역할을 맡은 관리자는 관리자역할배정에 있다.
--   생김: 개발자가 처음 넣고, 전체 관리 관리자가 더할 수 있다.
--   지우지 않고 사용여부를 끈다
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 전체 관리: 255. FULL은 끄거나 지울 수 없고 모든 권한을 가짐. FULL을 맡은 사용 중인 관리자가 늘 1명 이상(마지막 한 명에게서 FULL을 빼거나 그 사람을 중지할 수 없음). 맡은 사용 중인 관리자가 있는 역할은 끌 수 없음(애플리케이션, D316)
--   [삭제] admin_role: 지우지 않고 사용여부를 끔. 관리자역할배정·권한변경이력이 가리키면 삭제 거부(RESTRICT)

CREATE TABLE admin_role (
  admin_role_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '관리자역할번호: 역할 하나를 식별하는 일련번호. DB가 자동으로 부여한다',
  admin_role_code VARCHAR(30) NOT NULL COMMENT '관리자역할코드: 역할을 프로그램에서 알아보는 영문 대문자 이름(예: FULL, PRODUCT, CS, SHIPPING). FULL은 끌 수 없다',
  admin_role_name VARCHAR(100) NOT NULL COMMENT '관리자역할명: 화면에 보이는 역할 이름(예: 전체 관리, 상품)',
  admin_role_description TEXT NULL COMMENT '관리자역할설명: 이 역할이 맡는 일. 없으면 비어 있다',
  is_used BOOLEAN NOT NULL DEFAULT true COMMENT '사용여부: 관리자에게 새로 맡길 수 있으면 true. 이 역할을 맡은 사용 중인 관리자가 있으면 끌 수 없다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (admin_role_id),
  UNIQUE KEY uk_admin_role_code (admin_role_code),
  UNIQUE KEY uk_admin_role_name (admin_role_name),
  CONSTRAINT fk_admin_role_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_admin_role_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_admin_role_code CHECK (REGEXP_LIKE(admin_role_code, '^[A-Z_]+$', 'c')) /* 조건 254 */,
  CONSTRAINT ck_admin_role_name_text CHECK ((admin_role_name IS NULL OR admin_role_name REGEXP '[^[:space:]]')) /* 조건 254 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='관리자역할: 같은 권한을 받는 관리자 묶음(전체 관리·상품·상담·출고)을 저장한다';
