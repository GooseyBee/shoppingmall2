-- 내용확인 71133bbf9139a98f
-- product_like 좋아요 (파생 · 교차)
--   회원이 어느 상품에 좋아요를 눌렀는지.
--   회원 × 상품마다 1줄이며 줄이 있으면 누른 것이다.
--   누른 일시는 등록일시를 쓰고, 상품의 좋아요 수는 줄을 세어 구한다.
--   생김: 처음 누를 때.
--   지움: 다시 누르거나 탈퇴할 때(D5, D75)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, member, product
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 취소: 다시 누르면 행을 삭제한다(D5)
--   [규칙] 대상: 상품만 허용. 키르시는 상품분류에도 누를 수 있으나 D5에 따라 상품으로 한정
--   [삭제] member_id: 탈퇴 처리 때 함께 삭제(D75). 회원 행 자체는 삭제하지 않음(RESTRICT)
--   [삭제] product_id: 상품 삭제 거부(RESTRICT)

CREATE TABLE product_like (
  member_id BIGINT NOT NULL COMMENT '회원번호: 좋아요를 누른 회원의 번호',
  product_id BIGINT NOT NULL COMMENT '상품번호: 좋아요를 누른 상품의 번호. 누른 일시는 created_at을 사용한다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (member_id, product_id),
  KEY idx_product_like_product (product_id),
  CONSTRAINT fk_product_like_member_id FOREIGN KEY (member_id) REFERENCES member (member_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_product_like_product_id FOREIGN KEY (product_id) REFERENCES product (product_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_product_like_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_product_like_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='좋아요: 회원이 좋아요를 누른 상품을 저장한다';
