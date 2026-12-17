-- 내용확인 34c7bb77411ae198
-- login_history 로그인이력 (파생 · 이력)
--   로그인을 시도한 일시, 방법, 성공 여부, IP 주소와 기기 정보를 시도마다 1줄.
--   남이 로그인했는지 확인할 때 쓰며 IP 주소는 개인정보로 다룬다.
--   없는 아이디로 시도하면 회원번호가 비어 있다.
--   생김: 로그인을 시도할 때마다.
--   지움: 로그인일시부터 3개월이 지나면(D266)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, member
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] login_method_code: code 테이블 해당 그룹에 등록된 값만 허용(애플리케이션에서 검증)
--   [규칙] 보관 기간: 3개월 보관 후 삭제. 통신비밀보호법 시행령 제41조 ②항 2호는 전기통신사업자에게 로그기록·접속지 자료를 3개월 이상 보관하게 함. 우리가 그 대상인지는 법률 판단이 필요하나, 대상이어도 지키고 아니어도 필요한 만큼만 보관하는 기간(개인정보 보호법 제21조, D266)
--   [삭제] login_history: 로그인일시부터 3개월이 지나면 매일 한 번 삭제. 탈퇴 회원도 같은 기준(애플리케이션, D266)

CREATE TABLE login_history (
  login_history_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '로그인이력번호: 로그인 이력을 식별하는 일련번호',
  member_id BIGINT NULL COMMENT '회원번호: 로그인을 시도한 회원의 번호. 없는 아이디로 시도하면 비어 있다',
  login_method_code VARCHAR(30) NOT NULL COMMENT '로그인수단코드: 시도한 로그인 수단. ID, NAVER, KAKAO, GOOGLE 중 하나',
  login_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '로그인일시: 로그인을 시도한 일시',
  is_success BOOLEAN NOT NULL COMMENT '성공여부: 로그인에 성공하면 true, 실패하면 false',
  ip_address VARCHAR(45) NOT NULL COMMENT 'IP주소: 접속한 IP 주소(IPv4·IPv6). 개인정보로 다룬다',
  user_agent TEXT NULL COMMENT '사용자환경: 접속한 브라우저·기기 정보. 제공되지 않으면 비어 있다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (login_history_id),
  KEY idx_login_history_member (member_id, login_at),
  KEY idx_login_history_at (login_at),
  CONSTRAINT fk_login_history_member_id FOREIGN KEY (member_id) REFERENCES member (member_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_login_history_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_login_history_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_login_history_success_member CHECK (NOT is_success OR member_id IS NOT NULL) /* 조건 is_success */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='로그인이력: 로그인을 시도한 일시, 성공 여부, 접속한 IP 주소를 저장한다';
