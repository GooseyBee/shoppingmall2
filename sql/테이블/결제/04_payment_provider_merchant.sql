-- 내용확인 a3ac72d2b7bf0229
-- payment_provider_merchant 결제대행사상점 (핵심 · 업무주체)
--   결제 대행사와 계약한 상점 1곳: 대행사와 대행사가 준 상점아이디(MID), 새 결제를 받는 기간.
--   대행사나 상점아이디가 바뀌면 고치지 않고 새 줄을 더하므로, 예전 결제는 예전 상점으로 취소·조회한다.
--   비밀키는 저장하지 않는다(.env, D179). 새 결제를 받는 상점은 한 번에 하나다(D244)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 한 번에 하나: 237. 사용 기간이 겹치는 상점 금지. 새 상점을 더할 때 지금 상점의 종료일시를 새 상점의 시작일시로 같은 트랜잭션에서 채움(애플리케이션, D244)
--   [규칙] 코드 컬럼: 133. 코드 컬럼은 해당 그룹에 등록된 값만(애플리케이션)
--   [삭제] payment_provider_merchant: 결제·통지가 가리키면 삭제 거부(RESTRICT). 그만 쓰면 종료일시를 채움

CREATE TABLE payment_provider_merchant (
  payment_provider_merchant_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '결제대행사상점번호: 대행사 상점을 식별하는 일련번호. DB가 자동으로 부여한다(D141)',
  payment_provider_code VARCHAR(30) NOT NULL COMMENT '결제대행사코드: 상점을 연 대행사. 지금은 TOSS_PAYMENTS 토스페이먼츠',
  provider_merchant_code VARCHAR(200) NOT NULL COMMENT '대행사상점아이디: 대행사가 발급한 상점아이디(토스 Payment 객체의 mId)',
  merchant_start_at DATETIME NOT NULL COMMENT '상점사용시작일시: 이 상점으로 새 결제를 받기 시작한 일시',
  merchant_end_at DATETIME NULL COMMENT '상점사용종료일시: 새 결제를 그만 받은 일시. 지금 쓰는 상점이면 비어 있다. 끝난 뒤에도 예전 결제의 취소·조회에는 쓴다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (payment_provider_merchant_id),
  UNIQUE KEY uk_payment_provider_merchant (payment_provider_code, provider_merchant_code),
  KEY idx_payment_provider_merchant_period (merchant_start_at),
  CONSTRAINT fk_payment_provider_merchant_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_payment_provider_merchant_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_payment_provider_merchant_period CHECK ((merchant_end_at IS NULL OR merchant_end_at > merchant_start_at)) /* 조건 235 */,
  CONSTRAINT ck_payment_provider_merchant_text CHECK ((provider_merchant_code IS NULL OR provider_merchant_code REGEXP '[^[:space:]]')) /* 조건 130 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='결제대행사상점: 결제 대행사와 계약한 상점(상점아이디)과 쓰는 기간을 저장한다';
