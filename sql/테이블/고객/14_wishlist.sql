-- 내용확인 e4f463bb5c1d85ed
-- wishlist 위시리스트 (파생 · 교차)
--   회원이 나중에 보려고 담아 둔 상품.
--   회원 × 상품마다 1줄이며 색상·사이즈와 수량은 담지 않는다.
--   판매종료된 상품도 남기고 살 수 없음으로 표시한다.
--   생김: 담을 때.
--   지움: 빼거나 탈퇴할 때(D5, D75)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, member, product
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 판매종료: 판매종료된 상품도 목록에 남기고 구매할 수 없음으로 표시(애플리케이션)
--   [삭제] member_id: 탈퇴 처리 때 함께 삭제(D75). 회원 행 자체는 삭제하지 않음(RESTRICT)
--   [삭제] product_id: 상품 삭제 거부(RESTRICT)

CREATE TABLE wishlist (
  member_id BIGINT NOT NULL COMMENT '회원번호: 상품을 담은 회원의 번호',
  product_id BIGINT NOT NULL COMMENT '상품번호: 담은 상품의 번호. 색상·사이즈는 담지 않으며 담은 일시는 created_at을 사용한다(D5)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (member_id, product_id),
  KEY idx_wishlist_product (product_id),
  CONSTRAINT fk_wishlist_member_id FOREIGN KEY (member_id) REFERENCES member (member_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_wishlist_product_id FOREIGN KEY (product_id) REFERENCES product (product_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_wishlist_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_wishlist_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='위시리스트: 회원이 나중에 보려고 담아 둔 상품을 저장한다';
