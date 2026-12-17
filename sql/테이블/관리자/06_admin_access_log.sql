-- 내용확인 231356031a5cbc16
-- admin_access_log 관리자접속기록 (파생 · 이력)
--   관리자의 모든 작업(로그인·로그아웃·로그인 실패·보기·수정·삭제·내려받기) 1건마다 1줄(D274).
--   누가·언제·어디서·누구의 정보를·무엇을 남긴다(고시 제2조 3호). 개인정보를 열어 본 기록(ADM-01)도 여기 있다.
--   생김: 관리자 요청을 처리할 때.
--   고치지 않고 더하기만 하며 2년 뒤 지운다(D273, 고시 제8조)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 보관: 263. 더하기만 하고 고칠 수 없게 함(앱이 쓰는 DB 계정은 INSERT·SELECT만, 고시 제8조 3항). 2년이 지나면 삭제 작업으로 지움(D273). 삭제 작업은 따로 만든 DB 계정(이 표의 SELECT·DELETE만, WHERE로 줄을 고르려면 SELECT가 필요)으로(D282, D284). 점검 주기는 내부 관리계획(고시 제8조 2항)
--   [규칙] 코드 컬럼: 265. admin_task_code·admin_menu_code·data_subject_type_code는 code 테이블 해당 그룹 값만(애플리케이션에서 검증)
--   [삭제] admin_access_log: 2년 지난 줄만 삭제 작업이 지움. 관리자는 지우지 않으므로 FK는 RESTRICT

CREATE TABLE admin_access_log (
  admin_access_log_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '관리자접속기록번호: 작업 1건을 식별하는 일련번호. DB가 자동으로 부여한다',
  admin_id BIGINT NULL COMMENT '관리자번호: 작업한 관리자의 번호. 없는 아이디로 로그인에 실패했으면 비어 있다',
  entered_login_identifier VARCHAR(100) NOT NULL COMMENT '입력로그인식별값: 로그인 때 입력한 아이디. 로그인 뒤의 작업이면 그 관리자의 아이디',
  accessed_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '접속일시: 작업한 일시',
  access_ip_address VARCHAR(45) NOT NULL COMMENT '접속IP주소: 작업한 곳의 IP 주소(접속지, 고시 제2조 3호)',
  admin_task_code VARCHAR(30) NOT NULL COMMENT '관리자작업코드: 한 일. LOGIN 로그인, LOGIN_FAIL 로그인 실패, LOGOUT 로그아웃, VIEW 보기, EDIT 등록수정, DELETE 삭제, DOWNLOAD 내려받기',
  admin_menu_code VARCHAR(30) NULL COMMENT '관리자메뉴코드: 작업한 메뉴. 로그인·로그아웃이면 비어 있다',
  data_subject_type_code VARCHAR(30) NULL COMMENT '정보주체유형코드: 한 사람의 정보를 다뤘으면 그 사람이 누구인지의 종류. MEMBER 회원, ORDER 주문(비회원 주문자·받는 분), ARCHIVE 분리보관, ADMIN 관리자(비밀번호·2단계 인증 초기화 대상, D284). 여러 사람이면 비어 있다(D278)',
  data_subject_id BIGINT NULL COMMENT '정보주체번호: 회원번호, 주문번호 또는 관리자번호. 지운 회원도 기록은 남아야 해서 FK가 아니다',
  lookup_condition_content TEXT NULL COMMENT '조회조건내용: 목록·검색·내려받기로 여러 사람을 다뤘으면 그때의 조회 조건(D278). 아니면 비어 있다',
  target_quantity INT NULL COMMENT '대상수량: 다룬 사람(줄) 수. 목록·내려받기일 때 있다',
  is_access_denied BOOLEAN NOT NULL DEFAULT false COMMENT '접속거부여부: 권한이 없어 거절한 요청이면 true(고시 제6조 1항 2호 유출 시도 탐지, D284)',
  view_reason TEXT NULL COMMENT '열람사유: 개인정보를 연 까닭. 분리보관을 열면 필수(ADM-01, D128)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (admin_access_log_id),
  KEY idx_admin_access_log_accessed_at (accessed_at),
  KEY idx_admin_access_log_admin (admin_id, accessed_at),
  KEY idx_admin_access_log_subject (data_subject_type_code, data_subject_id, accessed_at),
  CONSTRAINT fk_admin_access_log_admin_id FOREIGN KEY (admin_id) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_admin_access_log_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_admin_access_log_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_admin_access_log_fail_only CHECK (admin_id IS NOT NULL OR admin_task_code = 'LOGIN_FAIL') /* 조건 260 */,
  CONSTRAINT ck_admin_access_log_denied CHECK (NOT is_access_denied OR (admin_task_code IN ('VIEW','EDIT','DELETE','DOWNLOAD') AND admin_menu_code IS NOT NULL)) /* 조건 269 */,
  CONSTRAINT ck_admin_access_log_subject CHECK ((data_subject_type_code IS NULL) = (data_subject_id IS NULL) AND (target_quantity IS NULL OR target_quantity >= 0)) /* 조건 261 */,
  CONSTRAINT ck_admin_access_log_view_reason CHECK ((COALESCE(data_subject_type_code, '') <> 'ARCHIVE' OR view_reason IS NOT NULL) AND (view_reason IS NULL OR view_reason REGEXP '[^[:space:]]')) /* 조건 262 */,
  CONSTRAINT ck_admin_access_log_text CHECK ((entered_login_identifier IS NULL OR entered_login_identifier REGEXP '[^[:space:]]') AND (lookup_condition_content IS NULL OR lookup_condition_content REGEXP '[^[:space:]]')) /* 조건 248 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='관리자접속기록: 관리자의 모든 작업을 누가·언제·어디서·누구의 정보를 저장한다(2년)';
