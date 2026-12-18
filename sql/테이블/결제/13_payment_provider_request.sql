-- 내용확인 eb36f8657d214e07
-- payment_provider_request 결제대행사요청 (파생 · 이력)
--   우리가 결제 대행사에 보낸 요청 1건과 받은 응답: 결제 승인, 결제 취소, 결과 재조회, 가상계좌 발급.
--   보낼 때마다 1줄이며 응답을 못 받아도 남긴다. 응답이 없으면 재조회로 결과를 확정한다(PAY-06).
--   원문은 기한(처음 90일) 뒤 비운다(D242)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, payment, payment_cancel
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 응답 없음: 233. 응답 없음이면 같은 결제를 재조회(LOOKUP)하는 줄을 새로 남겨 결과를 확정하고, 확정 전에는 다시 승인·취소를 보내지 않음. 재조회에 대행사가 "그런 결제 없음"(토스 404 NOT_FOUND_PAYMENT)으로 답하면 다시 묻지 않고 끝냄: 승인중 결제는 실패(실패코드 NOT_FOUND_PAYMENT), 요청 상태 결제취소는 실패이고 그 환불도 실패(관리자가 확인해 다시 처리). 응답 없음·5xx는 정해질 때까지 계속 재조회(애플리케이션, PAY-06, D286)
--   [규칙] 원문 파기: 124. 통지 원문과 같게, 예정일이 지나거나 탈퇴·동의 철회하면 두 원문을 비움(애플리케이션, D242)
--   [규칙] 코드 컬럼: 133. 코드 컬럼은 해당 그룹에 등록된 값만(애플리케이션)
--   [삭제] payment_provider_request: 134. 거래 기록은 삭제 거부(RESTRICT). 분리보관만 기한 뒤 삭제

CREATE TABLE payment_provider_request (
  payment_provider_request_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '결제대행사요청번호: 대행사 요청을 식별하는 일련번호. DB가 자동으로 부여한다(D141)',
  payment_id BIGINT NOT NULL COMMENT '결제번호: 요청한 결제의 번호',
  payment_cancel_id BIGINT NULL COMMENT '결제취소번호: 취소 요청일 때 그 결제취소의 번호. 다른 요청이면 비어 있다',
  provider_request_type_code VARCHAR(30) NOT NULL COMMENT '대행사요청유형코드: APPROVE 결제 승인, CANCEL 결제 취소, VOID 입금 전 취소(가상계좌 닫기, D288), LOOKUP 결과 재조회, VIRTUAL_ACCOUNT 가상계좌 발급 중 하나(D242: 현금영수증·에스크로 배송 요청은 넣지 않음)',
  provider_request_raw_text MEDIUMTEXT NULL COMMENT '대행사요청원문: 보낸 글 전체(암호화). 예정일이 지나거나 탈퇴·동의 철회하면 비운다',
  provider_response_raw_text MEDIUMTEXT NULL COMMENT '대행사응답원문: 받은 글 전체(암호화). 응답을 못 받았거나 원문을 비웠으면 비어 있다',
  provider_response_code VARCHAR(30) NULL COMMENT '대행사응답코드: 대행사가 준 결과 코드(대행사 값을 그대로, 코드 사전에 넣지 않음). 성공했거나 응답을 못 받았으면 비어 있다',
  provider_request_result_code VARCHAR(30) NOT NULL COMMENT '대행사요청결과코드: SUCCESS 성공, FAILED 실패, NO_RESPONSE 응답 없음 중 하나',
  provider_requested_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '대행사요청일시: 요청을 보낸 일시',
  provider_responded_at DATETIME NULL COMMENT '대행사응답일시: 응답을 받은 일시. 응답을 못 받았으면 비어 있다',
  raw_text_destroy_due_at DATETIME NOT NULL COMMENT '원문파기예정일시: 원문을 비울 일시. 요청 일시 + 90일(통지와 같음, D148)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (payment_provider_request_id),
  KEY idx_payment_request_payment (payment_id, provider_requested_at),
  KEY idx_payment_request_cancel (payment_cancel_id),
  KEY idx_payment_request_result (provider_request_result_code, provider_requested_at),
  KEY idx_payment_request_destroy (raw_text_destroy_due_at),
  CONSTRAINT fk_payment_provider_request_payment_id FOREIGN KEY (payment_id) REFERENCES payment (payment_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_payment_provider_request_payment_cancel_id FOREIGN KEY (payment_cancel_id) REFERENCES payment_cancel (payment_cancel_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_payment_provider_request_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_payment_provider_request_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_payment_provider_request_cancel CHECK ((provider_request_type_code = 'CANCEL') = (payment_cancel_id IS NOT NULL)) /* 조건 231 */,
  CONSTRAINT ck_payment_provider_request_response CHECK ((provider_request_result_code = 'NO_RESPONSE') = (provider_responded_at IS NULL) AND (provider_request_result_code <> 'NO_RESPONSE' OR (provider_response_raw_text IS NULL AND provider_response_code IS NULL)) AND (provider_responded_at IS NULL OR provider_responded_at >= provider_requested_at) AND raw_text_destroy_due_at > provider_requested_at) /* 조건 232 */,
  CONSTRAINT ck_payment_provider_request_text CHECK ((provider_request_raw_text IS NULL OR provider_request_raw_text REGEXP '[^[:space:]]') AND (provider_response_raw_text IS NULL OR provider_response_raw_text REGEXP '[^[:space:]]') AND (provider_response_code IS NULL OR provider_response_code REGEXP '[^[:space:]]')) /* 조건 130 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='결제대행사요청: 우리가 결제 대행사에 보낸 요청과 받은 응답을 저장한다';
