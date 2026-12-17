-- 내용확인 be85f13a745a1161
-- payment_policy 결제정책 (핵심 · 업무규칙)
--   결제수단마다 적용하는 결제 기한.
--   바꿀 때 고치지 않고 적용 시작 일시를 정해 새 줄을 추가하므로 예전 기준이 남는다.
--   다른 테이블과 선으로 잇지 않고 수단과 일시로 찾는다(D138, D147)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 첫 정책·수정: 103. 쇼핑몰을 열기 전에 수단 7개의 첫 정책 등록. 시작한 줄은 수정하지 않고, 시작 전 줄의 시작일시도 지난 때로 바꾸지 않음(애플리케이션)
--   [규칙] 코드 컬럼: 133. 코드 컬럼은 해당 그룹에 등록된 값만(애플리케이션)
--   [삭제] payment_policy: 적용한 정책은 삭제하지 않음

CREATE TABLE payment_policy (
  payment_policy_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '결제정책번호: 결제정책을 식별하는 일련번호. DB가 자동으로 부여한다(D141)',
  payment_method_code VARCHAR(30) NOT NULL COMMENT '결제수단코드: 이 기한을 적용하는 결제수단',
  policy_start_at DATETIME NOT NULL COMMENT '정책시작일시: 이 기준을 적용하기 시작하는 일시. 결제기한분수는 주문한 일시, 입금기한분수는 발급한 일시로 찾는다',
  payment_limit_minute_count INT NOT NULL COMMENT '결제기한분수: 주문한 뒤 결제를 마치거나 가상계좌를 발급할 때까지의 시간(분). 처음 값은 30(D166)',
  deposit_limit_minute_count INT NULL COMMENT '입금기한분수: 가상계좌를 발급한 뒤 입금할 때까지의 시간(분). 가상계좌만 필수이고 처음 값은 1440. 그 밖의 수단은 비어 있다(D166)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (payment_policy_id),
  UNIQUE KEY uk_payment_policy_start (payment_method_code, policy_start_at),
  CONSTRAINT fk_payment_policy_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_payment_policy_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_payment_policy_limits CHECK (payment_limit_minute_count >= 1 AND policy_start_at > created_at AND (payment_method_code = 'VIRTUAL_ACCOUNT') = (deposit_limit_minute_count IS NOT NULL) AND (deposit_limit_minute_count IS NULL OR deposit_limit_minute_count BETWEEN 1 AND 129600)) /* 조건 102 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='결제정책: 결제수단마다 적용하는 결제 기한을 저장한다';
