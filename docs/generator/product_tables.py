"""7. 물리 모델링 — 상품·전시 테이블을 xlsx로 만들고 Numbers로 바꿈.
실행: python3 docs/generator/product_tables.py  → docs/상품_전시_테이블.numbers
근거: docs/설계_기록.md (D1~D52). 이름은 줄이지 않은 영어(D51, D52)
"""
import os, subprocess, sys
from openpyxl import Workbook
from openpyxl.styles import Font, PatternFill, Alignment, Border, Side

HERE = os.path.dirname(os.path.abspath(__file__))
DOCS = os.path.dirname(HERE)
XLSX = os.path.join(os.environ.get("TMPDIR", "/tmp"), "상품_전시_테이블.xlsx")
NUMBERS = os.path.join(DOCS, "상품_전시_테이블.numbers")

# 표준도메인(D46 PostgreSQL)
DOM = {"번호": "bigint", "코드": "varchar(30)", "명": "varchar(100)", "내용": "text", "여부": "boolean",
       "일시": "timestamp", "연월": "char(6)", "수량": "integer", "금액": "integer", "율": "smallint",
       "길이": "numeric(5,1)", "순번": "smallint", "전화번호": "varchar(20)", "URL": "varchar(500)"}

# 컬럼: (논리, 물리, 키, 필수, 도메인, 기본값, 참조, 설명)  키: PK/FK/UK 조합
SYS = [("등록일시", "created_at", "", "Y", "일시", "now()", "", "행을 최초로 등록한 일시(D44)"),
       ("등록사용자번호", "created_by", "", "", "번호", "", "관리자 영역", "행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)"),
       ("수정일시", "updated_at", "", "Y", "일시", "now()", "", "행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)"),
       ("수정사용자번호", "updated_by", "", "", "번호", "", "관리자 영역", "행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)")]

T = []
def table(name, kor, ent, desc, cols, checks, idx):
    T.append(dict(name=name, kor=kor, ent=ent, desc=desc, cols=cols + SYS, checks=checks, idx=idx))

table("product", "상품", "상품", "옷 한 모델. 색상·사이즈가 달라도 하나(D3). 지우지 않고 판매종료로만(D33)", [
    ("상품번호", "product_id", "PK", "Y", "번호", "자동(identity)", "", "상품을 식별하는 일련번호. DB가 자동으로 부여한다(D50)"),
    ("상품코드", "product_code", "UK", "Y", "코드", "", "", "관리자가 등록하는 상품 품번(예: J6122KJK03). 공장·바코드 품번과 일치시키며 중복될 수 없다(D37)"),
    ("상품명", "product_name", "", "Y", "명", "", "", "고객 화면에 표시되는 한글 상품명(예: 플레인 루즈핏 필드 자켓). 색상명은 넣지 않는다(D3)"),
    ("상품영문명", "product_english_name", "", "", "명", "", "", "영문 상품명(예: PLAIN LOOSE-FIT FIELD JACKET). 상세 화면 표시와 향후 해외 판매에 사용한다. 준비중 등록 시 비워 둘 수 있다(D21, D53)"),
    ("상품설명", "product_description", "", "", "내용", "", "", "상세 화면의 상품 설명(DETAIL). 디자인 특징·부자재 등을 기재하며 입력하지 않아도 된다"),
    ("시즌코드", "season_code", "", "", "코드", "", "code(SEASON)", "상품이 출시된 시즌(예: 26FW). 시즌별 판매·재고 분석에 사용한다(D57)"),
    ("판매상태코드", "sale_status_code", "", "Y", "코드", "'READY'", "code(SALE_STAT)", "판매 상태. READY 준비중(비노출·구매 불가), ON_SALE 판매중, PAUSE 일시중지(노출·구매 불가), END 판매종료(목록 비노출) 중 하나(D7)"),
    ("판매시작일시", "sale_start_at", "", "", "일시", "", "", "판매 개시 일시. 이 시각이 되면 준비중 상품이 자동으로 판매중으로 전환되며, 신상품 정렬 기준으로 사용한다(D12). 준비중일 때만 비어 있을 수 있다"),
    ("판매종료일시", "sale_end_at", "", "", "일시", "", "", "판매 종료 예약 일시. 이 시각이 되면 판매중·일시중지 상품이 자동으로 판매종료로 전환된다. 비어 있으면 종료 예약 없이 계속 판매한다(D61)"),
    ("대표진열묶음번호", "representative_display_group_id", "FK", "", "번호", "", "display_group.display_group_id", "상세 화면 경로(홈 > OUTER > JACKET)에 쓰는 대표 카테고리. 상품이 진열된 카테고리 중 하나여야 한다(D55)"),
    ("최대구매수량", "max_purchase_quantity", "", "", "수량", "", "", "고객 1명이 이 상품을 구매할 수 있는 최대 수량. 회원은 누적 구매 수량(취소·반품 제외), 비회원은 한 주문 기준으로 주문 영역에서 검증한다. 비어 있으면 제한하지 않는다(D56, D60)"),
    ("고시유형코드", "notice_type_code", "", "", "코드", "", "code(NOTICE_TYPE)", "상품정보고시 품목. CLOTHING 의류, SHOES 구두/신발, BAG 가방, FASHION_ACC 패션잡화, BEDDING 침구류/커튼, ETC 기타 재화 중 하나(고시 제2022-15호). 준비중일 때만 비워 둘 수 있다(D68)"),
    ("제조회사명", "manufacture_company_name", "", "", "명", "", "", "상품정보고시 항목인 제조사명. 준비중일 때는 비워 둘 수 있으나 판매 개시 전 반드시 입력한다(D9, D58)"),
    ("수입자명", "importer_name", "", "", "명", "", "", "상품정보고시 항목인 수입자. 제조국이 KR이 아니면 필수이며 국내 제조품은 비워 둔다(D54, D59)"),
    ("제조국가코드", "manufacture_country_code", "", "", "코드", "", "code(COUNTRY)", "상품정보고시 항목인 제조국. ISO 국가 코드(KR 대한민국, CN 중국, VN 베트남 등)로 저장하고 화면에는 국가명을 표시한다(D9, D59)"),
    ("제조연월", "manufacture_year_month", "", "", "연월", "", "", "상품정보고시 항목인 제조연월. YYYYMM 형식이며 재생산 시 관리자가 수정한다. 의류만 필수이며 준비중일 때는 비워 둘 수 있다(D36, D58, D70)"),
    ("세탁방법내용", "washing_method_content", "", "", "내용", "", "", "상품정보고시 항목인 세탁 방법 및 취급 시 주의사항. 신발·가방·잡화는 취급 시 주의사항을 기재한다. 기타 재화는 선택이며 준비중일 때는 비워 둘 수 있다(D9, D58)"),
], [("CHECK", "manufacture_year_month", "YYYYMM 형식의 6자리 숫자이며 월은 01~12"),
    ("CHECK", "sale_start_at", "판매 상태가 READY가 아니면 NOT NULL(D53)"),
    ("CHECK", "sale_end_at", "NULL이거나, sale_start_at이 NOT NULL이고 그보다 이후(D61, D67)"),
    ("CHECK", "product_code", "영문 대문자와 숫자만 허용(D67)"),
    ("CHECK", "필수 문자 컬럼", "product_code·product_name은 빈 문자열과 공백만 있는 값을 허용하지 않음. 제조사·수입자·세탁방법도 NULL이 아니면 동일(D67)"),
    ("규칙", "판매 예약", "sale_start_at을 등록하거나 ON_SALE로 변경할 때 상품정보고시·적용 가격·단품·대표 이미지가 모두 등록되어 있어야 함(애플리케이션에서 검증, D64)"),
    ("규칙", "구매 가능", "sale_status_code가 ON_SALE이고 sale_start_at <= 현재 시각이며 sale_end_at이 NULL이거나 현재 시각보다 이후일 때만 구매 가능. 미래 시작 일시로는 ON_SALE 등록 불가, READY로 예약(D65)"),
    ("규칙", "재판매", "END → ON_SALE은 관리자만 가능하며 sale_end_at이 NULL이거나 현재 이후여야 함(D62)"),
    ("규칙", "자동 전환", "sale_start_at 도래: READY → ON_SALE / sale_end_at 도래: ON_SALE·PAUSE → END. 전환 시 sale_status_history에 작업자 없이 기록(D61)"),
    ("CHECK", "max_purchase_quantity", "NULL이거나 1 이상"),
    ("CHECK", "상품정보고시", "판매 상태가 READY가 아니면 notice_type_code·manufacture_company_name·manufacture_country_code NOT NULL. washing_method_content는 ETC를 제외하고, manufacture_year_month는 CLOTHING일 때만 NOT NULL(D58, D68, D70)"),
    ("CHECK", "importer_name", "manufacture_country_code가 KR이 아니면 NOT NULL, KR이면 NULL. 제조국이 NULL이면 수입자도 NULL(D59, D67)"),
    ("규칙", "representative_display_group_id", "해당 상품이 display_product에 진열된 카테고리(CAT)만 허용(애플리케이션에서 검증, D55)"),
    ("규칙", "코드 컬럼", "sale_status_code·season_code·notice_type_code·manufacture_country_code는 code 테이블 해당 그룹(SALE_STAT·SEASON·NOTICE_TYPE·COUNTRY)에 등록된 값만 허용(애플리케이션에서 검증)"),
    ("삭제", "product", "상품은 삭제하지 않고 판매종료로 변경한다(D33). 하위 데이터가 있으면 삭제 거부(RESTRICT)")],
  [("idx_product_list", "sale_status_code, sale_start_at", "상품 목록에서 판매중 상품을 신상품순으로 조회(D10, D12)")])

table("product_variant", "단품", "단품", "상품의 색상×사이즈 조합. 팔리고 재고가 있는 단위", [
    ("단품번호", "product_variant_id", "PK", "Y", "번호", "자동(identity)", "", "단품(색상×사이즈 조합)을 식별하는 일련번호. 주문·장바구니·재고 이력이 이 번호를 참조한다(D32)"),
    ("상품번호", "product_id", "FK", "Y", "번호", "", "product.product_id", "이 단품이 속한 상품의 번호"),
    ("색상코드", "color_code", "", "Y", "코드", "", "code(COLR)", "단품의 색상. code 테이블 COLR 그룹의 값(D26)"),
    ("사이즈코드", "size_code", "", "Y", "코드", "", "code(SIZE)", "단품의 사이즈. code 테이블 SIZE 그룹의 값(D26)"),
    ("단품코드", "product_variant_code", "UK", "Y", "코드", "", "", "단품 품번. 상품코드+색상코드+사이즈코드로 자동 생성하며, 바코드에 사용하므로 생성 후 변경하지 않는다(D39)"),
    ("재고수량", "stock_quantity", "", "Y", "수량", "0", "", "현재 판매 가능한 재고 수량. 0이면 품절로 표시되어 선택할 수 없다(D6). 재고 변동 이력의 합계와 일치해야 한다(D30)"),
], [("UK", "product_id, color_code, size_code", "한 상품 안에서 같은 색상·사이즈 조합은 하나만 허용(D32)"),
    ("CHECK", "stock_quantity", ">= 0"),
    ("규칙", "stock_quantity", "stock_change_history의 변동 수량 합계와 일치하는지 정기 점검(D30)"),
    ("삭제", "product_id", "참조하는 하위 데이터가 있으면 삭제 거부(RESTRICT)")],
  [("uk_product_variant_combo", "product_id, color_code, size_code", "고유 제약의 인덱스가 상품별 단품 조회도 처리")])

table("product_image", "상품이미지", "상품 이미지", "상품 사진과 순서. 색상이 있으면 그 색상 사진(D41)", [
    ("상품번호", "product_id", "PK,FK", "Y", "번호", "", "product.product_id", "이미지가 속한 상품의 번호"),
    ("이미지순번", "image_sequence", "PK", "Y", "순번", "", "", "이미지 표시 순서. 1번이 목록·상세의 대표 이미지다"),
    ("이미지URL", "image_url", "", "Y", "URL", "", "", "이미지 파일이 저장된 주소(URL)"),
    ("색상코드", "color_code", "", "", "코드", "", "code(COLR)", "이 이미지가 보여 주는 색상. 고객이 해당 색상을 선택하면 표시되며, 비어 있으면 모든 색상에 공통으로 표시한다(D41)"),
], [("CHECK", "image_sequence", ">= 1"),
    ("규칙", "color_code", "해당 상품의 단품에 존재하는 색상만 허용(애플리케이션에서 검증)"),
    ("삭제", "product_id", "상품 삭제 시 함께 삭제(CASCADE, D48)")], [])

table("product_measurement", "상품실측", "실측 사이즈", "사이즈마다 부위별 실측 cm", [
    ("상품번호", "product_id", "PK,FK", "Y", "번호", "", "product.product_id", "실측 정보가 속한 상품의 번호"),
    ("사이즈코드", "size_code", "PK", "Y", "코드", "", "code(SIZE)", "실측한 사이즈. code 테이블 SIZE 그룹의 값"),
    ("실측부위코드", "measurement_part_code", "PK", "Y", "코드", "", "code(MSR_PART)", "측정 부위(총장·어깨·가슴·화장 등). code 테이블 MSR_PART 그룹의 값(D40)"),
    ("실측길이", "measurement_length", "", "Y", "길이", "", "", "해당 사이즈·부위의 실측 길이. 단위 cm, 소수점 첫째 자리까지"),
], [("CHECK", "measurement_length", "> 0"), ("삭제", "product_id", "상품 삭제 시 함께 삭제(CASCADE, D48)")], [])

table("product_material", "상품소재", "소재 구성", "부위별 섬유와 비율(D28)", [
    ("상품번호", "product_id", "PK,FK", "Y", "번호", "", "product.product_id", "소재 구성이 속한 상품의 번호"),
    ("소재부위코드", "material_part_code", "PK", "Y", "코드", "", "code(MATR_PART)", "소재 부위(겉감·안감·배색). code 테이블 MATR_PART 그룹의 값(D40)"),
    ("섬유코드", "fiber_code", "PK", "Y", "코드", "", "code(FIBR)", "섬유 종류(면·폴리에스터·울 등). code 테이블 FIBR 그룹의 값(D28)"),
    ("소재비율", "material_rate", "", "Y", "율", "", "", "해당 부위에서 이 섬유가 차지하는 혼용률(%). 부위별 합계는 100이어야 한다"),
], [("CHECK", "material_rate", "1 ~ 100"),
    ("규칙", "product_id, material_part_code", "부위별 혼용률 합계가 100이어야 함(애플리케이션에서 검증)"),
    ("삭제", "product_id", "상품 삭제 시 함께 삭제(CASCADE, D48)")], [])

table("product_price_history", "상품가격이력", "가격 이력", "정상가격·할인과 적용 기간(선분 이력, D29)", [
    ("상품번호", "product_id", "PK,FK", "Y", "번호", "", "product.product_id", "가격이 적용되는 상품의 번호"),
    ("가격시작일시", "price_start_at", "PK", "Y", "일시", "", "", "이 가격의 적용 시작 일시. 같은 상품의 적용 기간은 서로 겹칠 수 없다(D29)"),
    ("가격종료일시", "price_end_at", "", "", "일시", "", "", "이 가격의 적용 종료 일시(이 시각 전까지 적용). 비어 있으면 종료 없이 계속 적용한다"),
    ("정상가격", "normal_price", "", "Y", "금액", "", "", "할인 전 정상 판매가(원)(D20)"),
    ("할인방법코드", "discount_method_code", "", "Y", "코드", "'NONE'", "code(DC_MTHD)", "할인 방식. NONE 할인 없음, RATE 정률(%) 할인, PRICE 할인가 지정 중 하나(D4)"),
    ("할인율", "discount_rate", "", "", "율", "", "", "정률 할인율(%). 할인 방식이 RATE일 때만 1~99의 정수로 입력한다(D35, D47). 할인가는 원 단위를 절사해 계산한다(D4)"),
    ("할인가격", "discount_price", "", "", "금액", "", "", "지정 할인가(원). 할인 방식이 PRICE일 때만 입력하며 정상가격보다 작아야 한다(D47)"),
    ("작업자번호", "worker_id", "", "", "번호", "", "관리자 영역", "가격을 등록·변경한 관리자의 번호(관리자 영역)"),
], [("CHECK", "normal_price", "> 0"),
    ("CHECK", "discount_method_code·discount_rate·discount_price", "NONE: discount_rate·discount_price 모두 NULL / RATE: discount_rate 1~99, discount_price NULL / PRICE: discount_price < normal_price, discount_rate NULL"),
    ("CHECK", "price_end_at", "NULL이거나 price_start_at보다 이후"),
    ("EXCLUDE", "product_id, 기간", "같은 상품의 적용 기간은 겹칠 수 없음(PostgreSQL btree_gist 배제 제약)"),
    ("규칙", "지금 가격", "현재 적용 가격 = price_start_at <= 현재 시각 < price_end_at(종료 일시가 비어 있으면 계속 적용)"),
    ("삭제", "product_id", "참조하는 하위 데이터가 있으면 삭제 거부(RESTRICT)")], [])

table("sale_status_history", "판매상태이력", "판매 상태 기록", "판매 상태가 바뀐 일시와 작업자(점 이력, D31)", [
    ("상품번호", "product_id", "PK,FK", "Y", "번호", "", "product.product_id", "판매 상태가 변경된 상품의 번호"),
    ("판매상태변경일시", "sale_status_changed_at", "PK", "Y", "일시", "now()", "", "판매 상태가 변경된 일시"),
    ("이전판매상태코드", "before_sale_status_code", "", "", "코드", "", "code(SALE_STAT)", "변경 전 판매 상태. 상품을 처음 등록한 경우 비어 있다"),
    ("이후판매상태코드", "after_sale_status_code", "", "Y", "코드", "", "code(SALE_STAT)", "변경 후 판매 상태"),
    ("작업자번호", "worker_id", "", "", "번호", "", "관리자 영역", "판매 상태를 변경한 관리자의 번호. 판매 개시 일시 도래로 시스템이 자동 전환한 경우 비어 있다"),
], [("삭제", "product_id", "참조하는 하위 데이터가 있으면 삭제 거부(RESTRICT)")], [])

table("stock_change_history", "재고변동이력", "재고 변동 기록", "단품 재고가 늘고 준 내역과 사유(D14)", [
    ("재고변동번호", "stock_change_id", "PK", "Y", "번호", "자동(identity)", "", "재고 변동 이력을 식별하는 일련번호"),
    ("단품번호", "product_variant_id", "FK", "Y", "번호", "", "product_variant.product_variant_id", "재고가 변동된 단품의 번호"),
    ("재고변동수량", "stock_change_quantity", "", "Y", "수량", "", "", "변동 수량. 증가는 양수(+), 감소는 음수(-)로 기록하며 0은 허용하지 않는다"),
    ("재고변동사유코드", "stock_change_reason_code", "", "Y", "코드", "", "code(STCK_CHG_RSN)", "변동 사유. IN 입고, SALE 판매, CNCL 취소, RTN 반품, DFCT 불량, ADJ 실사조정 중 하나(D14)"),
    ("재고변동일시", "stock_changed_at", "", "Y", "일시", "now()", "", "재고가 변동된 일시"),
    ("주문번호", "order_id", "", "", "번호", "", "주문 영역", "변동의 원인이 된 주문 번호(주문 영역). 판매·취소·반품일 때 입력한다"),
    ("작업자번호", "worker_id", "", "", "번호", "", "관리자 영역", "재고를 변동 처리한 관리자의 번호. 고객 주문으로 자동 차감된 경우 비어 있다"),
], [("CHECK", "stock_change_quantity", "<> 0"), ("삭제", "product_variant_id", "참조하는 하위 데이터가 있으면 삭제 거부(RESTRICT)")],
  [("idx_stock_change_variant", "product_variant_id, stock_changed_at", "단품별 재고 변동 이력을 일시순으로 조회"),
   ("idx_stock_change_order", "order_id", "주문 번호로 관련 재고 변동 이력 조회")])

table("display_group", "진열묶음", "진열 묶음", "카테고리(2단)와 기획전(D27)", [
    ("진열묶음번호", "display_group_id", "PK", "Y", "번호", "자동(identity)", "", "진열 묶음(카테고리·기획전)을 식별하는 일련번호"),
    ("진열묶음명", "display_group_name", "", "Y", "명", "", "", "메뉴·페이지에 표시되는 진열 묶음 이름(예: OUTER, JACKET, WINTER DROP)"),
    ("진열유형코드", "display_type_code", "", "Y", "코드", "", "code(DISP_TP)", "진열 묶음 유형. CAT 카테고리, EXH 기획전 중 하나(D27)"),
    ("상위진열묶음번호", "parent_display_group_id", "FK", "", "번호", "", "display_group.display_group_id", "상위 진열 묶음 번호(예: JACKET의 상위는 OUTER). 최상위면 비어 있으며 2단계까지만 허용한다(D34)"),
    ("진열시작일시", "display_start_at", "", "", "일시", "", "", "기획전 노출 시작 일시. 카테고리는 비워 둔다"),
    ("진열종료일시", "display_end_at", "", "", "일시", "", "", "기획전 노출 종료 일시. 카테고리는 비워 둔다"),
    ("정렬순번", "sort_sequence", "", "Y", "순번", "0", "", "메뉴에서 진열 묶음이 표시되는 순서"),
], [("CHECK", "display_end_at", "NULL이거나 display_start_at보다 이후"),
    ("CHECK", "display_type_code·기간", "카테고리(CAT)는 노출 기간을 NULL로 둠"),
    ("규칙", "parent_display_group_id", "2단계까지만 허용(애플리케이션에서 검증, D34)"),
    ("삭제", "parent_display_group_id", "하위 진열 묶음이 있으면 상위 삭제 거부(RESTRICT)")],
  [("idx_display_group_parent", "parent_display_group_id", "상위 진열 묶음의 하위 목록 조회")])

table("display_product", "진열상품", "진열 상품", "진열 묶음에 진열한 상품과 진열 순서(D8, D11)", [
    ("진열묶음번호", "display_group_id", "PK,FK", "Y", "번호", "", "display_group.display_group_id", "상품이 진열된 진열 묶음의 번호"),
    ("상품번호", "product_id", "PK,FK", "Y", "번호", "", "product.product_id", "진열된 상품의 번호. 한 상품을 여러 진열 묶음에 진열할 수 있다(D8)"),
    ("진열순번", "display_sequence", "", "Y", "순번", "", "", "진열 묶음 안에서 상품이 표시되는 순서. 관리자가 지정하며 기본 정렬로 사용한다(D11)"),
], [("삭제", "display_group_id, product_id", "진열 묶음·상품 삭제 시 진열 상품이 있으면 거부(RESTRICT)")],
  [("idx_display_product_product", "product_id", "상품이 진열된 진열 묶음 목록 조회")])

table("product_notice", "상품고시", "상품 고시", "고시 품목마다 다른 항목의 내용(D69)", [
    ("상품번호", "product_id", "PK,FK", "Y", "번호", "", "product.product_id", "고시 내용이 속한 상품의 번호"),
    ("고시항목코드", "notice_item_code", "PK", "Y", "코드", "", "code(NOTICE_ITEM)", "고시 항목. KIND 종류, MATERIAL 소재, HEEL_HEIGHT 굽높이, COMPOSITION 제품구성, FUNCTIONAL 기능성 성적서·허가서, CERTIFICATION 인증·허가(KC 등)"),
    ("고시내용", "notice_content", "", "Y", "내용", "", "", "항목의 내용(예: KIND 볼캡, HEEL_HEIGHT 5cm). 인증은 식별부호까지 글자로 기재한다"),
], [("CHECK", "notice_content", "빈 문자열과 공백만 있는 값을 허용하지 않음(D67)"),
    ("규칙", "필수 항목", "SHOES: MATERIAL / BAG·FASHION_ACC: KIND, MATERIAL / BEDDING: COMPOSITION. 굽을 사용하는 여성화는 HEEL_HEIGHT, 기능성 의류는 FUNCTIONAL, 인증 대상은 CERTIFICATION 추가. 판매 예약·판매중 변경 때 검증(애플리케이션, D64·D69)"),
    ("규칙", "다른 테이블의 항목", "의류·침구의 소재는 product_material, 색상·치수는 product_variant·product_measurement, 품질보증기준·A/S는 common_notice에서 표시하며 여기에 중복 등록하지 않음"),
    ("규칙", "notice_item_code", "code 테이블 NOTICE_ITEM 그룹에 등록된 값만 허용(애플리케이션에서 검증)"),
    ("삭제", "product_id", "상품 삭제 시 함께 삭제(CASCADE, D48)")], [])

table("common_notice", "공통고시", "공통 고시 정보", "모든 상품에 같은 상품정보고시 항목. 한 줄만(D38)", [
    ("공통고시번호", "common_notice_id", "PK", "Y", "번호", "1", "", "공통 고시 정보 번호. 한 행만 존재하므로 항상 1이다(D38)"),
    ("품질보증기준내용", "quality_warranty_standard_content", "", "Y", "내용", "", "", "상품정보고시 항목인 품질보증기준. 모든 상품에 공통으로 표시한다(D38)"),
    ("AS담당자명", "as_manager_name", "", "Y", "명", "", "", "상품정보고시 항목인 A/S 책임자(담당 부서 또는 담당자명)"),
    ("AS전화번호", "as_phone_number", "", "Y", "전화번호", "", "", "상품정보고시 항목인 A/S 책임자 전화번호"),
], [("CHECK", "common_notice_id", "항상 1(한 행만 허용)")], [])

table("code_group", "코드그룹", "코드 사전", "코드 묶음(D45)", [
    ("코드그룹코드", "code_group_code", "PK", "Y", "코드", "", "", "코드 그룹을 식별하는 코드(예: SALE_STAT, COLR, SIZE)"),
    ("코드그룹명", "code_group_name", "", "Y", "명", "", "", "코드 그룹의 한글 이름(예: 판매상태, 색상, 사이즈)"),
    ("사용여부", "is_used", "", "Y", "여부", "true", "", "코드 그룹 사용 여부. 더 이상 쓰지 않는 그룹은 삭제하지 않고 false로 변경한다"),
], [], [])

table("code", "코드", "코드 사전", "코드 값(D45)", [
    ("코드그룹코드", "code_group_code", "PK,FK", "Y", "코드", "", "code_group.code_group_code", "코드가 속한 코드 그룹"),
    ("코드", "code", "PK", "Y", "코드", "", "", "그룹 안에서 값을 식별하는 코드(예: ON_SALE, BK, M)"),
    ("코드명", "code_name", "", "Y", "명", "", "", "화면에 표시되는 코드 이름(예: 판매중, 블랙). 그룹 안에서 중복될 수 없다"),
    ("정렬순번", "sort_sequence", "", "Y", "순번", "0", "", "그룹 안에서 코드가 표시되는 순서(예: S < M < L)"),
    ("사용여부", "is_used", "", "Y", "여부", "true", "", "코드 사용 여부. 이미 쓰인 코드는 삭제하지 않고 false로 변경해 선택 목록에서만 숨긴다"),
], [("UK", "code_group_code, code_name", "같은 그룹 안에서 코드 이름 중복 불가"),
    ("삭제", "code_group_code", "코드가 있는 그룹은 삭제 거부(RESTRICT)")], [])

# ---------- xlsx ----------
HF = PatternFill("solid", fgColor="DDE7F3"); SF = PatternFill("solid", fgColor="F2F2F2")
B = Font(bold=True); thin = Side(style="thin", color="BBBBBB"); BOX = Border(top=thin, bottom=thin, left=thin, right=thin)
def write(ws, r, vals, head=False):
    for c, v in enumerate(vals, 1):
        x = ws.cell(row=r, column=c, value=v); x.border = BOX
        x.alignment = Alignment(vertical="top", wrap_text=True)
        if head: x.font = B; x.fill = HF

wb = Workbook(); ws = wb.active; ws.title = "테이블 목록"
write(ws, 1, ["No", "테이블", "한글 이름", "엔티티", "설명", "컬럼 수"], True)
for i, t in enumerate(T, 1):
    write(ws, i + 1, [i, t["name"], t["kor"], t["ent"], t["desc"], len(t["cols"])])
for col, w in zip("ABCDEF", [5, 16, 14, 14, 60, 8]): ws.column_dimensions[col].width = w

# 레이아웃(사용자 요청 2026-11-24): 이름 → 키·필수 → 설명을 왼쪽에, 기술 정보(타입·기본값·참조·도메인)는 오른쪽.
# 1행 = 머리글(고정), 무결성·인덱스는 같은 열 위치(B·C·F)에 맞춰 아래에.
H = ["No", "컬럼(물리)", "컬럼(논리)", "키", "필수", "설명", "데이터 타입", "기본값", "참조", "도메인"]
W = [5, 26, 16, 9, 6, 52, 14, 14, 22, 9]
NC = len(H)
def row(ws, r, cells, head=False, fill=None):
    """cells: {열번호: 값}. 빈 칸도 테두리를 그려 표가 끊기지 않게."""
    for c in range(1, NC + 1):
        x = ws.cell(row=r, column=c, value=cells.get(c, "")); x.border = BOX
        x.alignment = Alignment(vertical="top", wrap_text=True, horizontal="center" if c in (1, 4, 5) else None)
        if head: x.font = B; x.fill = HF
        elif fill: x.fill = fill
for t in T:
    ws = wb.create_sheet(f"{t['name']} {t['kor']}"[:31])
    row(ws, 1, dict(enumerate(H, 1)), head=True); r = 2
    for i, (lg, ph, k, nn, dm, df, ref, ds) in enumerate(t["cols"], 1):
        keys = ", ".join(x for x in ("PK", "FK", "UK") if x in (k.split(",") if k else []))
        sysc = ph in ("created_at", "created_by", "updated_at", "updated_by")
        row(ws, r, {1: i, 2: ph, 3: lg, 4: keys, 5: "Y" if nn else "", 6: ds, 7: DOM[dm], 8: df, 9: ref, 10: dm},
            fill=SF if sysc else None)
        r += 1
    r += 1; row(ws, r, {2: "무결성 · 구분", 3: "대상", 6: "규칙"}, head=True); r += 1
    for gb, tg, rule in t["checks"]: row(ws, r, {2: gb, 3: tg, 6: rule}); r += 1
    r += 1; row(ws, r, {2: "인덱스 · 이름", 3: "컬럼", 6: "이유"}, head=True); r += 1
    row(ws, r, {2: f"pk_{t['name']}", 3: ", ".join(c[1] for c in t["cols"] if "PK" in c[2]), 6: "기본키(자동 생성 인덱스)"}); r += 1
    for nm, cl, why in t["idx"]: row(ws, r, {2: nm, 3: cl, 6: why}); r += 1
    for c, w in enumerate(W, 1): ws.column_dimensions[chr(64 + c)].width = w
    ws.freeze_panes = "C2"

wb.save(XLSX)
# ---------- Numbers ----------
# 임시 이름으로 변환한 뒤 내용만 교체한다. 다른 문서는 닫지 않고 파일도 삭제하지 않는다.
# 이 파일이 열려 있으면: 저장하지 않은 수정이 있을 때 멈추고, 없으면 같은 창 위치·탭으로 다시 연다.
import shutil
import time


def osa(script):
    r = subprocess.run(["osascript", "-e", script], capture_output=True, text=True, timeout=90)
    if r.returncode:
        sys.exit("Numbers 오류: " + r.stderr.strip())
    return r.stdout.strip()


APP = 'tell application "Numbers"'
name = f"ptbuild{os.getpid()}"
work = os.path.join(os.path.dirname(XLSX), name)
os.makedirs(work)
src, out = f"{work}/{name}.xlsx", f"{work}/{name}.numbers"
shutil.copy(XLSX, src)
app_path = osa('tell application "Numbers" to get POSIX path of (path to it)')
subprocess.run(["open", "-a", app_path, src], check=True)
for _ in range(20):
    time.sleep(2)
    if osa(f'{APP} to count (documents whose name starts with "{name}")') == "1":
        break
else:
    sys.exit("Numbers가 임시 파일을 열지 못했습니다. 기존 파일은 그대로입니다.")
osa(f'''{APP}
  set d to first document whose name starts with "{name}"
  repeat with s in sheets of d
    set header row count of table 1 of s to 1
    set header column count of table 1 of s to 0
  end repeat
  save d in POSIX file "{out}"
  delay 2
  close (first document whose name starts with "{name}") saving no
end tell''')
view = osa(f'''{APP}
  repeat with i from 1 to count of documents
    set d to document i
    set p to ""
    try
      set p to POSIX path of (file of d as alias)
    end try
    if p is "{NUMBERS}" then
      if modified of d then return "modified"
      set sh to name of active sheet of d
      set b to bounds of window (name of d)
      close d saving no
      return sh & "|" & (item 1 of b) & "," & (item 2 of b) & "," & (item 3 of b) & "," & (item 4 of b)
    end if
  end repeat
  return "closed"
end tell''')
if view == "modified":
    sys.exit("Numbers에서 이 파일에 저장하지 않은 수정이 있어 멈췄습니다. 저장하거나 닫은 뒤 다시 실행하세요.")
shutil.copyfile(out, NUMBERS)
if view != "closed":
    sh, b = view.split("|")
    subprocess.run(["open", "-a", app_path, NUMBERS], check=True)
    time.sleep(5)
    osa(f'''{APP}
  repeat with i from 1 to count of documents
    set d to document i
    set p to ""
    try
      set p to POSIX path of (file of d as alias)
    end try
    if p is "{NUMBERS}" then
      set active sheet of d to sheet "{sh}" of d
      set bounds of window (name of d) to {{{b}}}
    end if
  end repeat
end tell''')
print("ok", len(T), "tables,", sum(len(t["cols"]) for t in T), "columns →", NUMBERS, "열려 있었음: " + view)
