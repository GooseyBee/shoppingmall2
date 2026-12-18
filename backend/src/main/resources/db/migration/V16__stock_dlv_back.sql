-- V16: 재고변동사유 DLV_BACK 반송도착과 CHECK 242(설계 커밋 c9e43d0, D298). 같은 커밋들의 설명 바뀜도 맞춤:
-- 처음배송비차감금액(D296), 배송상태·배송완료일시(D297·D298). 원본: sql/테이블/상품_전시/08_stock_change_history.sql, 배송/01_delivery.sql, 결제/08_refund.sql
-- 되돌아옴·다시 보냄 처리 자체는 아직 없음(5-8 ★4, 그 기능을 만들 때)

ALTER TABLE stock_change_history
  MODIFY stock_change_reason_code VARCHAR(30) NOT NULL COMMENT '재고변동사유코드: 변동 사유. IN 입고, OUT 출고, OUT_CNCL 송장취소, DLV_BACK 반송도착, RTN 반품도착, RTN_OK 검수합격, RTN_BACK 불합격반송, DFCT 불량, DISP 폐기, ADJ 실사조정 중 하나(D14, D248, D253, D298)',
  MODIFY order_id BIGINT NULL COMMENT '주문번호: 재고 변동과 관련된 주문의 번호(출고·송장취소·반송도착·반품). 입고·불량·폐기·실사처럼 주문과 관련 없으면 비어 있다(D98)';

ALTER TABLE stock_change_history DROP CHECK ck_stock_change_history_sign;
ALTER TABLE stock_change_history
  ADD CONSTRAINT ck_stock_change_history_sign CHECK (NOT (stock_change_quantity = 0 AND held_change_quantity = 0) AND CASE stock_change_reason_code WHEN 'IN' THEN stock_change_quantity > 0 AND held_change_quantity = 0 WHEN 'OUT_CNCL' THEN stock_change_quantity > 0 AND held_change_quantity = 0 WHEN 'DLV_BACK' THEN stock_change_quantity > 0 AND held_change_quantity = 0 WHEN 'OUT' THEN stock_change_quantity < 0 AND held_change_quantity = 0 WHEN 'RTN' THEN stock_change_quantity > 0 AND held_change_quantity = stock_change_quantity WHEN 'RTN_OK' THEN stock_change_quantity = 0 AND held_change_quantity < 0 WHEN 'DFCT' THEN stock_change_quantity = 0 AND held_change_quantity > 0 WHEN 'RTN_BACK' THEN stock_change_quantity < 0 AND held_change_quantity = stock_change_quantity WHEN 'DISP' THEN stock_change_quantity < 0 AND held_change_quantity = stock_change_quantity ELSE TRUE END) /* 조건 242 */;

UPDATE code SET sort_sequence = sort_sequence + 1 WHERE code_group_code = 'STCK_CHG_RSN' AND sort_sequence >= 4 ORDER BY sort_sequence DESC;
INSERT INTO code (code_group_code, code, code_name, sort_sequence) VALUES ('STCK_CHG_RSN', 'DLV_BACK', '반송도착', 4);

ALTER TABLE delivery
  MODIFY delivery_status_code VARCHAR(30) NOT NULL DEFAULT 'PRINTED' COMMENT '배송상태코드: PRINTED 송장출력, IN_TRANSIT 배송중, DELIVERED 배송완료, RETURNED 되돌아옴(물건이 창고에 도착한 때, D298), CANCELED 송장취소',
  MODIFY delivery_completed_at DATETIME NULL COMMENT '배송완료일시: 받는 사람에게 전달된(회수는 창고에 도착한) 일시. 관리자가 실제 도착 일시를 적으며 인계일시 이후~지금이어야 한다. 자동 구매확정 일수는 이 칸이 아니라 주문상품이 DELIVERED가 된 이력 일시(처리한 때)부터 센다(DLV-07, 주문 조건 39, D297)';

ALTER TABLE refund
  MODIFY initial_delivery_fee_deduction_amount INT NOT NULL DEFAULT 0 COMMENT '처음배송비차감금액: 일부를 돌려받아 무료 배송 기준이 깨지면 빼는 처음 배송비(원). 손님 사정일 때만 뺀다: 주문 취소는 사유가 단순변심·기타, 반품은 책임코드가 CUSTOMER. 품절 등 가게 사정이나 책임이 SELLER면 0(D177, RFD-07, D296)';
