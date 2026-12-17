-- 내용확인 38e0ebc6348b327c
-- product_link 상품연결 (파생 · 교차)
--   상품 상세에 함께 보일 다른 상품(함께 스타일링한 상품).
--   상품 × 이어진 상품 × 연결 종류마다 1줄이며 연결은 한 방향이다(양쪽에서 보이려면 2줄, D259).
--   순서는 관리자가 정한다.
--   이어진 상품이 판매준비중·판매종료면 화면에 보이지 않고 품절이면 Sold Out으로 보인다.
--   생김: 관리자가 연결할 때.
--   지움: 연결을 뺄 때
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, product
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] product_link_type_code: code 테이블 PRODUCT_LINK_TYPE 그룹에 등록된 값만 허용(애플리케이션에서 검증)
--   [규칙] 화면 표시: 247. 이어진 상품이 READY·END면 보이지 않고, 팔 수 있는 개수가 모두 0이면 Sold Out으로 보임(애플리케이션, D259)
--   [삭제] product_id, linked_product_id: 상품 삭제 시 연결이 있으면 거부(RESTRICT, D48). 상품은 삭제하지 않음(D69)

CREATE TABLE product_link (
  product_id BIGINT NOT NULL COMMENT '상품번호: 상세 화면을 보고 있는 상품의 번호',
  linked_product_id BIGINT NOT NULL COMMENT '연결상품번호: 그 상품의 상세 화면에 함께 보일 상품의 번호. 자기 자신은 안 됨',
  product_link_type_code VARCHAR(30) NOT NULL COMMENT '상품연결종류코드: 연결 종류. STYLING 함께 스타일링 하나(시리즈는 기획전으로 담음, D259)',
  link_sequence SMALLINT NOT NULL COMMENT '연결순번: 같은 상품·같은 종류 안에서 화면에 보이는 순서. 관리자가 지정한다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (product_id, linked_product_id, product_link_type_code),
  KEY idx_product_link_linked (linked_product_id),
  CONSTRAINT fk_product_link_product_id FOREIGN KEY (product_id) REFERENCES product (product_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_product_link_linked_product_id FOREIGN KEY (linked_product_id) REFERENCES product (product_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_product_link_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_product_link_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_product_link_not_self CHECK (product_id <> linked_product_id) /* 조건 246 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='상품연결: 상품 상세에 함께 보일 다른 상품(함께 스타일링)을 순서대로 저장한다';
