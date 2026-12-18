-- 내용확인 c7a01464a7e79c09
-- stock_change_history 재고변동이력 (파생 · 이력)
--   단품의 창고 개수나 묶인 개수가 바뀔 때마다 1줄: 입고·출고·송장 취소·반품 도착·검수 합격·불합격 반송·불량·폐기·실사(D248, D253).
--   잡아 두고 푸는 것은 남기지 않는다(주문상품 기록으로 앎).
--   창고 ± 합은 재고수량, 묶인 ± 합은 묶인재고수량과 같아야 한다(D30).
--   주문 때문에 바뀌면 주문번호를, 관리자가 바꾸면 작업자를 남긴다(D98).
--   생김: 재고가 바뀔 때마다.
--   점 이력(D14)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, orders, product_variant
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [삭제] product_variant_id: 참조하는 하위 데이터가 있으면 삭제 거부(RESTRICT)

CREATE TABLE stock_change_history (
  stock_change_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '재고변동번호: 재고 변동 이력을 식별하는 일련번호',
  product_variant_id BIGINT NOT NULL COMMENT '단품번호: 재고가 변동된 단품의 번호',
  stock_change_quantity INT NOT NULL DEFAULT 0 COMMENT '재고변동수량: 창고 개수의 변동. 증가는 +, 감소는 −, 창고 개수가 그대로면 0(검수 합격·불량 발견)',
  held_change_quantity INT NOT NULL DEFAULT 0 COMMENT '묶인재고변동수량: 묶인 개수의 변동. 반품 도착·불량 발견은 +, 검수 합격·불합격 반송·폐기는 −(D253)',
  stock_change_reason_code VARCHAR(30) NOT NULL COMMENT '재고변동사유코드: 변동 사유. IN 입고, OUT 출고, OUT_CNCL 송장취소, DLV_BACK 반송도착, RTN 반품도착, RTN_OK 검수합격, RTN_BACK 불합격반송, DFCT 불량, DISP 폐기, ADJ 실사조정 중 하나(D14, D248, D253, D298)',
  stock_changed_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '재고변동일시: 재고가 변동된 일시',
  order_id BIGINT NULL COMMENT '주문번호: 재고 변동과 관련된 주문의 번호(출고·송장취소·반송도착·반품). 입고·불량·폐기·실사처럼 주문과 관련 없으면 비어 있다(D98)',
  worker_id BIGINT NULL COMMENT '작업자번호: 재고를 변동 처리한 관리자의 번호. 시스템이 처리했으면 비어 있다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (stock_change_id),
  KEY idx_stock_change_variant (product_variant_id, stock_changed_at),
  KEY idx_stock_change_order (order_id),
  CONSTRAINT fk_stock_change_history_product_variant_id FOREIGN KEY (product_variant_id) REFERENCES product_variant (product_variant_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_stock_change_history_order_id FOREIGN KEY (order_id) REFERENCES orders (order_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_stock_change_history_worker_id FOREIGN KEY (worker_id) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_stock_change_history_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_stock_change_history_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_stock_change_history_sign CHECK (NOT (stock_change_quantity = 0 AND held_change_quantity = 0) AND CASE stock_change_reason_code WHEN 'IN' THEN stock_change_quantity > 0 AND held_change_quantity = 0 WHEN 'OUT_CNCL' THEN stock_change_quantity > 0 AND held_change_quantity = 0 WHEN 'DLV_BACK' THEN stock_change_quantity > 0 AND held_change_quantity = 0 WHEN 'OUT' THEN stock_change_quantity < 0 AND held_change_quantity = 0 WHEN 'RTN' THEN stock_change_quantity > 0 AND held_change_quantity = stock_change_quantity WHEN 'RTN_OK' THEN stock_change_quantity = 0 AND held_change_quantity < 0 WHEN 'DFCT' THEN stock_change_quantity = 0 AND held_change_quantity > 0 WHEN 'RTN_BACK' THEN stock_change_quantity < 0 AND held_change_quantity = stock_change_quantity WHEN 'DISP' THEN stock_change_quantity < 0 AND held_change_quantity = stock_change_quantity ELSE TRUE END) /* 조건 242 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='재고변동이력: 단품 재고가 늘거나 준 수량과 이유를 저장한다';
