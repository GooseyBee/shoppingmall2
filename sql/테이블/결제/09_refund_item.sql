-- 내용확인 6c74956e4e8ed526
-- refund_item 환불상품 (파생 · 상세)
--   환불 1건에서 돌려주는 주문상품과 수량, 그 몫의 금액.
--   쿠폰을 나눠 쓴 주문은 그 상품의 쿠폰 몫만큼 덜 돌려준다(RFD-12, D185)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, order_item, refund
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 수량·금액 합: 153. 한 주문상품의 환불 수량 합 ≤ 주문 수량. 환불상품몫금액 합 = 환불의 환불상품금액(애플리케이션, D185)

CREATE TABLE refund_item (
  refund_id BIGINT NOT NULL COMMENT '환불번호: 이 상품을 돌려주는 환불의 번호',
  order_item_id BIGINT NOT NULL COMMENT '주문상품번호: 돌려주는 주문상품의 번호',
  refund_quantity INT NOT NULL COMMENT '환불수량: 돌려주는 수량. 주문 수량에서 이미 돌려준 수량을 뺀 것보다 많을 수 없다',
  refund_item_amount INT NOT NULL COMMENT '환불상품몫금액: 이 상품·수량의 결제 몫(원). 쿠폰·할인을 나눠 뺀 뒤의 금액(RFD-12)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (refund_id, order_item_id),
  KEY idx_refund_item_order_item (order_item_id),
  CONSTRAINT fk_refund_item_refund_id FOREIGN KEY (refund_id) REFERENCES refund (refund_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_refund_item_order_item_id FOREIGN KEY (order_item_id) REFERENCES order_item (order_item_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_refund_item_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_refund_item_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_refund_item_amounts CHECK (refund_quantity >= 1 AND refund_item_amount >= 0) /* 조건 152 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='환불상품: 환불에서 돌려주는 주문상품과 수량·금액을 저장한다';
