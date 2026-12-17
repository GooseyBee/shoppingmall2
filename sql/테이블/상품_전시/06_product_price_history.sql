-- 내용확인 e6bd828c25a297b6
-- product_price_history 상품가격이력 (파생 · 이력)
--   상품의 정상가격, 할인 방법·값과 적용 기간.
--   현재 시각이 기간에 드는 줄이 지금 가격이며, 앞으로의 가격을 미리 넣을 수 있다.
--   같은 상품의 기간은 겹칠 수 없다.
--   주문할 때 이 가격을 주문상품에 복사하므로 나중에 바뀌어도 주문은 그대로다(D88).
--   생김: 가격을 등록하거나 바꿀 때 1줄.
--   선분 이력(D29)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, product
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] product_id, 기간: 같은 상품의 적용 기간은 겹칠 수 없음. MySQL에는 배제 제약이 없어 트리거나 애플리케이션에서 검증(D80)
--   [규칙] 지금 가격: 현재 적용 가격 = price_start_at <= 현재 시각 < price_end_at(종료 일시가 비어 있으면 계속 적용)
--   [규칙] 지금 가격이 없을 때: 판매중이어도 지금 가격 줄이 없으면 목록에서 숨기고, 상세는 가격 없이 구매 불가(애플리케이션, D264)
--   [규칙] 할인가 계산: RATE는 정상가격×(100−할인율)/100을 10원 단위로 버림. PRICE는 지정 할인가 그대로(애플리케이션, D4, D264)
--   [삭제] product_id: 참조하는 하위 데이터가 있으면 삭제 거부(RESTRICT)

CREATE TABLE product_price_history (
  product_id BIGINT NOT NULL COMMENT '상품번호: 가격이 적용되는 상품의 번호',
  price_start_at DATETIME(6) NOT NULL COMMENT '가격시작일시: 이 가격의 적용 시작 일시. 같은 상품의 적용 기간은 서로 겹칠 수 없다(D29)',
  price_end_at DATETIME(6) NULL COMMENT '가격종료일시: 이 가격의 적용 종료 일시(이 시각 전까지 적용). 비어 있으면 종료 없이 계속 적용한다',
  normal_price INT NOT NULL COMMENT '정상가격: 할인 전 정상 판매가(원)(D20)',
  discount_method_code VARCHAR(30) NOT NULL DEFAULT 'NONE' COMMENT '할인방법코드: 할인 방식. NONE 할인 없음, RATE 정률(%) 할인, PRICE 할인가 지정 중 하나(D4)',
  discount_rate SMALLINT NULL COMMENT '할인율: 정률 할인율(%). 할인 방식이 RATE일 때만 1~99의 정수로 입력한다(D35, D47). 할인가는 정상가격×(100−할인율)/100을 10원 단위로 버려 계산한다(D4, D264)',
  discount_price INT NULL COMMENT '할인가격: 지정 할인가(원). 할인 방식이 PRICE일 때만 입력하며 정상가격보다 작아야 한다(D47)',
  worker_id BIGINT NULL COMMENT '작업자번호: 가격을 등록·변경한 관리자의 번호(관리자 영역)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (product_id, price_start_at),
  CONSTRAINT fk_product_price_history_product_id FOREIGN KEY (product_id) REFERENCES product (product_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_product_price_history_worker_id FOREIGN KEY (worker_id) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_product_price_history_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_product_price_history_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_product_price_history_normal_price CHECK (normal_price > 0) /* 조건 normal_price */,
  CONSTRAINT ck_product_price_history_discount CHECK ((discount_method_code = 'NONE' AND discount_rate IS NULL AND discount_price IS NULL) OR (discount_method_code = 'RATE' AND discount_rate IS NOT NULL AND discount_rate BETWEEN 1 AND 99 AND discount_price IS NULL) OR (discount_method_code = 'PRICE' AND discount_price IS NOT NULL AND discount_price < normal_price AND discount_rate IS NULL)) /* 조건 discount_method_code·discount_rate·discount_price */,
  CONSTRAINT ck_product_price_history_period CHECK ((price_end_at IS NULL OR price_end_at > price_start_at)) /* 조건 price_end_at */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='상품가격이력: 상품의 정상가격과 할인을 적용 기간별로 저장한다';
