-- 내용확인 0e2f8cb67c7ac99d
-- product_measurement 상품실측 (파생 · 상세)
--   사이즈마다 부위별로 잰 길이(cm).
--   상품 × 사이즈 × 부위마다 1줄(예: M의 총장).
--   상세 화면의 실측표에 보여 준다.
--   생김: 관리자가 실측을 등록할 때.
--   지움: 상품을 지우면 함께(D48).
--   다만 상품은 지우지 않는다(D33)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, product
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [삭제] product_id: 상품 삭제 시 함께 삭제(CASCADE, D48)

CREATE TABLE product_measurement (
  product_id BIGINT NOT NULL COMMENT '상품번호: 실측 정보가 속한 상품의 번호',
  size_code VARCHAR(30) NOT NULL COMMENT '사이즈코드: 실측한 사이즈. code 테이블 SIZE 그룹의 값',
  measurement_part_code VARCHAR(30) NOT NULL COMMENT '실측부위코드: 측정 부위(총장·어깨·가슴·화장 등). code 테이블 MSR_PART 그룹의 값(D40)',
  measurement_length DECIMAL(5,1) NOT NULL COMMENT '실측길이: 해당 사이즈·부위의 실측 길이. 단위 cm, 소수점 첫째 자리까지',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (product_id, size_code, measurement_part_code),
  CONSTRAINT fk_product_measurement_product_id FOREIGN KEY (product_id) REFERENCES product (product_id) ON DELETE CASCADE ON UPDATE RESTRICT,
  CONSTRAINT fk_product_measurement_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_product_measurement_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_product_measurement_length CHECK (measurement_length > 0) /* 조건 measurement_length */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='상품실측: 사이즈마다 부위별로 잰 길이(cm)를 저장한다';
