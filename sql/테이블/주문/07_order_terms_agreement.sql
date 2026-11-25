-- 내용확인 00297d0e3aba3111
-- order_terms_agreement 주문약관동의 (파생 · 교차)
--   비회원이 주문할 때 동의한 약관의 버전과 일시.
--   이용약관·비회원 개인정보·14세 이상 확인으로 주문 1건에 3줄이며 줄이 있으면 동의한 것이다.
--   회원은 가입할 때 동의하므로 줄이 없다.
--   수정·삭제하지 않는다(D94, D126)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: orders, terms
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 대상: 31. 비회원 주문은 USE·GUEST_PRIVACY·AGE14 동의 필수. 회원 주문은 member_terms_agreement를 사용
--   [규칙] 약관 버전: 69. 동의할 때 시행 중인 버전만(애플리케이션, D126)
--   [규칙] 한 버전만: 70. 한 주문에 같은 약관 유형은 한 버전만. 회원 주문에는 저장하지 않음(애플리케이션, D126)
--   [규칙] 추가만: 71. 동의한 기록은 수정하지 않음(애플리케이션, D126)
--   [삭제] terms_id: 72. 동의한 약관은 삭제 거부(RESTRICT, D48, D126)
--   [삭제] order_id, terms_id: 거래 기록이므로 삭제 금지(RESTRICT, 조건 42)

CREATE TABLE order_terms_agreement (
  order_id BIGINT NOT NULL COMMENT '주문번호: 동의한 비회원 주문의 번호',
  terms_id BIGINT NOT NULL COMMENT '약관번호: 동의한 약관 버전의 번호(이용약관, 비회원 개인정보, 14세 이상 확인)',
  agreed_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '동의일시: 약관에 동의한 일시',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (order_id, terms_id),
  KEY idx_order_terms_agreement_terms (terms_id),
  CONSTRAINT fk_order_terms_agreement_order_id FOREIGN KEY (order_id) REFERENCES orders (order_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_order_terms_agreement_terms_id FOREIGN KEY (terms_id) REFERENCES terms (terms_id) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='주문약관동의: 비회원이 주문할 때 동의한 약관을 저장한다';
