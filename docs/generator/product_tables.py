"""7. 물리 모델링 — 상품·전시 테이블을 xlsx로 만들고 Numbers로 바꿈.
실행: python3 docs/generator/product_tables.py  → docs/design/tables/상품_전시_테이블.numbers
근거: docs/design/설계_기록.md (D1~D52). 이름은 줄이지 않은 영어(D51, D52)
"""
from table_builder import SYS, build

T = []
def table(name, kor, ent, desc, cols, checks, idx):
    """테이블 하나를 목록 T에 더한다. 컬럼 끝에 시스템 컬럼(SYS)을 붙이고, 무결성 조건·인덱스도 함께 담는다."""
    T.append(dict(name=name, kor=kor, ent=ent, desc=desc, cols=cols + SYS, checks=checks, idx=idx))

table("product", "상품", "상품", "핵심(대상).\n옷 한 모델.\n색상·사이즈가 달라도 상품은 하나다(D3).\n상품명, 설명, 시즌, 판매 상태와 기간, 최대 구매 수량, 상품정보고시를 담는다.\n가격은 상품가격이력에, 재고는 단품에 둔다.\n생김: 관리자가 등록할 때.\n처음은 준비중(D7).\n지우지 않고 판매종료로 바꾼다(D33)", [
    ("상품번호", "product_id", "PK", "Y", "번호", "자동(AUTO_INCREMENT)", "", "상품을 식별하는 일련번호. DB가 자동으로 부여한다(D50)"),
    ("상품코드", "product_code", "UK", "Y", "코드", "", "", "관리자가 등록하는 상품 품번(예: J6122KJK03). 공장·바코드 품번과 일치시키며 중복될 수 없다(D37)"),
    ("상품명", "product_name", "", "Y", "명", "", "", "고객 화면에 표시되는 한글 상품명(예: 플레인 루즈핏 필드 자켓). 색상명은 넣지 않는다(D3)"),
    ("상품영문명", "product_english_name", "", "", "명", "", "", "영문 상품명(예: PLAIN LOOSE-FIT FIELD JACKET). 상세 화면 표시와 향후 해외 판매에 사용한다. 준비중 등록 시 비워 둘 수 있다(D21, D53)"),
    ("상품설명", "product_description", "", "", "내용", "", "", "상세 화면의 상품 설명(DETAIL). 디자인 특징·부자재 등을 기재하며 입력하지 않아도 된다"),
    ("상품동영상URL", "product_video_url", "", "", "URL", "", "", "상품 동영상 파일의 주소. 상품마다 많아야 1개이며, 있으면 상세 화면에서 사진보다 먼저 보여 준다. 목록은 이미지순번 1번 위에 겹쳐 튼다(D317). 비어 있으면 동영상이 없음(D311)"),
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
    ("굽사용여성화여부", "is_heeled_women_shoes", "", "Y", "여부", "false", "", "굽 재료를 사용하는 여성화이면 true. true면 상품고시에 굽높이(HEEL_HEIGHT) 줄이 있어야 한다(고시 제2022-15호 구두/신발, D294)"),
    ("기능성여부", "is_functional_product", "", "Y", "여부", "false", "", "기능성(보온·방수 등)을 표시해 파는 상품이면 true. true면 상품고시에 기능성(FUNCTIONAL) 줄이 있어야 한다(D294)"),
    ("KC인증대상여부", "is_kc_certification_target", "", "Y", "여부", "false", "", "KC 인증·신고 대상이거나 개별법으로 면제된 품목이면 true. true면 상품고시에 인증(CERTIFICATION) 줄에 KC 마크와 식별부호, 또는 면제 사실을 적는다(고시 Ⅱ.6, D294)"),
], [("CHECK", "manufacture_year_month", "YYYYMM 형식의 6자리 숫자이며 월은 01~12"),
    ("CHECK", "sale_start_at", "판매 상태가 READY가 아니면 NOT NULL(D53)"),
    ("CHECK", "sale_end_at", "NULL이거나, sale_start_at이 NOT NULL이고 그보다 이후(D61, D67)"),
    ("CHECK", "product_code", "영문 대문자와 숫자만 허용(D67)"),
    ("CHECK", "필수 문자 컬럼", "product_code·product_name은 빈 문자열과 공백만 있는 값을 허용하지 않음. 제조사·수입자·세탁방법도 NULL이 아니면 동일(D67)"),
    ("규칙", "판매 예약", "sale_start_at을 등록하거나 ON_SALE로 변경할 때 상품정보고시·적용 가격·단품·대표 이미지가 모두 등록되어 있어야 함(애플리케이션에서 검증, D64)"),
    ("규칙", "구매 가능", "sale_status_code가 ON_SALE이고 sale_start_at <= 현재 시각이며 sale_end_at이 NULL이거나 현재 시각보다 이후일 때만 구매 가능. 미래 시작 일시로는 ON_SALE 등록 불가, READY로 예약(D65)"),
    ("규칙", "상세 화면", "END 상품은 목록에는 보이지 않지만 상세 화면은 열리고 '판매종료'로 표시하며 구매·장바구니 담기를 막는다. 예전 주문이나 공유된 주소로 들어온 손님에게 빈 화면을 보이지 않기 위해서다. READY는 상세도 열리지 않는다(D7, D271)"),
    ("규칙", "재판매", "END → ON_SALE은 관리자만 가능하며 sale_end_at이 NULL이거나 현재 이후여야 함(D62)"),
    ("규칙", "자동 전환", "sale_start_at 도래: READY → ON_SALE / sale_end_at 도래: ON_SALE·PAUSE → END. 전환 시 sale_status_history에 작업자 없이 기록(D61)"),
    ("CHECK", "max_purchase_quantity", "NULL이거나 1 이상"),
    ("CHECK", "상품정보고시", "판매 상태가 READY가 아니면 notice_type_code·manufacture_company_name·manufacture_country_code NOT NULL. washing_method_content는 ETC를 제외하고, manufacture_year_month는 CLOTHING일 때만 NOT NULL(D58, D68, D70)"),
    ("CHECK", "importer_name", "manufacture_country_code가 KR이 아니면 NOT NULL, KR이면 NULL. 제조국이 NULL이면 수입자도 NULL(D59, D67)"),
    ("규칙", "representative_display_group_id", "해당 상품이 display_product에 진열된 카테고리(CAT)만 허용(애플리케이션에서 검증, D55)"),
    ("규칙", "목록 정렬·검색", "인기순 = 주문일시가 최근 30일 안인 주문상품 수량 합, 취소(CANCELED)만 뺌. 검색 조건은 색상·사이즈(여러 개 고를 수 있음)·품절 제외. 색상과 사이즈를 함께 고르면 그 조합의 단품이 있어야 함(애플리케이션, D10, PRD-07, D264)"),
    ("규칙", "관리자 등록", "상품 등록·수정 화면과 API는 관리자 메뉴 PRODUCT 권한(admin_permission)이 있는 관리자만 쓴다(D264, D277)"),
    ("규칙", "코드 컬럼", "sale_status_code·season_code·notice_type_code·manufacture_country_code는 code 테이블 해당 그룹(SALE_STAT·SEASON·NOTICE_TYPE·COUNTRY)에 등록된 값만 허용(애플리케이션에서 검증)"),
    ("삭제", "product", "상품은 삭제하지 않고 판매종료로 변경한다(D33). 하위 데이터가 있으면 삭제 거부(RESTRICT)")],
  [("uk_product_code", "product_code", "상품 품번 중복 방지와 품번 검색(D37)"),
   ("idx_product_list", "sale_status_code, sale_start_at", "상품 목록에서 판매중 상품을 신상품순으로 조회(D10, D12)")])

table("product_variant", "단품", "단품", "핵심(대상).\n상품의 색상×사이즈 조합.\n실제로 팔리고 재고가 있는 단위이며 창고 개수·잡아 둔 개수·묶인 개수를 담는다(D30, D247, D252).\n팔 수 있는 개수 = 창고 − 잡아 둔 − 묶인. 0 이하면 품절로 보여 준다(품절 칸은 두지 않음, D256).\n한 상품에 같은 조합은 1줄(D32).\n단품 품번은 자동으로 만들고 바꾸지 않는다(D39).\n생김: 상품에 색상·사이즈를 고르면 조합마다 1줄.\n지움: 주문·장바구니·재고 이력 등이 가리키면 삭제 거부(D48)", [
    ("단품번호", "product_variant_id", "PK", "Y", "번호", "자동(AUTO_INCREMENT)", "", "단품(색상×사이즈 조합)을 식별하는 일련번호. 주문·장바구니·재고 이력이 이 번호를 참조한다(D32)"),
    ("상품번호", "product_id", "FK", "Y", "번호", "", "product.product_id", "이 단품이 속한 상품의 번호"),
    ("색상코드", "color_code", "", "Y", "코드", "", "code(COLR)", "단품의 색상. code 테이블 COLR 그룹의 값(D26)"),
    ("사이즈코드", "size_code", "", "Y", "코드", "", "code(SIZE)", "단품의 사이즈. code 테이블 SIZE 그룹의 값(D26)"),
    ("단품코드", "product_variant_code", "UK", "Y", "코드", "", "", "단품 품번. 상품코드+색상코드+사이즈코드로 자동 생성하며, 바코드에 사용하므로 생성 후 변경하지 않는다(D39)"),
    ("재고수량", "stock_quantity", "", "Y", "수량", "0", "", "창고에 실제로 있는 개수(검수 중 반품·불량 포함). 송장을 뽑을 때 빼고 송장을 취소하면 되돌린다(D247, D251). 재고 변동 이력의 창고 ± 합계와 같다(D30)"),
    ("잡아둔재고수량", "reserved_quantity", "", "Y", "수량", "0", "", "주문했지만 아직 송장을 뽑지 않은 개수와 받아 준 교환품 개수. 주문할 때 늘고, 송장을 뽑거나 출고 전에 취소하면 준다. 누가 잡았는지는 주문상품·반품상품에서 안다(D247, D255)"),
    ("묶인재고수량", "held_quantity", "", "Y", "수량", "0", "", "창고에 있지만 팔 수 없는 개수: 검수 중 반품, 불량. 재고 변동 이력의 묶인 ± 합계와 같다(D252, D253)"),
    ("재고알림기준수량", "stock_alert_quantity", "", "", "수량", "", "", "팔 수 있는 개수가 이 개수 이하가 되면 관리자에게 알린다. 비어 있으면 알리지 않는다(발송은 알림 영역, D249)"),
    ("단품판매중지여부", "is_variant_sale_stopped", "", "Y", "여부", "false", "", "이 단품(예: 블랙 M)만 더 팔지 않으면 true. 상품 화면에 '판매중지'로 보이고(품절과 다름) 고를 수 없다. 이미 받은 주문은 그대로 보낸다(D293)"),
], [("UK", "product_id, color_code, size_code", "한 상품 안에서 같은 색상·사이즈 조합은 하나만 허용(D32)"),
    ("CHECK", "stock_quantity, reserved_quantity, held_quantity, stock_alert_quantity", "239. 모두 >= 0, 묶인 개수 <= 창고 개수(D252)"),
    ("규칙", "stock_quantity, held_quantity", "stock_change_history의 창고 ± 합계·묶인 ± 합계와 일치하는지 정기 점검(D30, D253)"),
    ("규칙", "잡아 두기", "240. 주문할 때 팔 수 있는 개수(창고 − 잡아 둔 − 묶인)를 확인하고 잡아 둔 개수를 한 번에 늘림. 동시에 주문해도 팔 수 있는 개수가 0 미만이 되지 않음(애플리케이션, D84, D247)"),
    ("규칙", "모자랄 때", "241. 실사·불량으로 팔 수 있는 개수가 0 미만이 되어도 막지 않음. 모자란 만큼 가장 늦게 주문한 주문상품부터 골라 관리자와 고객에게 알리고, 고객이 기다리기(주문상품 상태 BACKORDERED, 잡아 둔 개수는 그대로, 재입고 때 먼저 보냄)나 취소(사유 OUT_OF_STOCK, 3영업일 안 환불)를 고름(애플리케이션, D254, D257, DLV-10)"),
    ("규칙", "단품 판매중지", "274. 판매중지 단품은 장바구니에 담거나 주문할 수 없음(이미 담긴 줄은 주문할 때 막힘, 주문 조건 8·32). 이미 받은 주문은 그대로 출고. 바꾼 사람·때는 수정사용자·수정일시로 앎. 상품 카드·상세의 상품 품절은 '팔 수 있는 개수가 1 이상이고 판매중지가 아닌 단품이 하나도 없음'으로 셈(남은 단품이 모두 판매중지면 품절로 보임). 상세의 옵션은 단품마다 품절·판매중지를 따로 보임(애플리케이션, D293, D295)"),
    ("삭제", "product_id", "참조하는 하위 데이터가 있으면 삭제 거부(RESTRICT)")],
  [("uk_product_variant_combo", "product_id, color_code, size_code", "고유 제약의 인덱스가 상품별 단품 조회도 처리"),
   ("uk_product_variant_code", "product_variant_code", "단품 품번 중복 방지와 바코드 조회(D39)")])

table("product_image", "상품이미지", "상품 이미지", "파생(상세).\n상품 사진의 주소와 보여 줄 순서.\n상품 1개에 여러 줄이며 1번이 대표 이미지다.\n색상이 있으면 그 색상을 고를 때 보이고, 없으면 모든 색상에 공통이다(D41).\n생김: 관리자가 사진을 올릴 때.\n지움: 상품을 지우면 함께(D48).\n다만 상품은 지우지 않는다(D33)", [
    ("상품번호", "product_id", "PK,FK", "Y", "번호", "", "product.product_id", "이미지가 속한 상품의 번호"),
    ("이미지순번", "image_sequence", "PK", "Y", "순번", "", "", "이미지 표시 순서. 1번이 목록·상세의 대표 이미지다"),
    ("이미지URL", "image_url", "", "Y", "URL", "", "", "이미지 파일이 저장된 주소(URL)"),
    ("색상코드", "color_code", "", "", "코드", "", "code(COLR)", "이 이미지가 보여 주는 색상. 고객이 해당 색상을 선택하면 표시되며, 비어 있으면 모든 색상에 공통으로 표시한다(D41)"),
], [("CHECK", "image_sequence", ">= 1"),
    ("규칙", "color_code", "해당 상품의 단품에 존재하는 색상만 허용(애플리케이션에서 검증)"),
    ("삭제", "product_id", "상품 삭제 시 함께 삭제(CASCADE, D48)")], [])

table("product_measurement", "상품실측", "실측 사이즈", "파생(상세).\n사이즈마다 부위별로 잰 길이(cm).\n상품 × 사이즈 × 부위마다 1줄(예: M의 총장).\n상세 화면의 실측표에 보여 준다.\n생김: 관리자가 실측을 등록할 때.\n지움: 상품을 지우면 함께(D48).\n다만 상품은 지우지 않는다(D33)", [
    ("상품번호", "product_id", "PK,FK", "Y", "번호", "", "product.product_id", "실측 정보가 속한 상품의 번호"),
    ("사이즈코드", "size_code", "PK", "Y", "코드", "", "code(SIZE)", "실측한 사이즈. code 테이블 SIZE 그룹의 값"),
    ("실측부위코드", "measurement_part_code", "PK", "Y", "코드", "", "code(MSR_PART)", "측정 부위(총장·어깨·가슴·화장 등). code 테이블 MSR_PART 그룹의 값(D40)"),
    ("실측길이", "measurement_length", "", "Y", "길이", "", "", "해당 사이즈·부위의 실측 길이. 단위 cm, 소수점 첫째 자리까지"),
], [("CHECK", "measurement_length", "> 0"), ("삭제", "product_id", "상품 삭제 시 함께 삭제(CASCADE, D48)")], [])

table("product_material", "상품소재", "소재 구성", "파생(상세).\n부위(겉감·안감·배색)마다 쓴 섬유와 비율(%).\n상품 × 부위 × 섬유마다 1줄이며 부위별 합계는 100이다(D28).\n생김: 관리자가 소재를 등록할 때.\n지움: 상품을 지우면 함께(D48).\n다만 상품은 지우지 않는다(D33)", [
    ("상품번호", "product_id", "PK,FK", "Y", "번호", "", "product.product_id", "소재 구성이 속한 상품의 번호"),
    ("소재부위코드", "material_part_code", "PK", "Y", "코드", "", "code(MATR_PART)", "소재 부위(겉감·안감·배색). code 테이블 MATR_PART 그룹의 값(D40)"),
    ("섬유코드", "fiber_code", "PK", "Y", "코드", "", "code(FIBR)", "섬유 종류(면·폴리에스터·울 등). code 테이블 FIBR 그룹의 값(D28)"),
    ("소재비율", "material_rate", "", "Y", "율", "", "", "해당 부위에서 이 섬유가 차지하는 혼용률(%). 부위별 합계는 100이어야 한다"),
], [("CHECK", "material_rate", "1 ~ 100"),
    ("규칙", "product_id, material_part_code", "부위별 혼용률 합계가 100이어야 함(애플리케이션에서 검증)"),
    ("삭제", "product_id", "상품 삭제 시 함께 삭제(CASCADE, D48)")], [])

table("product_price_history", "상품가격이력", "가격 이력", "파생(이력).\n상품의 정상가격, 할인 방법·값과 적용 기간.\n현재 시각이 기간에 드는 줄이 지금 가격이며, 앞으로의 가격을 미리 넣을 수 있다.\n같은 상품의 기간은 겹칠 수 없다.\n주문할 때 이 가격을 주문상품에 복사하므로 나중에 바뀌어도 주문은 그대로다(D88).\n생김: 가격을 등록하거나 바꿀 때 1줄.\n선분 이력(D29)", [
    ("상품번호", "product_id", "PK,FK", "Y", "번호", "", "product.product_id", "가격이 적용되는 상품의 번호"),
    ("가격시작일시", "price_start_at", "PK", "Y", "정밀일시", "", "", "이 가격의 적용 시작 일시. 같은 상품의 적용 기간은 서로 겹칠 수 없다(D29)"),
    ("가격종료일시", "price_end_at", "", "", "정밀일시", "", "", "이 가격의 적용 종료 일시(이 시각 전까지 적용). 비어 있으면 종료 없이 계속 적용한다"),
    ("정상가격", "normal_price", "", "Y", "금액", "", "", "할인 전 정상 판매가(원)(D20)"),
    ("할인방법코드", "discount_method_code", "", "Y", "코드", "'NONE'", "code(DC_MTHD)", "할인 방식. NONE 할인 없음, RATE 정률(%) 할인, PRICE 할인가 지정 중 하나(D4)"),
    ("할인율", "discount_rate", "", "", "율", "", "", "정률 할인율(%). 할인 방식이 RATE일 때만 1~99의 정수로 입력한다(D35, D47). 할인가는 정상가격×(100−할인율)/100을 10원 단위로 버려 계산한다(D4, D264)"),
    ("할인가격", "discount_price", "", "", "금액", "", "", "지정 할인가(원). 할인 방식이 PRICE일 때만 입력하며 정상가격보다 작아야 한다(D47)"),
    ("작업자번호", "worker_id", "FK", "", "번호", "", "admin.admin_id", "가격을 등록·변경한 관리자의 번호(관리자 영역)"),
], [("CHECK", "normal_price", "> 0"),
    ("CHECK", "discount_method_code·discount_rate·discount_price", "NONE: discount_rate·discount_price 모두 NULL / RATE: discount_rate 1~99, discount_price NULL / PRICE: discount_price < normal_price, discount_rate NULL"),
    ("CHECK", "price_end_at", "NULL이거나 price_start_at보다 이후"),
    ("규칙", "product_id, 기간", "같은 상품의 적용 기간은 겹칠 수 없음. MySQL에는 배제 제약이 없어 트리거나 애플리케이션에서 검증(D80)"),
    ("규칙", "지금 가격", "현재 적용 가격 = price_start_at <= 현재 시각 < price_end_at(종료 일시가 비어 있으면 계속 적용)"),
    ("규칙", "지금 가격이 없을 때", "판매중이어도 지금 가격 줄이 없으면 목록에서 숨기고, 상세는 가격 없이 구매 불가(애플리케이션, D264)"),
    ("규칙", "할인가 계산", "RATE는 정상가격×(100−할인율)/100을 10원 단위로 버림. PRICE는 지정 할인가 그대로(애플리케이션, D4, D264)"),
    ("삭제", "product_id", "참조하는 하위 데이터가 있으면 삭제 거부(RESTRICT)")], [])

table("sale_status_history", "판매상태이력", "판매 상태 기록", "파생(이력).\n상품의 판매 상태가 언제, 무엇에서 무엇으로, 누가 바꿨는지 바뀔 때마다 1줄.\n예약 시각이 되어 자동으로 바뀌면 작업자가 비어 있다(D61).\n처음 등록하면 이전 상태가 비어 있다.\n현재 상태는 상품에 있다.\n생김: 상품을 등록하거나 상태가 바뀔 때.\n점 이력(D31)", [
    ("상품번호", "product_id", "PK,FK", "Y", "번호", "", "product.product_id", "판매 상태가 변경된 상품의 번호"),
    ("판매상태변경일시", "sale_status_changed_at", "PK", "Y", "정밀일시", "now(6)", "", "판매 상태가 변경된 일시"),
    ("이전판매상태코드", "previous_sale_status_code", "", "", "코드", "", "code(SALE_STAT)", "변경 전 판매 상태. 상품을 처음 등록한 경우 비어 있다"),
    ("이후판매상태코드", "changed_sale_status_code", "", "Y", "코드", "", "code(SALE_STAT)", "변경 후 판매 상태"),
    ("작업자번호", "worker_id", "FK", "", "번호", "", "admin.admin_id", "판매 상태를 변경한 관리자의 번호. 판매 개시 일시 도래로 시스템이 자동 전환한 경우 비어 있다"),
], [("CHECK", "changed_sale_status_code", "previous_sale_status_code와 달라야 함(D132)"),
    ("삭제", "product_id", "참조하는 하위 데이터가 있으면 삭제 거부(RESTRICT)")], [])

table("stock_change_history", "재고변동이력", "재고 변동 기록", "파생(이력).\n단품의 창고 개수나 묶인 개수가 바뀔 때마다 1줄: 입고·출고·송장 취소·반품 도착·검수 합격·불합격 반송·불량·폐기·실사(D248, D253).\n잡아 두고 푸는 것은 남기지 않는다(주문상품 기록으로 앎).\n창고 ± 합은 재고수량, 묶인 ± 합은 묶인재고수량과 같아야 한다(D30).\n주문 때문에 바뀌면 주문번호를, 관리자가 바꾸면 작업자를 남긴다(D98).\n생김: 재고가 바뀔 때마다.\n점 이력(D14)", [
    ("재고변동번호", "stock_change_id", "PK", "Y", "번호", "자동(AUTO_INCREMENT)", "", "재고 변동 이력을 식별하는 일련번호"),
    ("단품번호", "product_variant_id", "FK", "Y", "번호", "", "product_variant.product_variant_id", "재고가 변동된 단품의 번호"),
    ("재고변동수량", "stock_change_quantity", "", "Y", "수량", "0", "", "창고 개수의 변동. 증가는 +, 감소는 −, 창고 개수가 그대로면 0(검수 합격·불량 발견)"),
    ("묶인재고변동수량", "held_change_quantity", "", "Y", "수량", "0", "", "묶인 개수의 변동. 반품 도착·불량 발견은 +, 검수 합격·불합격 반송·폐기는 −(D253)"),
    ("재고변동사유코드", "stock_change_reason_code", "", "Y", "코드", "", "code(STCK_CHG_RSN)", "변동 사유. IN 입고, OUT 출고, OUT_CNCL 송장취소, DLV_BACK 반송도착, RTN 반품도착, RTN_OK 검수합격, RTN_BACK 불합격반송, DFCT 불량, DISP 폐기, ADJ 실사조정 중 하나(D14, D248, D253, D298)"),
    ("재고변동일시", "stock_changed_at", "", "Y", "일시", "now()", "", "재고가 변동된 일시"),
    ("주문번호", "order_id", "FK", "", "번호", "", "orders.order_id", "재고 변동과 관련된 주문의 번호(출고·송장취소·반송도착·반품). 입고·불량·폐기·실사처럼 주문과 관련 없으면 비어 있다(D98)"),
    ("작업자번호", "worker_id", "FK", "", "번호", "", "admin.admin_id", "재고를 변동 처리한 관리자의 번호. 시스템이 처리했으면 비어 있다"),
], [("CHECK", "stock_change_quantity, held_change_quantity", "242. 둘 다 0인 줄 금지. 사유마다 부호가 맞음: IN·OUT_CNCL·DLV_BACK 창고 +·묶인 0, OUT 창고 −·묶인 0, RTN 창고 +·묶인 +(같은 수), RTN_OK·DFCT 창고 0, RTN_BACK·DISP 창고 −·묶인 −(같은 수), ADJ는 자유(D253)"), ("삭제", "product_variant_id", "참조하는 하위 데이터가 있으면 삭제 거부(RESTRICT)")],
  [("idx_stock_change_variant", "product_variant_id, stock_changed_at", "단품별 재고 변동 이력을 일시순으로 조회"),
   ("idx_stock_change_order", "order_id", "주문 번호로 관련 재고 변동 이력 조회")])

table("display_group", "진열묶음", "진열 묶음", "핵심(유형·분류).\n상품을 모아 보여 주는 묶음.\n카테고리와 기획전 2가지다.\n카테고리는 3단계까지(예: MEN 아래 OUTER 아래 JACKET)이고 기간이 없다(D34, D258).\n기획전은 노출 시작·종료 일시를 둘 수 있다.\n생김: 관리자가 만들 때.\n지움: 하위 묶음이나 진열한 상품이 있으면 삭제 거부(D27, D48)", [
    ("진열묶음번호", "display_group_id", "PK", "Y", "번호", "자동(AUTO_INCREMENT)", "", "진열 묶음(카테고리·기획전)을 식별하는 일련번호"),
    ("진열묶음명", "display_group_name", "", "Y", "명", "", "", "메뉴·페이지에 표시되는 진열 묶음 이름(예: OUTER, JACKET, WINTER DROP)"),
    ("진열유형코드", "display_type_code", "", "Y", "코드", "", "code(DISP_TP)", "진열 묶음 유형. CAT 카테고리, EXH 기획전 중 하나(D27)"),
    ("상위진열묶음번호", "parent_display_group_id", "FK", "", "번호", "", "display_group.display_group_id", "상위 진열 묶음 번호(예: JACKET의 상위는 OUTER). 최상위면 비어 있으며 3단계까지만 허용한다(D34, D258)"),
    ("진열시작일시", "display_start_at", "", "", "일시", "", "", "기획전 노출 시작 일시. 카테고리는 비워 둔다"),
    ("진열종료일시", "display_end_at", "", "", "일시", "", "", "기획전 노출 종료 일시. 카테고리는 비워 둔다"),
    ("정렬순번", "sort_sequence", "", "Y", "순번", "0", "", "메뉴에서 진열 묶음이 표시되는 순서"),
], [("CHECK", "display_end_at", "NULL이거나 display_start_at보다 이후"),
    ("CHECK", "display_type_code·기간", "카테고리(CAT)는 노출 기간을 NULL로 둠"),
    ("규칙", "parent_display_group_id", "3단계까지만 허용(애플리케이션에서 검증, D34, D258)"),
    ("규칙", "하위 상품 보이기", "카테고리 목록에는 그 아래 카테고리(예: OUTER 아래 JACKET·COAT)에 진열된 상품도 함께 보임. 같은 상품은 한 번만(애플리케이션, D264)"),
    ("삭제", "parent_display_group_id", "하위 진열 묶음이 있으면 상위 삭제 거부(RESTRICT)")],
  [("idx_display_group_parent", "parent_display_group_id", "상위 진열 묶음의 하위 목록 조회")])

table("display_product", "진열상품", "진열 상품", "파생(교차).\n어느 묶음에 어느 상품을 몇 번째로 진열했는지.\n묶음 × 상품마다 1줄이며 한 상품을 여러 묶음에 진열할 수 있다(D8).\n순서는 관리자가 정하고 기본 정렬로 쓴다(D11).\n생김: 관리자가 상품을 진열할 때.\n지움: 진열에서 뺄 때", [
    ("진열묶음번호", "display_group_id", "PK,FK", "Y", "번호", "", "display_group.display_group_id", "상품이 진열된 진열 묶음의 번호"),
    ("상품번호", "product_id", "PK,FK", "Y", "번호", "", "product.product_id", "진열된 상품의 번호. 한 상품을 여러 진열 묶음에 진열할 수 있다(D8)"),
    ("진열순번", "display_sequence", "", "Y", "순번", "", "", "진열 묶음 안에서 상품이 표시되는 순서. 관리자가 지정하며 기본 정렬로 사용한다(D11). 기본 정렬에서 동영상이 있는 상품은 화면에서만 동영상이 없는 상품 사이에 섞어 보인다(D317)"),
], [("삭제", "display_group_id, product_id", "진열 묶음·상품 삭제 시 진열 상품이 있으면 거부(RESTRICT)")],
  [("idx_display_product_product", "product_id", "상품이 진열된 진열 묶음 목록 조회")])

table("product_link", "상품연결", "상품 연결", "파생(교차).\n상품 상세에 함께 보일 다른 상품(함께 스타일링한 상품).\n상품 × 이어진 상품 × 연결 종류마다 1줄이며 연결은 한 방향이다(양쪽에서 보이려면 2줄, D259).\n순서는 관리자가 정한다.\n이어진 상품이 판매준비중·판매종료면 화면에 보이지 않고 품절이면 Sold Out으로 보인다.\n생김: 관리자가 연결할 때.\n지움: 연결을 뺄 때", [
    ("상품번호", "product_id", "PK,FK", "Y", "번호", "", "product.product_id", "상세 화면을 보고 있는 상품의 번호"),
    ("연결상품번호", "linked_product_id", "PK,FK", "Y", "번호", "", "product.product_id", "그 상품의 상세 화면에 함께 보일 상품의 번호. 자기 자신은 안 됨"),
    ("상품연결종류코드", "product_link_type_code", "PK", "Y", "코드", "", "code(PRODUCT_LINK_TYPE)", "연결 종류. STYLING 함께 스타일링 하나(시리즈는 기획전으로 담음, D259)"),
    ("연결순번", "link_sequence", "", "Y", "순번", "", "", "같은 상품·같은 종류 안에서 화면에 보이는 순서. 관리자가 지정한다"),
], [("CHECK", "product_id, linked_product_id", "246. product_id <> linked_product_id(자기 자신과 연결 금지, D259)"),
    ("규칙", "product_link_type_code", "code 테이블 PRODUCT_LINK_TYPE 그룹에 등록된 값만 허용(애플리케이션에서 검증)"),
    ("규칙", "화면 표시", "247. 이어진 상품이 READY·END면 보이지 않고, 팔 수 있는 개수가 모두 0이면 Sold Out으로 보임(애플리케이션, D259)"),
    ("삭제", "product_id, linked_product_id", "상품 삭제 시 연결이 있으면 거부(RESTRICT, D48). 상품은 삭제하지 않음(D69)")],
  [("idx_product_link_linked", "linked_product_id", "이 상품을 연결한 상품 찾기(FK)")])

table("product_notice", "상품고시", "상품 고시", "파생(상세).\n상품정보고시 중 품목(의류·신발·가방 등)마다 다른 항목의 내용.\n상품 × 항목마다 1줄(예: 굽높이 5cm).\n모든 품목에 있는 항목은 상품에, 품질보증·A/S는 공통고시에 둔다.\n생김: 관리자가 고시를 등록할 때.\n판매를 시작하기 전에 검사한다(D64).\n지움: 상품을 지우면 함께(D48).\n다만 상품은 지우지 않는다(D69)", [
    ("상품번호", "product_id", "PK,FK", "Y", "번호", "", "product.product_id", "고시 내용이 속한 상품의 번호"),
    ("고시항목코드", "notice_item_code", "PK", "Y", "코드", "", "code(NOTICE_ITEM)", "고시 항목. KIND 종류, MATERIAL 소재, HEEL_HEIGHT 굽높이, COMPOSITION 제품구성, FUNCTIONAL 기능성 성적서·허가서, CERTIFICATION 인증·허가(KC 등)"),
    ("고시내용", "notice_content", "", "Y", "내용", "", "", "항목의 내용(예: KIND 볼캡, HEEL_HEIGHT 5cm). 인증은 식별부호까지 글자로 기재한다"),
], [("CHECK", "notice_content", "빈 문자열과 공백만 있는 값을 허용하지 않음(D67)"),
    ("규칙", "필수 항목", "SHOES: MATERIAL / BAG·FASHION_ACC: KIND, MATERIAL / BEDDING: COMPOSITION. 275. 상품의 굽사용여성화여부·기능성여부·KC인증대상여부가 true면 HEEL_HEIGHT·FUNCTIONAL·CERTIFICATION 줄이 꼭 있고, false면 그 줄을 두지 않음. 제공할 수 없는 항목은 구체적 사유를 적음(고시 Ⅱ.3). 판매 예약·판매중 변경 때 검증(애플리케이션, D64·D69, D294)"),
    ("규칙", "다른 테이블의 항목", "의류·침구의 소재는 product_material, 색상·치수는 product_variant·product_measurement, 품질보증기준·A/S는 common_notice에서 표시하며 여기에 중복 등록하지 않음"),
    ("규칙", "notice_item_code", "code 테이블 NOTICE_ITEM 그룹에 등록된 값만 허용(애플리케이션에서 검증)"),
    ("삭제", "product_id", "상품 삭제 시 함께 삭제(CASCADE, D48)")], [])

table("common_notice", "공통고시", "공통 고시 정보", "핵심(업무규칙).\n모든 상품에 똑같이 보여 주는 상품정보고시 항목.\n품질보증기준과 A/S 책임자·전화번호를 담는다.\n쇼핑몰에 1줄만 있고 번호는 항상 1이다.\n내용이 바뀌면 이 줄을 고친다(D38)", [
    ("공통고시번호", "common_notice_id", "PK", "Y", "번호", "1", "", "공통 고시 정보 번호. 한 행만 존재하므로 항상 1이다(D38)"),
    ("품질보증기준내용", "quality_warranty_standard_content", "", "Y", "내용", "", "", "상품정보고시 항목인 품질보증기준. 모든 상품에 공통으로 표시한다(D38)"),
    ("AS담당자명", "as_manager_name", "", "Y", "명", "", "", "상품정보고시 항목인 A/S 책임자(담당 부서 또는 담당자명)"),
    ("AS전화번호", "as_phone_number", "", "Y", "전화번호", "", "", "상품정보고시 항목인 A/S 책임자 전화번호"),
], [("CHECK", "common_notice_id", "항상 1(한 행만 허용)")], [])

if __name__ == "__main__":
    build(T, "상품_전시_테이블")
