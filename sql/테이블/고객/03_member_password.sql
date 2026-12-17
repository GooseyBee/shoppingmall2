-- 내용확인 a0164e3145f15839
-- member_password 비밀번호 (파생 · 상세)
--   아이디로 로그인하는 회원의 비밀번호와 잠금 정보.
--   비밀번호 원문은 저장하지 않고 해시만 저장한다.
--   회원 1명에 1줄이며 소셜만 쓰는 회원은 줄이 없다.
--   연속 실패 횟수와 잠금 종료 일시를 담는다(5번 틀리면 30분 잠금, D262).
--   생김: 아이디로 가입하거나 비밀번호를 처음 정할 때.
--   지움: 탈퇴할 때(D75)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, member
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 비밀번호 규칙: 영문 대소문자·숫자·특수문자 중 2가지 이상, 10~16자(현행 키르시). 해시 전에 애플리케이션에서 검사
--   [규칙] 질문·답변: 비밀번호 확인 질문·답변은 저장하지 않고 인증요청으로 대신한다(D73)
--   [규칙] 행 존재: member_login에 ID 수단이 있는 회원만 행을 가진다(애플리케이션)
--   [규칙] 잠금 기준: 연속 5번 틀리면 30분 잠금(locked_until_at = 5번째 실패 + 30분). 잠긴 동안은 맞는 비밀번호도 거부. 로그인에 성공하거나 잠금이 끝나면 실패 횟수를 0부터 다시 셈. 비회원 조회 잠금과 같은 기준(애플리케이션, D230, D262)
--   [삭제] member_id: 탈퇴 처리 때 함께 삭제(D75). 회원 행 자체는 삭제하지 않음(RESTRICT)

CREATE TABLE member_password (
  member_id BIGINT NOT NULL COMMENT '회원번호: 비밀번호의 주인인 회원의 번호(1:1)',
  password_hash VARCHAR(255) NOT NULL COMMENT '비밀번호해시: 비밀번호를 일방향 암호화한 값. 원문은 저장하지 않는다(안전성 확보조치 기준 제7조)',
  password_changed_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '비밀번호변경일시: 비밀번호를 마지막으로 설정하거나 변경한 일시',
  login_failure_count INT NOT NULL DEFAULT 0 COMMENT '로그인실패횟수: 연속으로 로그인에 실패한 횟수. 로그인에 성공하면 0으로 되돌린다',
  locked_until_at DATETIME NULL COMMENT '잠금종료일시: 로그인 잠금이 풀리는 일시. 잠기지 않았으면 비어 있다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (member_id),
  CONSTRAINT fk_member_password_member_id FOREIGN KEY (member_id) REFERENCES member (member_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_member_password_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_member_password_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_member_password_failure_count CHECK (login_failure_count >= 0) /* 조건 login_failure_count */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='비밀번호: 아이디로 로그인하는 회원의 비밀번호(해시)와 잠금 정보를 저장한다';
