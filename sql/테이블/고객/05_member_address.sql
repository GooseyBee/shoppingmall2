-- 내용확인 b751930c7cef14d8
-- member_address 배송지 (파생 · 상세)
--   회원이 주소록에 등록한 받는 사람과 주소.
--   회원 1명에 10개까지이고 기본 배송지는 1개다.
--   주문할 때 주문배송지에 복사하므로 고치거나 지워도 예전 주문은 바뀌지 않는다(D87).
--   고정하면 최근 배송 주소로 자동 변경되지 않는다.
--   생김: 가입 때 주소를 적거나 배송지를 등록할 때.
--   지움: 회원이 지우거나 탈퇴할 때(D75, D77)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, member
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 최대 개수: 회원당 10개까지(애플리케이션, D77)
--   [규칙] 기본 배송지: 배송지가 있으면 1개는 기본. 기본을 삭제하면 남은 배송지 중 가장 최근에 등록한 것을 기본으로 지정(애플리케이션, D263)
--   [규칙] 주문: 주문할 때는 주소를 주문에 복사한다. 배송지를 수정·삭제해도 예전 주문은 바뀌지 않음(주문·배송 영역)
--   [삭제] member_id: 탈퇴 처리 때 함께 삭제(D75). 회원 행 자체는 삭제하지 않음(RESTRICT)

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
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (member_address_id),
  UNIQUE KEY uk_member_address_default ((CASE WHEN is_default THEN member_id END)),
  KEY idx_member_address_member (member_id),
  CONSTRAINT fk_member_address_member_id FOREIGN KEY (member_id) REFERENCES member (member_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_member_address_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_member_address_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_member_address_postal_code CHECK ((postal_code IS NULL OR postal_code REGEXP '^[0-9]{5}$')) /* 조건 postal_code */,
  CONSTRAINT ck_member_address_name_text CHECK ((address_name IS NULL OR address_name REGEXP '[^[:space:]]')) /* 조건 address_name */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='배송지: 회원이 주소록에 등록한 받는 사람과 주소를 저장한다';
