-- 내용확인 2de9fe797064b000
-- order_item 주문상품 (파생 · 상세)
--   주문 1건에 담긴 단품마다 1줄.
--   주문 당시 상품명·색상·사이즈·가격을 복사하고 할인·적립 예정 금액과 현재 상태를 담는다.
--   일부 수량만 취소하면 줄을 나누고 원래 줄을 가리킨다.
--   삭제하지 않는다(D81, D83, D88, D89)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, orders, product_variant
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 상태 순서: 34. PENDING → PREPARING → SHIPPING → DELIVERED → CONFIRMED. 재고가 모자라 고객이 기다리기를 고르면 PREPARING → BACKORDERED, 재입고되면 BACKORDERED → PREPARING(이력 일시가 이른 줄부터, D257). 구매확정 뒤에도 광고와 다름(불량 포함)은 조건 187 기한 안이면 CONFIRMED → RETURNED·EXCHANGED(D315). 변경할 때마다 이력 추가. 교환·반품 순서는 환불 영역에서 정함
--   [규칙] 취소: 35. PENDING·PREPARING·BACKORDERED에서만 CANCELED로 변경. 이후는 반품. 살아 있는 송장(PRINTED)이 있는 주문상품은 손님이 취소·배송지 변경을 할 수 없음("출고 준비 중, 고객센터 문의" 안내). 관리자가 송장을 취소하면(조건 243으로 잡아 둔 개수를 되돌림) 다시 됨. 송장을 자동 취소하지 않음(포장한 상품이 나갈 수 있음)(D290)
--   [규칙] 줄 나누기: 37. 같은 주문·같은 단품만. 나누기 전후 수량과 금액 합이 같고 남는 금액은 원래 줄에 둠(D89, D100)
--   [규칙] origin_order_item_id: 59. 나눈 줄은 다시 나누지 않음. 원주문상품은 나눈 줄이 아닌 줄만(애플리케이션, D123)
--   [규칙] 상태와 이력: 57. 현재 상태는 마지막 상태이력의 이후 상태와 같음. 한 트랜잭션으로 변경(애플리케이션, D123)
--   [규칙] 취소와 재고: 58. 출고 전에 취소하면 이유와 상관없이 그 수량만큼 잡아 둔 개수를 한 번만 되돌림. 창고 개수는 그대로라 재고변동이력은 남기지 않음(애플리케이션, D123, D247, D248)
--   [규칙] 구매확정: 39. 주문상품이 DELIVERED가 된 상태이력 일시부터 정책 일수(7일)가 지나면 자동(시각까지 셈). 손님도 배송완료 뒤 직접 확정할 수 있음(CUSTOMER, ORD-09). 자동·직접 모두 교환·반품 처리 중이면 막음(D285)
--   [규칙] order_item_status_code: code 테이블 해당 그룹에 등록된 값만 허용(애플리케이션에서 검증, 조건 43)
--   [삭제] order_item: 거래 기록이므로 삭제 금지(RESTRICT, 조건 42)
--   [삭제] product_variant_id: 60. 주문된 단품은 삭제 거부(RESTRICT, D48, D123)

CREATE TABLE order_item (
  order_item_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '주문상품번호: 주문상품을 식별하는 일련번호. DB가 자동으로 부여한다(D104)',
  order_id BIGINT NOT NULL COMMENT '주문번호: 이 상품이 속한 주문의 번호',
  product_variant_id BIGINT NOT NULL COMMENT '단품번호: 주문한 단품(색상×사이즈)의 번호',
  origin_order_item_id BIGINT NULL COMMENT '원주문상품번호: 일부 수량을 취소해 나눈 줄이면 원래 줄의 번호. 나눈 줄이 아니면 비어 있다(D89)',
  product_name VARCHAR(100) NOT NULL COMMENT '상품명: 주문 당시 상품명. 상품명을 변경해도 바뀌지 않는다(D88)',
  color_name VARCHAR(100) NOT NULL COMMENT '색상명: 주문 당시 색상 이름(예: 블랙)',
  size_name VARCHAR(100) NOT NULL COMMENT '사이즈명: 주문 당시 사이즈 이름(예: M)',
  product_variant_code VARCHAR(30) NOT NULL COMMENT '단품코드: 주문 당시 단품 품번. 출고와 바코드 확인에 사용한다',
  order_quantity INT NOT NULL COMMENT '주문수량: 주문한 수량. 일부 취소로 줄을 나누면 나눈 만큼 줄어든다',
  normal_unit_price INT NOT NULL COMMENT '정상단가: 주문 당시 1개의 정상가(원). 예: 79000',
  sale_unit_price INT NOT NULL COMMENT '판매단가: 주문 당시 1개의 할인 판매가(원). 예: 63200',
  product_discount_amount INT NOT NULL DEFAULT 0 COMMENT '상품할인금액: (정상단가-판매단가)×수량(원). 예: 15800',
  coupon_discount_amount INT NOT NULL DEFAULT 0 COMMENT '쿠폰할인금액: 이 상품에 나눈 쿠폰 할인(원)',
  point_discount_amount INT NOT NULL DEFAULT 0 COMMENT '적립금사용금액: 이 상품에 나눈 적립금 사용액(원)',
  order_item_payment_amount INT NOT NULL COMMENT '주문상품결제금액: 이 상품에 실제로 내는 금액(원). 환불 금액의 기준이 된다',
  expected_product_point_amount INT NOT NULL DEFAULT 0 COMMENT '상품적립예정금액: 구매확정 때 적립할 기본 몫(원) = 주문상품결제금액(이미 적립금사용금액을 뺀 금액, 조건 23) × 주문일시 적립금정책의 기본적립률, 원 미만 버림. 비회원은 0(D123, D265, D328, D329, 조건 298)',
  expected_member_point_amount INT NOT NULL DEFAULT 0 COMMENT '회원적립예정금액: 회원 등급에 따라 구매확정 때 더 적립할 몫(원) = 같은 기준 × 주문일시 등급의 추가적립률, 원 미만 버림. 비회원은 0(D123, D265, D329, 조건 298)',
  expected_coupon_point_amount INT NOT NULL DEFAULT 0 COMMENT '쿠폰적립예정금액: 적립 쿠폰으로 구매확정 때 적립할 금액(원). 비회원은 0. 쿠폰이 없으면 0(D123)',
  order_item_status_code VARCHAR(30) NOT NULL DEFAULT 'PENDING' COMMENT '주문상품상태코드: 현재 상태. PENDING 입금전, PREPARING 배송준비중, BACKORDERED 재고대기, SHIPPING 배송중, DELIVERED 배송완료, CONFIRMED 구매확정, CANCELED 취소, EXCHANGED 교환, RETURNED 반품 중 하나(D83, D106, D257)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (order_item_id),
  UNIQUE KEY uk_order_item_variant (order_id, (CASE WHEN origin_order_item_id IS NULL THEN product_variant_id END)),
  KEY idx_order_item_order (order_id),
  KEY idx_order_item_variant (product_variant_id),
  KEY idx_order_item_origin (origin_order_item_id),
  KEY idx_order_item_status (order_item_status_code),
  CONSTRAINT fk_order_item_order_id FOREIGN KEY (order_id) REFERENCES orders (order_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_order_item_product_variant_id FOREIGN KEY (product_variant_id) REFERENCES product_variant (product_variant_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_order_item_origin_order_item_id FOREIGN KEY (origin_order_item_id) REFERENCES order_item (order_item_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_order_item_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_order_item_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_order_item_amounts CHECK (order_quantity >= 1 AND normal_unit_price >= 0 AND sale_unit_price >= 0 AND product_discount_amount >= 0 AND coupon_discount_amount >= 0 AND point_discount_amount >= 0 AND order_item_payment_amount >= 0 AND expected_product_point_amount >= 0 AND expected_member_point_amount >= 0 AND expected_coupon_point_amount >= 0) /* 조건 20 */,
  CONSTRAINT ck_order_item_sale_price CHECK (sale_unit_price <= normal_unit_price) /* 조건 21 */,
  CONSTRAINT ck_order_item_product_discount CHECK (product_discount_amount = (normal_unit_price - sale_unit_price) * order_quantity) /* 조건 22 */,
  CONSTRAINT ck_order_item_payment CHECK (order_item_payment_amount = sale_unit_price * order_quantity - coupon_discount_amount - point_discount_amount) /* 조건 23 */,
  CONSTRAINT ck_order_item_text CHECK ((product_name IS NULL OR product_name REGEXP '[^[:space:]]') AND (color_name IS NULL OR color_name REGEXP '[^[:space:]]') AND (size_name IS NULL OR size_name REGEXP '[^[:space:]]') AND (product_variant_code IS NULL OR product_variant_code REGEXP '[^[:space:]]')) /* 조건 27 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='주문상품: 주문에 담긴 단품마다 주문 당시 가격, 수량, 현재 상태를 저장한다';
