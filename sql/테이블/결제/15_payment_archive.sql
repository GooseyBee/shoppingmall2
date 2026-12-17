-- 내용확인 514bfeb2e6e92b8c
-- payment_archive 결제분리보관 (파생 · 상세)
--   탈퇴하거나 동의를 철회한 사람의 가상계좌번호·입금자명을 따로 보존하는 곳.
--   주문을 분리보관할 때 함께 옮기고 결제가상계좌에서는 비운다.
--   보존기한이 지나면 삭제한다(5년, 시작일은 법 확인 필요, D146)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, payment
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 옮기기·파기: 129. 계좌번호가 남아 있으면 주문분리보관과 같은 트랜잭션에서 옮기고 결제가상계좌에서 비움. 기한이 지나면 삭제(애플리케이션)
--   [규칙] 코드 컬럼: 133. 코드 컬럼은 해당 그룹에 등록된 값만(애플리케이션)
--   [삭제] payment_archive: 보존기한일자가 지나면 행을 삭제(파기)

CREATE TABLE payment_archive (
  payment_id BIGINT NOT NULL COMMENT '결제번호: 정보를 분리한 결제의 번호(1:1)',
  archive_reason_code VARCHAR(30) NOT NULL COMMENT '보관사유코드: WITHDRAWN 탈퇴, CONSENT_REVOKED 동의철회 중 하나',
  archived_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '보관일시: 이곳으로 옮긴 일시',
  retention_until_date DATE NOT NULL COMMENT '보존기한일자: 파기할 날짜. 같은 주문의 주문분리보관과 같다',
  virtual_account_number VARCHAR(500) NOT NULL COMMENT '가상계좌번호: 옮긴 계좌번호(암호화)',
  depositor_name VARCHAR(500) NULL COMMENT '입금자명: 옮긴 입금자 이름(암호화). 입금하지 않았으면 비어 있다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (payment_id),
  KEY idx_payment_archive_retention (retention_until_date),
  CONSTRAINT fk_payment_archive_payment_id FOREIGN KEY (payment_id) REFERENCES payment (payment_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_payment_archive_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_payment_archive_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_payment_archive_retention CHECK (retention_until_date > DATE(archived_at)) /* 조건 128 */,
  CONSTRAINT ck_payment_archive_text CHECK ((virtual_account_number IS NULL OR virtual_account_number REGEXP '[^[:space:]]') AND (depositor_name IS NULL OR depositor_name REGEXP '[^[:space:]]')) /* 조건 130 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='결제분리보관: 탈퇴한 사람의 가상계좌번호·입금자명을 따로 저장한다';
