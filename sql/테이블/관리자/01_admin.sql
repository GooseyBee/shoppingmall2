-- 내용확인 925b6fea402afb82
-- admin 관리자 (핵심 · 주체)
--   관리자 화면에 로그인하는 직원 1명. 사람마다 계정 하나이고 같이 쓰지 않는다(ADM-02).
--   역할은 하나이며 역할이 받은 권한만 쓴다(D275).
--   생김: 전체 관리(FULL) 역할의 관리자가 발급할 때.
--   퇴사하면 지우지 않고 중지하며(ADM-09), 중지 3년 뒤 이름을 지운다(D279)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin_role
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 로그인: 252. 5번 틀리면 30분 잠금(D262를 따름, 고시 제5조 6항), 비밀번호 10~16자 2종류 이상, 30분 동안 요청이 없으면 로그아웃(D279, 고시 제6조 4항), 2단계 인증은 늘 씀(D278, 고시 제6조 2항). 2단계 인증 등록 전·비밀번호 변경 필요 중에는 그 화면만 열림. 허용 IP는 서버 설정(D276)
--   [규칙] 퇴사: 중지 3년 뒤 이름을 지움(D279, 개인정보 보호법 제21조 1항)
--   [규칙] 맨 처음 관리자: 267. 관리자가 한 명도 없는 새 DB에서만 서버 설정 값으로 FULL 관리자 1명을 만들고, 이력의 작업자번호는 자기 자신(D284)
--   [규칙] 초기화: 268. 비밀번호 초기화와 2단계 인증 초기화(휴대폰 분실)는 전체 관리만, 따로 할 수 있음. 초기화하면 잠금도 풀림. 접속기록에 EDIT·ADMIN 메뉴·정보주체 ADMIN(대상 관리자번호)으로 1줄. 자기 계정의 역할·상태는 못 바꿈(D284)
--   [규칙] 코드 컬럼: 265. admin_status_code는 code 테이블 ADMIN_STATUS 값만(애플리케이션에서 검증)
--   [삭제] admin: 253. 지우지 않고 중지만. 모든 표의 created_by·updated_by·작업자 칸이 가리키므로 삭제 거부(RESTRICT, 264, D280)

CREATE TABLE admin (
  admin_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '관리자번호: 관리자 1명을 식별하는 일련번호. DB가 자동으로 부여한다',
  admin_login_identifier VARCHAR(100) NOT NULL COMMENT '관리자로그인식별값: 관리자가 로그인할 때 쓰는 아이디. 영문 소문자·숫자 4~16자이고 다른 관리자와 겹칠 수 없다(ADM-02, D282). 이름을 지운 뒤에도 남는다(D279)',
  admin_name VARCHAR(100) NOT NULL COMMENT '관리자명: 관리자의 이름. 중지 3년 뒤 ''퇴사자''로 바꾼다(D279)',
  admin_password_hash VARCHAR(255) NOT NULL COMMENT '관리자비밀번호해시: 비밀번호를 되돌릴 수 없게 바꾼 값(고시 제7조 1항). 규칙은 회원과 같은 10~16자, 2종류 이상',
  admin_password_changed_at DATETIME NOT NULL COMMENT '관리자비밀번호변경일시: 비밀번호를 마지막으로 정하거나 바꾼 일시. 발급·초기화할 때도 바뀐다',
  is_password_change_required BOOLEAN NOT NULL DEFAULT true COMMENT '비밀번호변경필요여부: 다음 로그인 때 비밀번호를 바꿔야 하면 true. 발급하거나 전체 관리 관리자가 초기화하면 true, 바꾸면 false(D278)',
  admin_role_id BIGINT NOT NULL COMMENT '관리자역할번호: 이 관리자가 맡은 역할의 번호. 한 사람에 하나(D275)',
  admin_status_code VARCHAR(30) NOT NULL DEFAULT 'ACTIVE' COMMENT '관리자상태코드: ACTIVE 사용, SUSPENDED 중지. 퇴사하거나 업무에서 빠지면 중지한다(ADM-09)',
  admin_suspended_at DATETIME NULL COMMENT '관리자중지일시: 중지한 일시. 3년 뒤 이름을 지울 때를 정한다(D279, D284). 다시 사용하면 비운다',
  login_failure_count INT NOT NULL DEFAULT 0 COMMENT '로그인실패횟수: 비밀번호나 2단계 인증을 연달아 틀린 횟수. 로그인에 성공하거나 잠금이 끝나면 0',
  locked_until_at DATETIME NULL COMMENT '잠금종료일시: 5번 틀려 잠긴 경우 잠금이 풀리는 일시(30분 뒤, D262를 따름). 잠기지 않았으면 비어 있다',
  two_factor_secret VARCHAR(500) NULL COMMENT '2단계인증비밀값: 일회용 비밀번호를 만드는 비밀값(암호화, 고시 제7조 1항). 확인할 때 원래 값이 필요해 해시가 아니다. 등록 전이면 비어 있다(D279)',
  two_factor_created_at DATETIME NULL COMMENT '2단계인증등록일시: 2단계 인증을 등록한 일시. 등록 전이면 비어 있다',
  two_factor_last_used_step INT NULL COMMENT '2단계인증최종사용단계: 마지막으로 받은 인증번호의 시간 단계(30초 단위). 같거나 앞선 단계의 번호는 다시 받지 않는다(RFC 6238 5.2, D284). 등록 전이면 비어 있다',
  last_login_at DATETIME NULL COMMENT '최종로그인일시: 마지막으로 로그인에 성공한 일시. 한 번도 안 했으면 비어 있다',
  personal_data_removed_at DATETIME NULL COMMENT '개인정보제거일시: 중지 3년 뒤 관리자명을 ''퇴사자''로 바꾸고 2단계 인증 값을 비운 일시(D279). 지우지 않았으면 비어 있다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (admin_id),
  UNIQUE KEY uk_admin_login_identifier (admin_login_identifier),
  CONSTRAINT fk_admin_admin_role_id FOREIGN KEY (admin_role_id) REFERENCES admin_role (admin_role_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_admin_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_admin_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_admin_text CHECK (REGEXP_LIKE(admin_login_identifier, '^[a-z0-9]{4,16}$', 'c') AND (admin_login_identifier IS NULL OR admin_login_identifier REGEXP '[^[:space:]]') AND (admin_name IS NULL OR admin_name REGEXP '[^[:space:]]')) /* 조건 248 */,
  CONSTRAINT ck_admin_failure_count CHECK (login_failure_count >= 0) /* 조건 249 */,
  CONSTRAINT ck_admin_two_factor CHECK ((two_factor_secret IS NULL) = (two_factor_created_at IS NULL) AND (two_factor_last_used_step IS NULL OR (two_factor_secret IS NOT NULL AND two_factor_last_used_step >= 0))) /* 조건 250 */,
  CONSTRAINT ck_admin_suspended_at CHECK ((admin_status_code = 'SUSPENDED') = (admin_suspended_at IS NOT NULL)) /* 조건 266 */,
  CONSTRAINT ck_admin_removed CHECK (personal_data_removed_at IS NULL OR (admin_status_code = 'SUSPENDED' AND admin_name = '퇴사자' AND two_factor_secret IS NULL AND two_factor_created_at IS NULL AND two_factor_last_used_step IS NULL)) /* 조건 251 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='관리자: 관리자 화면에 로그인하는 직원의 계정, 역할, 잠금, 2단계 인증을 저장한다';
