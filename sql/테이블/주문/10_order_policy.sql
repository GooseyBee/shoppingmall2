-- 내용확인 a1a488ae23896260
-- order_policy 주문정책 (핵심 · 업무규칙)
--   주문에 적용하는 기준 값: 자동 구매확정 일수, 비회원 장바구니 보관 일수, 미결제 주문 보관 일수.
--   바꿀 때 고치지 않고 적용 시작 일시를 정해 새 줄을 추가하므로 예전 주문의 기준이 남고 예약도 된다.
--   다른 테이블과 선으로 잇지 않고 일시로 찾는다(D96, D98, D130)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 수정: 적용을 시작한 행은 수정하지 않고 새 행을 추가
--   [규칙] 첫 정책: 82. 쇼핑몰을 열기 전에 첫 정책을 등록(애플리케이션, D130)
--   [규칙] 적용 시점: 83. 장바구니는 마지막으로 담거나 바꾼 때, 자동 구매확정과 미결제는 주문일시의 정책을 적용(애플리케이션, D130)
--   [삭제] order_policy: 적용한 정책은 삭제하지 않음

CREATE TABLE order_policy (
  order_policy_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '주문정책번호: 주문 정책을 식별하는 일련번호. DB가 자동으로 부여한다(D104)',
  policy_start_at DATETIME NOT NULL COMMENT '정책시작일시: 이 기준을 적용하기 시작한 일시. 주문일시 이전의 가장 늦은 행이 그 주문의 정책이다',
  auto_confirm_day_count INT NOT NULL COMMENT '자동구매확정일수: 배송완료 뒤 자동으로 구매확정하는 일수(처음 값 7)(D103)',
  guest_cart_keep_day_count INT NOT NULL COMMENT '비회원장바구니보관일수: 비회원 장바구니를 보관하는 일수(처음 값 30)(D103)',
  unpaid_order_keep_day_count INT NOT NULL COMMENT '미결제주문보관일수: 결제 없이 자동 취소된 주문의 개인정보를 보관하는 일수(처음 값 30)(D121, D130)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (order_policy_id),
  UNIQUE KEY uk_order_policy_start (policy_start_at),
  CONSTRAINT fk_order_policy_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_order_policy_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_order_policy_days CHECK (auto_confirm_day_count >= 1 AND guest_cart_keep_day_count >= 1 AND unpaid_order_keep_day_count >= 1) /* 조건 25 */,
  CONSTRAINT ck_order_policy_start CHECK (policy_start_at > created_at) /* 조건 81 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='주문정책: 자동 구매확정 일수처럼 주문에 적용하는 기준 값을 저장한다';
