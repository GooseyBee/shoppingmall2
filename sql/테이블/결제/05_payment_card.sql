-- 내용확인 5fb25951ebbc2d77
-- payment_card 결제카드 (파생 · 상세)
--   카드로 승인된 결제의 카드 정보.
--   결제와 1:1이며 간편결제를 카드로 낸 때도 생길 수 있다.
--   카드번호 전체·CVC·비밀번호는 저장하지 않는다(D137, D140)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, payment
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 수단별 상세: 108. 수단에 맞는 상세만 두고, 카드·간편결제는 승인할 때 한 트랜잭션에서 만듦. 승인된 카드·간편결제의 금액 합 = 승인금액(대행사를 정하면 확인)(애플리케이션)
--   [규칙] masked_card_number: 145. 가린 번호는 개인정보를 파기할 때(분리보관 조건 41·129나 5년 뒤 주문 조건 54) 숫자를 모두 *로 바꿈. 빈칸으로 두지 않아 필수·* 포함 조건(104·126)을 그대로 지킴(애플리케이션, D184)
--   [규칙] 코드 컬럼: 133. 코드 컬럼은 해당 그룹에 등록된 값만(애플리케이션)
--   [삭제] payment_card: 134. 거래 기록은 삭제 거부(RESTRICT). 분리보관만 기한 뒤 삭제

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
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (payment_id),
  KEY idx_payment_card_approval (card_approval_number),
  CONSTRAINT fk_payment_card_payment_id FOREIGN KEY (payment_id) REFERENCES payment (payment_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_payment_card_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_payment_card_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_payment_card_card CHECK (card_paid_amount >= 0 AND (installment_month_count = 0 OR installment_month_count >= 2) AND (COALESCE(card_type_code, '') NOT IN ('DEBIT','GIFT') OR installment_month_count = 0) AND (NOT is_interest_free OR installment_month_count >= 2) AND masked_card_number LIKE '%*%' AND CHAR_LENGTH(REGEXP_REPLACE(masked_card_number, '[^0-9]', '')) <= 12) /* 조건 104 */,
  CONSTRAINT ck_payment_card_text CHECK ((masked_card_number IS NULL OR masked_card_number REGEXP '[^[:space:]]') AND (card_approval_number IS NULL OR card_approval_number REGEXP '[^[:space:]]')) /* 조건 130 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='결제카드: 카드로 낸 결제의 카드사·할부·승인번호를 저장한다';
