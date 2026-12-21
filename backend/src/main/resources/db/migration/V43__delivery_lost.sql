-- V43 배송 분실(D306~D310, 조건 160·164·179·278). 원본: sql/테이블/배송/01·05
UPDATE code SET sort_sequence = 6 WHERE code_group_code = 'DELIVERY_STATUS' AND code = 'CANCELED';
INSERT INTO code (code_group_code, code, code_name, sort_sequence) VALUES ('DELIVERY_STATUS', 'LOST', '분실', 5);

ALTER TABLE delivery DROP CHECK ck_delivery_status_dates;
ALTER TABLE delivery MODIFY delivery_status_code VARCHAR(30) NOT NULL DEFAULT 'PRINTED' COMMENT '배송상태코드: PRINTED 송장출력, IN_TRANSIT 배송중, DELIVERED 배송완료, RETURNED 되돌아옴(물건이 창고에 도착한 때, D298), LOST 분실(택배사 확인 뒤 확정, D306), CANCELED 송장취소',
  ADD CONSTRAINT ck_delivery_status_dates CHECK ((delivery_status_code NOT IN ('IN_TRANSIT','DELIVERED','RETURNED','LOST') OR carrier_handover_at IS NOT NULL) AND (delivery_status_code <> 'DELIVERED' OR (delivery_completed_at IS NOT NULL AND delivery_completed_actor_code IS NOT NULL)) AND (delivery_status_code <> 'CANCELED' OR (delivery_canceled_at IS NOT NULL AND carrier_handover_at IS NULL)) AND (delivery_status_code = 'CANCELED') = (delivery_cancel_reason_content IS NOT NULL) AND (delivery_cancel_reason_content IS NULL OR delivery_cancel_reason_content REGEXP '[^[:space:]]'));

ALTER TABLE delivery_issue DROP CHECK ck_delivery_issue_amount_dates;
ALTER TABLE delivery_issue ADD COLUMN box_arrived_at DATETIME NULL COMMENT '상자도착일시: 배송완료로 둔 채 분실로 적은 상자가 나중에 창고로 돌아온 일시. 적을 때 창고 개수를 한 번 더한다. 비어 있으면 돌아오지 않음(D310)' AFTER issue_resolved_at,
  ADD CONSTRAINT ck_delivery_issue_amount_dates CHECK ((compensation_claim_amount IS NULL OR compensation_claim_amount >= 0) AND (compensation_received_amount IS NULL OR compensation_received_amount >= 0) AND (compensation_received_amount IS NULL OR compensation_claimed_at IS NOT NULL) AND (issue_resolved_at IS NULL OR issue_resolved_at >= issue_found_at) AND (box_arrived_at IS NULL OR box_arrived_at >= issue_found_at) AND (box_arrived_at IS NULL OR issue_type_code = 'LOST'));
