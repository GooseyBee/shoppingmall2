-- 내용확인 0ae047ce81259741
-- product_image 상품이미지 (파생 · 상세)
--   상품 사진의 주소와 보여 줄 순서.
--   상품 1개에 여러 줄이며 1번이 대표 이미지다.
--   색상이 있으면 그 색상을 고를 때 보이고, 없으면 모든 색상에 공통이다(D41).
--   생김: 관리자가 사진을 올릴 때.
--   지움: 상품을 지우면 함께(D48).
--   다만 상품은 지우지 않는다(D33)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, product
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] color_code: 해당 상품의 단품에 존재하는 색상만 허용(애플리케이션에서 검증)
--   [삭제] product_id: 상품 삭제 시 함께 삭제(CASCADE, D48)

CREATE TABLE product_image (
  product_id BIGINT NOT NULL COMMENT '상품번호: 이미지가 속한 상품의 번호',
  image_sequence SMALLINT NOT NULL COMMENT '이미지순번: 이미지 표시 순서. 1번이 목록·상세의 대표 이미지다',
  image_url VARCHAR(500) NOT NULL COMMENT '이미지URL: 이미지 파일이 저장된 주소(URL)',
  color_code VARCHAR(30) NULL COMMENT '색상코드: 이 이미지가 보여 주는 색상. 고객이 해당 색상을 선택하면 표시되며, 비어 있으면 모든 색상에 공통으로 표시한다(D41)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (product_id, image_sequence),
  CONSTRAINT fk_product_image_product_id FOREIGN KEY (product_id) REFERENCES product (product_id) ON DELETE CASCADE ON UPDATE RESTRICT,
  CONSTRAINT fk_product_image_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_product_image_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_product_image_sequence CHECK (image_sequence >= 1) /* 조건 image_sequence */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='상품이미지: 상품 사진의 주소와 보여 줄 순서를 저장한다';
