-- 내용확인 c1a7aad7da3e49bd
-- display_product 진열상품 (파생 · 교차)
--   어느 묶음에 어느 상품을 몇 번째로 진열했는지.
--   묶음 × 상품마다 1줄이며 한 상품을 여러 묶음에 진열할 수 있다(D8).
--   순서는 관리자가 정하고 기본 정렬로 쓴다(D11).
--   생김: 관리자가 상품을 진열할 때.
--   지움: 진열에서 뺄 때
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, display_group, product
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [삭제] display_group_id, product_id: 진열 묶음·상품 삭제 시 진열 상품이 있으면 거부(RESTRICT)

CREATE TABLE display_product (
  display_group_id BIGINT NOT NULL COMMENT '진열묶음번호: 상품이 진열된 진열 묶음의 번호',
  product_id BIGINT NOT NULL COMMENT '상품번호: 진열된 상품의 번호. 한 상품을 여러 진열 묶음에 진열할 수 있다(D8)',
  display_sequence SMALLINT NOT NULL COMMENT '진열순번: 진열 묶음 안에서 상품이 표시되는 순서. 관리자가 지정하며 기본 정렬로 사용한다(D11). 기본 정렬에서 동영상이 있는 상품은 화면에서만 동영상이 없는 상품 사이에 섞어 보인다(D317)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (display_group_id, product_id),
  KEY idx_display_product_product (product_id),
  CONSTRAINT fk_display_product_display_group_id FOREIGN KEY (display_group_id) REFERENCES display_group (display_group_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_display_product_product_id FOREIGN KEY (product_id) REFERENCES product (product_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_display_product_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_display_product_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='진열상품: 카테고리·기획전에 어떤 상품을 몇 번째로 보여 줄지 저장한다';
