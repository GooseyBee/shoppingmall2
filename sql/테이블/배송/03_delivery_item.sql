-- 내용확인 4d69e538c8607889
-- delivery_item 배송상품 (파생 · 교차)
--   송장 1장에 담은 주문상품과 수량.
--   한 주문상품을 여러 송장에 나눠 보낼 수 있다(D159). 교환품이면 보낸 단품이 주문한 단품과 다르다(D206)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, delivery, order_item, product_variant
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 수량 합: 174. 한 주문상품의 처음·다시 보냄 송장 수량 합(CANCELED 송장, 다시 보낸 원래 송장 제외) ≤ 주문 수량. 회수·교환품·반송 송장은 반품요청을 따름(애플리케이션, DLV-02, D212)
--   [규칙] sent_product_variant_id: 175. EXCHANGE가 아니면 주문상품의 단품과 같고, EXCHANGE이면 반품상품의 교환단품(애플리케이션, D206)
--   [삭제] : 배송·반품 기록은 삭제 거부(RESTRICT). 분리보관만 기한 뒤 삭제

CREATE TABLE delivery_item (
  delivery_id BIGINT NOT NULL COMMENT '배송번호: 담긴 송장의 번호',
  order_item_id BIGINT NOT NULL COMMENT '주문상품번호: 보내는(회수는 돌려받는) 주문상품의 번호',
  sent_product_variant_id BIGINT NOT NULL COMMENT '보낸단품번호: 실제로 보낸 단품. 평소에는 주문상품의 단품과 같고 교환품이면 반품상품의 교환단품(D206)',
  delivery_quantity INT NOT NULL COMMENT '배송수량: 이 송장에 담은 개수(DLV-02)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (delivery_id, order_item_id),
  KEY idx_delivery_item_order_item (order_item_id),
  KEY idx_delivery_item_variant (sent_product_variant_id),
  CONSTRAINT fk_delivery_item_delivery_id FOREIGN KEY (delivery_id) REFERENCES delivery (delivery_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_delivery_item_order_item_id FOREIGN KEY (order_item_id) REFERENCES order_item (order_item_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_delivery_item_sent_product_variant_id FOREIGN KEY (sent_product_variant_id) REFERENCES product_variant (product_variant_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_delivery_item_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_delivery_item_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_delivery_item_quantity CHECK (delivery_quantity >= 1) /* 조건 173 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='배송상품: 송장에 담은 주문상품·수량·보낸 단품을 저장한다';
