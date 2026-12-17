-- 내용확인 d9a82fcdc482f171
-- payment_easy 결제간편 (파생 · 상세)
--   간편결제의 금액.
--   결제와 1:1이며 어느 간편결제인지는 결제의 결제수단으로 안다.
--   카드로 낸 몫은 결제카드에 있다(D140, D151)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, payment
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 수단별 상세: 108. 수단에 맞는 상세만 두고, 카드·간편결제는 승인할 때 한 트랜잭션에서 만듦. 승인된 카드·간편결제의 금액 합 = 승인금액(대행사를 정하면 확인)(애플리케이션)
--   [삭제] payment_easy: 134. 거래 기록은 삭제 거부(RESTRICT). 분리보관만 기한 뒤 삭제

CREATE TABLE payment_easy (
  payment_id BIGINT NOT NULL COMMENT '결제번호: 간편결제로 낸 결제의 번호(1:1)',
  easy_payment_paid_amount INT NOT NULL DEFAULT 0 COMMENT '간편결제실결제금액: 간편결제사의 머니·포인트로 낸 금액(원). 카드로만 냈으면 0',
  easy_payment_discount_amount INT NOT NULL DEFAULT 0 COMMENT '간편결제할인금액: 간편결제사가 할인한 금액(원). 없으면 0',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (payment_id),
  CONSTRAINT fk_payment_easy_payment_id FOREIGN KEY (payment_id) REFERENCES payment (payment_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_payment_easy_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_payment_easy_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_payment_easy_amounts CHECK (easy_payment_paid_amount >= 0 AND easy_payment_discount_amount >= 0) /* 조건 107 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='결제간편: 간편결제로 실제 낸 금액과 할인 금액을 저장한다';
