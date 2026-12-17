-- 내용확인 62b6c0c41a001f73
-- member_login 로그인수단 (파생 · 상세)
--   회원이 로그인하는 방법(아이디·네이버·카카오·구글).
--   회원 1명이 여러 개를 가지며 방법마다 1줄이다.
--   같은 아이디·소셜 계정은 한 회원에게만 연결한다.
--   탈퇴하지 않은 회원은 1개 이상 있어야 한다.
--   생김: 가입하거나 소셜 계정을 연결할 때.
--   지움: 탈퇴할 때(D74, D75)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, member
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 마지막 수단: 탈퇴하지 않은 회원은 로그인 수단이 1개 이상이어야 함(애플리케이션)
--   [규칙] login_method_code: code 테이블 해당 그룹에 등록된 값만 허용(애플리케이션에서 검증)
--   [삭제] member_id: 탈퇴 처리 때 함께 삭제(D75). 회원 행 자체는 삭제하지 않음(RESTRICT)

CREATE TABLE member_login (
  member_login_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '로그인수단번호: 로그인 수단을 식별하는 일련번호',
  member_id BIGINT NOT NULL COMMENT '회원번호: 이 수단으로 로그인하는 회원의 번호',
  login_method_code VARCHAR(30) NOT NULL COMMENT '로그인수단코드: 로그인 수단. ID 아이디, NAVER 네이버, KAKAO 카카오, GOOGLE 구글 중 하나(D74)',
  login_identifier VARCHAR(100) NOT NULL COMMENT '로그인식별값: 로그인 식별 값. ID는 회원이 정한 아이디(영문 소문자+숫자 4~16자), 소셜은 제공자가 부여한 고유 번호',
  linked_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '연결일시: 이 수단을 회원에 연결한 일시',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (member_login_id),
  UNIQUE KEY uk_member_login_identifier (login_method_code, login_identifier),
  UNIQUE KEY uk_member_login_method (member_id, login_method_code),
  CONSTRAINT fk_member_login_member_id FOREIGN KEY (member_id) REFERENCES member (member_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_member_login_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_member_login_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_member_login_identifier CHECK ((login_method_code <> 'ID' OR REGEXP_LIKE(login_identifier, '^[a-z0-9]{4,16}$', 'c')) AND (login_identifier IS NULL OR login_identifier REGEXP '[^[:space:]]')) /* 조건 login_identifier */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='로그인수단: 회원이 로그인하는 방법(아이디·네이버·카카오·구글)을 저장한다';
