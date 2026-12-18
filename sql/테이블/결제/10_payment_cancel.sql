-- 내용확인 62c9768c27765790
-- payment_cancel 결제취소 (파생 · 상세)
--   결제의 전체·일부 취소를 대행사에 요청한 기록과 결과.
--   여러 번 나눠 취소하면 줄이 늘고, 실패해도 남는다.
--   환불 금액 계산은 환불이 하고, 반품 절차는 주문·배송 영역에 있다(D138, D140, D146, D185)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, payment, refund
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 늦은 입금: 272. 기한만료·입금전취소 뒤 가상계좌에 입금되면 사유 LATE_PAYMENT로 환불을 요청 상태로 만들고, 손님 주문 화면에 환불 계좌 입력 칸을 엶. 계좌를 받으면 그 계좌로 전액 취소를 요청함(토스는 입금된 가상계좌 취소에 환불 계좌가 필수). 손님에게 알리는 문자·메일이 생기기 전에는 관리자가 연락함(애플리케이션, D288)
--   [규칙] 가상계좌 환불 결과: 271. 취소 응답의 가상계좌환불상태가 처리중이면 환불을 완료로 하지 않고 처리중으로 둠. 토스는 국내 가상계좌 환불 결과를 웹훅으로 알리지 않으므로(웹훅 문서, CANCEL_STATUS_CHANGED는 해외 간편결제 전용) 1시간마다 결제를 재조회(LOOKUP)해 refundStatus를 맞춤: 완료면 환불 완료, 실패·일부실패면 환불 실패(관리자가 다시 처리). 환불기한이 지나도 처리중이면 관리자 확인 대상. 취소 응답에서 처음부터 완료·실패·일부실패가 오면 재조회 결과와 똑같이 처리(완료면 환불 완료, 실패·일부실패면 환불 실패, D292). 1시간은 출처 없음(Claude 생각). 주문 조건 227의 처리중에 이것도 들어감(애플리케이션, D287)
--   [규칙] cancel_reason_content: 143. 대행사에 취소를 요청할 때 사유내용이 비어 있으면 사유코드의 이름을 보냄. 주문 취소 사유는 단순변심 → CUSTOMER, 그 밖 → ETC + 내용(D285). 토스는 취소 사유(200자)가 필수(애플리케이션, D180)
--   [규칙] 취소 합계: 117. 결제 줄을 잠그고 완료한 취소 + 요청 중인 취소 ≤ 승인금액을 확인. 완료하면 취소합계·결제상태를 한 트랜잭션에서 바꿈(애플리케이션)
--   [규칙] cancel_reason_content, cancel_failure_content: 131. 사유·실패 글은 개인정보를 파기할 때 (개인정보 파기)로 바꿈. 파기할 때 = 주문을 분리보관할 때(조건 41·129)나 끝나고 5년 뒤(주문 조건 54)(애플리케이션, D235)
--   [규칙] 코드 컬럼: 133. 코드 컬럼은 해당 그룹에 등록된 값만(애플리케이션)
--   [삭제] payment_cancel: 134. 거래 기록은 삭제 거부(RESTRICT). 분리보관만 기한 뒤 삭제
--   [CHECK, 앱에서 검사] 154. 가상계좌환불상태는 입금된 가상계좌 결제의 취소에만(결제 표의 결제수단을 봐야 함)
--   [CHECK, 앱에서 검사] 142. 한 결제의 완료한 취소할인 합 ≤ 결제의 할인금액(여러 줄의 합)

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
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (payment_cancel_id),
  KEY idx_payment_cancel_refund (refund_id),
  UNIQUE KEY uk_payment_cancel_request (cancel_request_key),
  UNIQUE KEY uk_payment_cancel_provider (payment_id, provider_cancel_key),
  KEY idx_payment_cancel_status (cancel_status_code, cancel_requested_at),
  CONSTRAINT fk_payment_cancel_payment_id FOREIGN KEY (payment_id) REFERENCES payment (payment_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_payment_cancel_refund_id FOREIGN KEY (refund_id) REFERENCES refund (refund_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_payment_cancel_worker_id FOREIGN KEY (worker_id) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_payment_cancel_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_payment_cancel_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_payment_cancel_amount_attempt CHECK (cancel_amount >= 1 AND cancel_attempt_count >= 0 AND (cancel_actor_code = 'PROVIDER') = (cancel_attempt_count = 0)) /* 조건 113 */,
  CONSTRAINT ck_payment_cancel_status CHECK ((cancel_status_code = 'DONE') = (cancel_completed_at IS NOT NULL) AND (cancel_status_code = 'DONE') = (remaining_amount IS NOT NULL) AND (cancel_status_code = 'DONE') = (canceled_instant_discount_amount IS NOT NULL) AND (cancel_status_code = 'DONE') = (canceled_easy_payment_discount_amount IS NOT NULL) AND (cancel_status_code <> 'FAILED' OR cancel_failure_code IS NOT NULL OR cancel_failure_content IS NOT NULL)) /* 조건 114 */,
  CONSTRAINT ck_payment_cancel_actor CHECK ((cancel_actor_code = 'PROVIDER') = (cancel_request_key IS NULL) AND (cancel_actor_code = 'ADMIN') = (worker_id IS NOT NULL)) /* 조건 115 */,
  CONSTRAINT ck_payment_cancel_discounts CHECK ((canceled_instant_discount_amount IS NULL OR canceled_instant_discount_amount >= 0) AND (canceled_easy_payment_discount_amount IS NULL OR canceled_easy_payment_discount_amount >= 0)) /* 조건 142 */,
  CONSTRAINT ck_payment_cancel_reason_dates CHECK ((cancel_reason_code <> 'ETC' OR cancel_reason_content IS NOT NULL) AND (cancel_completed_at IS NULL OR cancel_completed_at >= cancel_requested_at)) /* 조건 116 */,
  CONSTRAINT ck_payment_cancel_text CHECK ((cancel_request_key IS NULL OR cancel_request_key REGEXP '[^[:space:]]') AND (provider_cancel_key IS NULL OR provider_cancel_key REGEXP '[^[:space:]]') AND (cancel_reason_content IS NULL OR cancel_reason_content REGEXP '[^[:space:]]') AND (cancel_failure_code IS NULL OR cancel_failure_code REGEXP '[^[:space:]]') AND (cancel_failure_content IS NULL OR cancel_failure_content REGEXP '[^[:space:]]')) /* 조건 130 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='결제취소: 결제를 취소한 요청과 결과를 저장한다';
