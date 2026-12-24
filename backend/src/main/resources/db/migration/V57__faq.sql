-- V57: 자주 묻는 질문(FAQ). 설계에 없던 영역 → 구현창 초안(◆, 2026-12-24 사용자 "faq 페이지 없음 만들어주고"). 대조표 docs/구현/설계_구현_대조_FAQ_유사검색.md
-- 답 글의 {중괄호} 자리는 화면에 보일 때 지금 정책 표 값으로 바뀐다(배송비·반품 기한이 바뀌어도 FAQ를 고칠 필요 없게, ◆)

CREATE TABLE faq (
  faq_id BIGINT NOT NULL AUTO_INCREMENT COMMENT 'FAQ번호: 자주 묻는 질문 하나를 식별하는 일련번호',
  faq_category_code VARCHAR(20) NOT NULL COMMENT 'FAQ분류코드: ORDER 주문·결제 / DELIVERY 배송 / RETURN 취소·반품·교환 / POINT 적립금 / MEMBER 회원 / PRODUCT 상품 (◆)',
  faq_question VARCHAR(200) NOT NULL COMMENT 'FAQ질문: 손님이 묻는 말 그대로. 2~200자(◆)',
  faq_answer VARCHAR(2000) NOT NULL COMMENT 'FAQ답변: 5~2000자(◆). {base_delivery_fee}처럼 정책 자리를 쓸 수 있다',
  faq_display_order INT NOT NULL DEFAULT 0 COMMENT 'FAQ표시순서: 같은 분류 안에서 작은 수가 먼저',
  is_faq_displayed BOOLEAN NOT NULL DEFAULT TRUE COMMENT 'FAQ표시여부: 끄면 손님 화면·검색·AI 상담에서 빠진다(지우지 않고 숨김)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (faq_id),
  KEY idx_faq_category (faq_category_code, is_faq_displayed, faq_display_order),
  CONSTRAINT ck_faq_category CHECK (faq_category_code IN ('ORDER','DELIVERY','RETURN','POINT','MEMBER','PRODUCT')),
  CONSTRAINT fk_faq_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id),
  CONSTRAINT fk_faq_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id)
) ENGINE=InnoDB COMMENT='자주묻는질문';
