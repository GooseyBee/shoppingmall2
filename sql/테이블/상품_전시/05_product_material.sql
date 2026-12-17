-- 내용확인 a1c2d4679726505e
-- product_material 상품소재 (파생 · 상세)
--   부위(겉감·안감·배색)마다 쓴 섬유와 비율(%).
--   상품 × 부위 × 섬유마다 1줄이며 부위별 합계는 100이다(D28).
--   생김: 관리자가 소재를 등록할 때.
--   지움: 상품을 지우면 함께(D48).
--   다만 상품은 지우지 않는다(D33)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, product
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] product_id, material_part_code: 부위별 혼용률 합계가 100이어야 함(애플리케이션에서 검증)
--   [삭제] product_id: 상품 삭제 시 함께 삭제(CASCADE, D48)

CREATE TABLE product_material (
  product_id BIGINT NOT NULL COMMENT '상품번호: 소재 구성이 속한 상품의 번호',
  material_part_code VARCHAR(30) NOT NULL COMMENT '소재부위코드: 소재 부위(겉감·안감·배색). code 테이블 MATR_PART 그룹의 값(D40)',
  fiber_code VARCHAR(30) NOT NULL COMMENT '섬유코드: 섬유 종류(면·폴리에스터·울 등). code 테이블 FIBR 그룹의 값(D28)',
  material_rate SMALLINT NOT NULL COMMENT '소재비율: 해당 부위에서 이 섬유가 차지하는 혼용률(%). 부위별 합계는 100이어야 한다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (product_id, material_part_code, fiber_code),
  CONSTRAINT fk_product_material_product_id FOREIGN KEY (product_id) REFERENCES product (product_id) ON DELETE CASCADE ON UPDATE RESTRICT,
  CONSTRAINT fk_product_material_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_product_material_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_product_material_rate CHECK (material_rate BETWEEN 1 AND 100) /* 조건 material_rate */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='상품소재: 옷의 부위마다 쓴 섬유와 비율(%)을 저장한다';
