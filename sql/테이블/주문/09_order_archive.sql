-- 내용확인 7287100e3b84b21f
-- order_archive 주문분리보관 (파생 · 상세)
--   탈퇴한 회원이나 동의를 철회한 비회원의 주문자·받는 사람 정보를 따로 보존하는 곳.
--   주문자는 회원 주문이면 회원 표에서, 비회원 주문이면 비회원주문에서 복사한다(D227).
--   진행 중인 주문은 끝난 뒤에 옮긴다.
--   분쟁·법정 확인과 불량 반품 접수(조건 280) 때만 조회하며 주문이 끝나고 5년 뒤 삭제한다.
--   동의를 철회하면 꼭 보존할 의무는 없지만 보존할 수 있고(전자상거래법 제6조 2항, 법제처-25-1025), 분쟁 확인에 필요해 보관한다. 기간은 시행령 제6조, 시작일은 법에서 찾지 못해 주문이 끝난 날로 정함(D97, D102, D313)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, orders
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 옮기기: 41. 이곳에 저장, 비회원주문 줄과 주문배송지 삭제, 주문의 개인정보제거일시 기록을 한 트랜잭션에서 처리. 회원은 탈퇴 뒤 마지막 주문이 끝날 때 회원 표를 비우기 전에 복사(D231). 배송메시지는 옮기지 않음(D227)
--   [규칙] 옮기지 않는 주문: 79. 미결제로 취소된 주문과 주문이 끝나고 5년이 지난 주문은 옮기지 않고 바로 비움(법 확인 필요, 애플리케이션, D128)
--   [규칙] 열람 기록: 80. 열어 본 사람·일시·이유는 admin_access_log에 남김(정보주체유형 ARCHIVE, 열람사유 필수, ADM-01, D128, D274)
--   [규칙] 접근: 분쟁·법정 확인과 불량 반품 접수(조건 280) 때만 조회하도록 권한을 따로 줌
--   [규칙] 옮긴 뒤 불량 반품: 280. 옮긴 주문도 광고와 다름(불량 포함)은 조건 187 기한 안이면 관리자가 고객센터에서 받음. 이곳에서 주문을 찾고(조건 80 열람 기록), 회수지는 고객에게 새로 물어 반품요청에 적음(조건 205). 반품·환불이 끝나면 새로 적은 정보를 조건 41·183대로 다시 비우고, 보존기한일자를 다시 끝난 날(조건 227) + 5년으로 늘림. 결제·배송 분리보관도 같은 날로 맞춤(애플리케이션, D315)
--   [규칙] archive_reason_code: code 테이블 해당 그룹에 등록된 값만 허용(애플리케이션에서 검증, 조건 43)
--   [삭제] order_archive: 보존기한일자가 지나면 행을 삭제(파기)

CREATE TABLE order_archive (
  order_id BIGINT NOT NULL COMMENT '주문번호: 정보를 분리한 주문의 번호(1:1)',
  archive_reason_code VARCHAR(30) NOT NULL COMMENT '보관사유코드: 분리보관 사유. WITHDRAWN 탈퇴, CONSENT_REVOKED 동의철회 중 하나',
  archived_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '보관일시: 주문에서 이곳으로 옮긴 일시. 진행 중이던 주문은 끝난 뒤에 옮긴다(D102)',
  retention_until_date DATE NOT NULL COMMENT '보존기한일자: 파기할 날짜. 주문이 끝난 날(조건 227) + 5년(시작일은 법에서 찾지 못해 우리가 정함, D313)',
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
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (order_id),
  KEY idx_order_archive_retention (retention_until_date),
  KEY idx_order_archive_mobile (orderer_mobile_phone_hash),
  CONSTRAINT fk_order_archive_order_id FOREIGN KEY (order_id) REFERENCES orders (order_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_order_archive_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_order_archive_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_order_archive_postal_code CHECK (postal_code REGEXP '^[0-9]{5}$') /* 조건 26 */,
  CONSTRAINT ck_order_archive_retention CHECK (retention_until_date > DATE(archived_at)) /* 조건 77 */,
  CONSTRAINT ck_order_archive_text CHECK ((orderer_name IS NULL OR orderer_name REGEXP '[^[:space:]]') AND (orderer_mobile_phone_number IS NULL OR orderer_mobile_phone_number REGEXP '[^[:space:]]') AND (orderer_mobile_phone_hash IS NULL OR orderer_mobile_phone_hash REGEXP '[^[:space:]]') AND (orderer_email IS NULL OR orderer_email REGEXP '[^[:space:]]') AND (recipient_name IS NULL OR recipient_name REGEXP '[^[:space:]]') AND (recipient_mobile_phone_number IS NULL OR recipient_mobile_phone_number REGEXP '[^[:space:]]') AND (recipient_phone_number IS NULL OR recipient_phone_number REGEXP '[^[:space:]]') AND (base_address IS NULL OR base_address REGEXP '[^[:space:]]') AND (detail_address IS NULL OR detail_address REGEXP '[^[:space:]]')) /* 조건 78 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='주문분리보관: 탈퇴하거나 동의를 철회한 사람의 주문 개인정보를 따로 보관한다';
