-- V19: CHECK 160에 배송취소사유내용을 더함(D299): 송장취소면 필수, 그 밖이면 비어 있음, 빈 글자 금지. 원본: sql/테이블/배송/01_delivery.sql

ALTER TABLE delivery DROP CHECK ck_delivery_status_dates;
ALTER TABLE delivery
  ADD CONSTRAINT ck_delivery_status_dates CHECK ((delivery_status_code NOT IN ('IN_TRANSIT','DELIVERED','RETURNED') OR carrier_handover_at IS NOT NULL) AND (delivery_status_code <> 'DELIVERED' OR (delivery_completed_at IS NOT NULL AND delivery_completed_actor_code IS NOT NULL)) AND (delivery_status_code <> 'CANCELED' OR (delivery_canceled_at IS NOT NULL AND carrier_handover_at IS NULL)) AND (delivery_status_code = 'CANCELED') = (delivery_cancel_reason_content IS NOT NULL) AND (delivery_cancel_reason_content IS NULL OR delivery_cancel_reason_content REGEXP '[^[:space:]]')) /* 조건 160 */;
