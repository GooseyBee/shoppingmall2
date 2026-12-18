-- V11: 대행사요청유형 VOID 입금 전 취소(가상계좌 닫기) (설계 커밋 62f6b3d, D288).
-- 원본: sql/테이블/결제/13_payment_provider_request.sql. 02_payment·10_payment_cancel은 규칙 줄(주석)만 바뀜

ALTER TABLE payment_provider_request
  MODIFY provider_request_type_code VARCHAR(30) NOT NULL COMMENT '대행사요청유형코드: APPROVE 결제 승인, CANCEL 결제 취소, VOID 입금 전 취소(가상계좌 닫기, D288), LOOKUP 결과 재조회, VIRTUAL_ACCOUNT 가상계좌 발급 중 하나(D242: 현금영수증·에스크로 배송 요청은 넣지 않음)';

INSERT INTO code (code_group_code, code, code_name, sort_sequence) VALUES ('PROVIDER_REQUEST_TYPE', 'VOID', '입금전취소', 5);
