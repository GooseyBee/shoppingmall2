-- 내용확인 e7d9abda7bf87f66
-- product_notice 상품고시 (파생 · 상세)
--   상품정보고시 중 품목(의류·신발·가방 등)마다 다른 항목의 내용.
--   상품 × 항목마다 1줄(예: 굽높이 5cm).
--   모든 품목에 있는 항목은 상품에, 품질보증·A/S는 공통고시에 둔다.
--   생김: 관리자가 고시를 등록할 때.
--   판매를 시작하기 전에 검사한다(D64).
--   지움: 상품을 지우면 함께(D48).
--   다만 상품은 지우지 않는다(D69)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, product
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 필수 항목: SHOES: MATERIAL / BAG·FASHION_ACC: KIND, MATERIAL / BEDDING: COMPOSITION. 275. 상품의 굽사용여성화여부·기능성여부·KC인증대상여부가 true면 HEEL_HEIGHT·FUNCTIONAL·CERTIFICATION 줄이 꼭 있고, false면 그 줄을 두지 않음. 제공할 수 없는 항목은 구체적 사유를 적음(고시 Ⅱ.3). 판매 예약·판매중 변경 때 검증(애플리케이션, D64·D69, D294)
--   [규칙] 다른 테이블의 항목: 의류·침구의 소재는 product_material, 색상·치수는 product_variant·product_measurement, 품질보증기준·A/S는 common_notice에서 표시하며 여기에 중복 등록하지 않음
--   [규칙] notice_item_code: code 테이블 NOTICE_ITEM 그룹에 등록된 값만 허용(애플리케이션에서 검증)
--   [삭제] product_id: 상품 삭제 시 함께 삭제(CASCADE, D48)

CREATE TABLE product_notice (
  product_id BIGINT NOT NULL COMMENT '상품번호: 고시 내용이 속한 상품의 번호',
  notice_item_code VARCHAR(30) NOT NULL COMMENT '고시항목코드: 고시 항목. KIND 종류, MATERIAL 소재, HEEL_HEIGHT 굽높이, COMPOSITION 제품구성, FUNCTIONAL 기능성 성적서·허가서, CERTIFICATION 인증·허가(KC 등)',
  notice_content TEXT NOT NULL COMMENT '고시내용: 항목의 내용(예: KIND 볼캡, HEEL_HEIGHT 5cm). 인증은 식별부호까지 글자로 기재한다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (product_id, notice_item_code),
  CONSTRAINT fk_product_notice_product_id FOREIGN KEY (product_id) REFERENCES product (product_id) ON DELETE CASCADE ON UPDATE RESTRICT,
  CONSTRAINT fk_product_notice_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_product_notice_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_product_notice_content_text CHECK ((notice_content IS NULL OR notice_content REGEXP '[^[:space:]]')) /* 조건 notice_content */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='상품고시: 품목(의류·신발·가방 등)마다 다른 상품정보고시 내용을 저장한다';
