-- 자동 생성: backend/db/generate_schema.py (손으로 고치지 말 것)
-- 원본: docs/generator/*_tables.py / MySQL 8.4, utf8mb4_0900_as_cs

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- ===== 공통 (3개) =====
CREATE TABLE code_group (
  code_group_code VARCHAR(30) NOT NULL COMMENT '코드그룹코드: 코드 그룹을 식별하는 코드(예: SALE_STAT, COLR, SIZE)',
  code_group_name VARCHAR(100) NOT NULL COMMENT '코드그룹명: 코드 그룹의 한글 이름(예: 판매상태, 색상, 사이즈)',
  is_used BOOLEAN NOT NULL DEFAULT true COMMENT '사용여부: 코드 그룹 사용 여부. 더 이상 쓰지 않는 그룹은 삭제하지 않고 false로 변경한다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (code_group_code)
) ENGINE=InnoDB COMMENT='코드그룹';

CREATE TABLE code (
  code_group_code VARCHAR(30) NOT NULL COMMENT '코드그룹코드: 코드가 속한 코드 그룹',
  code VARCHAR(30) NOT NULL COMMENT '코드: 그룹 안에서 값을 식별하는 코드(예: ON_SALE, BK, M)',
  code_name VARCHAR(100) NOT NULL COMMENT '코드명: 화면에 표시되는 코드 이름(예: 판매중, 블랙). 그룹 안에서 중복될 수 없다',
  sort_sequence SMALLINT NOT NULL DEFAULT 0 COMMENT '정렬순번: 그룹 안에서 코드가 표시되는 순서(예: S < M < L)',
  is_used BOOLEAN NOT NULL DEFAULT true COMMENT '사용여부: 코드 사용 여부. 이미 쓰인 코드는 삭제하지 않고 false로 변경해 선택 목록에서만 숨긴다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (code_group_code, code)
) ENGINE=InnoDB COMMENT='코드';

CREATE TABLE holiday (
  holiday_date DATE NOT NULL COMMENT '휴일일자: 쉬는 날짜',
  holiday_name VARCHAR(100) NOT NULL COMMENT '휴일명: 쉬는 날 이름(예: 설날)',
  holiday_type_code VARCHAR(30) NOT NULL COMMENT '휴일유형코드: PUBLIC 공휴일, SUBSTITUTE 대체공휴일, COMPANY 회사 휴무',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (holiday_date)
) ENGINE=InnoDB COMMENT='휴일';

-- ===== 고객 (15개) =====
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
  joined_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '가입일시: 회원 가입을 완료한 일시',
  last_login_at DATETIME NULL COMMENT '최종로그인일시: 마지막으로 로그인에 성공한 일시. 가입 후 로그인한 적이 없으면 비어 있다',
  withdrawn_at DATETIME NULL COMMENT '탈퇴일시: 탈퇴 처리를 완료한 일시. 탈퇴 회원에게만 값이 있다(D75)',
  withdrawn_phone_hash VARCHAR(255) NULL COMMENT '탈퇴휴대전화해시: 재가입 확인용 휴대전화 해시. 탈퇴 시 저장하고 30일이 지나면 비운다(D75)',
  personal_data_removed_at DATETIME NULL COMMENT '개인정보제거일시: 탈퇴한 회원의 개인정보를 비운 일시. 진행 중인 주문이 있으면 그 주문이 모두 끝나 주문자 정보를 주문분리보관으로 복사한 뒤 비운다. 비우지 않았으면 비어 있다(D102, D231)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (member_id),
  UNIQUE KEY uk_member_phone (mobile_phone_hash),
  KEY idx_member_email (email_hash),
  KEY idx_member_grade (member_grade_id),
  KEY idx_member_rejoin (withdrawn_phone_hash)
) ENGINE=InnoDB COMMENT='회원';

CREATE TABLE member_login (
  member_login_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '로그인수단번호: 로그인 수단을 식별하는 일련번호',
  member_id BIGINT NOT NULL COMMENT '회원번호: 이 수단으로 로그인하는 회원의 번호',
  login_method_code VARCHAR(30) NOT NULL COMMENT '로그인수단코드: 로그인 수단. ID 아이디, NAVER 네이버, KAKAO 카카오, GOOGLE 구글 중 하나(D74)',
  login_identifier VARCHAR(100) NOT NULL COMMENT '로그인식별값: 로그인 식별 값. ID는 회원이 정한 아이디(영문 소문자+숫자 4~16자), 소셜은 제공자가 부여한 고유 번호',
  linked_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '연결일시: 이 수단을 회원에 연결한 일시',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (member_login_id),
  UNIQUE KEY uk_member_login_identifier (login_method_code, login_identifier),
  UNIQUE KEY uk_member_login_method (member_id, login_method_code)
) ENGINE=InnoDB COMMENT='로그인수단';

CREATE TABLE member_password (
  member_id BIGINT NOT NULL COMMENT '회원번호: 비밀번호의 주인인 회원의 번호(1:1)',
  password_hash VARCHAR(255) NOT NULL COMMENT '비밀번호해시: 비밀번호를 일방향 암호화한 값. 원문은 저장하지 않는다(안전성 확보조치 기준 제7조)',
  password_changed_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '비밀번호변경일시: 비밀번호를 마지막으로 설정하거나 변경한 일시',
  login_failure_count INT NOT NULL DEFAULT 0 COMMENT '로그인실패횟수: 연속으로 로그인에 실패한 횟수. 로그인에 성공하면 0으로 되돌린다',
  locked_until_at DATETIME NULL COMMENT '잠금종료일시: 로그인 잠금이 풀리는 일시. 잠기지 않았으면 비어 있다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (member_id)
) ENGINE=InnoDB COMMENT='비밀번호';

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
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (member_verification_id),
  KEY idx_member_verification_member (member_id),
  KEY idx_member_verification_expiry (expires_at)
) ENGINE=InnoDB COMMENT='인증요청';

CREATE TABLE member_address (
  member_address_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '배송지번호: 배송지를 식별하는 일련번호',
  member_id BIGINT NOT NULL COMMENT '회원번호: 배송지를 등록한 회원의 번호',
  address_name VARCHAR(100) NOT NULL COMMENT '배송지명: 회원이 정한 배송지 이름(예: 집, 회사). 가입 때 입력한 주소는 ''기본 배송지''로 저장한다',
  recipient_name VARCHAR(500) NOT NULL COMMENT '수령인명: 받는 사람 이름. 암호화해 저장한다',
  recipient_mobile_phone_number VARCHAR(500) NOT NULL COMMENT '수령인휴대전화번호: 받는 사람 휴대전화 번호. 하이픈 없이 암호화해 저장한다(D72)',
  recipient_phone_number VARCHAR(500) NULL COMMENT '수령인전화번호: 받는 사람 일반전화 번호. 선택 입력이며 암호화해 저장한다',
  postal_code CHAR(5) NOT NULL COMMENT '우편번호: 다섯 자리 우편번호(예: 06236). 앞자리 0을 지키기 위해 문자로 저장한다',
  base_address VARCHAR(500) NOT NULL COMMENT '기본주소: 우편번호 검색으로 채워지는 주소. 암호화해 저장한다(Q5)',
  detail_address VARCHAR(500) NULL COMMENT '나머지주소: 동·호수 등 나머지 주소. 선택 입력이며 암호화해 저장한다(Q5)',
  is_default BOOLEAN NOT NULL DEFAULT false COMMENT '기본여부: 기본 배송지 여부. 회원마다 하나만 true',
  is_fixed BOOLEAN NOT NULL DEFAULT false COMMENT '고정여부: 고정 여부. true이면 최근 배송 주소로 자동 변경되지 않는다(현행 키르시의 주소록 고정)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (member_address_id),
  UNIQUE KEY uk_member_address_default ((CASE WHEN is_default THEN member_id END)),
  KEY idx_member_address_member (member_id)
) ENGINE=InnoDB COMMENT='배송지';

CREATE TABLE member_grade (
  member_grade_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '회원등급번호: 회원 등급을 식별하는 일련번호',
  member_grade_name VARCHAR(100) NOT NULL COMMENT '회원등급명: 화면에 표시되는 등급 이름(예: 일반, VIP)',
  minimum_purchase_amount INT NOT NULL DEFAULT 0 COMMENT '최소구매금액: 이 등급이 되기 위한 최소 구매 금액(원). 기본 등급은 0',
  calculation_month_count INT NULL COMMENT '산정개월수: 구매 금액을 합산하는 최근 개월 수(예: 6). 비어 있으면 전체 기간을 합산한다',
  extra_point_rate DECIMAL(4,1) NOT NULL DEFAULT 0 COMMENT '추가적립률: 구매 금액에 추가로 적립하는 비율(%, 예: 1.0). 쿠폰 등 다른 혜택은 혜택 영역에서 정한다',
  sort_sequence SMALLINT NOT NULL DEFAULT 0 COMMENT '정렬순번: 등급의 높낮이 순서. 숫자가 클수록 높은 등급',
  is_used BOOLEAN NOT NULL DEFAULT true COMMENT '사용여부: 등급 사용 여부. 쓰지 않는 등급은 삭제하지 않고 false로 변경한다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (member_grade_id),
  UNIQUE KEY uk_member_grade_member_grade_name (member_grade_name)
) ENGINE=InnoDB COMMENT='회원등급';

CREATE TABLE member_grade_history (
  member_id BIGINT NOT NULL COMMENT '회원번호: 등급이 적용된 회원의 번호',
  grade_start_at DATETIME(6) NOT NULL COMMENT '등급시작일시: 등급 적용을 시작한 일시',
  grade_end_at DATETIME(6) NULL COMMENT '등급종료일시: 등급 적용이 끝난 일시(이 시각 전까지 적용). 현재 등급이면 비어 있다',
  member_grade_id BIGINT NOT NULL COMMENT '회원등급번호: 해당 기간에 적용된 등급',
  grade_change_reason_code VARCHAR(30) NOT NULL COMMENT '등급변경사유코드: 변경 사유. JOIN 가입, REGULAR 정기 산정, MANUAL 관리자 조정 중 하나. 조정한 관리자는 created_by에 남는다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (member_id, grade_start_at),
  UNIQUE KEY uk_member_grade_current ((CASE WHEN grade_end_at IS NULL THEN member_id END)),
  KEY idx_member_grade_history_grade (member_grade_id)
) ENGINE=InnoDB COMMENT='회원등급이력';

CREATE TABLE member_status_history (
  member_id BIGINT NOT NULL COMMENT '회원번호: 상태가 변경된 회원의 번호',
  status_changed_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '상태변경일시: 상태가 변경된 일시',
  previous_status_code VARCHAR(30) NULL COMMENT '이전상태코드: 변경 전 회원 상태. 처음 가입한 경우 비어 있다',
  changed_status_code VARCHAR(30) NOT NULL COMMENT '이후상태코드: 변경 후 회원 상태',
  status_change_reason TEXT NULL COMMENT '상태변경사유: 변경 사유(예: 부정 구매로 정지). 정지할 때는 필수이며 개인정보를 적지 않는다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (member_id, status_changed_at)
) ENGINE=InnoDB COMMENT='회원상태이력';

CREATE TABLE terms (
  terms_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '약관번호: 약관 버전을 식별하는 일련번호',
  terms_type_code VARCHAR(30) NOT NULL COMMENT '약관유형코드: 약관 유형. USE 이용약관, PRIVACY 개인정보 수집·이용, AGE14 만 14세 이상 확인, GUEST_PRIVACY 비회원 개인정보, SMS 문자 수신, EMAIL 이메일 수신 중 하나(D78)',
  terms_version INT NOT NULL COMMENT '약관버전: 유형 안에서 1부터 증가하는 버전 번호',
  terms_title VARCHAR(100) NOT NULL COMMENT '약관제목: 화면에 표시되는 약관 제목',
  terms_content TEXT NOT NULL COMMENT '약관내용: 약관 전문. 시행 후에는 수정하지 않는다',
  is_required BOOLEAN NOT NULL COMMENT '필수여부: 필수 동의인지 여부. 가입의 USE·PRIVACY·AGE14와 비회원 주문의 USE·GUEST_PRIVACY·AGE14는 true, SMS·EMAIL은 false(D132)',
  effective_at DATETIME NOT NULL COMMENT '시행일시: 이 버전을 적용하기 시작한 일시. 같은 유형에서 시행일이 지난 가장 높은 버전이 현재 약관이다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (terms_id),
  UNIQUE KEY uk_terms_version (terms_type_code, terms_version)
) ENGINE=InnoDB COMMENT='약관';

CREATE TABLE member_terms_agreement (
  member_terms_agreement_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '동의이력번호: 동의 이력을 식별하는 일련번호',
  member_id BIGINT NOT NULL COMMENT '회원번호: 동의하거나 철회한 회원의 번호',
  terms_id BIGINT NOT NULL COMMENT '약관번호: 동의하거나 철회한 약관 버전의 번호',
  is_agreed BOOLEAN NOT NULL COMMENT '동의여부: true 동의(유지 확인 포함), false 철회·거부. 가장 최근 행이 현재 상태다',
  agreement_changed_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '동의변경일시: 동의·철회 의사를 표시한 일시',
  result_notified_at DATETIME NULL COMMENT '결과통지일시: SMS·이메일 수신 동의·철회의 처리 결과를 회원에게 알린 일시. 의사 표시일부터 14일 이내. 수신 동의가 아닌 약관은 비어 있다(정보통신망법 시행령 제62조의2, D78)',
  reconfirmed_at DATETIME NULL COMMENT '재확인일시: 수신 동의 여부를 2년마다 확인해 안내한 마지막 일시. 확인한 적이 없거나 수신 동의가 아니면 비어 있다(같은 영 제62조의3, D78)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (member_terms_agreement_id),
  UNIQUE KEY uk_member_terms_agreement (member_id, terms_id, agreement_changed_at),
  KEY idx_member_terms_agreement_terms (terms_id)
) ENGINE=InnoDB COMMENT='약관동의이력';

CREATE TABLE member_change_history (
  member_change_history_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '회원변경번호: 회원 정보 변경 이력을 식별하는 일련번호',
  member_id BIGINT NOT NULL COMMENT '회원번호: 정보가 변경된 회원의 번호',
  changed_item_code VARCHAR(30) NOT NULL COMMENT '변경항목코드: 변경한 항목. NAME 이름, MOBILE 휴대전화, EMAIL 이메일, BIRTH 생년월일, GENDER 성별, PASSWORD 비밀번호 중 하나',
  previous_value VARCHAR(500) NULL COMMENT '이전값: 변경 전 값. 암호화해 저장한다. 값이 없었거나 비밀번호이거나 탈퇴하면 비어 있다',
  changed_value VARCHAR(500) NULL COMMENT '이후값: 변경 후 값. 암호화해 저장한다. 값을 지웠거나 비밀번호이거나 탈퇴하면 비어 있다',
  changed_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '변경일시: 정보가 변경된 일시',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (member_change_history_id),
  KEY idx_member_change_member (member_id, changed_at)
) ENGINE=InnoDB COMMENT='회원정보변경이력';

CREATE TABLE login_history (
  login_history_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '로그인이력번호: 로그인 이력을 식별하는 일련번호',
  member_id BIGINT NULL COMMENT '회원번호: 로그인을 시도한 회원의 번호. 없는 아이디로 시도하면 비어 있다',
  login_method_code VARCHAR(30) NOT NULL COMMENT '로그인수단코드: 시도한 로그인 수단. ID, NAVER, KAKAO, GOOGLE 중 하나',
  login_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '로그인일시: 로그인을 시도한 일시',
  is_success BOOLEAN NOT NULL COMMENT '성공여부: 로그인에 성공하면 true, 실패하면 false',
  ip_address VARCHAR(45) NOT NULL COMMENT 'IP주소: 접속한 IP 주소(IPv4·IPv6). 개인정보로 다룬다',
  user_agent TEXT NULL COMMENT '사용자환경: 접속한 브라우저·기기 정보. 제공되지 않으면 비어 있다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (login_history_id),
  KEY idx_login_history_member (member_id, login_at),
  KEY idx_login_history_at (login_at)
) ENGINE=InnoDB COMMENT='로그인이력';

CREATE TABLE product_like (
  member_id BIGINT NOT NULL COMMENT '회원번호: 좋아요를 누른 회원의 번호',
  product_id BIGINT NOT NULL COMMENT '상품번호: 좋아요를 누른 상품의 번호. 누른 일시는 created_at을 사용한다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (member_id, product_id),
  KEY idx_product_like_product (product_id)
) ENGINE=InnoDB COMMENT='좋아요';

CREATE TABLE wishlist (
  member_id BIGINT NOT NULL COMMENT '회원번호: 상품을 담은 회원의 번호',
  product_id BIGINT NOT NULL COMMENT '상품번호: 담은 상품의 번호. 색상·사이즈는 담지 않으며 담은 일시는 created_at을 사용한다(D5)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (member_id, product_id),
  KEY idx_wishlist_product (product_id)
) ENGINE=InnoDB COMMENT='위시리스트';

CREATE TABLE restock_alert (
  restock_alert_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '재입고알림번호: 재입고 알림 신청을 식별하는 일련번호',
  member_id BIGINT NOT NULL COMMENT '회원번호: 알림을 신청한 회원의 번호. 회원만 신청할 수 있다(D17)',
  product_variant_id BIGINT NOT NULL COMMENT '단품번호: 재입고를 기다리는 단품(색상×사이즈)의 번호',
  requested_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '신청일시: 재입고 알림을 신청한 일시',
  notified_at DATETIME NULL COMMENT '알림일시: 재입고 알림을 보낸 일시. 아직 보내지 않았으면 비어 있다',
  canceled_at DATETIME NULL COMMENT '취소일시: 회원이 신청을 취소한 일시. 취소하지 않았으면 비어 있다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (restock_alert_id),
  UNIQUE KEY uk_restock_alert_waiting (product_variant_id, (CASE WHEN notified_at IS NULL AND canceled_at IS NULL THEN member_id END)),
  KEY idx_restock_alert_variant (product_variant_id)
) ENGINE=InnoDB COMMENT='재입고알림';

-- ===== 상품 (13개) =====
CREATE TABLE product (
  product_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '상품번호: 상품을 식별하는 일련번호. DB가 자동으로 부여한다(D50)',
  product_code VARCHAR(30) NOT NULL COMMENT '상품코드: 관리자가 등록하는 상품 품번(예: J6122KJK03). 공장·바코드 품번과 일치시키며 중복될 수 없다(D37)',
  product_name VARCHAR(100) NOT NULL COMMENT '상품명: 고객 화면에 표시되는 한글 상품명(예: 플레인 루즈핏 필드 자켓). 색상명은 넣지 않는다(D3)',
  product_english_name VARCHAR(100) NULL COMMENT '상품영문명: 영문 상품명(예: PLAIN LOOSE-FIT FIELD JACKET). 상세 화면 표시와 향후 해외 판매에 사용한다. 준비중 등록 시 비워 둘 수 있다(D21, D53)',
  product_description TEXT NULL COMMENT '상품설명: 상세 화면의 상품 설명(DETAIL). 디자인 특징·부자재 등을 기재하며 입력하지 않아도 된다',
  season_code VARCHAR(30) NULL COMMENT '시즌코드: 상품이 출시된 시즌(예: 26FW). 시즌별 판매·재고 분석에 사용한다(D57)',
  sale_status_code VARCHAR(30) NOT NULL DEFAULT 'READY' COMMENT '판매상태코드: 판매 상태. READY 준비중(비노출·구매 불가), ON_SALE 판매중, PAUSE 일시중지(노출·구매 불가), END 판매종료(목록 비노출) 중 하나(D7)',
  sale_start_at DATETIME NULL COMMENT '판매시작일시: 판매 개시 일시. 이 시각이 되면 준비중 상품이 자동으로 판매중으로 전환되며, 신상품 정렬 기준으로 사용한다(D12). 준비중일 때만 비어 있을 수 있다',
  sale_end_at DATETIME NULL COMMENT '판매종료일시: 판매 종료 예약 일시. 이 시각이 되면 판매중·일시중지 상품이 자동으로 판매종료로 전환된다. 비어 있으면 종료 예약 없이 계속 판매한다(D61)',
  representative_display_group_id BIGINT NULL COMMENT '대표진열묶음번호: 상세 화면 경로(홈 > OUTER > JACKET)에 쓰는 대표 카테고리. 상품이 진열된 카테고리 중 하나여야 한다(D55)',
  max_purchase_quantity INT NULL COMMENT '최대구매수량: 고객 1명이 이 상품을 구매할 수 있는 최대 수량. 회원은 누적 구매 수량(취소·반품 제외), 비회원은 한 주문 기준으로 주문 영역에서 검증한다. 비어 있으면 제한하지 않는다(D56, D60)',
  notice_type_code VARCHAR(30) NULL COMMENT '고시유형코드: 상품정보고시 품목. CLOTHING 의류, SHOES 구두/신발, BAG 가방, FASHION_ACC 패션잡화, BEDDING 침구류/커튼, ETC 기타 재화 중 하나(고시 제2022-15호). 준비중일 때만 비워 둘 수 있다(D68)',
  manufacture_company_name VARCHAR(100) NULL COMMENT '제조회사명: 상품정보고시 항목인 제조사명. 준비중일 때는 비워 둘 수 있으나 판매 개시 전 반드시 입력한다(D9, D58)',
  importer_name VARCHAR(100) NULL COMMENT '수입자명: 상품정보고시 항목인 수입자. 제조국이 KR이 아니면 필수이며 국내 제조품은 비워 둔다(D54, D59)',
  manufacture_country_code VARCHAR(30) NULL COMMENT '제조국가코드: 상품정보고시 항목인 제조국. ISO 국가 코드(KR 대한민국, CN 중국, VN 베트남 등)로 저장하고 화면에는 국가명을 표시한다(D9, D59)',
  manufacture_year_month CHAR(6) NULL COMMENT '제조연월: 상품정보고시 항목인 제조연월. YYYYMM 형식이며 재생산 시 관리자가 수정한다. 의류만 필수이며 준비중일 때는 비워 둘 수 있다(D36, D58, D70)',
  washing_method_content TEXT NULL COMMENT '세탁방법내용: 상품정보고시 항목인 세탁 방법 및 취급 시 주의사항. 신발·가방·잡화는 취급 시 주의사항을 기재한다. 기타 재화는 선택이며 준비중일 때는 비워 둘 수 있다(D9, D58)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (product_id),
  KEY idx_product_list (sale_status_code, sale_start_at),
  UNIQUE KEY uk_product_product_code (product_code)
) ENGINE=InnoDB COMMENT='상품';

CREATE TABLE product_variant (
  product_variant_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '단품번호: 단품(색상×사이즈 조합)을 식별하는 일련번호. 주문·장바구니·재고 이력이 이 번호를 참조한다(D32)',
  product_id BIGINT NOT NULL COMMENT '상품번호: 이 단품이 속한 상품의 번호',
  color_code VARCHAR(30) NOT NULL COMMENT '색상코드: 단품의 색상. code 테이블 COLR 그룹의 값(D26)',
  size_code VARCHAR(30) NOT NULL COMMENT '사이즈코드: 단품의 사이즈. code 테이블 SIZE 그룹의 값(D26)',
  product_variant_code VARCHAR(30) NOT NULL COMMENT '단품코드: 단품 품번. 상품코드+색상코드+사이즈코드로 자동 생성하며, 바코드에 사용하므로 생성 후 변경하지 않는다(D39)',
  stock_quantity INT NOT NULL DEFAULT 0 COMMENT '재고수량: 창고에 실제로 있는 개수(검수 중 반품·불량 포함). 송장을 뽑을 때 빼고 송장을 취소하면 되돌린다(D247, D251). 재고 변동 이력의 창고 ± 합계와 같다(D30)',
  reserved_quantity INT NOT NULL DEFAULT 0 COMMENT '잡아둔재고수량: 주문했지만 아직 송장을 뽑지 않은 개수와 받아 준 교환품 개수. 주문할 때 늘고, 송장을 뽑거나 출고 전에 취소하면 준다. 누가 잡았는지는 주문상품·반품상품에서 안다(D247, D255)',
  held_quantity INT NOT NULL DEFAULT 0 COMMENT '묶인재고수량: 창고에 있지만 팔 수 없는 개수: 검수 중 반품, 불량. 재고 변동 이력의 묶인 ± 합계와 같다(D252, D253)',
  stock_alert_quantity INT NULL COMMENT '재고알림기준수량: 팔 수 있는 개수가 이 개수 이하가 되면 관리자에게 알린다. 비어 있으면 알리지 않는다(발송은 알림 영역, D249)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (product_variant_id),
  UNIQUE KEY uk_product_variant_combo (product_id, color_code, size_code),
  UNIQUE KEY uk_product_variant_product_variant_code (product_variant_code)
) ENGINE=InnoDB COMMENT='단품';

CREATE TABLE product_image (
  product_id BIGINT NOT NULL COMMENT '상품번호: 이미지가 속한 상품의 번호',
  image_sequence SMALLINT NOT NULL COMMENT '이미지순번: 이미지 표시 순서. 1번이 목록·상세의 대표 이미지다',
  image_url VARCHAR(500) NOT NULL COMMENT '이미지URL: 이미지 파일이 저장된 주소(URL)',
  color_code VARCHAR(30) NULL COMMENT '색상코드: 이 이미지가 보여 주는 색상. 고객이 해당 색상을 선택하면 표시되며, 비어 있으면 모든 색상에 공통으로 표시한다(D41)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (product_id, image_sequence)
) ENGINE=InnoDB COMMENT='상품이미지';

CREATE TABLE product_measurement (
  product_id BIGINT NOT NULL COMMENT '상품번호: 실측 정보가 속한 상품의 번호',
  size_code VARCHAR(30) NOT NULL COMMENT '사이즈코드: 실측한 사이즈. code 테이블 SIZE 그룹의 값',
  measurement_part_code VARCHAR(30) NOT NULL COMMENT '실측부위코드: 측정 부위(총장·어깨·가슴·화장 등). code 테이블 MSR_PART 그룹의 값(D40)',
  measurement_length DECIMAL(5,1) NOT NULL COMMENT '실측길이: 해당 사이즈·부위의 실측 길이. 단위 cm, 소수점 첫째 자리까지',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (product_id, size_code, measurement_part_code)
) ENGINE=InnoDB COMMENT='상품실측';

CREATE TABLE product_material (
  product_id BIGINT NOT NULL COMMENT '상품번호: 소재 구성이 속한 상품의 번호',
  material_part_code VARCHAR(30) NOT NULL COMMENT '소재부위코드: 소재 부위(겉감·안감·배색). code 테이블 MATR_PART 그룹의 값(D40)',
  fiber_code VARCHAR(30) NOT NULL COMMENT '섬유코드: 섬유 종류(면·폴리에스터·울 등). code 테이블 FIBR 그룹의 값(D28)',
  material_rate SMALLINT NOT NULL COMMENT '소재비율: 해당 부위에서 이 섬유가 차지하는 혼용률(%). 부위별 합계는 100이어야 한다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (product_id, material_part_code, fiber_code)
) ENGINE=InnoDB COMMENT='상품소재';

CREATE TABLE product_price_history (
  product_id BIGINT NOT NULL COMMENT '상품번호: 가격이 적용되는 상품의 번호',
  price_start_at DATETIME(6) NOT NULL COMMENT '가격시작일시: 이 가격의 적용 시작 일시. 같은 상품의 적용 기간은 서로 겹칠 수 없다(D29)',
  price_end_at DATETIME(6) NULL COMMENT '가격종료일시: 이 가격의 적용 종료 일시(이 시각 전까지 적용). 비어 있으면 종료 없이 계속 적용한다',
  normal_price INT NOT NULL COMMENT '정상가격: 할인 전 정상 판매가(원)(D20)',
  discount_method_code VARCHAR(30) NOT NULL DEFAULT 'NONE' COMMENT '할인방법코드: 할인 방식. NONE 할인 없음, RATE 정률(%) 할인, PRICE 할인가 지정 중 하나(D4)',
  discount_rate SMALLINT NULL COMMENT '할인율: 정률 할인율(%). 할인 방식이 RATE일 때만 1~99의 정수로 입력한다(D35, D47). 할인가는 원 단위를 절사해 계산한다(D4)',
  discount_price INT NULL COMMENT '할인가격: 지정 할인가(원). 할인 방식이 PRICE일 때만 입력하며 정상가격보다 작아야 한다(D47)',
  worker_id BIGINT NULL COMMENT '작업자번호: 가격을 등록·변경한 관리자의 번호(관리자 영역)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (product_id, price_start_at)
) ENGINE=InnoDB COMMENT='상품가격이력';

CREATE TABLE sale_status_history (
  product_id BIGINT NOT NULL COMMENT '상품번호: 판매 상태가 변경된 상품의 번호',
  sale_status_changed_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '판매상태변경일시: 판매 상태가 변경된 일시',
  previous_sale_status_code VARCHAR(30) NULL COMMENT '이전판매상태코드: 변경 전 판매 상태. 상품을 처음 등록한 경우 비어 있다',
  changed_sale_status_code VARCHAR(30) NOT NULL COMMENT '이후판매상태코드: 변경 후 판매 상태',
  worker_id BIGINT NULL COMMENT '작업자번호: 판매 상태를 변경한 관리자의 번호. 판매 개시 일시 도래로 시스템이 자동 전환한 경우 비어 있다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (product_id, sale_status_changed_at)
) ENGINE=InnoDB COMMENT='판매상태이력';

CREATE TABLE stock_change_history (
  stock_change_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '재고변동번호: 재고 변동 이력을 식별하는 일련번호',
  product_variant_id BIGINT NOT NULL COMMENT '단품번호: 재고가 변동된 단품의 번호',
  stock_change_quantity INT NOT NULL DEFAULT 0 COMMENT '재고변동수량: 창고 개수의 변동. 증가는 +, 감소는 −, 창고 개수가 그대로면 0(검수 합격·불량 발견)',
  held_change_quantity INT NOT NULL DEFAULT 0 COMMENT '묶인재고변동수량: 묶인 개수의 변동. 반품 도착·불량 발견은 +, 검수 합격·불합격 반송·폐기는 −(D253)',
  stock_change_reason_code VARCHAR(30) NOT NULL COMMENT '재고변동사유코드: 변동 사유. IN 입고, OUT 출고, OUT_CNCL 송장취소, RTN 반품도착, RTN_OK 검수합격, RTN_BACK 불합격반송, DFCT 불량, DISP 폐기, ADJ 실사조정 중 하나(D14, D248, D253)',
  stock_changed_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '재고변동일시: 재고가 변동된 일시',
  order_id BIGINT NULL COMMENT '주문번호: 재고 변동과 관련된 주문의 번호(출고·송장취소·반품). 입고·불량·폐기·실사처럼 주문과 관련 없으면 비어 있다(D98)',
  worker_id BIGINT NULL COMMENT '작업자번호: 재고를 변동 처리한 관리자의 번호. 시스템이 처리했으면 비어 있다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (stock_change_id),
  KEY idx_stock_change_variant (product_variant_id, stock_changed_at),
  KEY idx_stock_change_order (order_id)
) ENGINE=InnoDB COMMENT='재고변동이력';

CREATE TABLE display_group (
  display_group_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '진열묶음번호: 진열 묶음(카테고리·기획전)을 식별하는 일련번호',
  display_group_name VARCHAR(100) NOT NULL COMMENT '진열묶음명: 메뉴·페이지에 표시되는 진열 묶음 이름(예: OUTER, JACKET, WINTER DROP)',
  display_type_code VARCHAR(30) NOT NULL COMMENT '진열유형코드: 진열 묶음 유형. CAT 카테고리, EXH 기획전 중 하나(D27)',
  parent_display_group_id BIGINT NULL COMMENT '상위진열묶음번호: 상위 진열 묶음 번호(예: JACKET의 상위는 OUTER). 최상위면 비어 있으며 3단계까지만 허용한다(D34, D258)',
  display_start_at DATETIME NULL COMMENT '진열시작일시: 기획전 노출 시작 일시. 카테고리는 비워 둔다',
  display_end_at DATETIME NULL COMMENT '진열종료일시: 기획전 노출 종료 일시. 카테고리는 비워 둔다',
  sort_sequence SMALLINT NOT NULL DEFAULT 0 COMMENT '정렬순번: 메뉴에서 진열 묶음이 표시되는 순서',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (display_group_id),
  KEY idx_display_group_parent (parent_display_group_id)
) ENGINE=InnoDB COMMENT='진열묶음';

CREATE TABLE display_product (
  display_group_id BIGINT NOT NULL COMMENT '진열묶음번호: 상품이 진열된 진열 묶음의 번호',
  product_id BIGINT NOT NULL COMMENT '상품번호: 진열된 상품의 번호. 한 상품을 여러 진열 묶음에 진열할 수 있다(D8)',
  display_sequence SMALLINT NOT NULL COMMENT '진열순번: 진열 묶음 안에서 상품이 표시되는 순서. 관리자가 지정하며 기본 정렬로 사용한다(D11)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (display_group_id, product_id),
  KEY idx_display_product_product (product_id)
) ENGINE=InnoDB COMMENT='진열상품';

CREATE TABLE product_link (
  product_id BIGINT NOT NULL COMMENT '상품번호: 상세 화면을 보고 있는 상품의 번호',
  linked_product_id BIGINT NOT NULL COMMENT '연결상품번호: 그 상품의 상세 화면에 함께 보일 상품의 번호. 자기 자신은 안 됨',
  product_link_type_code VARCHAR(30) NOT NULL COMMENT '상품연결종류코드: 연결 종류. STYLING 함께 스타일링 하나(시리즈는 기획전으로 담음, D259)',
  link_sequence SMALLINT NOT NULL COMMENT '연결순번: 같은 상품·같은 종류 안에서 화면에 보이는 순서. 관리자가 지정한다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (product_id, linked_product_id, product_link_type_code),
  KEY idx_product_link_linked (linked_product_id)
) ENGINE=InnoDB COMMENT='상품연결';

CREATE TABLE product_notice (
  product_id BIGINT NOT NULL COMMENT '상품번호: 고시 내용이 속한 상품의 번호',
  notice_item_code VARCHAR(30) NOT NULL COMMENT '고시항목코드: 고시 항목. KIND 종류, MATERIAL 소재, HEEL_HEIGHT 굽높이, COMPOSITION 제품구성, FUNCTIONAL 기능성 성적서·허가서, CERTIFICATION 인증·허가(KC 등)',
  notice_content TEXT NOT NULL COMMENT '고시내용: 항목의 내용(예: KIND 볼캡, HEEL_HEIGHT 5cm). 인증은 식별부호까지 글자로 기재한다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (product_id, notice_item_code)
) ENGINE=InnoDB COMMENT='상품고시';

CREATE TABLE common_notice (
  common_notice_id BIGINT NOT NULL DEFAULT 1 COMMENT '공통고시번호: 공통 고시 정보 번호. 한 행만 존재하므로 항상 1이다(D38)',
  quality_warranty_standard_content TEXT NOT NULL COMMENT '품질보증기준내용: 상품정보고시 항목인 품질보증기준. 모든 상품에 공통으로 표시한다(D38)',
  as_manager_name VARCHAR(100) NOT NULL COMMENT 'AS담당자명: 상품정보고시 항목인 A/S 책임자(담당 부서 또는 담당자명)',
  as_phone_number VARCHAR(20) NOT NULL COMMENT 'AS전화번호: 상품정보고시 항목인 A/S 책임자 전화번호',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (common_notice_id)
) ENGINE=InnoDB COMMENT='공통고시';

-- ===== 주문 (11개) =====
CREATE TABLE cart (
  cart_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '장바구니번호: 장바구니를 식별하는 일련번호. DB가 자동으로 부여한다(D104)',
  member_id BIGINT NULL COMMENT '회원번호: 장바구니 주인인 회원의 번호. 비회원 장바구니이면 비어 있다',
  guest_token_hash VARCHAR(255) NULL COMMENT '비회원식별해시: 비회원 브라우저 쿠키 값을 해시한 값. 회원 장바구니이면 비어 있다',
  expires_at DATETIME NULL COMMENT '만료일시: 비회원 장바구니를 삭제할 일시. 마지막으로 담거나 변경한 뒤 주문정책의 보관 일수를 더한다. 회원 장바구니이면 비어 있다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (cart_id),
  UNIQUE KEY uk_cart_member (member_id),
  UNIQUE KEY uk_cart_guest (guest_token_hash),
  KEY idx_cart_expiry (expires_at),
  CONSTRAINT ck_cart_owner CHECK ((member_id IS NULL) <> (guest_token_hash IS NULL)) /* 조건 1 */,
  CONSTRAINT ck_cart_guest_expires CHECK ((member_id IS NULL) = (expires_at IS NOT NULL)) /* 조건 3 */,
  CONSTRAINT ck_cart_token_text CHECK ((guest_token_hash IS NULL OR guest_token_hash REGEXP '[^[:space:]]')) /* 조건 44 */,
  CONSTRAINT ck_cart_expires CHECK (expires_at IS NULL OR expires_at > created_at) /* 조건 45 */
) ENGINE=InnoDB COMMENT='장바구니';

CREATE TABLE cart_item (
  cart_item_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '장바구니상품번호: 장바구니에 담은 상품을 식별하는 일련번호. DB가 자동으로 부여한다(D104)',
  cart_id BIGINT NOT NULL COMMENT '장바구니번호: 상품을 담은 장바구니의 번호',
  product_variant_id BIGINT NOT NULL COMMENT '단품번호: 담은 단품(색상×사이즈)의 번호. 옵션을 변경하면 다른 단품의 번호로 바뀐다',
  cart_quantity INT NOT NULL COMMENT '장바구니수량: 담은 수량. 가격·할인·합계는 저장하지 않고 조회할 때 계산한다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (cart_item_id),
  UNIQUE KEY uk_cart_item_variant (cart_id, product_variant_id),
  KEY idx_cart_item_variant (product_variant_id),
  CONSTRAINT ck_cart_item_quantity CHECK (cart_quantity >= 1) /* 조건 5 */
) ENGINE=InnoDB COMMENT='장바구니상품';

CREATE TABLE orders (
  order_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '주문번호: 주문을 식별하는 일련번호. DB가 자동으로 부여한다(D104)',
  order_number VARCHAR(30) NOT NULL COMMENT '고객용주문번호: 고객 화면에 표시하는 주문번호. 날짜+무작위 문자(예: 20261125-7K3F9Q)이며 하루 주문 수를 알 수 없다(D88)',
  order_request_key VARCHAR(64) NOT NULL COMMENT '주문요청키: 주문서 화면마다 만드는 무작위 키. 결제하기를 두 번 눌러도 한 번만 주문되게 한다(ORD-13)',
  ordered_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '주문일시: 결제하기를 누른 일시',
  order_channel_code VARCHAR(30) NOT NULL COMMENT '주문경로코드: 주문한 경로. PC, MOBILE 모바일 웹, APP 앱 중 하나. 저장하지 않으면 지난 주문은 알 수 없어 주문할 때 남긴다(D122)',
  payment_expires_at DATETIME NULL COMMENT '결제기한일시: 결제를 마쳐야 하는 일시. 주문할 때 고른 결제수단의 결제기한분수로 정하고 다른 수단으로 다시 시도해도 그대로 두며, 가상계좌를 발급하면 입금 기한으로 바꾼다(D142, D166). 적립금으로 전액 결제하면 비어 있다(D96)',
  member_id BIGINT NULL COMMENT '회원번호: 주문한 회원의 번호. 비회원 주문이면 비어 있다. 가입한 손님이 고르면 예전 비회원 주문에 채운다(D224)',
  member_linked_at DATETIME NULL COMMENT '회원연결일시: 비회원으로 한 주문을 가입한 손님이 골라 회원에 이어붙인 일시. 처음부터 회원 주문이거나 아직 비회원 주문이면 비어 있다. 붙인 뒤에는 바꾸지 않는다(D224, D225)',
  personal_data_removed_at DATETIME NULL COMMENT '개인정보제거일시: 비회원주문 줄과 주문배송지를 분리보관으로 옮기거나 파기하여 지운 일시. 지우지 않았으면 비어 있다(D108, D227)',
  normal_total_amount INT NOT NULL COMMENT '정상가합계금액: 할인 전 정상가의 합계(원). 예: 497000',
  product_discount_total_amount INT NOT NULL DEFAULT 0 COMMENT '상품할인합계금액: 상품 할인 금액의 합계(원). 예: 99400',
  coupon_discount_total_amount INT NOT NULL DEFAULT 0 COMMENT '쿠폰할인합계금액: 쿠폰 할인 금액의 합계(원). 비회원은 0',
  delivery_fee_amount INT NOT NULL DEFAULT 0 COMMENT '배송비금액: 주문 당시 기본 배송비(원). 배송비정책으로 정하며 무료이면 0',
  extra_delivery_fee_amount INT NOT NULL DEFAULT 0 COMMENT '추가배송비금액: 산간·도서 지역이라 더 받은 배송비(원). 추가배송비지역으로 정하며 무료 배송이어도 받는다. 없으면 0(DLV-12, D200)',
  used_point_amount INT NOT NULL DEFAULT 0 COMMENT '사용적립금액: 사용한 적립금(원). 상품 금액에만 사용하고 배송비에는 사용하지 않는다. 비회원은 0(D105)',
  expected_payment_amount INT NOT NULL COMMENT '결제예정금액: 실제로 결제할 금액(원). 예: 497000-99400=397600. 일부 취소해도 주문 당시 값을 유지한다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (order_id),
  UNIQUE KEY uk_orders_number (order_number),
  UNIQUE KEY uk_orders_request (order_request_key),
  KEY idx_orders_member (member_id, ordered_at),
  KEY idx_orders_ordered (ordered_at),
  KEY idx_orders_expiry (payment_expires_at),
  CONSTRAINT ck_orders_amounts CHECK (normal_total_amount >= 0 AND product_discount_total_amount >= 0 AND coupon_discount_total_amount >= 0 AND delivery_fee_amount >= 0 AND used_point_amount >= 0 AND expected_payment_amount >= 0 AND extra_delivery_fee_amount >= 0) /* 조건 17 */,
  CONSTRAINT ck_orders_expected_payment CHECK (expected_payment_amount = normal_total_amount - product_discount_total_amount - coupon_discount_total_amount - used_point_amount + delivery_fee_amount + extra_delivery_fee_amount) /* 조건 18 */,
  CONSTRAINT ck_orders_payment_expires CHECK (payment_expires_at IS NULL OR payment_expires_at > ordered_at) /* 조건 19 */,
  CONSTRAINT ck_orders_number_text CHECK ((order_number IS NULL OR order_number REGEXP '[^[:space:]]') AND (order_request_key IS NULL OR order_request_key REGEXP '[^[:space:]]')) /* 조건 27 */,
  CONSTRAINT ck_orders_payment_deadline CHECK ((expected_payment_amount > 0) = (payment_expires_at IS NOT NULL)) /* 조건 48 */,
  CONSTRAINT ck_orders_removed_at CHECK (personal_data_removed_at IS NULL OR personal_data_removed_at > ordered_at) /* 조건 49 */,
  CONSTRAINT ck_orders_linked_member CHECK (member_linked_at IS NULL OR member_id IS NOT NULL) /* 조건 219 */,
  CONSTRAINT ck_orders_linked_at CHECK (member_linked_at IS NULL OR member_linked_at > ordered_at) /* 조건 220 */,
  CONSTRAINT ck_orders_linked_before_removed CHECK (member_linked_at IS NULL OR personal_data_removed_at IS NULL OR member_linked_at < personal_data_removed_at) /* 조건 221 */,
  CONSTRAINT ck_orders_point_limit CHECK (used_point_amount <= normal_total_amount - product_discount_total_amount - coupon_discount_total_amount AND (member_id IS NOT NULL OR (used_point_amount = 0 AND coupon_discount_total_amount = 0))) /* 조건 52 */
) ENGINE=InnoDB COMMENT='주문';

CREATE TABLE order_item (
  order_item_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '주문상품번호: 주문상품을 식별하는 일련번호. DB가 자동으로 부여한다(D104)',
  order_id BIGINT NOT NULL COMMENT '주문번호: 이 상품이 속한 주문의 번호',
  product_variant_id BIGINT NOT NULL COMMENT '단품번호: 주문한 단품(색상×사이즈)의 번호',
  origin_order_item_id BIGINT NULL COMMENT '원주문상품번호: 일부 수량을 취소해 나눈 줄이면 원래 줄의 번호. 나눈 줄이 아니면 비어 있다(D89)',
  product_name VARCHAR(100) NOT NULL COMMENT '상품명: 주문 당시 상품명. 상품명을 변경해도 바뀌지 않는다(D88)',
  color_name VARCHAR(100) NOT NULL COMMENT '색상명: 주문 당시 색상 이름(예: 블랙)',
  size_name VARCHAR(100) NOT NULL COMMENT '사이즈명: 주문 당시 사이즈 이름(예: M)',
  product_variant_code VARCHAR(30) NOT NULL COMMENT '단품코드: 주문 당시 단품 품번. 출고와 바코드 확인에 사용한다',
  order_quantity INT NOT NULL COMMENT '주문수량: 주문한 수량. 일부 취소로 줄을 나누면 나눈 만큼 줄어든다',
  normal_unit_price INT NOT NULL COMMENT '정상단가: 주문 당시 1개의 정상가(원). 예: 79000',
  sale_unit_price INT NOT NULL COMMENT '판매단가: 주문 당시 1개의 할인 판매가(원). 예: 63200',
  product_discount_amount INT NOT NULL DEFAULT 0 COMMENT '상품할인금액: (정상단가-판매단가)×수량(원). 예: 15800',
  coupon_discount_amount INT NOT NULL DEFAULT 0 COMMENT '쿠폰할인금액: 이 상품에 나눈 쿠폰 할인(원)',
  point_discount_amount INT NOT NULL DEFAULT 0 COMMENT '적립금사용금액: 이 상품에 나눈 적립금 사용액(원)',
  order_item_payment_amount INT NOT NULL COMMENT '주문상품결제금액: 이 상품에 실제로 내는 금액(원). 환불 금액의 기준이 된다',
  expected_product_point_amount INT NOT NULL DEFAULT 0 COMMENT '상품적립예정금액: 상품마다 정한 기준으로 구매확정 때 적립할 금액(원). 계산 규칙은 포인트 영역에서 정한다(D123)',
  expected_member_point_amount INT NOT NULL DEFAULT 0 COMMENT '회원적립예정금액: 회원 등급에 따라 구매확정 때 적립할 금액(원). 비회원은 0. 계산 규칙은 포인트 영역에서 정한다(D123)',
  expected_coupon_point_amount INT NOT NULL DEFAULT 0 COMMENT '쿠폰적립예정금액: 적립 쿠폰으로 구매확정 때 적립할 금액(원). 비회원은 0. 쿠폰이 없으면 0(D123)',
  order_item_status_code VARCHAR(30) NOT NULL DEFAULT 'PENDING' COMMENT '주문상품상태코드: 현재 상태. PENDING 입금전, PREPARING 배송준비중, BACKORDERED 재고대기, SHIPPING 배송중, DELIVERED 배송완료, CONFIRMED 구매확정, CANCELED 취소, EXCHANGED 교환, RETURNED 반품 중 하나(D83, D106, D257)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (order_item_id),
  UNIQUE KEY uk_order_item_variant (order_id, (CASE WHEN origin_order_item_id IS NULL THEN product_variant_id END)),
  KEY idx_order_item_order (order_id),
  KEY idx_order_item_variant (product_variant_id),
  KEY idx_order_item_origin (origin_order_item_id),
  KEY idx_order_item_status (order_item_status_code),
  CONSTRAINT ck_order_item_amounts CHECK (order_quantity >= 1 AND normal_unit_price >= 0 AND sale_unit_price >= 0 AND product_discount_amount >= 0 AND coupon_discount_amount >= 0 AND point_discount_amount >= 0 AND order_item_payment_amount >= 0 AND expected_product_point_amount >= 0 AND expected_member_point_amount >= 0 AND expected_coupon_point_amount >= 0) /* 조건 20 */,
  CONSTRAINT ck_order_item_sale_price CHECK (sale_unit_price <= normal_unit_price) /* 조건 21 */,
  CONSTRAINT ck_order_item_product_discount CHECK (product_discount_amount = (normal_unit_price - sale_unit_price) * order_quantity) /* 조건 22 */,
  CONSTRAINT ck_order_item_payment CHECK (order_item_payment_amount = sale_unit_price * order_quantity - coupon_discount_amount - point_discount_amount) /* 조건 23 */,
  CONSTRAINT ck_order_item_text CHECK ((product_name IS NULL OR product_name REGEXP '[^[:space:]]') AND (color_name IS NULL OR color_name REGEXP '[^[:space:]]') AND (size_name IS NULL OR size_name REGEXP '[^[:space:]]') AND (product_variant_code IS NULL OR product_variant_code REGEXP '[^[:space:]]')) /* 조건 27 */
) ENGINE=InnoDB COMMENT='주문상품';

CREATE TABLE order_item_status_history (
  order_item_status_history_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '상태이력번호: 상태 이력을 식별하는 일련번호. DB가 자동으로 부여한다(D104)',
  order_item_id BIGINT NOT NULL COMMENT '주문상품번호: 상태가 바뀐 주문상품의 번호',
  previous_status_code VARCHAR(30) NULL COMMENT '이전상태코드: 변경 전 상태. 줄이 처음 생겼을 때의 첫 이력이면 비어 있다',
  changed_status_code VARCHAR(30) NOT NULL COMMENT '이후상태코드: 변경 후 상태',
  status_changed_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '상태변경일시: 상태가 변경된 일시. 같은 초의 순서도 구분하기 위해 100만분의 1초까지 저장한다(D110)',
  change_actor_code VARCHAR(30) NOT NULL COMMENT '변경주체코드: 상태를 바꾼 쪽. CUSTOMER 고객, ADMIN 관리자, SYSTEM 시스템 중 하나. 관리자이면 작업자번호를 함께 남긴다(D100, D124)',
  worker_id BIGINT NULL COMMENT '작업자번호: 상태를 바꾼 관리자(작업자)의 번호. 관리자가 바꾼 이력에만 있고 고객·시스템이면 비어 있다(D124)',
  change_reason_code VARCHAR(30) NULL COMMENT '변경사유코드: 변경 사유. CHANGE_OF_MIND 단순변심, OUT_OF_STOCK 품절, PAYMENT_EXPIRED 결제기한 지남, ETC 기타 중 하나. 정상 진행이면 비어 있다',
  change_reason_content TEXT NULL COMMENT '변경사유내용: 사유의 자세한 설명. 입력하지 않아도 된다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (order_item_status_history_id),
  KEY idx_order_item_status_history (order_item_id, status_changed_at),
  CONSTRAINT ck_order_item_status_history_status CHECK (previous_status_code IS NULL OR previous_status_code <> changed_status_code) /* 조건 24 */,
  CONSTRAINT ck_order_item_status_history_reason_text CHECK ((change_reason_content IS NULL OR change_reason_content REGEXP '[^[:space:]]')) /* 조건 27 */,
  CONSTRAINT ck_order_item_status_history_worker CHECK ((change_actor_code = 'ADMIN') = (worker_id IS NOT NULL)) /* 조건 61 */,
  CONSTRAINT ck_order_item_status_history_cancel_reason CHECK (changed_status_code <> 'CANCELED' OR change_reason_code IS NOT NULL) /* 조건 62 */,
  CONSTRAINT ck_order_item_status_history_etc_reason CHECK (change_reason_code IS NULL OR change_reason_code <> 'ETC' OR change_reason_content IS NOT NULL) /* 조건 63 */
) ENGINE=InnoDB COMMENT='주문상품상태이력';

CREATE TABLE order_address (
  order_id BIGINT NOT NULL COMMENT '주문번호: 배송지가 속한 주문의 번호(1:1)',
  recipient_name VARCHAR(500) NOT NULL COMMENT '수령인명: 받는 사람 이름(암호화). 주문자와 다를 수 있다',
  recipient_mobile_phone_number VARCHAR(500) NOT NULL COMMENT '수령인휴대전화번호: 받는 사람 휴대전화 번호(암호화). 필수(D91)',
  recipient_phone_number VARCHAR(500) NULL COMMENT '수령인전화번호: 받는 사람 일반전화 번호(암호화). 선택 입력이며 입력하지 않으면 비어 있다(D91)',
  postal_code CHAR(5) NOT NULL COMMENT '우편번호: 다섯 자리 우편번호(예: 06236)',
  base_address VARCHAR(500) NOT NULL COMMENT '기본주소: 우편번호 검색으로 채워지는 주소(암호화)',
  detail_address VARCHAR(500) NULL COMMENT '나머지주소: 동·호수 등 나머지 주소(암호화). 선택 입력이며 입력하지 않으면 비어 있다',
  delivery_message VARCHAR(500) NULL COMMENT '배송메시지: 배송 요청 사항(암호화). 입력은 100자까지이며 입력하지 않으면 비어 있다(D104)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (order_id),
  CONSTRAINT ck_order_address_postal_code CHECK (postal_code REGEXP '^[0-9]{5}$') /* 조건 26 */,
  CONSTRAINT ck_order_address_text CHECK ((recipient_name IS NULL OR recipient_name REGEXP '[^[:space:]]') AND (recipient_mobile_phone_number IS NULL OR recipient_mobile_phone_number REGEXP '[^[:space:]]') AND (recipient_phone_number IS NULL OR recipient_phone_number REGEXP '[^[:space:]]') AND (base_address IS NULL OR base_address REGEXP '[^[:space:]]') AND (detail_address IS NULL OR detail_address REGEXP '[^[:space:]]') AND (delivery_message IS NULL OR delivery_message REGEXP '[^[:space:]]')) /* 조건 66 */
) ENGINE=InnoDB COMMENT='주문배송지';

CREATE TABLE order_terms_agreement (
  order_id BIGINT NOT NULL COMMENT '주문번호: 동의한 비회원 주문의 번호',
  terms_id BIGINT NOT NULL COMMENT '약관번호: 동의한 약관 버전의 번호(이용약관, 비회원 개인정보, 14세 이상 확인)',
  agreed_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '동의일시: 약관에 동의한 일시',
  revoked_at DATETIME NULL COMMENT '철회일시: 비회원이 이 동의를 철회한 일시. 진행 중인 주문은 끝난 뒤 분리보관하므로 철회한 때를 먼저 남긴다. 철회하지 않았으면 비어 있다(D102, D135)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (order_id, terms_id),
  KEY idx_order_terms_agreement_terms (terms_id),
  CONSTRAINT ck_order_terms_agreement_revoked_at CHECK (revoked_at IS NULL OR revoked_at > agreed_at) /* 조건 84 */
) ENGINE=InnoDB COMMENT='주문약관동의';

CREATE TABLE order_memo (
  order_memo_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '주문메모번호: 주문 메모를 식별하는 일련번호. DB가 자동으로 부여한다(D104)',
  order_id BIGINT NOT NULL COMMENT '주문번호: 메모를 남긴 주문의 번호',
  memo_writer_id BIGINT NOT NULL COMMENT '메모작성자번호: 메모를 남긴 사람(상담사 또는 관리자)의 번호. 상담사인지 관리자인지는 관리자 영역의 역할로 구분한다(D111)',
  memo_content TEXT NOT NULL COMMENT '메모내용: 상담사 또는 관리자가 남긴 메모. 고객에게 보이지 않는다. 쓴 일시는 created_at을 사용한다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (order_memo_id),
  KEY idx_order_memo_order (order_id),
  CONSTRAINT ck_order_memo_content_text CHECK ((memo_content IS NULL OR memo_content REGEXP '[^[:space:]]')) /* 조건 27 */
) ENGINE=InnoDB COMMENT='주문메모';

CREATE TABLE order_archive (
  order_id BIGINT NOT NULL COMMENT '주문번호: 정보를 분리한 주문의 번호(1:1)',
  archive_reason_code VARCHAR(30) NOT NULL COMMENT '보관사유코드: 분리보관 사유. WITHDRAWN 탈퇴, CONSENT_REVOKED 동의철회 중 하나',
  archived_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '보관일시: 주문에서 이곳으로 옮긴 일시. 진행 중이던 주문은 끝난 뒤에 옮긴다(D102)',
  retention_until_date DATE NOT NULL COMMENT '보존기한일자: 파기할 날짜. 주문이 끝난 날(조건 227) + 5년(시작일은 법 확인 필요)',
  orderer_name VARCHAR(500) NOT NULL COMMENT '주문자명: 주문자의 이름(암호화). 이름이 없는 회원은 받는 분의 이름(조건 47, D227)',
  orderer_mobile_phone_number VARCHAR(500) NOT NULL COMMENT '주문자휴대전화번호: 주문자의 휴대전화 번호(암호화)',
  orderer_mobile_phone_hash VARCHAR(255) NOT NULL COMMENT '주문자휴대전화해시: 주문자 휴대전화 번호를 비밀 키로 해시한 값. 주문번호를 모르는 사람의 보관 주문을 휴대전화로 찾을 때 사용한다(D134)',
  orderer_email VARCHAR(500) NULL COMMENT '주문자이메일: 주문자의 이메일(암호화). 비회원은 항상 있고, 이메일 없이 가입한 회원(소셜)은 비어 있다(D128, D227)',
  recipient_name VARCHAR(500) NOT NULL COMMENT '수령인명: 받는 사람 이름(암호화). 주문배송지에서 옮긴 값',
  recipient_mobile_phone_number VARCHAR(500) NOT NULL COMMENT '수령인휴대전화번호: 받는 사람 휴대전화 번호(암호화). 필수(D91)',
  recipient_phone_number VARCHAR(500) NULL COMMENT '수령인전화번호: 받는 사람 일반전화 번호(암호화). 선택 입력이며 입력하지 않으면 비어 있다(D91)',
  postal_code CHAR(5) NOT NULL COMMENT '우편번호: 다섯 자리 우편번호(예: 06236)',
  base_address VARCHAR(500) NOT NULL COMMENT '기본주소: 우편번호 검색으로 채워지는 주소(암호화)',
  detail_address VARCHAR(500) NULL COMMENT '나머지주소: 동·호수 등 나머지 주소(암호화). 선택 입력이며 입력하지 않으면 비어 있다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (order_id),
  KEY idx_order_archive_retention (retention_until_date),
  KEY idx_order_archive_mobile (orderer_mobile_phone_hash),
  CONSTRAINT ck_order_archive_postal_code CHECK (postal_code REGEXP '^[0-9]{5}$') /* 조건 26 */,
  CONSTRAINT ck_order_archive_retention CHECK (retention_until_date > DATE(archived_at)) /* 조건 77 */,
  CONSTRAINT ck_order_archive_text CHECK ((orderer_name IS NULL OR orderer_name REGEXP '[^[:space:]]') AND (orderer_mobile_phone_number IS NULL OR orderer_mobile_phone_number REGEXP '[^[:space:]]') AND (orderer_mobile_phone_hash IS NULL OR orderer_mobile_phone_hash REGEXP '[^[:space:]]') AND (orderer_email IS NULL OR orderer_email REGEXP '[^[:space:]]') AND (recipient_name IS NULL OR recipient_name REGEXP '[^[:space:]]') AND (recipient_mobile_phone_number IS NULL OR recipient_mobile_phone_number REGEXP '[^[:space:]]') AND (recipient_phone_number IS NULL OR recipient_phone_number REGEXP '[^[:space:]]') AND (base_address IS NULL OR base_address REGEXP '[^[:space:]]') AND (detail_address IS NULL OR detail_address REGEXP '[^[:space:]]')) /* 조건 78 */
) ENGINE=InnoDB COMMENT='주문분리보관';

CREATE TABLE order_policy (
  order_policy_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '주문정책번호: 주문 정책을 식별하는 일련번호. DB가 자동으로 부여한다(D104)',
  policy_start_at DATETIME NOT NULL COMMENT '정책시작일시: 이 기준을 적용하기 시작한 일시. 주문일시 이전의 가장 늦은 행이 그 주문의 정책이다',
  auto_confirm_day_count INT NOT NULL COMMENT '자동구매확정일수: 배송완료 뒤 자동으로 구매확정하는 일수(처음 값 7)(D103)',
  guest_cart_keep_day_count INT NOT NULL COMMENT '비회원장바구니보관일수: 비회원 장바구니를 보관하는 일수(처음 값 30)(D103)',
  unpaid_order_keep_day_count INT NOT NULL COMMENT '미결제주문보관일수: 결제 없이 자동 취소된 주문의 개인정보를 보관하는 일수(처음 값 30)(D121, D130)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (order_policy_id),
  UNIQUE KEY uk_order_policy_start (policy_start_at),
  CONSTRAINT ck_order_policy_days CHECK (auto_confirm_day_count >= 1 AND guest_cart_keep_day_count >= 1 AND unpaid_order_keep_day_count >= 1) /* 조건 25 */,
  CONSTRAINT ck_order_policy_start CHECK (policy_start_at > created_at) /* 조건 81 */
) ENGINE=InnoDB COMMENT='주문정책';

CREATE TABLE guest_order (
  order_id BIGINT NOT NULL COMMENT '주문번호: 비회원 주문의 번호(1:1)',
  orderer_name VARCHAR(500) NOT NULL COMMENT '주문자명: 주문한 비회원의 이름(주문 당시 값, 암호화). 주문서에 주문자 칸이 없어 받는 분의 이름을 복사한다(조건 47). 주문할 때 필수',
  orderer_mobile_phone_number VARCHAR(500) NOT NULL COMMENT '주문자휴대전화번호: 주문한 비회원의 휴대전화 번호(암호화). 받는 분의 휴대전화를 복사한다(조건 47). 주문할 때 필수',
  orderer_mobile_phone_hash VARCHAR(255) NOT NULL COMMENT '주문자휴대전화해시: 주문자 휴대전화 번호를 비밀 키로 해시한 값. 관리자가 연락처로 검색할 때 사용한다(D99)',
  orderer_email VARCHAR(500) NOT NULL COMMENT '주문자이메일: 주문 처리 과정을 안내할 이메일(암호화). 주문할 때 필수',
  guest_password_hash VARCHAR(255) NOT NULL COMMENT '조회비밀번호해시: 비회원 주문 조회 비밀번호를 해시한 값(D86)',
  guest_lookup_failure_count INT NOT NULL DEFAULT 0 COMMENT '조회실패횟수: 비회원 조회 비밀번호를 연속으로 틀린 횟수. 조회에 성공하면 0으로 되돌린다',
  guest_lookup_locked_until_at DATETIME NULL COMMENT '조회잠금종료일시: 비회원 주문 조회 잠금이 풀리는 일시. 5번 연속 틀린 때 + 30분(조건 40, D230). 잠기지 않았으면 비어 있다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (order_id),
  KEY idx_guest_order_mobile (orderer_mobile_phone_hash),
  CONSTRAINT ck_guest_order_failure_count CHECK (guest_lookup_failure_count >= 0) /* 조건 223 */,
  CONSTRAINT ck_guest_order_text CHECK ((orderer_name IS NULL OR orderer_name REGEXP '[^[:space:]]') AND (orderer_mobile_phone_number IS NULL OR orderer_mobile_phone_number REGEXP '[^[:space:]]') AND (orderer_mobile_phone_hash IS NULL OR orderer_mobile_phone_hash REGEXP '[^[:space:]]') AND (orderer_email IS NULL OR orderer_email REGEXP '[^[:space:]]') AND (guest_password_hash IS NULL OR guest_password_hash REGEXP '[^[:space:]]')) /* 조건 224 */
) ENGINE=InnoDB COMMENT='비회원주문';

-- ===== 결제 (15개) =====
CREATE TABLE payment_collection (
  payment_collection_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '결제수납번호: 받을 돈 1건을 식별하는 일련번호. DB가 자동으로 부여한다(D141)',
  order_id BIGINT NOT NULL COMMENT '주문번호: 받을 돈이 속한 주문의 번호',
  collection_reason_code VARCHAR(30) NOT NULL COMMENT '수납사유코드: 받는 까닭. ORDER 주문 결제, EXCHANGE_DELIVERY 교환 왕복 배송비, EXTRA_DELIVERY 결제 뒤 배송지 변경에 따른 추가배송비 중 하나. ORDER는 주문마다 하나(D220)',
  collection_amount INT NOT NULL COMMENT '수납금액: 받을 금액(원). ORDER이면 주문의 결제예정금액과 같고, EXCHANGE_DELIVERY이면 반품요청의 교환왕복배송비금액과 같다. 예: 6000(D222)',
  return_request_id BIGINT NULL COMMENT '반품요청번호: 교환 왕복 배송비를 받는 반품요청(교환)의 번호. EXCHANGE_DELIVERY가 아니면 비어 있다(D220)',
  collection_status_code VARCHAR(30) NOT NULL DEFAULT 'PENDING' COMMENT '수납상태코드: 현재 상태. PENDING 대기, PAID 완료, CANCELED 취소, EXPIRED 기한만료 중 하나. 결제가 완료(가상계좌는 입금)되면 같은 트랜잭션에서 PAID로 바꾼다. 완료 뒤 돌려주는 돈은 환불·결제취소가 맡고 상태는 PAID 그대로다(D222)',
  collection_due_at DATETIME NULL COMMENT '납부기한일시: 추가 결제(EXCHANGE_DELIVERY·EXTRA_DELIVERY)를 내야 하는 기한(제안값: 만든 일시 + 3일). ORDER이면 주문의 결제기한(orders.payment_expires_at)을 따르므로 비어 있다(D220)',
  collection_completed_at DATETIME NULL COMMENT '수납완료일시: 수납이 완료된 일시. 결제가 승인(가상계좌는 입금)된 때와 같다. 완료되지 않았으면 비어 있다(D238, Medusa PaymentCollection.completed_at)',
  collection_canceled_at DATETIME NULL COMMENT '수납취소일시: 수납을 취소한 일시(입금 전 주문 취소, 교환 철회). 취소되지 않았으면 비어 있다. 기한만료된 때는 납부기한일시·주문 결제기한으로 안다(D238)',
  worker_id BIGINT NULL COMMENT '작업자번호: 추가 수납을 만든 관리자의 번호. 고객 주문이나 시스템이 만들었으면 비어 있다(D220)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (payment_collection_id),
  UNIQUE KEY uk_payment_collection_order ((CASE WHEN collection_reason_code = 'ORDER' THEN order_id END)),
  KEY idx_payment_collection_order (order_id),
  KEY idx_payment_collection_due (collection_status_code, collection_due_at),
  KEY idx_payment_collection_return (return_request_id)
) ENGINE=InnoDB COMMENT='결제수납';

CREATE TABLE payment (
  payment_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '결제번호: 결제 시도를 식별하는 일련번호. DB가 자동으로 부여한다(D141)',
  payment_collection_id BIGINT NOT NULL COMMENT '결제수납번호: 이 결제로 내는 받을 돈(결제수납)의 번호. 주문은 결제수납을 거쳐 찾는다. 다시 시도하면 같은 수납에 줄이 늘어난다(D219)',
  payment_request_key VARCHAR(64) NOT NULL COMMENT '결제요청키: 시도마다 우리가 만드는 무작위 키. 대행사에 주문 식별값으로 보내고 두 번 처리되지 않게 막는다(PAY-05)',
  payment_provider_merchant_id BIGINT NOT NULL COMMENT '결제대행사상점번호: 결제를 요청한 대행사 상점(MID). 결제 요청 일시에 쓰던 상점이며 취소·조회도 이 상점으로 한다(D244)',
  provider_payment_key VARCHAR(200) NULL COMMENT '대행사결제키: 대행사가 부여한 결제 번호. 대행사에 전달되기 전에는 비어 있다',
  payment_method_code VARCHAR(30) NOT NULL COMMENT '결제수단코드: 고른 결제수단. CARD 카드, TRANSFER 계좌이체, VIRTUAL_ACCOUNT 가상계좌, KAKAOPAY, TOSSPAY, PAYCO, NAVERPAY 중 하나',
  payment_status_code VARCHAR(30) NOT NULL DEFAULT 'READY' COMMENT '결제상태코드: 현재 상태. READY 준비, IN_PROGRESS 승인중, WAITING_DEPOSIT 입금대기, PAID 완료, PARTIAL_CANCELED 일부취소, CANCELED 전체취소, FAILED 실패, EXPIRED 기한만료, VOIDED 입금전취소 중 하나',
  is_escrow BOOLEAN NOT NULL DEFAULT false COMMENT '에스크로여부: 에스크로로 결제했으면 true. 계좌이체·가상계좌에서 고객이 고른다. 추가 결제(수납사유가 ORDER가 아님)는 에스크로를 쓰지 않는다(PAY-09, D222)',
  provider_escrow_key VARCHAR(200) NULL COMMENT '대행사에스크로키: 대행사가 에스크로 거래에 붙인 번호. 에스크로가 아니거나 아직 거래가 열리지 않았으면(가상계좌 입금 전) 비어 있다(D174)',
  escrow_status_code VARCHAR(30) NULL COMMENT '에스크로상태코드: 대행사가 알려 준 에스크로 진행 상태. IN_PROGRESS 진행, CANCEL_REQUESTED 취소요청, CONFIRMED 구매확정, CANCELED 취소 중 하나. 에스크로키가 없으면 비어 있다(D174)',
  escrow_confirmed_at DATETIME NULL COMMENT '에스크로확정일시: 고객이 대행사에서 구매를 확정한 일시. 우리 쇼핑몰의 구매확정과 따로 남긴다. 에스크로가 아니거나 확정 전이면 비어 있다(D161, D174)',
  requested_payment_amount INT NOT NULL COMMENT '결제요청금액: 대행사에 결제를 요청한 금액(원). 결제수납의 수납금액과 같다(주문 결제이면 주문의 결제예정금액). 예: 397600(D219)',
  approved_payment_amount INT NULL COMMENT '결제승인금액: 대행사가 승인한 금액(원). 즉시할인을 빼기 전 금액이며 승인되지 않았으면 비어 있다(토스 문서: 카드 금액에 즉시할인 포함, Q111)',
  instant_discount_amount INT NOT NULL DEFAULT 0 COMMENT '즉시할인금액: 카드사·은행이 바로 깎아 준 금액(원). 없으면 0(D152)',
  canceled_total_amount INT NOT NULL DEFAULT 0 COMMENT '취소합계금액: 완료한 취소 금액의 합(원). 없으면 0(D148)',
  is_partial_cancelable BOOLEAN NULL COMMENT '부분취소가능여부: 대행사가 알려 준 일부 취소 가능 여부. false이면 전체 취소만 된다(예: 구매확정 전 에스크로, RFD-17). 승인되지 않았으면 비어 있다(토스 isPartialCancelable, D180)',
  payment_bank_code VARCHAR(30) NULL COMMENT '결제은행코드: 계좌이체한 은행. 계좌이체가 아니면 비어 있다(D140)',
  payment_requested_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '결제요청일시: 결제하기를 누른 일시',
  payment_approved_at DATETIME NULL COMMENT '결제승인일시: 대행사가 승인한 일시. 가상계좌는 입금된 일시. 승인되지 않았으면 비어 있다',
  payment_failed_at DATETIME NULL COMMENT '결제실패일시: 결제가 실패한 일시. 실패하지 않았으면 비어 있다(D172)',
  payment_expired_at DATETIME NULL COMMENT '결제만료일시: 기한이 지나 기한만료로 바뀐 일시. 기한만료가 아니면 비어 있다(D172)',
  payment_failure_code VARCHAR(200) NULL COMMENT '결제실패코드: 대행사가 준 실패 코드. 실패하지 않았으면 비어 있다',
  payment_failure_content TEXT NULL COMMENT '결제실패내용: 대행사가 준 실패 이유(예: 한도 초과). 실패하지 않았으면 비어 있다',
  sales_slip_url VARCHAR(500) NULL COMMENT '매출전표주소: 고객이 매출전표를 보는 주소(PAY-10). 없으면 비어 있다',
  payment_ip_address VARCHAR(45) NULL COMMENT '결제접속IP주소: 결제하기를 누른 고객의 IP 주소(IPv4·IPv6). 의심 결제를 보류할 근거로 쓴다. 개인정보라 결제요청일시 + 90일이 지나거나 탈퇴·동의 철회하면 비운다(90일은 제안값, D245)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (payment_id),
  KEY idx_payment_ip_destroy (payment_requested_at),
  UNIQUE KEY uk_payment_request (payment_request_key),
  UNIQUE KEY uk_payment_provider_key (payment_provider_merchant_id, provider_payment_key),
  UNIQUE KEY uk_payment_active ((CASE WHEN payment_status_code IN ('IN_PROGRESS','WAITING_DEPOSIT','PAID','PARTIAL_CANCELED') THEN payment_collection_id END)),
  KEY idx_payment_collection (payment_collection_id, payment_requested_at),
  KEY idx_payment_status (payment_status_code, payment_requested_at)
) ENGINE=InnoDB COMMENT='결제';

CREATE TABLE payment_policy (
  payment_policy_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '결제정책번호: 결제정책을 식별하는 일련번호. DB가 자동으로 부여한다(D141)',
  payment_method_code VARCHAR(30) NOT NULL COMMENT '결제수단코드: 이 기한을 적용하는 결제수단',
  policy_start_at DATETIME NOT NULL COMMENT '정책시작일시: 이 기준을 적용하기 시작하는 일시. 결제기한분수는 주문한 일시, 입금기한분수는 발급한 일시로 찾는다',
  payment_limit_minute_count INT NOT NULL COMMENT '결제기한분수: 주문한 뒤 결제를 마치거나 가상계좌를 발급할 때까지의 시간(분). 처음 값은 30(D166)',
  deposit_limit_minute_count INT NULL COMMENT '입금기한분수: 가상계좌를 발급한 뒤 입금할 때까지의 시간(분). 가상계좌만 필수이고 처음 값은 1440. 그 밖의 수단은 비어 있다(D166)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (payment_policy_id),
  UNIQUE KEY uk_payment_policy_start (payment_method_code, policy_start_at)
) ENGINE=InnoDB COMMENT='결제정책';

CREATE TABLE payment_provider_merchant (
  payment_provider_merchant_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '결제대행사상점번호: 대행사 상점을 식별하는 일련번호. DB가 자동으로 부여한다(D141)',
  payment_provider_code VARCHAR(30) NOT NULL COMMENT '결제대행사코드: 상점을 연 대행사. 지금은 TOSS_PAYMENTS 토스페이먼츠',
  provider_merchant_code VARCHAR(200) NOT NULL COMMENT '대행사상점아이디: 대행사가 발급한 상점아이디(토스 Payment 객체의 mId)',
  merchant_start_at DATETIME NOT NULL COMMENT '상점사용시작일시: 이 상점으로 새 결제를 받기 시작한 일시',
  merchant_end_at DATETIME NULL COMMENT '상점사용종료일시: 새 결제를 그만 받은 일시. 지금 쓰는 상점이면 비어 있다. 끝난 뒤에도 예전 결제의 취소·조회에는 쓴다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (payment_provider_merchant_id),
  UNIQUE KEY uk_payment_provider_merchant (payment_provider_code, provider_merchant_code),
  KEY idx_payment_provider_merchant_period (merchant_start_at)
) ENGINE=InnoDB COMMENT='결제대행사상점';

CREATE TABLE payment_card (
  payment_id BIGINT NOT NULL COMMENT '결제번호: 카드로 낸 결제의 번호(1:1)',
  card_company_code VARCHAR(30) NOT NULL COMMENT '카드사코드: 카드를 발급한 회사',
  card_type_code VARCHAR(30) NULL COMMENT '카드종류코드: CREDIT 신용, DEBIT 체크, GIFT 기프트 중 하나. 대행사가 알려 주지 않으면 비어 있다(D152)',
  card_paid_amount INT NOT NULL COMMENT '카드결제금액: 카드로 낸 금액(원). 간편결제를 나눠 내면 카드 몫만(D152)',
  masked_card_number VARCHAR(30) NOT NULL COMMENT '가린카드번호: 가운데를 가린 카드번호(예: 1234-****-****-5678). 개인정보를 파기하면 숫자를 모두 *로 바꾼다(D184)',
  installment_month_count INT NOT NULL DEFAULT 0 COMMENT '할부개월수: 할부 개월 수. 일시불은 0',
  is_interest_free BOOLEAN NOT NULL DEFAULT false COMMENT '무이자할부여부: 무이자 할부이면 true',
  card_approval_number VARCHAR(200) NOT NULL COMMENT '카드승인번호: 카드사가 준 승인번호. 관리자가 결제를 찾을 때 사용한다(PAY-14)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (payment_id),
  KEY idx_payment_card_approval (card_approval_number)
) ENGINE=InnoDB COMMENT='결제카드';

CREATE TABLE payment_virtual_account (
  payment_id BIGINT NOT NULL COMMENT '결제번호: 가상계좌로 낸 결제의 번호(1:1)',
  virtual_account_bank_code VARCHAR(30) NOT NULL COMMENT '가상계좌은행코드: 가상계좌를 발급한 은행',
  virtual_account_number VARCHAR(500) NULL COMMENT '가상계좌번호: 발급된 계좌번호(암호화). 발급할 때 필수이며 분리보관·파기하면 비운다',
  depositor_name VARCHAR(500) NULL COMMENT '입금자명: 입금한 사람의 이름(암호화). 입금 전이거나 비웠으면 비어 있다',
  deposit_expires_at DATETIME NOT NULL COMMENT '입금기한일시: 입금해야 하는 일시. 발급할 때 주문의 결제기한도 이 값으로 늦춘다(D142)',
  deposited_at DATETIME NULL COMMENT '입금일시: 입금된 일시. 입금 전이면 비어 있다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (payment_id),
  KEY idx_payment_va_expiry (deposit_expires_at)
) ENGINE=InnoDB COMMENT='결제가상계좌';

CREATE TABLE payment_easy (
  payment_id BIGINT NOT NULL COMMENT '결제번호: 간편결제로 낸 결제의 번호(1:1)',
  easy_payment_paid_amount INT NOT NULL DEFAULT 0 COMMENT '간편결제실결제금액: 간편결제사의 머니·포인트로 낸 금액(원). 카드로만 냈으면 0',
  easy_payment_discount_amount INT NOT NULL DEFAULT 0 COMMENT '간편결제할인금액: 간편결제사가 할인한 금액(원). 없으면 0',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (payment_id)
) ENGINE=InnoDB COMMENT='결제간편';

CREATE TABLE refund (
  refund_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '환불번호: 환불을 식별하는 일련번호. DB가 자동으로 부여한다(D141)',
  order_id BIGINT NOT NULL COMMENT '주문번호: 환불하는 주문의 번호',
  return_request_id BIGINT NULL COMMENT '반품요청번호: 반품·교환으로 돌려주는 돈이면 그 반품요청의 번호. 출고 전 취소·품절이면 비어 있다. 반품도착일시부터 환불 기한을 센다(D197)',
  refund_reason_code VARCHAR(30) NOT NULL COMMENT '환불사유코드: CUSTOMER 고객 변심, OUT_OF_STOCK 품절, RETURN 반품(불량·오배송 포함) 등. 결제취소 사유와 같은 코드',
  refund_item_total_amount INT NOT NULL COMMENT '환불상품금액: 돌려줄 주문상품 몫의 합(원). 환불상품 금액의 합과 같다(RFD-07)',
  delivery_fee_refund_amount INT NOT NULL DEFAULT 0 COMMENT '배송비환불금액: 함께 돌려주는 배송비(원). 출고 전 전체 취소·품절·광고와 다른 상품이면 낸 배송비. 없으면 0(D185, 환불_설계방법.md 7번 Magento shipping_amount 등)',
  return_delivery_fee_deduction_amount INT NOT NULL DEFAULT 0 COMMENT '반품배송비차감금액: 변심 반품이면 빼는 반품 배송비(원). 광고와 다르면 0(RFD-07, RFD-18)',
  initial_delivery_fee_deduction_amount INT NOT NULL DEFAULT 0 COMMENT '처음배송비차감금액: 일부를 돌려받아 무료 배송 기준이 깨지면 빼는 처음 배송비(원). 없으면 0(D177, RFD-07)',
  delay_compensation_amount INT NOT NULL DEFAULT 0 COMMENT '지연배상금액: 환불 기한을 넘긴 날수만큼 연 15%로 계산해 더 돌려주는 돈(원). 없으면 0(RFD-09)',
  refund_amount INT NOT NULL COMMENT '환불금액: 실제로 돌려줄 돈(원) = 환불상품금액 + 배송비환불 − 두 차감 + 지연배상금. 적립금 몫은 포인트 영역(보류, RFD-11)',
  refund_due_at DATETIME NOT NULL COMMENT '환불기한일시: 돌려받은 날(보내지 않았으면 철회한 날)부터 3영업일(RFD-08)',
  refund_status_code VARCHAR(30) NOT NULL DEFAULT 'REQUESTED' COMMENT '환불상태코드: REQUESTED 요청, IN_PROGRESS 처리중, DONE 완료, FAILED 실패 중 하나',
  refund_bank_code VARCHAR(30) NULL COMMENT '환불은행코드: 가상계좌 결제를 돌려줄 고객 계좌의 은행. 카드·간편결제는 결제취소로 바로 돌려주므로 비어 있고, 에스크로 고객 취소 요청(계좌는 토스가 받음)이거나 계좌를 비웠어도 비어 있다(RFD-01, RFD-10, 토스 refundReceiveAccount, D190)',
  refund_account_number VARCHAR(500) NULL COMMENT '환불계좌번호: 돌려줄 고객 계좌번호(암호화). 가상계좌 결제가 아니거나, 환불을 마치고 90일이 지나 비웠으면 비어 있다(RFD-01, RFD-16, 조건 151)',
  refund_account_holder_name VARCHAR(500) NULL COMMENT '환불예금주명: 돌려줄 계좌의 예금주(암호화). 가상계좌 결제가 아니거나, 환불을 마치고 90일이 지나 비웠으면 비어 있다(RFD-01, RFD-16, 조건 151)',
  refund_requested_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '환불요청일시: 환불을 만든 일시',
  refund_completed_at DATETIME NULL COMMENT '환불완료일시: 돈을 모두 돌려준 일시. 완료되기 전이면 비어 있다',
  worker_id BIGINT NULL COMMENT '작업자번호: 환불을 만든 관리자의 번호. 고객 취소나 시스템이 만들었으면 비어 있다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (refund_id),
  KEY idx_refund_order (order_id, refund_requested_at),
  KEY idx_refund_return_request (return_request_id),
  KEY idx_refund_status_due (refund_status_code, refund_due_at)
) ENGINE=InnoDB COMMENT='환불';

CREATE TABLE refund_item (
  refund_id BIGINT NOT NULL COMMENT '환불번호: 이 상품을 돌려주는 환불의 번호',
  order_item_id BIGINT NOT NULL COMMENT '주문상품번호: 돌려주는 주문상품의 번호',
  refund_quantity INT NOT NULL COMMENT '환불수량: 돌려주는 수량. 주문 수량에서 이미 돌려준 수량을 뺀 것보다 많을 수 없다',
  refund_item_amount INT NOT NULL COMMENT '환불상품몫금액: 이 상품·수량의 결제 몫(원). 쿠폰·할인을 나눠 뺀 뒤의 금액(RFD-12)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (refund_id, order_item_id),
  KEY idx_refund_item_order_item (order_item_id)
) ENGINE=InnoDB COMMENT='환불상품';

CREATE TABLE payment_cancel (
  payment_cancel_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '결제취소번호: 결제 취소를 식별하는 일련번호. DB가 자동으로 부여한다(D141)',
  payment_id BIGINT NOT NULL COMMENT '결제번호: 취소하는 결제의 번호',
  refund_id BIGINT NULL COMMENT '환불번호: 이 취소가 돌려주는 환불의 번호. 금액이 달라 바로 취소하거나 대행사가 직접 취소했으면 비어 있다(D185)',
  cancel_request_key VARCHAR(64) NULL COMMENT '취소요청키: 우리가 만드는 무작위 키. 같은 취소를 두 번 처리하지 않게 막는다. 대행사가 직접 취소했으면 비어 있다(D152)',
  provider_cancel_key VARCHAR(200) NULL COMMENT '대행사취소거래키: 대행사가 취소에 부여한 번호. 완료되기 전이면 비어 있다',
  cancel_amount INT NOT NULL COMMENT '취소금액: 취소한 금액(원). 예: 79200',
  remaining_amount INT NULL COMMENT '취소후남은금액: 이 취소 뒤에 남은 결제 금액(원). 완료되기 전이면 비어 있다(D137, D152)',
  canceled_instant_discount_amount INT NULL COMMENT '취소즉시할인금액: 이 취소로 함께 취소된 카드사·은행 즉시할인 금액(원). 없으면 0, 완료되기 전이면 비어 있다(토스 cardDiscountAmount·transferDiscountAmount, D180)',
  canceled_easy_payment_discount_amount INT NULL COMMENT '취소간편결제할인금액: 이 취소로 함께 취소된 간편결제사 포인트·쿠폰 할인 금액(원). 없으면 0, 완료되기 전이면 비어 있다(토스 easyPayDiscountAmount, D180)',
  cancel_status_code VARCHAR(30) NOT NULL DEFAULT 'REQUESTED' COMMENT '취소상태코드: REQUESTED 요청, DONE 완료, FAILED 실패 중 하나',
  virtual_account_refund_status_code VARCHAR(30) NULL COMMENT '가상계좌환불상태코드: 입금된 가상계좌를 취소해 고객 계좌로 보낼 때 대행사가 알려 준 상태. PENDING 처리중, FAILED 실패, PARTIAL_FAILED 일부실패, COMPLETED 완료. 그 밖이면 비어 있다(토스 refundStatus, D185)',
  cancel_reason_code VARCHAR(30) NOT NULL COMMENT '취소사유코드: CUSTOMER 고객취소, OUT_OF_STOCK 품절, LATE_PAYMENT 기한뒤입금, AMOUNT_MISMATCH 금액불일치, FRAUD 의심결제, PROVIDER 대행사취소, RETURN 반품, ETC 기타 중 하나',
  cancel_reason_content TEXT NULL COMMENT '취소사유내용: 취소 사유의 자세한 설명. 없으면 비어 있다',
  cancel_actor_code VARCHAR(30) NOT NULL COMMENT '취소주체코드: 취소한 쪽. CUSTOMER 고객, ADMIN 관리자, SYSTEM 시스템, PROVIDER 대행사 중 하나',
  worker_id BIGINT NULL COMMENT '작업자번호: 취소한 관리자의 번호. 관리자가 아니면 비어 있다',
  cancel_requested_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '취소요청일시: 취소를 요청한 일시. 환급 3영업일을 확인하는 기준은 환불 영역에서 정한다',
  cancel_completed_at DATETIME NULL COMMENT '취소완료일시: 대행사가 취소를 마친 일시. 완료되기 전이면 비어 있다',
  cancel_attempt_count INT NOT NULL DEFAULT 1 COMMENT '취소시도횟수: 대행사에 취소를 요청한 횟수. 실패해 다시 시도하면 늘어난다',
  cancel_failure_code VARCHAR(200) NULL COMMENT '취소실패코드: 마지막 실패 코드. 실패한 적이 없으면 비어 있다',
  cancel_failure_content TEXT NULL COMMENT '취소실패내용: 마지막 실패 이유. 실패한 적이 없으면 비어 있다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (payment_cancel_id),
  KEY idx_payment_cancel_refund (refund_id),
  UNIQUE KEY uk_payment_cancel_request (cancel_request_key),
  UNIQUE KEY uk_payment_cancel_provider (payment_id, provider_cancel_key),
  KEY idx_payment_cancel_status (cancel_status_code, cancel_requested_at)
) ENGINE=InnoDB COMMENT='결제취소';

CREATE TABLE payment_hold (
  payment_hold_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '결제보류번호: 결제 보류를 식별하는 일련번호. DB가 자동으로 부여한다(D141)',
  payment_id BIGINT NOT NULL COMMENT '결제번호: 보류한 결제의 번호',
  held_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '보류일시: 보류한 일시',
  hold_worker_id BIGINT NOT NULL COMMENT '보류작업자번호: 보류한 관리자의 번호',
  hold_reason_content TEXT NOT NULL COMMENT '보류사유내용: 보류한 이유(예: 도난 카드 의심)',
  hold_released_at DATETIME NULL COMMENT '보류해제일시: 보류를 푼 일시. 보류 중이면 비어 있다',
  release_worker_id BIGINT NULL COMMENT '해제작업자번호: 보류를 푼 관리자의 번호. 보류 중이거나 전액 취소로 시스템이 풀었으면 비어 있다(D157)',
  release_reason_content TEXT NULL COMMENT '해제사유내용: 보류를 푼 이유. 보류 중이면 비어 있다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (payment_hold_id),
  UNIQUE KEY uk_payment_hold_open ((CASE WHEN hold_released_at IS NULL THEN payment_id END)),
  KEY idx_payment_hold_payment (payment_id, held_at)
) ENGINE=InnoDB COMMENT='결제보류';

CREATE TABLE payment_provider_notification (
  payment_provider_notification_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '결제대행사통지번호: 통지를 식별하는 일련번호. DB가 자동으로 부여한다(D141)',
  payment_id BIGINT NULL COMMENT '결제번호: 통지와 맞는 결제의 번호. 찾지 못했으면 비어 있다',
  payment_provider_merchant_id BIGINT NOT NULL COMMENT '결제대행사상점번호: 통지를 보낸 대행사 상점(통지 원문의 상점아이디로 찾음, D244)',
  notification_key VARCHAR(200) NOT NULL COMMENT '통지식별키: 대행사가 준 통지 번호. 없으면 원문을 해시한 값(D152)',
  notification_type_code VARCHAR(30) NOT NULL COMMENT '통지유형코드: PAYMENT 결제(토스 PAYMENT_STATUS_CHANGED, 국내 결제의 취소도 이것으로 옴), DEPOSIT 입금(DEPOSIT_CALLBACK), ESCROW 에스크로거래(escrow.changed), ESCROW_DELIVERY 에스크로배송(delivery.changed), ETC 기타 중 하나(D183)',
  notification_raw_text MEDIUMTEXT NULL COMMENT '통지원문: 받은 글 전체(암호화). 예정일이 지나거나 탈퇴·동의 철회하면 비운다',
  notification_received_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '통지수신일시: 처음 받은 일시',
  notification_received_count INT NOT NULL DEFAULT 1 COMMENT '통지수신횟수: 같은 통지를 받은 횟수',
  notification_status_code VARCHAR(30) NOT NULL DEFAULT 'RECEIVED' COMMENT '통지처리상태코드: RECEIVED 받음, DONE 처리, FAILED 실패, UNMATCHED 결제없음 중 하나',
  notification_processed_at DATETIME NULL COMMENT '통지처리일시: 처리를 마친 일시. 처리 전이면 비어 있다',
  process_failure_content TEXT NULL COMMENT '처리실패내용: 처리하지 못한 이유. 실패하지 않았으면 비어 있다',
  raw_text_destroy_due_at DATETIME NOT NULL COMMENT '원문파기예정일시: 원문을 비울 일시. 받은 일시 + 90일(90일은 제안값, D148)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (payment_provider_notification_id),
  UNIQUE KEY uk_payment_notification (payment_provider_merchant_id, notification_key),
  KEY idx_payment_notification_payment (payment_id, notification_received_at),
  KEY idx_payment_notification_status (notification_status_code, notification_received_at),
  KEY idx_payment_notification_destroy (raw_text_destroy_due_at)
) ENGINE=InnoDB COMMENT='결제대행사통지';

CREATE TABLE payment_provider_request (
  payment_provider_request_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '결제대행사요청번호: 대행사 요청을 식별하는 일련번호. DB가 자동으로 부여한다(D141)',
  payment_id BIGINT NOT NULL COMMENT '결제번호: 요청한 결제의 번호',
  payment_cancel_id BIGINT NULL COMMENT '결제취소번호: 취소 요청일 때 그 결제취소의 번호. 다른 요청이면 비어 있다',
  provider_request_type_code VARCHAR(30) NOT NULL COMMENT '대행사요청유형코드: APPROVE 결제 승인, CANCEL 결제 취소, LOOKUP 결과 재조회, VIRTUAL_ACCOUNT 가상계좌 발급 중 하나(D242: 현금영수증·에스크로 배송 요청은 넣지 않음)',
  provider_request_raw_text MEDIUMTEXT NULL COMMENT '대행사요청원문: 보낸 글 전체(암호화). 예정일이 지나거나 탈퇴·동의 철회하면 비운다',
  provider_response_raw_text MEDIUMTEXT NULL COMMENT '대행사응답원문: 받은 글 전체(암호화). 응답을 못 받았거나 원문을 비웠으면 비어 있다',
  provider_response_code VARCHAR(30) NULL COMMENT '대행사응답코드: 대행사가 준 결과 코드(대행사 값을 그대로, 코드 사전에 넣지 않음). 성공했거나 응답을 못 받았으면 비어 있다',
  provider_request_result_code VARCHAR(30) NOT NULL COMMENT '대행사요청결과코드: SUCCESS 성공, FAILED 실패, NO_RESPONSE 응답 없음 중 하나',
  provider_requested_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '대행사요청일시: 요청을 보낸 일시',
  provider_responded_at DATETIME NULL COMMENT '대행사응답일시: 응답을 받은 일시. 응답을 못 받았으면 비어 있다',
  raw_text_destroy_due_at DATETIME NOT NULL COMMENT '원문파기예정일시: 원문을 비울 일시. 요청 일시 + 90일(통지와 같음, D148)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (payment_provider_request_id),
  KEY idx_payment_request_payment (payment_id, provider_requested_at),
  KEY idx_payment_request_cancel (payment_cancel_id),
  KEY idx_payment_request_result (provider_request_result_code, provider_requested_at),
  KEY idx_payment_request_destroy (raw_text_destroy_due_at)
) ENGINE=InnoDB COMMENT='결제대행사요청';

CREATE TABLE cash_receipt (
  cash_receipt_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '현금영수증번호: 현금영수증을 식별하는 일련번호. DB가 자동으로 부여한다(D141)',
  payment_id BIGINT NOT NULL COMMENT '결제번호: 영수증을 발급한 결제의 번호',
  payment_cancel_id BIGINT NULL COMMENT '결제취소번호: 결제 취소 때문에 영수증을 취소했으면 그 취소의 번호. 아니면 비어 있다',
  origin_cash_receipt_id BIGINT NULL COMMENT '원현금영수증번호: 취소 줄이면 원래 영수증의 번호. 발급 줄이면 비어 있다',
  cash_receipt_request_key VARCHAR(64) NULL COMMENT '현금영수증요청키: 우리가 만드는 무작위 키. 같은 발급·취소를 두 번 처리하지 않게 막는다. 대행사가 결제와 함께 처리했으면 비어 있다(D157)',
  cash_receipt_purpose_code VARCHAR(30) NOT NULL COMMENT '현금영수증용도코드: INCOME 소득공제, EXPENSE 지출증빙 중 하나',
  cash_receipt_issue_type_code VARCHAR(30) NOT NULL COMMENT '현금영수증발급구분코드: ISSUE 발급, CANCEL 취소 중 하나. 배송문제의 issue_type_code(문제유형)와 이름이 겹쳐 현금영수증 단어를 붙임(D241)',
  masked_issue_number VARCHAR(30) NOT NULL COMMENT '가린발급번호: 가운데를 가린 휴대전화·사업자번호(예: 010-****-5678). 개인정보를 파기하면 숫자를 모두 *로 바꾼다(D184)',
  cash_receipt_amount INT NOT NULL COMMENT '현금영수증금액: 발급하거나 취소한 금액(원)',
  cash_receipt_status_code VARCHAR(30) NOT NULL DEFAULT 'REQUESTED' COMMENT '현금영수증상태코드: REQUESTED 요청, DONE 완료, FAILED 실패 중 하나',
  provider_receipt_key VARCHAR(200) NULL COMMENT '대행사영수증키: 대행사가 영수증에 부여한 번호. 없으면 비어 있다',
  tax_approval_number VARCHAR(200) NULL COMMENT '국세청승인번호: 발급을 확인하는 승인번호. 완료되기 전이면 비어 있다',
  cash_receipt_url VARCHAR(500) NULL COMMENT '현금영수증주소: 고객이 영수증을 보는 주소. 없으면 비어 있다(D152)',
  issue_requested_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '발급요청일시: 발급이나 취소를 요청한 일시',
  issue_completed_at DATETIME NULL COMMENT '발급완료일시: 발급이나 취소가 끝난 일시. 완료되기 전이면 비어 있다',
  issue_failure_code VARCHAR(200) NULL COMMENT '발급실패코드: 대행사가 준 실패 코드. 실패하지 않았으면 비어 있다(D157)',
  issue_failure_content TEXT NULL COMMENT '발급실패내용: 발급이나 취소에 실패한 이유. 실패하지 않았으면 비어 있다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (cash_receipt_id),
  UNIQUE KEY uk_cash_receipt_request (cash_receipt_request_key),
  KEY idx_cash_receipt_payment (payment_id, issue_requested_at),
  KEY idx_cash_receipt_cancel (payment_cancel_id),
  KEY idx_cash_receipt_origin (origin_cash_receipt_id),
  KEY idx_cash_receipt_status (cash_receipt_status_code, issue_requested_at)
) ENGINE=InnoDB COMMENT='현금영수증';

CREATE TABLE payment_archive (
  payment_id BIGINT NOT NULL COMMENT '결제번호: 정보를 분리한 결제의 번호(1:1)',
  archive_reason_code VARCHAR(30) NOT NULL COMMENT '보관사유코드: WITHDRAWN 탈퇴, CONSENT_REVOKED 동의철회 중 하나',
  archived_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '보관일시: 이곳으로 옮긴 일시',
  retention_until_date DATE NOT NULL COMMENT '보존기한일자: 파기할 날짜. 같은 주문의 주문분리보관과 같다',
  virtual_account_number VARCHAR(500) NOT NULL COMMENT '가상계좌번호: 옮긴 계좌번호(암호화)',
  depositor_name VARCHAR(500) NULL COMMENT '입금자명: 옮긴 입금자 이름(암호화). 입금하지 않았으면 비어 있다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (payment_id),
  KEY idx_payment_archive_retention (retention_until_date)
) ENGINE=InnoDB COMMENT='결제분리보관';

-- ===== 배송 (13개) =====
CREATE TABLE delivery (
  delivery_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '배송번호: 송장 1장을 식별하는 일련번호. DB가 자동으로 부여한다',
  order_id BIGINT NOT NULL COMMENT '주문번호: 이 송장으로 보내는(회수는 돌려받는) 주문의 번호',
  carrier_id BIGINT NOT NULL COMMENT '택배사번호: 송장을 낸 택배사의 번호',
  tracking_number VARCHAR(200) NOT NULL COMMENT '송장번호: 택배사가 준 송장번호. 숫자만 저장한다(DLV-03)',
  delivery_reason_code VARCHAR(30) NOT NULL COMMENT '배송사유코드: FIRST 처음, RESEND 다시 보냄, EXCHANGE 교환품, RETURN_BACK 검수 불합격 반송, PICKUP 반품 회수(DLV-09)',
  origin_delivery_id BIGINT NULL COMMENT '원배송번호: 다시 보냄이면 되돌아오거나 잃어버린 원래 송장의 번호. 처음 보냄이면 비어 있다',
  return_request_id BIGINT NULL COMMENT '반품요청번호: 회수·교환품·반송이면 그 반품요청의 번호. 그 밖에는 비어 있다(D188)',
  recipient_name VARCHAR(500) NULL COMMENT '수령인명: 이 송장을 받는 사람 이름(암호화). 분리보관하거나 끝나고 5년 뒤 파기하면 비우므로 그 전에만 필수(조건 162, D235)',
  recipient_mobile_phone_number VARCHAR(500) NULL COMMENT '수령인휴대전화번호: 이 송장을 받는 사람 휴대전화번호(암호화). 분리보관하거나 끝나고 5년 뒤 파기하면 비우므로 그 전에만 필수(조건 162, D235)',
  recipient_phone_number VARCHAR(500) NULL COMMENT '수령인전화번호: 이 송장을 받는 사람 일반 전화번호(암호화). 없으면 비어 있다',
  postal_code CHAR(5) NULL COMMENT '우편번호: 이 송장을 주소의 우편번호 다섯 자리. 분리보관하거나 끝나고 5년 뒤 파기하면 비우므로 그 전에만 필수(조건 162, D235)',
  base_address VARCHAR(500) NULL COMMENT '기본주소: 이 송장을 도로명 주소(암호화). 분리보관하거나 끝나고 5년 뒤 파기하면 비우므로 그 전에만 필수(조건 162, D235)',
  detail_address VARCHAR(500) NULL COMMENT '나머지주소: 이 송장을 동·호수 등 나머지 주소(암호화). 입력하지 않았으면 비어 있다(주문배송지와 같음)',
  delivery_message VARCHAR(500) NULL COMMENT '배송메시지: 택배 기사에게 남기는 요청(암호화). 주문배송지에서 복사하며 없으면 비어 있다. 분리보관(조건 183)이나 끝나고 5년 뒤 파기(주문 조건 54) 때 비운다(D235)',
  delivery_status_code VARCHAR(30) NOT NULL DEFAULT 'PRINTED' COMMENT '배송상태코드: PRINTED 송장출력, IN_TRANSIT 배송중, DELIVERED 배송완료, RETURNED 되돌아옴, CANCELED 송장취소',
  tracking_printed_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '송장출력일시: 송장을 출력한(회수는 접수해 송장번호를 받은) 일시',
  carrier_handover_at DATETIME NULL COMMENT '택배사인계일시: 택배사에 물건을 넘긴 일시. 이때부터 바로 취소할 수 없다(DLV-05)',
  delivery_completed_at DATETIME NULL COMMENT '배송완료일시: 받는 사람에게 전달된(회수는 창고에 도착한) 일시(DLV-07)',
  delivery_completed_actor_code VARCHAR(30) NULL COMMENT '배송완료주체코드: 배송완료를 정한 쪽. SYSTEM 택배 조회로 자동, ADMIN 관리자가 고침(DLV-07)',
  receive_place VARCHAR(100) NULL COMMENT '수령장소: 부재로 고객과 합의해 맡긴 곳(경비실 등). 맡기면 배송완료로 본다(DLV-19, 택배 약관 15조 2항)',
  delivery_canceled_at DATETIME NULL COMMENT '배송취소일시: 잘못 뽑은 송장을 취소한 일시(DLV-03)',
  worker_id BIGINT NULL COMMENT '작업자번호: 송장을 만들거나 마지막으로 상태를 고친 관리자의 번호. 시스템이 했으면 비어 있다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (delivery_id),
  UNIQUE KEY uk_delivery_tracking (carrier_id, tracking_number),
  KEY idx_delivery_order (order_id, tracking_printed_at),
  KEY idx_delivery_status (delivery_status_code, tracking_printed_at),
  KEY idx_delivery_origin (origin_delivery_id),
  KEY idx_delivery_return (return_request_id)
) ENGINE=InnoDB COMMENT='배송';

CREATE TABLE carrier (
  carrier_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '택배사번호: 택배사를 식별하는 일련번호. DB가 자동으로 부여한다',
  carrier_name VARCHAR(100) NOT NULL COMMENT '택배사명: 화면에 보이는 택배사 이름',
  provider_carrier_code VARCHAR(200) NOT NULL COMMENT '대행사택배사코드: 토스 기관 코드의 택배사 코드. 에스크로 배송 등록의 carrierCode로 보낸다(D190)',
  delivery_lookup_url VARCHAR(500) NULL COMMENT '배송조회주소: 고객이 배송을 조회하는 주소. 송장번호 자리는 {tracking_number}로 적는다(DLV-06)',
  is_used BOOLEAN NOT NULL DEFAULT true COMMENT '사용여부: false이면 새 송장에 고를 수 없다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (carrier_id),
  UNIQUE KEY uk_carrier_provider_code (provider_carrier_code)
) ENGINE=InnoDB COMMENT='택배사';

CREATE TABLE delivery_item (
  delivery_id BIGINT NOT NULL COMMENT '배송번호: 담긴 송장의 번호',
  order_item_id BIGINT NOT NULL COMMENT '주문상품번호: 보내는(회수는 돌려받는) 주문상품의 번호',
  sent_product_variant_id BIGINT NOT NULL COMMENT '보낸단품번호: 실제로 보낸 단품. 평소에는 주문상품의 단품과 같고 교환품이면 반품상품의 교환단품(D206)',
  delivery_quantity INT NOT NULL COMMENT '배송수량: 이 송장에 담은 개수(DLV-02)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (delivery_id, order_item_id),
  KEY idx_delivery_item_order_item (order_item_id),
  KEY idx_delivery_item_variant (sent_product_variant_id)
) ENGINE=InnoDB COMMENT='배송상품';

CREATE TABLE escrow_delivery (
  delivery_id BIGINT NOT NULL COMMENT '배송번호: 등록한 배송상품의 송장 번호',
  order_item_id BIGINT NOT NULL COMMENT '주문상품번호: 등록한 배송상품의 주문상품 번호',
  provider_escrow_product_key VARCHAR(200) NOT NULL COMMENT '대행사에스크로상품키: 토스 에스크로 거래 조회의 products[].id. 배송 등록의 targetId로 보낸다',
  provider_delivery_key VARCHAR(200) NULL COMMENT '대행사배송키: 토스가 준 배송 ID. 등록에 성공하면 채운다',
  escrow_delivery_method_code VARCHAR(30) NOT NULL DEFAULT 'SHIPMENT' COMMENT '에스크로배송방법코드: SHIPMENT 택배, DIRECT 직접 전달(등록 즉시 완료)',
  escrow_delivery_status_code VARCHAR(30) NULL COMMENT '에스크로배송상태코드: 토스가 알려 준 배송 상태. IN_TRANSIT 배송중, COMPLETED 배송완료. 등록 전에는 비어 있다',
  escrow_delivery_request_status_code VARCHAR(30) NOT NULL DEFAULT 'REQUESTED' COMMENT '에스크로배송요청상태코드: 등록 요청 결과. REQUESTED 요청, DONE 완료, FAILED 실패(DLV-14)',
  request_attempt_count INT NOT NULL DEFAULT 1 COMMENT '요청시도횟수: 등록을 요청한 횟수. 실패해 다시 시도하면 1씩 늘린다',
  request_failure_code VARCHAR(200) NULL COMMENT '요청실패코드: 토스가 준 실패 코드. 실패했을 때만',
  request_failure_content TEXT NULL COMMENT '요청실패내용: 토스가 준 실패 메시지. 실패했을 때만',
  escrow_delivery_requested_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '에스크로배송요청일시: 마지막으로 등록을 요청한 일시',
  escrow_delivery_request_completed_at DATETIME NULL COMMENT '에스크로배송요청완료일시: 등록에 성공한 일시',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (delivery_id, order_item_id),
  KEY idx_escrow_delivery_request (escrow_delivery_request_status_code, escrow_delivery_requested_at)
) ENGINE=InnoDB COMMENT='에스크로배송';

CREATE TABLE delivery_issue (
  delivery_issue_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '배송문제번호: 배송 문제를 식별하는 일련번호. DB가 자동으로 부여한다',
  delivery_id BIGINT NOT NULL COMMENT '배송번호: 문제가 생긴 송장의 번호',
  return_request_id BIGINT NULL COMMENT '반품요청번호: 받은 뒤 알게 된 파손·분실을 택배사에 청구할 때 그 반품요청의 번호(사진·검수를 찾음). 보내는 중의 문제면 비어 있다(Q128)',
  issue_type_code VARCHAR(30) NOT NULL COMMENT '문제유형코드: DELAY 지연, ADDRESS_ERROR 주소 오류, ABSENT 부재, REFUSED 수취 거부, LOST 분실, DAMAGED 파손, MISSING_ITEM 덜 보냄, NOT_RECEIVED 못 받음(DLV-08)',
  issue_found_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '문제발견일시: 문제를 알게 된 일시',
  responsibility_code VARCHAR(30) NULL COMMENT '책임코드: SELLER 우리, CUSTOMER 고객, CARRIER 택배사. 확인 전에는 비어 있다',
  handling_method_code VARCHAR(30) NULL COMMENT '처리방법코드: RESEND 다시 보냄, PICKUP 회수, REFUND 환불, CLAIM_ONLY 택배사 배상만, NONE 조치 없음',
  handling_content TEXT NULL COMMENT '처리내용: 처리한 내용의 설명',
  carrier_check_content TEXT NULL COMMENT '택배사확인내용: 택배사에 물어 확인한 결과(받은 사람·장소 등, DLV-18)',
  compensation_claimed_at DATETIME NULL COMMENT '배상청구일시: 택배사에 배상을 청구한 일시. 파손·일부 분실은 받은 날부터 14일 안(택배 약관 25조, DLV-17)',
  compensation_claim_amount INT NULL COMMENT '배상청구금액: 택배사에 청구한 금액(원)',
  compensation_received_amount INT NULL COMMENT '배상수령금액: 택배사에게 받은 금액(원)',
  compensation_completed_at DATETIME NULL COMMENT '배상완료일시: 배상을 받은(또는 거절이 끝난) 일시',
  issue_resolved_at DATETIME NULL COMMENT '문제해결일시: 문제가 끝난 일시. 비어 있으면 처리 중',
  worker_id BIGINT NULL COMMENT '작업자번호: 문제를 남기거나 마지막으로 고친 관리자의 번호. 시스템이 남겼으면 비어 있다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (delivery_issue_id),
  KEY idx_delivery_issue_return (return_request_id),
  KEY idx_delivery_issue_delivery (delivery_id, issue_found_at),
  KEY idx_delivery_issue_open (issue_resolved_at, issue_found_at)
) ENGINE=InnoDB COMMENT='배송문제';

CREATE TABLE delivery_archive (
  delivery_id BIGINT NOT NULL COMMENT '배송번호: 정보를 분리한 송장의 번호(1:1)',
  archive_reason_code VARCHAR(30) NOT NULL COMMENT '보관사유코드: WITHDRAWN 탈퇴, CONSENT_REVOKED 동의철회 중 하나',
  archived_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '보관일시: 이곳으로 옮긴 일시',
  retention_until_date DATE NOT NULL COMMENT '보존기한일자: 파기할 날짜. 같은 주문의 주문분리보관과 같다',
  recipient_name VARCHAR(500) NOT NULL COMMENT '수령인명: 옮긴 송장의 받는 사람 이름(암호화해 옮김)',
  recipient_mobile_phone_number VARCHAR(500) NOT NULL COMMENT '수령인휴대전화번호: 옮긴 송장의 받는 사람 휴대전화번호(암호화해 옮김)',
  recipient_phone_number VARCHAR(500) NULL COMMENT '수령인전화번호: 옮긴 송장의 받는 사람 일반 전화번호(암호화해 옮김). 없으면 비어 있다',
  postal_code CHAR(5) NOT NULL COMMENT '우편번호: 옮긴 송장의 주소의 우편번호 다섯 자리',
  base_address VARCHAR(500) NOT NULL COMMENT '기본주소: 옮긴 송장의 도로명 주소(암호화해 옮김)',
  detail_address VARCHAR(500) NULL COMMENT '나머지주소: 옮긴 송장의 동·호수 등 나머지 주소(암호화해 옮김). 입력하지 않았으면 비어 있다(주문배송지와 같음)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (delivery_id),
  KEY idx_delivery_archive_retention (retention_until_date)
) ENGINE=InnoDB COMMENT='배송분리보관';

CREATE TABLE return_request (
  return_request_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '반품요청번호: 반품·교환 요청을 식별하는 일련번호. DB가 자동으로 부여한다',
  order_id BIGINT NOT NULL COMMENT '주문번호: 반품·교환하는 주문의 번호',
  return_request_type_code VARCHAR(30) NOT NULL COMMENT '반품요청유형코드: RETURN 반품, EXCHANGE 교환(같은 상품의 색상·사이즈만, D176)',
  return_reason_code VARCHAR(30) NOT NULL COMMENT '반품사유코드: CHANGE_OF_MIND 단순변심, SIZE_COLOR 사이즈·색상 바꿈, DEFECT 불량, WRONG_ITEM 오배송, DAMAGED 파손, NOT_AS_DESCRIBED 광고와 다름, ETC 기타',
  return_reason_content TEXT NULL COMMENT '반품사유내용: 고객이 적은 자세한 사유. 적지 않으면 비어 있다',
  responsibility_code VARCHAR(30) NOT NULL COMMENT '책임코드: SELLER 우리, CUSTOMER 고객. 신청할 때 사유로 정하고 검수 뒤 관리자가 확정한다. 반품 배송비를 누가 내는지 정한다(법 18조 9항)',
  request_actor_code VARCHAR(30) NOT NULL COMMENT '요청주체코드: 신청한 쪽. CUSTOMER 고객, ADMIN 관리자(전화로 받은 신청 등)',
  return_requested_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '반품요청일시: 신청한 일시. 변심은 받은 날부터 7일 안만 받는다(RFD-02)',
  return_request_status_code VARCHAR(30) NOT NULL DEFAULT 'REQUESTED' COMMENT '반품요청상태코드: REQUESTED 요청, PICKING_UP 회수중, ARRIVED 도착, INSPECTED 검수완료, COMPLETED 완료, REVOKED 철회, REJECTED 거절',
  return_arrived_at DATETIME NULL COMMENT '반품도착일시: 돌려받은 물건이 창고에 들어온 일시. 환불 기한 3영업일의 시작(법 18조 2항, D199)',
  return_request_revoked_at DATETIME NULL COMMENT '반품요청철회일시: 고객이 회수 전에 신청을 철회한 일시(RFD-04)',
  return_completed_at DATETIME NULL COMMENT '반품완료일시: 환불이나 교환품 발송까지 끝난 일시',
  return_delivery_fee_amount INT NOT NULL DEFAULT 0 COMMENT '반품배송비금액: 고객 책임이면 반품정책의 반품 배송비, 우리 책임이면 0(원). 실제로 빼는 일은 환불이 한다(D185)',
  exchange_round_trip_delivery_fee_amount INT NOT NULL DEFAULT 0 COMMENT '교환왕복배송비금액: 고객 책임 교환이면 반품정책의 교환 왕복 배송비, 아니면 0(원). 받는 방법은 PAY-16에서 정한다',
  pickup_recipient_name VARCHAR(500) NULL COMMENT '회수수령인명: 회수 때 물건을 내주는 사람 이름(암호화). 분리보관하거나 끝나고 5년 뒤 파기하면 비우므로 그 전에만 필수(조건 205, D235)',
  pickup_recipient_mobile_phone_number VARCHAR(500) NULL COMMENT '회수수령인휴대전화번호: 회수 때 물건을 내주는 사람 휴대전화번호(암호화). 분리보관하거나 끝나고 5년 뒤 파기하면 비우므로 그 전에만 필수(조건 205, D235)',
  pickup_recipient_phone_number VARCHAR(500) NULL COMMENT '회수수령인전화번호: 회수 때 물건을 내주는 사람 일반 전화번호(암호화). 없으면 비어 있다',
  pickup_postal_code CHAR(5) NULL COMMENT '회수우편번호: 회수할 곳의 우편번호 다섯 자리. 분리보관하거나 끝나고 5년 뒤 파기하면 비우므로 그 전에만 필수(조건 205, D235)',
  pickup_base_address VARCHAR(500) NULL COMMENT '회수기본주소: 회수할 곳의 도로명 주소(암호화). 분리보관하거나 끝나고 5년 뒤 파기하면 비우므로 그 전에만 필수(조건 205, D235)',
  pickup_detail_address VARCHAR(500) NULL COMMENT '회수나머지주소: 회수할 곳의 동·호수 등 나머지 주소(암호화). 입력하지 않았으면 비어 있다(주문배송지와 같음)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (return_request_id),
  KEY idx_return_request_order (order_id, return_requested_at),
  KEY idx_return_request_status (return_request_status_code, return_requested_at)
) ENGINE=InnoDB COMMENT='반품요청';

CREATE TABLE return_item (
  return_request_id BIGINT NOT NULL COMMENT '반품요청번호: 담긴 반품요청의 번호',
  order_item_id BIGINT NOT NULL COMMENT '주문상품번호: 돌려보내는 주문상품의 번호',
  return_request_quantity INT NOT NULL COMMENT '반품요청수량: 돌려보내는 개수',
  exchange_product_variant_id BIGINT NULL COMMENT '교환단품번호: 교환이면 새로 받을 단품(같은 상품의 다른 색상·사이즈). 반품이면 비어 있다',
  inspection_result_code VARCHAR(30) NULL COMMENT '검수결과코드: PASS 합격, PARTIAL 일부 합격, REJECT 불합격. 검수 전에는 비어 있다',
  inspection_pass_quantity INT NULL COMMENT '검수합격수량: 검수에 합격한 개수. 이만큼 환불·교환하고 묶인 개수에서 풀어 팔 수 있게 한다(재고변동 RTN_OK, RFD-14, D253)',
  inspection_reject_reason_content TEXT NULL COMMENT '검수불합격사유내용: 불합격 까닭(사용 흔적 등). 불합격이면 안내하고 반송한다(RFD-06)',
  inspected_at DATETIME NULL COMMENT '검수일시: 검수한 일시',
  inspection_worker_id BIGINT NULL COMMENT '검수작업자번호: 검수한 관리자의 번호',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (return_request_id, order_item_id),
  KEY idx_return_item_order_item (order_item_id)
) ENGINE=InnoDB COMMENT='반품상품';

CREATE TABLE return_image (
  return_image_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '반품이미지번호: 반품 사진을 식별하는 일련번호. DB가 자동으로 부여한다',
  return_request_id BIGINT NOT NULL COMMENT '반품요청번호: 사진이 붙은 반품요청의 번호',
  return_image_url VARCHAR(500) NOT NULL COMMENT '반품이미지URL: 사진 파일의 주소',
  return_image_sequence SMALLINT NOT NULL COMMENT '반품이미지순번: 보여 주는 순서(1부터)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (return_image_id),
  UNIQUE KEY uk_return_image_sequence (return_request_id, return_image_sequence)
) ENGINE=InnoDB COMMENT='반품이미지';

CREATE TABLE return_request_status_history (
  return_request_status_history_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '반품요청상태이력번호: 상태 이력을 식별하는 일련번호. DB가 자동으로 부여한다',
  return_request_id BIGINT NOT NULL COMMENT '반품요청번호: 상태가 바뀐 반품요청의 번호',
  previous_status_code VARCHAR(30) NULL COMMENT '이전상태코드: 변경 전 상태. 처음 줄이면 비어 있다',
  changed_status_code VARCHAR(30) NOT NULL COMMENT '이후상태코드: 변경 후 상태',
  status_changed_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '상태변경일시: 상태가 바뀐 일시. 같은 초의 순서도 구분한다(D110)',
  change_actor_code VARCHAR(30) NOT NULL COMMENT '변경주체코드: CUSTOMER 고객, ADMIN 관리자, SYSTEM 시스템',
  worker_id BIGINT NULL COMMENT '작업자번호: 상태를 바꾼 관리자의 번호. 관리자가 바꾼 이력에만 있다',
  change_reason_code VARCHAR(30) NULL COMMENT '변경사유코드: OVERDUE 기한 지남, INSPECTION_REJECT 검수 불합격, CUSTOMER_REVOKE 고객 철회, ETC 기타',
  change_reason_content TEXT NULL COMMENT '변경사유내용: 사유의 자세한 설명. 입력하지 않아도 된다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (return_request_status_history_id),
  KEY idx_return_history_request (return_request_id, status_changed_at)
) ENGINE=InnoDB COMMENT='반품요청상태이력';

CREATE TABLE delivery_fee_policy (
  delivery_fee_policy_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '배송비정책번호: 배송비 정책을 식별하는 일련번호. DB가 자동으로 부여한다',
  policy_start_at DATETIME NOT NULL COMMENT '정책시작일시: 이 기준을 적용하기 시작한 일시. 주문일시 이전의 가장 늦은 행이 그 주문의 정책이다',
  free_delivery_standard_amount INT NOT NULL COMMENT '무료배송기준금액: 이 금액 이상이면 기본 배송비가 무료(처음 값 50,000, D214. 키르시 이용안내는 30,000)',
  base_delivery_fee_amount INT NOT NULL COMMENT '기본배송비금액: 무료 기준 미만일 때 받는 배송비(처음 값 3,000, 이용안내)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (delivery_fee_policy_id),
  UNIQUE KEY uk_delivery_fee_policy_start (policy_start_at)
) ENGINE=InnoDB COMMENT='배송비정책';

CREATE TABLE extra_delivery_fee_area (
  extra_delivery_fee_area_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '추가배송비지역번호: 추가 배송비 지역을 식별하는 일련번호. DB가 자동으로 부여한다',
  area_name VARCHAR(100) NOT NULL COMMENT '지역명: 관리용 이름(예: 제주, 울릉도)',
  start_postal_code CHAR(5) NOT NULL COMMENT '시작우편번호: 범위의 첫 우편번호',
  end_postal_code CHAR(5) NOT NULL COMMENT '종료우편번호: 범위의 끝 우편번호(포함)',
  extra_delivery_fee_amount INT NOT NULL COMMENT '추가배송비금액: 이 범위로 보낼 때 더 받는 금액(원)',
  area_start_at DATETIME NOT NULL COMMENT '지역시작일시: 이 금액을 적용하기 시작한 일시',
  area_end_at DATETIME NULL COMMENT '지역종료일시: 적용을 끝낸 일시. 비어 있으면 지금도 적용',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (extra_delivery_fee_area_id),
  KEY idx_extra_area_postal (start_postal_code, end_postal_code)
) ENGINE=InnoDB COMMENT='추가배송비지역';

CREATE TABLE return_policy (
  return_policy_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '반품정책번호: 반품 정책을 식별하는 일련번호. DB가 자동으로 부여한다',
  policy_start_at DATETIME NOT NULL COMMENT '정책시작일시: 이 기준을 적용하기 시작한 일시. 신청일시 이전의 가장 늦은 행이 그 신청의 정책이다',
  change_of_mind_return_day_count INT NOT NULL COMMENT '변심반품일수: 변심 반품을 받는 기간. 받은 날부터 셈(처음 값 7, 법 17조 1항)',
  return_delivery_fee_amount INT NOT NULL COMMENT '반품배송비금액: 고객 책임 반품의 편도 배송비(원)',
  exchange_round_trip_delivery_fee_amount INT NOT NULL COMMENT '교환왕복배송비금액: 고객 책임 교환의 왕복 배송비(원)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (return_policy_id),
  UNIQUE KEY uk_return_policy_start (policy_start_at)
) ENGINE=InnoDB COMMENT='반품정책';

-- ===== 외래키 =====
ALTER TABLE code ADD CONSTRAINT fk_code_code_group_code FOREIGN KEY (code_group_code) REFERENCES code_group (code_group_code) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE member ADD CONSTRAINT fk_member_member_grade_id FOREIGN KEY (member_grade_id) REFERENCES member_grade (member_grade_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE member_login ADD CONSTRAINT fk_member_login_member_id FOREIGN KEY (member_id) REFERENCES member (member_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE member_password ADD CONSTRAINT fk_member_password_member_id FOREIGN KEY (member_id) REFERENCES member (member_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE member_verification ADD CONSTRAINT fk_member_verification_member_id FOREIGN KEY (member_id) REFERENCES member (member_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE member_address ADD CONSTRAINT fk_member_address_member_id FOREIGN KEY (member_id) REFERENCES member (member_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE member_grade_history ADD CONSTRAINT fk_member_grade_history_member_id FOREIGN KEY (member_id) REFERENCES member (member_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE member_grade_history ADD CONSTRAINT fk_member_grade_history_member_grade_id FOREIGN KEY (member_grade_id) REFERENCES member_grade (member_grade_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE member_status_history ADD CONSTRAINT fk_member_status_history_member_id FOREIGN KEY (member_id) REFERENCES member (member_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE member_terms_agreement ADD CONSTRAINT fk_member_terms_agreement_member_id FOREIGN KEY (member_id) REFERENCES member (member_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE member_terms_agreement ADD CONSTRAINT fk_member_terms_agreement_terms_id FOREIGN KEY (terms_id) REFERENCES terms (terms_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE member_change_history ADD CONSTRAINT fk_member_change_history_member_id FOREIGN KEY (member_id) REFERENCES member (member_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE login_history ADD CONSTRAINT fk_login_history_member_id FOREIGN KEY (member_id) REFERENCES member (member_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE product_like ADD CONSTRAINT fk_product_like_member_id FOREIGN KEY (member_id) REFERENCES member (member_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE product_like ADD CONSTRAINT fk_product_like_product_id FOREIGN KEY (product_id) REFERENCES product (product_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE wishlist ADD CONSTRAINT fk_wishlist_member_id FOREIGN KEY (member_id) REFERENCES member (member_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE wishlist ADD CONSTRAINT fk_wishlist_product_id FOREIGN KEY (product_id) REFERENCES product (product_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE restock_alert ADD CONSTRAINT fk_restock_alert_member_id FOREIGN KEY (member_id) REFERENCES member (member_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE restock_alert ADD CONSTRAINT fk_restock_alert_product_variant_id FOREIGN KEY (product_variant_id) REFERENCES product_variant (product_variant_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE product ADD CONSTRAINT fk_product_representative_display_group_id FOREIGN KEY (representative_display_group_id) REFERENCES display_group (display_group_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE product_variant ADD CONSTRAINT fk_product_variant_product_id FOREIGN KEY (product_id) REFERENCES product (product_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE product_image ADD CONSTRAINT fk_product_image_product_id FOREIGN KEY (product_id) REFERENCES product (product_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE product_measurement ADD CONSTRAINT fk_product_measurement_product_id FOREIGN KEY (product_id) REFERENCES product (product_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE product_material ADD CONSTRAINT fk_product_material_product_id FOREIGN KEY (product_id) REFERENCES product (product_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE product_price_history ADD CONSTRAINT fk_product_price_history_product_id FOREIGN KEY (product_id) REFERENCES product (product_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE sale_status_history ADD CONSTRAINT fk_sale_status_history_product_id FOREIGN KEY (product_id) REFERENCES product (product_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE stock_change_history ADD CONSTRAINT fk_stock_change_history_product_variant_id FOREIGN KEY (product_variant_id) REFERENCES product_variant (product_variant_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE stock_change_history ADD CONSTRAINT fk_stock_change_history_order_id FOREIGN KEY (order_id) REFERENCES orders (order_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE display_group ADD CONSTRAINT fk_display_group_parent_display_group_id FOREIGN KEY (parent_display_group_id) REFERENCES display_group (display_group_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE display_product ADD CONSTRAINT fk_display_product_display_group_id FOREIGN KEY (display_group_id) REFERENCES display_group (display_group_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE display_product ADD CONSTRAINT fk_display_product_product_id FOREIGN KEY (product_id) REFERENCES product (product_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE product_link ADD CONSTRAINT fk_product_link_product_id FOREIGN KEY (product_id) REFERENCES product (product_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE product_link ADD CONSTRAINT fk_product_link_linked_product_id FOREIGN KEY (linked_product_id) REFERENCES product (product_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE product_notice ADD CONSTRAINT fk_product_notice_product_id FOREIGN KEY (product_id) REFERENCES product (product_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE cart ADD CONSTRAINT fk_cart_member_id FOREIGN KEY (member_id) REFERENCES member (member_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE cart_item ADD CONSTRAINT fk_cart_item_cart_id FOREIGN KEY (cart_id) REFERENCES cart (cart_id) ON DELETE CASCADE ON UPDATE RESTRICT;
ALTER TABLE cart_item ADD CONSTRAINT fk_cart_item_product_variant_id FOREIGN KEY (product_variant_id) REFERENCES product_variant (product_variant_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE orders ADD CONSTRAINT fk_orders_member_id FOREIGN KEY (member_id) REFERENCES member (member_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE order_item ADD CONSTRAINT fk_order_item_order_id FOREIGN KEY (order_id) REFERENCES orders (order_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE order_item ADD CONSTRAINT fk_order_item_product_variant_id FOREIGN KEY (product_variant_id) REFERENCES product_variant (product_variant_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE order_item ADD CONSTRAINT fk_order_item_origin_order_item_id FOREIGN KEY (origin_order_item_id) REFERENCES order_item (order_item_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE order_item_status_history ADD CONSTRAINT fk_order_item_status_history_order_item_id FOREIGN KEY (order_item_id) REFERENCES order_item (order_item_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE order_address ADD CONSTRAINT fk_order_address_order_id FOREIGN KEY (order_id) REFERENCES orders (order_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE order_terms_agreement ADD CONSTRAINT fk_order_terms_agreement_order_id FOREIGN KEY (order_id) REFERENCES orders (order_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE order_terms_agreement ADD CONSTRAINT fk_order_terms_agreement_terms_id FOREIGN KEY (terms_id) REFERENCES terms (terms_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE order_memo ADD CONSTRAINT fk_order_memo_order_id FOREIGN KEY (order_id) REFERENCES orders (order_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE order_archive ADD CONSTRAINT fk_order_archive_order_id FOREIGN KEY (order_id) REFERENCES orders (order_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE guest_order ADD CONSTRAINT fk_guest_order_order_id FOREIGN KEY (order_id) REFERENCES orders (order_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE payment_collection ADD CONSTRAINT fk_payment_collection_order_id FOREIGN KEY (order_id) REFERENCES orders (order_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE payment_collection ADD CONSTRAINT fk_payment_collection_return_request_id FOREIGN KEY (return_request_id) REFERENCES return_request (return_request_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE payment ADD CONSTRAINT fk_payment_payment_collection_id FOREIGN KEY (payment_collection_id) REFERENCES payment_collection (payment_collection_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE payment ADD CONSTRAINT fk_payment_payment_provider_merchant_id FOREIGN KEY (payment_provider_merchant_id) REFERENCES payment_provider_merchant (payment_provider_merchant_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE payment_card ADD CONSTRAINT fk_payment_card_payment_id FOREIGN KEY (payment_id) REFERENCES payment (payment_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE payment_virtual_account ADD CONSTRAINT fk_payment_virtual_account_payment_id FOREIGN KEY (payment_id) REFERENCES payment (payment_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE payment_easy ADD CONSTRAINT fk_payment_easy_payment_id FOREIGN KEY (payment_id) REFERENCES payment (payment_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE refund ADD CONSTRAINT fk_refund_order_id FOREIGN KEY (order_id) REFERENCES orders (order_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE refund ADD CONSTRAINT fk_refund_return_request_id FOREIGN KEY (return_request_id) REFERENCES return_request (return_request_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE refund_item ADD CONSTRAINT fk_refund_item_refund_id FOREIGN KEY (refund_id) REFERENCES refund (refund_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE refund_item ADD CONSTRAINT fk_refund_item_order_item_id FOREIGN KEY (order_item_id) REFERENCES order_item (order_item_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE payment_cancel ADD CONSTRAINT fk_payment_cancel_payment_id FOREIGN KEY (payment_id) REFERENCES payment (payment_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE payment_cancel ADD CONSTRAINT fk_payment_cancel_refund_id FOREIGN KEY (refund_id) REFERENCES refund (refund_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE payment_hold ADD CONSTRAINT fk_payment_hold_payment_id FOREIGN KEY (payment_id) REFERENCES payment (payment_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE payment_provider_notification ADD CONSTRAINT fk_payment_provider_notification_payment_id FOREIGN KEY (payment_id) REFERENCES payment (payment_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE payment_provider_notification ADD CONSTRAINT fk_payment_provider_notification_payment_provider_merchant_id FOREIGN KEY (payment_provider_merchant_id) REFERENCES payment_provider_merchant (payment_provider_merchant_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE payment_provider_request ADD CONSTRAINT fk_payment_provider_request_payment_id FOREIGN KEY (payment_id) REFERENCES payment (payment_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE payment_provider_request ADD CONSTRAINT fk_payment_provider_request_payment_cancel_id FOREIGN KEY (payment_cancel_id) REFERENCES payment_cancel (payment_cancel_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE cash_receipt ADD CONSTRAINT fk_cash_receipt_payment_id FOREIGN KEY (payment_id) REFERENCES payment (payment_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE cash_receipt ADD CONSTRAINT fk_cash_receipt_payment_cancel_id FOREIGN KEY (payment_cancel_id) REFERENCES payment_cancel (payment_cancel_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE cash_receipt ADD CONSTRAINT fk_cash_receipt_origin_cash_receipt_id FOREIGN KEY (origin_cash_receipt_id) REFERENCES cash_receipt (cash_receipt_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE payment_archive ADD CONSTRAINT fk_payment_archive_payment_id FOREIGN KEY (payment_id) REFERENCES payment (payment_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE delivery ADD CONSTRAINT fk_delivery_order_id FOREIGN KEY (order_id) REFERENCES orders (order_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE delivery ADD CONSTRAINT fk_delivery_carrier_id FOREIGN KEY (carrier_id) REFERENCES carrier (carrier_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE delivery ADD CONSTRAINT fk_delivery_origin_delivery_id FOREIGN KEY (origin_delivery_id) REFERENCES delivery (delivery_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE delivery ADD CONSTRAINT fk_delivery_return_request_id FOREIGN KEY (return_request_id) REFERENCES return_request (return_request_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE delivery_item ADD CONSTRAINT fk_delivery_item_delivery_id FOREIGN KEY (delivery_id) REFERENCES delivery (delivery_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE delivery_item ADD CONSTRAINT fk_delivery_item_order_item_id FOREIGN KEY (order_item_id) REFERENCES order_item (order_item_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE delivery_item ADD CONSTRAINT fk_delivery_item_sent_product_variant_id FOREIGN KEY (sent_product_variant_id) REFERENCES product_variant (product_variant_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE escrow_delivery ADD CONSTRAINT fk_escrow_delivery_delivery_id FOREIGN KEY (delivery_id, order_item_id) REFERENCES delivery_item (delivery_id, order_item_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE delivery_issue ADD CONSTRAINT fk_delivery_issue_delivery_id FOREIGN KEY (delivery_id) REFERENCES delivery (delivery_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE delivery_issue ADD CONSTRAINT fk_delivery_issue_return_request_id FOREIGN KEY (return_request_id) REFERENCES return_request (return_request_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE delivery_archive ADD CONSTRAINT fk_delivery_archive_delivery_id FOREIGN KEY (delivery_id) REFERENCES delivery (delivery_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE return_request ADD CONSTRAINT fk_return_request_order_id FOREIGN KEY (order_id) REFERENCES orders (order_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE return_item ADD CONSTRAINT fk_return_item_return_request_id FOREIGN KEY (return_request_id) REFERENCES return_request (return_request_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE return_item ADD CONSTRAINT fk_return_item_order_item_id FOREIGN KEY (order_item_id) REFERENCES order_item (order_item_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE return_item ADD CONSTRAINT fk_return_item_exchange_product_variant_id FOREIGN KEY (exchange_product_variant_id) REFERENCES product_variant (product_variant_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE return_image ADD CONSTRAINT fk_return_image_return_request_id FOREIGN KEY (return_request_id) REFERENCES return_request (return_request_id) ON DELETE RESTRICT ON UPDATE RESTRICT;
ALTER TABLE return_request_status_history ADD CONSTRAINT fk_return_request_status_history_return_request_id FOREIGN KEY (return_request_id) REFERENCES return_request (return_request_id) ON DELETE RESTRICT ON UPDATE RESTRICT;

SET FOREIGN_KEY_CHECKS = 1;
