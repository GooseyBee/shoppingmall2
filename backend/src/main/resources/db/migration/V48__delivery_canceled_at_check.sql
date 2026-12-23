-- 점검 6단계 4(2026-12-23) 설계 CHECK 뜻 대조에서 찾음:
-- 조건 160(D299)은 "CANCELED이면 배송취소일시·배송취소사유내용 NOT NULL, 아니면 둘 다 NULL"인데,
-- 지금 식은 사유만 '취소일 때만'으로 묶고 취소일시는 취소가 아닌 배송에도 들어갈 수 있었음. 취소일시도 같은 식으로 묶음.
-- 지금 자료: 취소일시가 있는 배송은 취소 상태 1건뿐(2026-12-23 확인). 나머지는 V43 식 그대로.
ALTER TABLE delivery DROP CHECK ck_delivery_status_dates;
ALTER TABLE delivery ADD CONSTRAINT ck_delivery_status_dates CHECK ((delivery_status_code NOT IN ('IN_TRANSIT','DELIVERED','RETURNED','LOST') OR carrier_handover_at IS NOT NULL) AND (delivery_status_code <> 'DELIVERED' OR (delivery_completed_at IS NOT NULL AND delivery_completed_actor_code IS NOT NULL)) AND (delivery_status_code <> 'CANCELED' OR carrier_handover_at IS NULL) AND (delivery_status_code = 'CANCELED') = (delivery_canceled_at IS NOT NULL) AND (delivery_status_code = 'CANCELED') = (delivery_cancel_reason_content IS NOT NULL) AND (delivery_cancel_reason_content IS NULL OR delivery_cancel_reason_content REGEXP '[^[:space:]]')) /* 조건 160 */;
