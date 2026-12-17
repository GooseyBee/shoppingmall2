-- 내용확인 41b299028c6b029a
-- member_verification 인증요청 (파생 · 상세)
--   휴대전화·이메일로 보낸 인증번호나 링크의 요청 1건에 1줄.
--   목적은 가입, 아이디 찾기, 비밀번호 재설정, 연락처 변경이며 다른 목적에는 쓸 수 없다.
--   인증번호는 해시만 저장하고 틀린 횟수와 유효 기간을 담는다.
--   가입 전이면 회원번호가 비어 있다.
--   생김: 인증을 요청할 때마다.
--   지움: 만료하고 3개월이 지나거나 탈퇴할 때(D73, D75, D76, D266)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, member
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 목적 일치: 한 목적으로 받은 인증을 다른 목적에 사용할 수 없음(애플리케이션)
--   [규칙] 유효 시간·횟수: 인증번호는 숫자 6자리이며 보낸 뒤 3분 안에 입력(expires_at = 등록일시 + 3분). 5번 틀리면 그 요청은 더 쓸 수 없고 새로 요청. 인증에 성공한 뒤 30분 안에 가입·변경을 마쳐야 함(애플리케이션, D263)
--   [규칙] 코드 컬럼: code 테이블 해당 그룹에 등록된 값만 허용(애플리케이션에서 검증)
--   [삭제] member_verification: 만료일시부터 3개월이 지나면 매일 한 번 삭제. 탈퇴 시에도 삭제(애플리케이션, D75, D266)

CREATE TABLE member_verification (
  member_verification_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '인증요청번호: 인증 요청을 식별하는 일련번호',
  member_id BIGINT NULL COMMENT '회원번호: 인증을 요청한 회원의 번호. 가입 전이면 비어 있다',
  verification_purpose_code VARCHAR(30) NOT NULL COMMENT '인증목적코드: 인증 목적. JOIN 회원가입, FIND_ID 아이디 찾기, RESET_PASSWORD 비밀번호 재설정, CHANGE_CONTACT 연락처 변경 중 하나',
  verification_channel_code VARCHAR(30) NOT NULL COMMENT '인증매체코드: 인증 매체. SMS 문자, EMAIL 이메일 중 하나',
  verification_target VARCHAR(500) NOT NULL COMMENT '인증대상: 인증번호·링크를 보낸 휴대전화 번호 또는 이메일. 암호화해 저장한다',
  verification_hash VARCHAR(255) NOT NULL COMMENT '인증해시: 인증번호 또는 링크 값을 해시한 값. 원문은 저장하지 않는다',
  attempt_count INT NOT NULL DEFAULT 0 COMMENT '시도횟수: 인증번호를 잘못 입력한 횟수. 무작위 대입을 막기 위해 사용한다(D79)',
  expires_at DATETIME NOT NULL COMMENT '만료일시: 인증번호·링크의 유효 기간이 끝나는 일시',
  verified_at DATETIME NULL COMMENT '인증완료일시: 인증에 성공한 일시. 성공하지 않았으면 비어 있으며, 값이 있으면 다시 사용할 수 없다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (member_verification_id),
  KEY idx_member_verification_member (member_id),
  KEY idx_member_verification_expiry (expires_at),
  CONSTRAINT fk_member_verification_member_id FOREIGN KEY (member_id) REFERENCES member (member_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_member_verification_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_member_verification_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_member_verification_expires CHECK (expires_at > created_at) /* 조건 expires_at */,
  CONSTRAINT ck_member_verification_verified CHECK ((verified_at IS NULL OR verified_at <= expires_at)) /* 조건 verified_at */,
  CONSTRAINT ck_member_verification_attempt_count CHECK (attempt_count >= 0) /* 조건 attempt_count */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='인증요청: 문자·이메일로 보낸 인증번호나 링크의 요청을 저장한다';
