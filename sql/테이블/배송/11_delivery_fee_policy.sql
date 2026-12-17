-- 내용확인 5239204c060cc3eb
-- delivery_fee_policy 배송비정책 (핵심 · 업무규칙)
--   무료 배송 기준 금액과 기본 배송비.
--   바꿀 때 고치지 않고 새 줄을 더해 예전 값이 남는다. 주문은 그때 금액을 저장한다(DLV-11)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [삭제] delivery_fee_policy: 적용한 정책은 삭제하지 않음

CREATE TABLE delivery_fee_policy (
  delivery_fee_policy_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '배송비정책번호: 배송비 정책을 식별하는 일련번호. DB가 자동으로 부여한다',
  policy_start_at DATETIME NOT NULL COMMENT '정책시작일시: 이 기준을 적용하기 시작한 일시. 주문일시 이전의 가장 늦은 행이 그 주문의 정책이다',
  free_delivery_standard_amount INT NOT NULL COMMENT '무료배송기준금액: 상품 할인·쿠폰 할인을 뺀 상품 금액 합이 이 금액 이상이면 기본 배송비가 무료(처음 값 50,000, D214, D265. 키르시 이용안내는 30,000)',
  base_delivery_fee_amount INT NOT NULL COMMENT '기본배송비금액: 무료 기준 미만일 때 받는 배송비(처음 값 3,000, 이용안내)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (delivery_fee_policy_id),
  UNIQUE KEY uk_delivery_fee_policy_start (policy_start_at),
  CONSTRAINT fk_delivery_fee_policy_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_delivery_fee_policy_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='배송비정책: 무료 배송 기준과 기본 배송비를 저장한다';
