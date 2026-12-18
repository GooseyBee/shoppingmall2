-- 내용확인 8f4387cb9a5d90ee
-- product_variant 단품 (핵심 · 대상)
--   상품의 색상×사이즈 조합.
--   실제로 팔리고 재고가 있는 단위이며 창고 개수·잡아 둔 개수·묶인 개수를 담는다(D30, D247, D252).
--   팔 수 있는 개수 = 창고 − 잡아 둔 − 묶인. 0 이하면 품절로 보여 준다(품절 칸은 두지 않음, D256).
--   한 상품에 같은 조합은 1줄(D32).
--   단품 품번은 자동으로 만들고 바꾸지 않는다(D39).
--   생김: 상품에 색상·사이즈를 고르면 조합마다 1줄.
--   지움: 주문·장바구니·재고 이력 등이 가리키면 삭제 거부(D48)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, product
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] stock_quantity, held_quantity: stock_change_history의 창고 ± 합계·묶인 ± 합계와 일치하는지 정기 점검(D30, D253)
--   [규칙] 잡아 두기: 240. 주문할 때 팔 수 있는 개수(창고 − 잡아 둔 − 묶인)를 확인하고 잡아 둔 개수를 한 번에 늘림. 동시에 주문해도 팔 수 있는 개수가 0 미만이 되지 않음(애플리케이션, D84, D247)
--   [규칙] 모자랄 때: 241. 실사·불량으로 팔 수 있는 개수가 0 미만이 되어도 막지 않음. 모자란 만큼 가장 늦게 주문한 주문상품부터 골라 관리자와 고객에게 알리고, 고객이 기다리기(주문상품 상태 BACKORDERED, 잡아 둔 개수는 그대로, 재입고 때 먼저 보냄)나 취소(사유 OUT_OF_STOCK, 3영업일 안 환불)를 고름(애플리케이션, D254, D257, DLV-10)
--   [규칙] 단품 판매중지: 274. 판매중지 단품은 장바구니에 담거나 주문할 수 없음(이미 담긴 줄은 주문할 때 막힘, 주문 조건 8·32). 이미 받은 주문은 그대로 출고. 바꾼 사람·때는 수정사용자·수정일시로 앎. 상품 카드·상세의 상품 품절은 '팔 수 있는 개수가 1 이상이고 판매중지가 아닌 단품이 하나도 없음'으로 셈(남은 단품이 모두 판매중지면 품절로 보임). 상세의 옵션은 단품마다 품절·판매중지를 따로 보임(애플리케이션, D293, D295)
--   [삭제] product_id: 참조하는 하위 데이터가 있으면 삭제 거부(RESTRICT)

CREATE TABLE product_variant (
  product_variant_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '단품번호: 단품(색상×사이즈 조합)을 식별하는 일련번호. 주문·장바구니·재고 이력이 이 번호를 참조한다(D32)',
  product_id BIGINT NOT NULL COMMENT '상품번호: 이 단품이 속한 상품의 번호',
  color_code VARCHAR(30) NOT NULL COMMENT '색상코드: 단품의 색상. code 테이블 COLR 그룹의 값(D26)',
  size_code VARCHAR(30) NOT NULL COMMENT '사이즈코드: 단품의 사이즈. code 테이블 SIZE 그룹의 값(D26)',
  product_variant_code VARCHAR(30) NOT NULL COMMENT '단품코드: 단품 품번. 상품코드+색상코드+사이즈코드로 자동 생성하며, 바코드에 사용하므로 생성 후 변경하지 않는다(D39)',
  stock_quantity INT NOT NULL DEFAULT 0 COMMENT '재고수량: 창고에 실제로 있는 개수(검수 중 반품·불량 포함). 송장을 뽑을 때 빼고 송장을 취소하면 되돌린다(D247, D251). 재고 변동 이력의 창고 ± 합계와 같다(D30)',
  reserved_quantity INT NOT NULL DEFAULT 0 COMMENT '잡아둔재고수량: 주문했지만 아직 송장을 뽑지 않은 개수와 받아 준 교환품 개수. 주문할 때 늘고, 송장을 뽑거나 출고 전에 취소하면 준다. 누가 잡았는지는 주문상품·반품상품에서 안다(D247, D255)',
  held_quantity INT NOT NULL DEFAULT 0 COMMENT '묶인재고수량: 창고에 있지만 팔 수 없는 개수: 검수 중 반품, 불량. 재고 변동 이력의 묶인 ± 합계와 같다(D252, D253)',
  stock_alert_quantity INT NULL COMMENT '재고알림기준수량: 팔 수 있는 개수가 이 개수 이하가 되면 관리자에게 알린다. 비어 있으면 알리지 않는다(발송은 알림 영역, D249)',
  is_variant_sale_stopped BOOLEAN NOT NULL DEFAULT false COMMENT '단품판매중지여부: 이 단품(예: 블랙 M)만 더 팔지 않으면 true. 상품 화면에 ''판매중지''로 보이고(품절과 다름) 고를 수 없다. 이미 받은 주문은 그대로 보낸다(D293)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (product_variant_id),
  UNIQUE KEY uk_product_variant_combo (product_id, color_code, size_code),
  UNIQUE KEY uk_product_variant_code (product_variant_code),
  CONSTRAINT fk_product_variant_product_id FOREIGN KEY (product_id) REFERENCES product (product_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_product_variant_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_product_variant_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_product_variant_stock CHECK (stock_quantity >= 0 AND reserved_quantity >= 0 AND held_quantity >= 0 AND (stock_alert_quantity IS NULL OR stock_alert_quantity >= 0) AND held_quantity <= stock_quantity) /* 조건 239 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='단품: 상품의 색상×사이즈 조합과 남은 재고 수량을 저장한다';
