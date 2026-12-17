-- 내용확인 d55e5bac58f7198b
-- payment_provider_notification 결제대행사통지 (파생 · 상세)
--   결제 대행사가 보낸 통지의 원문과 처리 결과.
--   같은 통지가 또 오면 줄을 늘리지 않고 받은 횟수만 늘린다.
--   맞는 결제를 못 찾아도 남기며 원문은 기한(처음 90일) 뒤 비운다(D141, D148, D150)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, payment, payment_provider_merchant
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 입금 오류: 155. 입금 오류 통지(완료 → 입금대기)를 받으면 그 결제의 현금영수증을 대행사에 다시 조회해 맞추고, 발급 완료로 남아 있으면 취소를 요청함. 토스 문서에서 영수증이 어떻게 되는지는 확인 못 함(애플리케이션, D185)
--   [규칙] 통지 등록: 144. 가상계좌 통지는 PAYMENT_STATUS_CHANGED와 DEPOSIT_CALLBACK 중 하나만 대행사에 등록함. 둘 다 등록하면 같은 일이 키가 다른 통지로 두 번 옴(운영, D183)
--   [규칙] 통지 확인: 123. 통지를 그대로 믿지 않고 서명을 확인하고 대행사에 다시 조회한 뒤 처리(애플리케이션)
--   [규칙] 원문 파기: 124. 예정일이 지나거나 탈퇴·동의 철회하면 원문을 비움(애플리케이션)
--   [규칙] process_failure_content: 131. 사유·실패 글은 개인정보를 파기할 때 (개인정보 파기)로 바꿈. 파기할 때 = 주문을 분리보관할 때(조건 41·129)나 끝나고 5년 뒤(주문 조건 54)(애플리케이션, D235)
--   [규칙] 코드 컬럼: 133. 코드 컬럼은 해당 그룹에 등록된 값만(애플리케이션)
--   [삭제] payment_provider_notification: 134. 거래 기록은 삭제 거부(RESTRICT). 분리보관만 기한 뒤 삭제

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
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (payment_provider_notification_id),
  UNIQUE KEY uk_payment_notification (payment_provider_merchant_id, notification_key),
  KEY idx_payment_notification_payment (payment_id, notification_received_at),
  KEY idx_payment_notification_status (notification_status_code, notification_received_at),
  KEY idx_payment_notification_destroy (raw_text_destroy_due_at),
  CONSTRAINT fk_payment_provider_notification_payment_id FOREIGN KEY (payment_id) REFERENCES payment (payment_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_payment_provider_notification_payment_provider_merchant_id FOREIGN KEY (payment_provider_merchant_id) REFERENCES payment_provider_merchant (payment_provider_merchant_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_payment_provider_notification_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_payment_provider_notification_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_payment_provider_notification_process CHECK (notification_received_count >= 1 AND (notification_status_code <> 'DONE' OR (notification_processed_at IS NOT NULL AND payment_id IS NOT NULL)) AND (notification_status_code <> 'FAILED' OR process_failure_content IS NOT NULL) AND raw_text_destroy_due_at > notification_received_at) /* 조건 122 */,
  CONSTRAINT ck_payment_provider_notification_text CHECK ((notification_key IS NULL OR notification_key REGEXP '[^[:space:]]') AND (notification_raw_text IS NULL OR notification_raw_text REGEXP '[^[:space:]]') AND (process_failure_content IS NULL OR process_failure_content REGEXP '[^[:space:]]')) /* 조건 130 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='결제대행사통지: 결제 대행사가 보낸 통지와 처리 결과를 저장한다';
