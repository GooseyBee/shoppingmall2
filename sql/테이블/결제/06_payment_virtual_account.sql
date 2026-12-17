-- 내용확인 4a75b74a3aee57c6
-- payment_virtual_account 결제가상계좌 (파생 · 상세)
--   발급한 가상계좌와 입금 기한.
--   결제와 1:1이며 계좌번호·입금자명은 암호화하고 분리보관·파기하면 비운다.
--   기한 안에 입금하지 않으면 결제는 기한만료가 된다(D140, D142, D151)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, payment
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 가상계좌 발급: 106. 발급할 때 계좌번호 필수이며 주문 결제이면 orders.payment_expires_at을 입금기한으로 함께 바꿈(한 트랜잭션, D142). 입금기한 = 발급일시 + 입금기한분수. 추가 결제이면 입금기한 ≤ 납부기한(넘으면 납부기한으로 줄임)(애플리케이션, D222)
--   [규칙] 수단별 상세: 108. 수단에 맞는 상세만 두고, 카드·간편결제는 승인할 때 한 트랜잭션에서 만듦. 승인된 카드·간편결제의 금액 합 = 승인금액(대행사를 정하면 확인)(애플리케이션)
--   [규칙] virtual_account_number, depositor_name: 132. 미결제 주문 파기(30일) 때 가상계좌번호·입금자명도 비움(D151)(애플리케이션)
--   [규칙] 코드 컬럼: 133. 코드 컬럼은 해당 그룹에 등록된 값만(애플리케이션)
--   [삭제] payment_virtual_account: 134. 거래 기록은 삭제 거부(RESTRICT). 분리보관만 기한 뒤 삭제

CREATE TABLE payment_virtual_account (
  payment_id BIGINT NOT NULL COMMENT '결제번호: 가상계좌로 낸 결제의 번호(1:1)',
  virtual_account_bank_code VARCHAR(30) NOT NULL COMMENT '가상계좌은행코드: 가상계좌를 발급한 은행',
  virtual_account_number VARCHAR(500) NULL COMMENT '가상계좌번호: 발급된 계좌번호(암호화). 발급할 때 필수이며 분리보관·파기하면 비운다',
  depositor_name VARCHAR(500) NULL COMMENT '입금자명: 입금한 사람의 이름(암호화). 입금 전이거나 비웠으면 비어 있다',
  deposit_expires_at DATETIME NOT NULL COMMENT '입금기한일시: 입금해야 하는 일시. 발급할 때 주문의 결제기한도 이 값으로 늦춘다(D142)',
  deposited_at DATETIME NULL COMMENT '입금일시: 입금된 일시. 입금 전이면 비어 있다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (payment_id),
  KEY idx_payment_va_expiry (deposit_expires_at),
  CONSTRAINT fk_payment_virtual_account_payment_id FOREIGN KEY (payment_id) REFERENCES payment (payment_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_payment_virtual_account_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_payment_virtual_account_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_payment_virtual_account_expires CHECK (deposit_expires_at > created_at) /* 조건 105 */,
  CONSTRAINT ck_payment_virtual_account_text CHECK ((virtual_account_number IS NULL OR virtual_account_number REGEXP '[^[:space:]]') AND (depositor_name IS NULL OR depositor_name REGEXP '[^[:space:]]')) /* 조건 130 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='결제가상계좌: 발급한 가상계좌와 입금 기한·입금 일시를 저장한다';
