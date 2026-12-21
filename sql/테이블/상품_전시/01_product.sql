-- 내용확인 759b304d75dcf772
-- product 상품 (핵심 · 대상)
--   옷 한 모델.
--   색상·사이즈가 달라도 상품은 하나다(D3).
--   상품명, 설명, 시즌, 판매 상태와 기간, 최대 구매 수량, 상품정보고시를 담는다.
--   가격은 상품가격이력에, 재고는 단품에 둔다.
--   생김: 관리자가 등록할 때.
--   처음은 준비중(D7).
--   지우지 않고 판매종료로 바꾼다(D33)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, display_group
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 판매 예약: sale_start_at을 등록하거나 ON_SALE로 변경할 때 상품정보고시·적용 가격·단품·대표 이미지가 모두 등록되어 있어야 함(애플리케이션에서 검증, D64)
--   [규칙] 구매 가능: sale_status_code가 ON_SALE이고 sale_start_at <= 현재 시각이며 sale_end_at이 NULL이거나 현재 시각보다 이후일 때만 구매 가능. 미래 시작 일시로는 ON_SALE 등록 불가, READY로 예약(D65)
--   [규칙] 상세 화면: END 상품은 목록에는 보이지 않지만 상세 화면은 열리고 '판매종료'로 표시하며 구매·장바구니 담기를 막는다. 예전 주문이나 공유된 주소로 들어온 손님에게 빈 화면을 보이지 않기 위해서다. READY는 상세도 열리지 않는다(D7, D271)
--   [규칙] 재판매: END → ON_SALE은 관리자만 가능하며 sale_end_at이 NULL이거나 현재 이후여야 함(D62)
--   [규칙] 자동 전환: sale_start_at 도래: READY → ON_SALE / sale_end_at 도래: ON_SALE·PAUSE → END. 전환 시 sale_status_history에 작업자 없이 기록(D61)
--   [규칙] representative_display_group_id: 해당 상품이 display_product에 진열된 카테고리(CAT)만 허용(애플리케이션에서 검증, D55)
--   [규칙] 목록 정렬·검색: 인기순 = 주문일시가 최근 30일 안인 주문상품 수량 합, 취소(CANCELED)만 뺌. 검색 조건은 색상·사이즈(여러 개 고를 수 있음)·품절 제외. 색상과 사이즈를 함께 고르면 그 조합의 단품이 있어야 함(애플리케이션, D10, PRD-07, D264)
--   [규칙] 관리자 등록: 상품 등록·수정 화면과 API는 관리자 메뉴 PRODUCT 권한(admin_permission)이 있는 관리자만 쓴다(D264, D277)
--   [규칙] 코드 컬럼: sale_status_code·season_code·notice_type_code·manufacture_country_code는 code 테이블 해당 그룹(SALE_STAT·SEASON·NOTICE_TYPE·COUNTRY)에 등록된 값만 허용(애플리케이션에서 검증)
--   [삭제] product: 상품은 삭제하지 않고 판매종료로 변경한다(D33). 하위 데이터가 있으면 삭제 거부(RESTRICT)

CREATE TABLE product (
  product_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '상품번호: 상품을 식별하는 일련번호. DB가 자동으로 부여한다(D50)',
  product_code VARCHAR(30) NOT NULL COMMENT '상품코드: 관리자가 등록하는 상품 품번(예: J6122KJK03). 공장·바코드 품번과 일치시키며 중복될 수 없다(D37)',
  product_name VARCHAR(100) NOT NULL COMMENT '상품명: 고객 화면에 표시되는 한글 상품명(예: 플레인 루즈핏 필드 자켓). 색상명은 넣지 않는다(D3)',
  product_english_name VARCHAR(100) NULL COMMENT '상품영문명: 영문 상품명(예: PLAIN LOOSE-FIT FIELD JACKET). 상세 화면 표시와 향후 해외 판매에 사용한다. 준비중 등록 시 비워 둘 수 있다(D21, D53)',
  product_description TEXT NULL COMMENT '상품설명: 상세 화면의 상품 설명(DETAIL). 디자인 특징·부자재 등을 기재하며 입력하지 않아도 된다',
  product_video_url VARCHAR(500) NULL COMMENT '상품동영상URL: 상품 동영상 파일의 주소. 상품마다 많아야 1개이며, 있으면 상세 화면에서 사진보다 먼저 보여 준다. 목록은 이미지순번 1번 위에 겹쳐 튼다(D317). 비어 있으면 동영상이 없음(D311)',
  season_code VARCHAR(30) NULL COMMENT '시즌코드: 상품이 출시된 시즌(예: 26FW). 시즌별 판매·재고 분석에 사용한다(D57)',
  sale_status_code VARCHAR(30) NOT NULL DEFAULT 'READY' COMMENT '판매상태코드: 판매 상태. READY 준비중(비노출·구매 불가), ON_SALE 판매중, PAUSE 일시중지(노출·구매 불가), END 판매종료(목록 비노출) 중 하나(D7)',
  sale_start_at DATETIME NULL COMMENT '판매시작일시: 판매 개시 일시. 이 시각이 되면 준비중 상품이 자동으로 판매중으로 전환되며, 신상품 정렬 기준으로 사용한다(D12). 준비중일 때만 비어 있을 수 있다',
  sale_end_at DATETIME NULL COMMENT '판매종료일시: 판매 종료 예약 일시. 이 시각이 되면 판매중·일시중지 상품이 자동으로 판매종료로 전환된다. 비어 있으면 종료 예약 없이 계속 판매한다(D61)',
  representative_display_group_id BIGINT NULL COMMENT '대표진열묶음번호: 상세 화면 경로(홈 > OUTER > JACKET)에 쓰는 대표 카테고리. 상품이 진열된 카테고리 중 하나여야 한다(D55)',
  max_purchase_quantity INT NULL COMMENT '최대구매수량: 고객 1명이 이 상품을 구매할 수 있는 최대 수량. 회원은 누적 구매 수량(취소·반품 제외), 비회원은 한 주문 기준으로 주문 영역에서 검증한다. 비어 있으면 제한하지 않는다(D56, D60)',
  notice_type_code VARCHAR(30) NULL COMMENT '고시유형코드: 상품정보고시 품목. CLOTHING 의류, SHOES 구두/신발, BAG 가방, FASHION_ACC 패션잡화, BEDDING 침구류/커튼, ETC 기타 재화 중 하나(고시 제2022-15호). 준비중일 때만 비워 둘 수 있다(D68)',
  manufacture_company_name VARCHAR(100) NULL COMMENT '제조회사명: 상품정보고시 항목인 제조사명. 준비중일 때는 비워 둘 수 있으나 판매 개시 전 반드시 입력한다(D9, D58)',
  importer_name VARCHAR(100) NULL COMMENT '수입자명: 상품정보고시 항목인 수입자. 제조국이 KR이 아니면 필수이며 국내 제조품은 비워 둔다(D54, D59)',
  manufacture_country_code VARCHAR(30) NULL COMMENT '제조국가코드: 상품정보고시 항목인 제조국. ISO 국가 코드(KR 대한민국, CN 중국, VN 베트남 등)로 저장하고 화면에는 국가명을 표시한다(D9, D59)',
  manufacture_year_month CHAR(6) NULL COMMENT '제조연월: 상품정보고시 항목인 제조연월. YYYYMM 형식이며 재생산 시 관리자가 수정한다. 의류만 필수이며 준비중일 때는 비워 둘 수 있다(D36, D58, D70)',
  washing_method_content TEXT NULL COMMENT '세탁방법내용: 상품정보고시 항목인 세탁 방법 및 취급 시 주의사항. 신발·가방·잡화는 취급 시 주의사항을 기재한다. 기타 재화는 선택이며 준비중일 때는 비워 둘 수 있다(D9, D58)',
  is_heeled_women_shoes BOOLEAN NOT NULL DEFAULT false COMMENT '굽사용여성화여부: 굽 재료를 사용하는 여성화이면 true. true면 상품고시에 굽높이(HEEL_HEIGHT) 줄이 있어야 한다(고시 제2022-15호 구두/신발, D294)',
  is_functional_product BOOLEAN NOT NULL DEFAULT false COMMENT '기능성여부: 기능성(보온·방수 등)을 표시해 파는 상품이면 true. true면 상품고시에 기능성(FUNCTIONAL) 줄이 있어야 한다(D294)',
  is_kc_certification_target BOOLEAN NOT NULL DEFAULT false COMMENT 'KC인증대상여부: KC 인증·신고 대상이거나 개별법으로 면제된 품목이면 true. true면 상품고시에 인증(CERTIFICATION) 줄에 KC 마크와 식별부호, 또는 면제 사실을 적는다(고시 Ⅱ.6, D294)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (product_id),
  UNIQUE KEY uk_product_code (product_code),
  KEY idx_product_list (sale_status_code, sale_start_at),
  CONSTRAINT fk_product_representative_display_group_id FOREIGN KEY (representative_display_group_id) REFERENCES display_group (display_group_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_product_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_product_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_product_year_month CHECK (manufacture_year_month IS NULL OR manufacture_year_month REGEXP '^[0-9]{4}(0[1-9]|1[0-2])$') /* 조건 manufacture_year_month */,
  CONSTRAINT ck_product_sale_start CHECK (sale_status_code = 'READY' OR sale_start_at IS NOT NULL) /* 조건 sale_start_at */,
  CONSTRAINT ck_product_sale_end CHECK (sale_end_at IS NULL OR (sale_start_at IS NOT NULL AND sale_end_at > sale_start_at)) /* 조건 sale_end_at */,
  CONSTRAINT ck_product_code CHECK (REGEXP_LIKE(product_code, '^[A-Z0-9]+$', 'c')) /* 조건 product_code */,
  CONSTRAINT ck_product_text CHECK ((product_code IS NULL OR product_code REGEXP '[^[:space:]]') AND (product_name IS NULL OR product_name REGEXP '[^[:space:]]') AND (manufacture_company_name IS NULL OR manufacture_company_name REGEXP '[^[:space:]]') AND (importer_name IS NULL OR importer_name REGEXP '[^[:space:]]') AND (washing_method_content IS NULL OR washing_method_content REGEXP '[^[:space:]]')) /* 조건 필수 문자 컬럼 */,
  CONSTRAINT ck_product_max_purchase CHECK (max_purchase_quantity IS NULL OR max_purchase_quantity >= 1) /* 조건 max_purchase_quantity */,
  CONSTRAINT ck_product_notice CHECK (sale_status_code = 'READY' OR (notice_type_code IS NOT NULL AND manufacture_company_name IS NOT NULL AND manufacture_country_code IS NOT NULL AND (notice_type_code = 'ETC' OR washing_method_content IS NOT NULL) AND (notice_type_code <> 'CLOTHING' OR manufacture_year_month IS NOT NULL))) /* 조건 상품정보고시 */,
  CONSTRAINT ck_product_importer CHECK ((manufacture_country_code IS NOT NULL AND manufacture_country_code <> 'KR') = (importer_name IS NOT NULL)) /* 조건 importer_name */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='상품: 파는 옷 한 모델의 이름, 설명, 판매 상태를 저장한다';
