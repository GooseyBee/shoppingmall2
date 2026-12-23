-- 내용확인 f558209ff1b825bc
-- member 회원 (핵심 · 대상)
--   가입한 개인 고객 1명에 1줄.
--   비회원은 주문에만 저장하고 법인은 받지 않는다(D77).
--   이름, 연락처, 생년월일, 현재 상태와 등급을 담고 이름·연락처는 암호화한다.
--   휴대전화 1개로 계정 1개만 만들 수 있다(D76).
--   생김: 약관 동의와 휴대전화 인증을 마치고 가입할 때.
--   탈퇴해도 줄은 지우지 않고 개인정보를 비운다. 진행 중인 주문이 있으면 그 주문이 모두 끝난 뒤 비운다(D231).
--   재가입 확인 값은 30일 뒤 비운다(D75)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, member_grade
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 필수 입력: 아이디 가입은 회원명·이메일·생년월일 필수(애플리케이션). 소셜 가입은 휴대전화와 필수 약관만 필수(D74)
--   [규칙] 14세 미만: 가입 불가. 생년월일이 있으면 계산해 검사하고, 없으면 만 14세 이상 확인(terms의 AGE14) 동의를 받는다(개인정보 보호법 제22조의2, D78)
--   [규칙] 탈퇴 처리: 탈퇴할 때 아이디 회원은 비밀번호를 다시 확인(D263). 탈퇴하면 바로 WITHDRAWN으로 바꿔 로그인을 막음. 진행 중인 주문이 없으면 바로, 있으면 마지막 주문이 끝날 때 주문자 정보를 주문분리보관으로 복사하고 개인정보를 비움. 그 사이에는 같은 휴대전화로 다시 가입할 수 없음(애플리케이션, D102, D231)
--   [규칙] 로그인 유지: 로그인한 뒤 30분 동안 아무 요청이 없으면 로그아웃(애플리케이션, D263)
--   [규칙] 재가입: 탈퇴 후 30일 안에 같은 번호로 가입하면 withdrawn_phone_hash로 확인한다. 첫 구매 쿠폰 등 제한 방법은 혜택·이벤트 영역에서 정한다(D75)
--   [규칙] 거래기록 보존: 계약·청약철회 5년, 대금결제·공급 5년, 소비자 불만·분쟁 3년, 표시·광고 6개월 보존은 주문 이후 영역에서 분리 저장(전자상거래법 시행령 제6조)
--   [규칙] 암호화: 키는 DB 밖에 보관. 이름·연락처 암호화는 법정 의무 항목이 아니지만 보호를 위해 적용(안전성 확보조치 기준 제7조, D79)
--   [규칙] 코드 컬럼: gender_code(GENDER)·member_status_code(MEMBER_STATUS)는 code 테이블 해당 그룹에 등록된 값만 허용(애플리케이션에서 검증)
--   [삭제] member: 회원 행은 삭제하지 않고 WITHDRAWN으로 변경하며 개인정보를 비운다. 진행 중인 주문이 있으면 끝난 뒤 비운다(D75, D231)

CREATE TABLE member (
  member_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '회원번호: 회원을 식별하는 일련번호. DB가 자동으로 부여하며 탈퇴 후에도 주문 연결을 위해 유지한다(D75)',
  member_name VARCHAR(500) NULL COMMENT '회원명: 회원 이름(예: 김하늘). 암호화해 저장한다. 소셜 가입에서 제공되지 않았거나 탈퇴하면 비어 있다(D74, D75)',
  mobile_phone_number VARCHAR(500) NULL COMMENT '휴대전화번호: 휴대전화 번호. 하이픈 없이 한 칸에 저장(예: 01012345678)하고 암호화한다. 탈퇴하면 비운다(D72)',
  mobile_phone_hash VARCHAR(255) NULL COMMENT '휴대전화해시: 휴대전화 번호를 비밀 키로 해시(HMAC)한 값. 암호문은 검색할 수 없으므로 중복 가입 검사와 아이디 찾기에 사용한다. 탈퇴하면 비운다(D76)',
  mobile_phone_verified_at DATETIME NULL COMMENT '휴대전화인증일시: 현재 휴대전화 번호를 인증한 일시. 번호를 변경하면 다시 인증한다. 탈퇴하면 비운다(D76)',
  email VARCHAR(500) NULL COMMENT '이메일: 이메일 주소. 암호화해 저장한다. 아이디 가입은 필수(애플리케이션), 소셜에서 제공되지 않았거나 탈퇴하면 비어 있다',
  email_hash VARCHAR(255) NULL COMMENT '이메일해시: 이메일을 소문자로 바꿔 비밀 키로 해시한 값. 이메일로 아이디를 찾을 때 사용하며 중복을 허용한다. 이메일이 없으면 비어 있다(D79)',
  birth_date DATE NULL COMMENT '생년월일: 생년월일(예: 2001-04-09). 아이디 가입은 필수이며 소셜 가입은 비어 있을 수 있다. 나이는 저장하지 않고 계산한다. 탈퇴하면 비운다(D74)',
  gender_code VARCHAR(30) NULL COMMENT '성별코드: 성별. F 여자, M 남자 중 하나. 선택 입력이며 입력하지 않았거나 탈퇴하면 비어 있다(Q5)',
  member_status_code VARCHAR(30) NOT NULL DEFAULT 'ACTIVE' COMMENT '회원상태코드: 회원 상태. ACTIVE 정상, SUSPENDED 정지(로그인 불가), WITHDRAWN 탈퇴 중 하나. 휴면은 두지 않는다(D75)',
  member_grade_id BIGINT NOT NULL COMMENT '회원등급번호: 현재 회원 등급. 가입 시 기본 등급을 부여하며 등급 이력의 현재 행과 일치해야 한다(D77)',
  point_balance_amount INT NOT NULL DEFAULT 0 COMMENT '적립금잔액: 지금 쓸 수 있는 적립금(원). 적립금변동이력에서 이 회원의 가장 최근 줄의 변동후적립금잔액과 같다(D322, 조건 291)',
  joined_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '가입일시: 회원 가입을 완료한 일시',
  last_login_at DATETIME NULL COMMENT '최종로그인일시: 마지막으로 로그인에 성공한 일시. 가입 후 로그인한 적이 없으면 비어 있다',
  withdrawn_at DATETIME NULL COMMENT '탈퇴일시: 탈퇴 처리를 완료한 일시. 탈퇴 회원에게만 값이 있다(D75)',
  withdrawn_phone_hash VARCHAR(255) NULL COMMENT '탈퇴휴대전화해시: 재가입 확인용 휴대전화 해시. 탈퇴 시 저장하고 30일이 지나면 비운다(D75)',
  personal_data_removed_at DATETIME NULL COMMENT '개인정보제거일시: 탈퇴한 회원의 개인정보를 비운 일시. 진행 중인 주문이 있으면 그 주문이 모두 끝나 주문자 정보를 주문분리보관으로 복사한 뒤 비운다. 비우지 않았으면 비어 있다(D102, D231)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (member_id),
  UNIQUE KEY uk_member_phone (mobile_phone_hash),
  KEY idx_member_email (email_hash),
  KEY idx_member_grade (member_grade_id),
  KEY idx_member_rejoin (withdrawn_phone_hash),
  CONSTRAINT fk_member_member_grade_id FOREIGN KEY (member_grade_id) REFERENCES member_grade (member_grade_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_member_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_member_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_member_withdrawn CHECK ((member_status_code = 'WITHDRAWN') = (withdrawn_at IS NOT NULL) AND (member_status_code = 'WITHDRAWN' OR withdrawn_phone_hash IS NULL)) /* 조건 member_status_code·withdrawn_at */,
  CONSTRAINT ck_member_anonymized CHECK (personal_data_removed_at IS NULL OR (member_name IS NULL AND mobile_phone_number IS NULL AND mobile_phone_hash IS NULL AND mobile_phone_verified_at IS NULL AND email IS NULL AND email_hash IS NULL AND birth_date IS NULL AND gender_code IS NULL)) /* 조건 탈퇴 익명화 */,
  CONSTRAINT ck_member_removed_at CHECK (personal_data_removed_at IS NULL OR (member_status_code = 'WITHDRAWN' AND personal_data_removed_at >= withdrawn_at)) /* 조건 personal_data_removed_at */,
  CONSTRAINT ck_member_phone CHECK (member_status_code = 'WITHDRAWN' OR (mobile_phone_number IS NOT NULL AND mobile_phone_hash IS NOT NULL AND mobile_phone_verified_at IS NOT NULL)) /* 조건 휴대전화 */,
  CONSTRAINT ck_member_email CHECK ((email IS NULL) = (email_hash IS NULL)) /* 조건 이메일 */,
  CONSTRAINT ck_member_point_balance CHECK (point_balance_amount >= 0) /* 조건 282 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='회원: 가입한 회원의 이름, 연락처, 현재 상태와 등급을 저장한다';
