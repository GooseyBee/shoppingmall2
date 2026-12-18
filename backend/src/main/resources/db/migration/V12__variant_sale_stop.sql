-- D293: 단품 판매중지여부(설계 sql/테이블/상품_전시/02_product_variant.sql, 조건 274)
ALTER TABLE product_variant
  ADD COLUMN is_variant_sale_stopped BOOLEAN NOT NULL DEFAULT false
    COMMENT '단품판매중지여부: 이 단품(예: 블랙 M)만 더 팔지 않으면 true. 상품 화면에 ''판매중지''로 보이고(품절과 다름) 고를 수 없다. 이미 받은 주문은 그대로 보낸다(D293)'
    AFTER stock_alert_quantity;
