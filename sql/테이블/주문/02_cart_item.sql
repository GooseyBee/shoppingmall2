-- 내용확인 b4dd1d81cca33f76
-- cart_item 장바구니상품 (파생 · 상세)
--   장바구니에 담은 단품(색상×사이즈)과 수량.
--   한 장바구니에 같은 단품은 1줄이고 가격은 저장하지 않고 조회할 때 계산한다.
--   생김: 담을 때.
--   지움: 빼거나, 결제를 마치거나 가상계좌가 발급된 뒤(D85, D113)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, cart, product_variant
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 옵션 변경: 6. 이미 담긴 단품으로 변경하면 한 줄로 합침(애플리케이션)
--   [규칙] 구매 제한: 7. 재고와 최대 구매 수량을 담을 때와 주문할 때 모두 검사. 최대 구매 수량은 같은 상품의 줄을 더해서 검사(애플리케이션, D60, D118)
--   [규칙] 구매 불가 상품: 8. 지금 살 수 없는 상품(품절·판매종료·일시중지·판매 시작 전·단품 판매중지)도 줄은 남겨 두되 주문할 수 없음(애플리케이션, D65, D118)
--   [규칙] 주문 완료: 10. 결제를 마치거나 가상계좌가 발급된 뒤, 주문출처가 CART인 주문만 그 주문의 단품과 같은 줄을 삭제. 바로구매(DIRECT)는 삭제하지 않음(애플리케이션, D113, D260)
--   [삭제] cart_id: 장바구니를 삭제하면 함께 삭제(CASCADE, 조건 11)
--   [삭제] product_variant_id: 46. 담긴 단품은 삭제 거부(RESTRICT, D48, D118)

CREATE TABLE cart_item (
  cart_item_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '장바구니상품번호: 장바구니에 담은 상품을 식별하는 일련번호. DB가 자동으로 부여한다(D104)',
  cart_id BIGINT NOT NULL COMMENT '장바구니번호: 상품을 담은 장바구니의 번호',
  product_variant_id BIGINT NOT NULL COMMENT '단품번호: 담은 단품(색상×사이즈)의 번호. 옵션을 변경하면 다른 단품의 번호로 바뀐다',
  cart_quantity INT NOT NULL COMMENT '장바구니수량: 담은 수량. 가격·할인·합계는 저장하지 않고 조회할 때 계산한다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (cart_item_id),
  UNIQUE KEY uk_cart_item_variant (cart_id, product_variant_id),
  KEY idx_cart_item_variant (product_variant_id),
  CONSTRAINT fk_cart_item_cart_id FOREIGN KEY (cart_id) REFERENCES cart (cart_id) ON DELETE CASCADE ON UPDATE RESTRICT,
  CONSTRAINT fk_cart_item_product_variant_id FOREIGN KEY (product_variant_id) REFERENCES product_variant (product_variant_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_cart_item_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_cart_item_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_cart_item_quantity CHECK (cart_quantity >= 1) /* 조건 5 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='장바구니상품: 장바구니에 담은 단품과 수량을 저장한다';
