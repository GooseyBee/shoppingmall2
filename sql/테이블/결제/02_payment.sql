-- 내용확인 08316f0fa4dec909
-- payment 결제 (핵심 · 대상)
--   결제하기를 누를 때마다 생기는 결제 시도 1건.
--   실패하거나 취소해도 남고, 진행 중이거나 성공한 결제는 결제수납마다 하나다.
--   적립금으로 전액 내면 생기지 않는다.
--   삭제하지 않는다(D138, D140, D145, D219)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, payment_collection, payment_provider_merchant
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] payment_provider_merchant_id: 236. 결제의 상점은 결제 요청 일시에 사용 기간 안인 상점(애플리케이션, D244)
--   [규칙] 에스크로 상태: 140. 에스크로 상태는 대행사 통지로 바꾸며, 통지가 도착한 순서가 아니라 통지 안의 상태로 판단(D174)(애플리케이션)
--   [규칙] 승인 전 확인: 95. 승인 전에 결제수납의 기한(주문 결제는 주문의 결제기한, 추가 결제는 납부기한)과 금액(요청금액 = 수납금액)을 확인. 승인금액이 요청금액과 다르면 바로 취소(애플리케이션, D219)
--   [규칙] 기한과 겹침: 96. 기한과 결제가 겹치면 주문 줄을 잠그고 먼저 처리된 쪽을 따름. 취소된 주문에 돈이 들어오면 전액 취소(애플리케이션)
--   [규칙] 응답 끊김: 97. 응답이 끊기면 새로 요청하지 않고 대행사에 다시 조회(애플리케이션)
--   [규칙] 전액 적립금: 98. 전액 적립금 주문에는 결제를 만들지 않음(애플리케이션)
--   [규칙] 입금 전 취소: 99. 입금 전에는 주문 전체만 취소하며 상태만 입금전취소로 바꾸고 결제취소는 만들지 않음. 다만 대행사에는 계좌 정보 없이 전체 취소(VOID 요청)를 보내 가상계좌를 닫음. 열린 채 두면 늦은 입금이 생김(토스 결제 취소 가이드: 입금 전이면 일반 결제처럼 취소, 환불 계좌 필요 없음)(D151, D157, D288)(애플리케이션)
--   [규칙] 상태 순서: 100. 상태 순서: 준비 → 승인중 → 완료·실패, 준비 → 실패, 준비·승인중 → 입금대기 → 완료·기한만료·입금전취소, 준비·승인중 → 기한만료, 완료 → 일부취소 → 전체취소, 완료 → 전체취소, 가상계좌의 입금 오류이면 완료 → 입금대기(토스 문서, D183). 기한만료·입금전취소 → 완료는 늦은 입금·승인일 때만이며 곧바로 전액 취소(가상계좌는 환불 계좌를 받은 뒤, 조건 272). 결제창만 열고 끝내지 않은 준비 결제는 주문이 기한만료면 기한만료, 고객 취소면 실패(실패코드 ORDER_CANCELED)(애플리케이션, D285)
--   [규칙] 추가 결제 에스크로: 214. 수납사유가 ORDER가 아닌 결제는 에스크로 false(토스 에스크로는 상품마다 배송을 등록해야 함, 애플리케이션, D222)
--   [규칙] 에스크로 취소: 137. 에스크로 결제는 구매 확정 전에는 전체만 취소하고 일부취소로 바꾸지 않음(D161)(애플리케이션)
--   [규칙] payment_ip_address: 238. 결제요청일시 + 90일이 지나거나 탈퇴·동의 철회하면 IP를 비움. 개인정보처리방침에 수집 항목·기간을 적음(애플리케이션·운영, D245)
--   [규칙] payment_failure_content: 131. 사유·실패 글은 개인정보를 파기할 때 (개인정보 파기)로 바꿈. 파기할 때 = 주문을 분리보관할 때(조건 41·129)나 끝나고 5년 뒤(주문 조건 54)(애플리케이션, D235)
--   [규칙] 코드 컬럼: 133. 코드 컬럼은 해당 그룹에 등록된 값만(애플리케이션)
--   [삭제] payment: 134. 거래 기록은 삭제 거부(RESTRICT). 분리보관만 기한 뒤 삭제

CREATE TABLE payment (
  payment_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '결제번호: 결제 시도를 식별하는 일련번호. DB가 자동으로 부여한다(D141)',
  payment_collection_id BIGINT NOT NULL COMMENT '결제수납번호: 이 결제로 내는 받을 돈(결제수납)의 번호. 주문은 결제수납을 거쳐 찾는다. 다시 시도하면 같은 수납에 줄이 늘어난다(D219)',
  payment_request_key VARCHAR(64) NOT NULL COMMENT '결제요청키: 시도마다 우리가 만드는 무작위 키. 대행사에 주문 식별값으로 보내고 두 번 처리되지 않게 막는다(PAY-05)',
  payment_provider_merchant_id BIGINT NOT NULL COMMENT '결제대행사상점번호: 결제를 요청한 대행사 상점(MID). 결제 요청 일시에 쓰던 상점이며 취소·조회도 이 상점으로 한다(D244)',
  provider_payment_key VARCHAR(200) NULL COMMENT '대행사결제키: 대행사가 부여한 결제 번호. 대행사에 전달되기 전에는 비어 있다',
  payment_method_code VARCHAR(30) NOT NULL COMMENT '결제수단코드: 고른 결제수단. CARD 카드, TRANSFER 계좌이체, VIRTUAL_ACCOUNT 가상계좌, KAKAOPAY, TOSSPAY, PAYCO, NAVERPAY 중 하나. 결제창에서 고객이 바꿀 수 있어 승인 응답의 실제 수단으로 고침(D285)',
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
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (payment_id),
  KEY idx_payment_ip_destroy (payment_requested_at),
  UNIQUE KEY uk_payment_request (payment_request_key),
  UNIQUE KEY uk_payment_provider_key (payment_provider_merchant_id, provider_payment_key),
  UNIQUE KEY uk_payment_active ((CASE WHEN payment_status_code IN ('IN_PROGRESS','WAITING_DEPOSIT','PAID','PARTIAL_CANCELED') THEN payment_collection_id END)),
  KEY idx_payment_collection (payment_collection_id, payment_requested_at),
  KEY idx_payment_status (payment_status_code, payment_requested_at),
  CONSTRAINT fk_payment_payment_collection_id FOREIGN KEY (payment_collection_id) REFERENCES payment_collection (payment_collection_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_payment_payment_provider_merchant_id FOREIGN KEY (payment_provider_merchant_id) REFERENCES payment_provider_merchant (payment_provider_merchant_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_payment_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_payment_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_payment_amounts CHECK (requested_payment_amount >= 1 AND (approved_payment_amount IS NULL OR approved_payment_amount >= 1) AND instant_discount_amount >= 0 AND canceled_total_amount >= 0 AND instant_discount_amount <= COALESCE(approved_payment_amount, 0)) /* 조건 88 */,
  CONSTRAINT ck_payment_approved CHECK ((payment_status_code IN ('PAID','PARTIAL_CANCELED','CANCELED')) = (approved_payment_amount IS NOT NULL) AND (payment_status_code IN ('PAID','PARTIAL_CANCELED','CANCELED')) = (payment_approved_at IS NOT NULL) AND (payment_status_code NOT IN ('PAID','PARTIAL_CANCELED','CANCELED','WAITING_DEPOSIT','VOIDED') OR provider_payment_key IS NOT NULL)) /* 조건 89 */,
  CONSTRAINT ck_payment_canceled_total CHECK (canceled_total_amount <= COALESCE(approved_payment_amount, 0)) /* 조건 90 */,
  CONSTRAINT ck_payment_status_amount CHECK ((payment_status_code <> 'PAID' OR canceled_total_amount = 0) AND (payment_status_code <> 'PARTIAL_CANCELED' OR (canceled_total_amount > 0 AND canceled_total_amount < approved_payment_amount)) AND (payment_status_code <> 'CANCELED' OR canceled_total_amount = approved_payment_amount) AND (payment_status_code NOT IN ('WAITING_DEPOSIT','VOIDED') OR payment_method_code = 'VIRTUAL_ACCOUNT')) /* 조건 91 */,
  CONSTRAINT ck_payment_bank CHECK (payment_bank_code IS NULL OR payment_method_code = 'TRANSFER') /* 조건 92 */,
  CONSTRAINT ck_payment_escrow_method CHECK (NOT is_escrow OR payment_method_code IN ('TRANSFER','VIRTUAL_ACCOUNT')) /* 조건 93 */,
  CONSTRAINT ck_payment_partial_cancelable CHECK ((approved_payment_amount IS NULL) = (is_partial_cancelable IS NULL) AND (payment_status_code <> 'PARTIAL_CANCELED' OR is_partial_cancelable)) /* 조건 141 */,
  CONSTRAINT ck_payment_escrow CHECK ((is_escrow OR (provider_escrow_key IS NULL AND escrow_status_code IS NULL AND escrow_confirmed_at IS NULL)) AND (provider_escrow_key IS NULL) = (escrow_status_code IS NULL) AND (COALESCE(escrow_status_code, '') = 'CONFIRMED') = (escrow_confirmed_at IS NOT NULL) AND (escrow_confirmed_at IS NULL OR escrow_confirmed_at >= payment_approved_at)) /* 조건 139 */,
  CONSTRAINT ck_payment_failed_expired CHECK ((payment_status_code = 'FAILED') = (payment_failed_at IS NOT NULL) AND (payment_status_code = 'EXPIRED') = (payment_expired_at IS NOT NULL) AND (payment_failed_at IS NULL OR payment_failed_at >= payment_requested_at) AND (payment_expired_at IS NULL OR payment_expired_at >= payment_requested_at)) /* 조건 138 */,
  CONSTRAINT ck_payment_approved_at_failure CHECK ((payment_approved_at IS NULL OR payment_approved_at >= payment_requested_at) AND (payment_status_code = 'FAILED') = (payment_failure_code IS NOT NULL OR payment_failure_content IS NOT NULL)) /* 조건 94 */,
  CONSTRAINT ck_payment_text CHECK ((payment_request_key IS NULL OR payment_request_key REGEXP '[^[:space:]]') AND (provider_payment_key IS NULL OR provider_payment_key REGEXP '[^[:space:]]') AND (provider_escrow_key IS NULL OR provider_escrow_key REGEXP '[^[:space:]]') AND (payment_failure_code IS NULL OR payment_failure_code REGEXP '[^[:space:]]') AND (payment_failure_content IS NULL OR payment_failure_content REGEXP '[^[:space:]]') AND (sales_slip_url IS NULL OR sales_slip_url REGEXP '[^[:space:]]') AND (payment_ip_address IS NULL OR payment_ip_address REGEXP '[^[:space:]]')) /* 조건 130 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='결제: 결제수납(받을 돈)을 결제하려고 한 시도 1건을 저장한다';
