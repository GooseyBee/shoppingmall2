-- 내용확인 1e77e17dd8c9c05c
-- cash_receipt 현금영수증 (파생 · 상세)
--   현금영수증 발급 1건 또는 취소 1건.
--   다시 발급하거나 일부 취소하면 줄이 늘고, 취소 줄은 원래 영수증을 가리킨다.
--   발급번호는 가린 값만 저장한다(D141, D147, D148)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, payment, payment_cancel
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 발급 대상·취소 합계: 127. 계좌이체·가상계좌만 발급(간편결제의 머니는 대행사를 정하면 확인). 취소 줄의 결제·원영수증의 결제가 같고 취소 합계 ≤ 발급금액(애플리케이션)
--   [규칙] 중복 발급: 136. 결제 줄을 잠그고 요청·완료인 발급에서 완료한 취소를 뺀 합 ≤ 결제의 남은 금액을 확인한 뒤 발급(애플리케이션)
--   [규칙] masked_issue_number: 145. 가린 번호는 개인정보를 파기할 때(분리보관 조건 41·129나 5년 뒤 주문 조건 54) 숫자를 모두 *로 바꿈. 빈칸으로 두지 않아 필수·* 포함 조건(104·126)을 그대로 지킴(애플리케이션, D184)
--   [규칙] issue_failure_content: 131. 사유·실패 글은 개인정보를 파기할 때 (개인정보 파기)로 바꿈. 파기할 때 = 주문을 분리보관할 때(조건 41·129)나 끝나고 5년 뒤(주문 조건 54)(애플리케이션, D235)
--   [규칙] 코드 컬럼: 133. 코드 컬럼은 해당 그룹에 등록된 값만(애플리케이션)
--   [삭제] cash_receipt: 134. 거래 기록은 삭제 거부(RESTRICT). 분리보관만 기한 뒤 삭제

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
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (cash_receipt_id),
  UNIQUE KEY uk_cash_receipt_request (cash_receipt_request_key),
  KEY idx_cash_receipt_payment (payment_id, issue_requested_at),
  KEY idx_cash_receipt_cancel (payment_cancel_id),
  KEY idx_cash_receipt_origin (origin_cash_receipt_id),
  KEY idx_cash_receipt_status (cash_receipt_status_code, issue_requested_at),
  CONSTRAINT fk_cash_receipt_payment_id FOREIGN KEY (payment_id) REFERENCES payment (payment_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_cash_receipt_payment_cancel_id FOREIGN KEY (payment_cancel_id) REFERENCES payment_cancel (payment_cancel_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_cash_receipt_origin_cash_receipt_id FOREIGN KEY (origin_cash_receipt_id) REFERENCES cash_receipt (cash_receipt_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_cash_receipt_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_cash_receipt_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_cash_receipt_amount_origin CHECK (cash_receipt_amount >= 1 AND (cash_receipt_issue_type_code = 'CANCEL') = (origin_cash_receipt_id IS NOT NULL) AND (cash_receipt_issue_type_code = 'CANCEL' OR payment_cancel_id IS NULL)) /* 조건 125 */,
  CONSTRAINT ck_cash_receipt_status CHECK ((cash_receipt_status_code <> 'DONE' OR issue_completed_at IS NOT NULL) AND (cash_receipt_status_code <> 'FAILED' OR issue_failure_code IS NOT NULL OR issue_failure_content IS NOT NULL) AND masked_issue_number LIKE '%*%') /* 조건 126 */,
  CONSTRAINT ck_cash_receipt_text CHECK ((cash_receipt_request_key IS NULL OR cash_receipt_request_key REGEXP '[^[:space:]]') AND (masked_issue_number IS NULL OR masked_issue_number REGEXP '[^[:space:]]') AND (provider_receipt_key IS NULL OR provider_receipt_key REGEXP '[^[:space:]]') AND (tax_approval_number IS NULL OR tax_approval_number REGEXP '[^[:space:]]') AND (cash_receipt_url IS NULL OR cash_receipt_url REGEXP '[^[:space:]]') AND (issue_failure_code IS NULL OR issue_failure_code REGEXP '[^[:space:]]') AND (issue_failure_content IS NULL OR issue_failure_content REGEXP '[^[:space:]]')) /* 조건 130 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='현금영수증: 현금영수증 발급과 취소를 저장한다';
