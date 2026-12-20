-- V22: 상품 후기(리뷰·문의 영역은 설계 보류 D181·D112 → 구현창이 정함 ◆, 2026-12-20 사용자 "Y"·"Ok"). 대조표 docs/구현/설계_구현_대조_5-23_후기.md
-- 구매확정한 주문상품마다 후기 1개(D2 '구매확정 → 후기'). 색상은 단품이라 후기는 상품에 모임(D3)

CREATE TABLE product_review (
  product_review_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '상품후기번호: 상품 후기를 식별하는 일련번호',
  order_item_id BIGINT NOT NULL COMMENT '주문상품번호: 후기를 쓴 주문상품. 구매확정한 주문상품마다 하나만 쓸 수 있다(◆)',
  product_id BIGINT NOT NULL COMMENT '상품번호: 후기가 보일 상품. 주문상품의 단품에서 정해 저장한다(상품 화면에서 바로 찾으려고, ◆)',
  member_id BIGINT NOT NULL COMMENT '회원번호: 후기를 쓴 회원. 비회원은 쓸 수 없다(◆)',
  review_rating TINYINT NOT NULL COMMENT '후기별점: 1~5',
  review_content TEXT NOT NULL COMMENT '후기내용: 회원이 쓴 글. 10~2000자(◆)',
  review_written_at DATETIME NOT NULL COMMENT '후기작성일시: 처음 쓴 일시',
  review_edited_at DATETIME NULL COMMENT '후기수정일시: 회원이 마지막으로 고친 일시. 고친 적이 없으면 비어 있다',
  is_review_hidden BOOLEAN NOT NULL DEFAULT FALSE COMMENT '후기숨김여부: 관리자가 숨긴 후기. 숨기면 상품 화면에 보이지 않는다',
  review_hidden_reason_content VARCHAR(500) NULL COMMENT '후기숨김사유내용: 숨긴 까닭(예: 욕설). 숨겼으면 필수',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (product_review_id),
  UNIQUE KEY uk_product_review_item (order_item_id),
  KEY idx_product_review_product (product_id, is_review_hidden, review_written_at),
  KEY idx_product_review_member (member_id),
  CONSTRAINT fk_product_review_item FOREIGN KEY (order_item_id) REFERENCES order_item (order_item_id),
  CONSTRAINT fk_product_review_product FOREIGN KEY (product_id) REFERENCES product (product_id),
  CONSTRAINT fk_product_review_member FOREIGN KEY (member_id) REFERENCES member (member_id),
  CONSTRAINT ck_product_review_rating CHECK (review_rating BETWEEN 1 AND 5),
  CONSTRAINT ck_product_review_hidden CHECK (NOT is_review_hidden OR review_hidden_reason_content IS NOT NULL),
  CONSTRAINT ck_product_review_edited CHECK (review_edited_at IS NULL OR review_edited_at >= review_written_at)
) ENGINE=InnoDB COMMENT='상품후기';
