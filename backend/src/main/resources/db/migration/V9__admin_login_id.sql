-- V9: 관리자 아이디는 영문 소문자·숫자 4~16자(설계 커밋 2868f9b, D282, 조건 248). 원본: sql/테이블/관리자/01_admin.sql

ALTER TABLE admin
  MODIFY admin_login_identifier VARCHAR(100) NOT NULL COMMENT '관리자로그인식별값: 관리자가 로그인할 때 쓰는 아이디. 영문 소문자·숫자 4~16자이고 다른 관리자와 겹칠 수 없다(ADM-02, D282). 이름을 지운 뒤에도 남는다(D279)',
  DROP CHECK ck_admin_text,
  ADD CONSTRAINT ck_admin_text CHECK (REGEXP_LIKE(admin_login_identifier, '^[a-z0-9]{4,16}$', 'c') AND (admin_login_identifier IS NULL OR admin_login_identifier REGEXP '[^[:space:]]') AND (admin_name IS NULL OR admin_name REGEXP '[^[:space:]]')) /* 조건 248 */;
