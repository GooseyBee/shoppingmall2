-- V17: 배송취소사유내용(설계 커밋 c9bcf0f, D299, 설계에_알릴것 51). 원본: sql/테이블/배송/01_delivery.sql
-- CHECK 160은 V19에서 바꿈(그 사이 V18이 예시 데이터의 취소 송장에 사유를 채움)

ALTER TABLE delivery
  ADD COLUMN delivery_cancel_reason_content TEXT NULL COMMENT '배송취소사유내용: 송장을 취소한 까닭(예: 주소 잘못 입력). 송장취소면 필수(DLV-07 ''왜'', D299)' AFTER delivery_canceled_at;
