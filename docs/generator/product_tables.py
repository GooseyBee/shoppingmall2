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
SYS = [("등록일시", "created_at", "", "Y", "일시", "now()", "", "처음 넣은 일시(D44)"),
       ("등록사용자번호", "created_by", "", "", "번호", "", "관리자 영역", "넣은 관리자. 시스템·손님이면 비어 있음(D44)"),
       ("수정일시", "updated_at", "", "Y", "일시", "now()", "", "마지막으로 고친 일시(D44)"),
       ("수정사용자번호", "updated_by", "", "", "번호", "", "관리자 영역", "고친 관리자(D44)")]

T = []
def table(name, kor, ent, desc, cols, checks, idx):
    T.append(dict(name=name, kor=kor, ent=ent, desc=desc, cols=cols + SYS, checks=checks, idx=idx))

table("product", "상품", "상품", "옷 한 모델. 색상·사이즈가 달라도 하나(D3). 지우지 않고 판매종료로만(D33)", [
    ("상품번호", "product_id", "PK", "Y", "번호", "자동(identity)", "", "상품을 구별하는 번호(D50)"),
    ("상품코드", "product_code", "UK", "Y", "코드", "", "", "관리자가 넣는 품번. 겹치지 않음(D37)"),
    ("상품명", "product_name", "", "Y", "명", "", "", "한글 상품명"),
    ("상품영문명", "product_english_name", "", "Y", "명", "", "", "영문 상품명"),
    ("상품설명", "product_description", "", "", "내용", "", "", "DETAIL 글"),
    ("판매상태코드", "sale_status_code", "", "Y", "코드", "'READY'", "code(SALE_STAT)", "준비중·판매중·일시중지·판매종료(D7)"),
    ("판매시작일시", "sale_start_at", "", "", "일시", "", "", "오픈 일시. 되면 자동 판매중, 신상품 정렬 기준(D12)"),
    ("제조회사명", "manufacture_company_name", "", "Y", "명", "", "", "상품정보고시(D9)"),
    ("제조국가명", "manufacture_country_name", "", "Y", "명", "", "", "상품정보고시(D9)"),
    ("제조연월", "manufacture_year_month", "", "Y", "연월", "", "", "YYYYMM, 상품에 하나(D36)"),
    ("세탁방법내용", "washing_method_content", "", "Y", "내용", "", "", "상품정보고시(D9)"),
], [("CHECK", "manufacture_year_month", "6자리 숫자, 월 01~12"),
    ("규칙", "sale_status_code", "값은 code 테이블 SALE_STAT 그룹 안에서(앱에서 검사)"),
    ("삭제", "product", "지우지 않음(D33). 자식이 있으면 RESTRICT")],
  [("idx_product_list", "sale_status_code, sale_start_at", "목록: 판매중 상품을 신상품순으로(D10, D12)")])

table("product_variant", "단품", "단품", "상품의 색상×사이즈 조합. 팔리고 재고가 있는 단위", [
    ("단품번호", "product_variant_id", "PK", "Y", "번호", "자동(identity)", "", "단품을 구별하는 번호(D32)"),
    ("상품번호", "product_id", "FK", "Y", "번호", "", "product.product_id", "어느 상품의 단품인지"),
    ("색상코드", "color_code", "", "Y", "코드", "", "code(COLR)", "색상(D26)"),
    ("사이즈코드", "size_code", "", "Y", "코드", "", "code(SIZE)", "사이즈(D26)"),
    ("단품코드", "product_variant_code", "UK", "Y", "코드", "", "", "상품코드+색상코드+사이즈코드 자동, 이후 안 바뀜(D39)"),
    ("재고수량", "stock_quantity", "", "Y", "수량", "0", "", "남은 개수. 0이면 품절·선택 불가(D6, D30)"),
], [("UK", "product_id, color_code, size_code", "같은 조합은 하나(D32)"),
    ("CHECK", "stock_quantity", ">= 0"),
    ("규칙", "stock_quantity", "stock_change_history 합계와 맞는지 정기 점검(D30)"),
    ("삭제", "product_id", "RESTRICT")],
  [("uk_product_variant_combo", "product_id, color_code, size_code", "UK가 상품별 단품 찾기도 맡음")])

table("product_image", "상품이미지", "상품 이미지", "상품 사진과 순서. 색상이 있으면 그 색상 사진(D41)", [
    ("상품번호", "product_id", "PK,FK", "Y", "번호", "", "product.product_id", ""),
    ("이미지순번", "image_sequence", "PK", "Y", "순번", "", "", "1 = 대표 이미지"),
    ("이미지URL", "image_url", "", "Y", "URL", "", "", "사진 주소"),
    ("색상코드", "color_code", "", "", "코드", "", "code(COLR)", "비면 모든 색상 공통 사진(D41)"),
], [("CHECK", "image_sequence", ">= 1"),
    ("규칙", "color_code", "그 상품의 단품에 있는 색상만(앱에서 검사)"),
    ("삭제", "product_id", "CASCADE(상품과 같이, D48)")], [])

table("product_measurement", "상품실측", "실측 사이즈", "사이즈마다 부위별 실측 cm", [
    ("상품번호", "product_id", "PK,FK", "Y", "번호", "", "product.product_id", ""),
    ("사이즈코드", "size_code", "PK", "Y", "코드", "", "code(SIZE)", ""),
    ("실측부위코드", "measurement_part_code", "PK", "Y", "코드", "", "code(MSR_PART)", "총장·어깨·가슴…(D40)"),
    ("실측길이", "measurement_length", "", "Y", "길이", "", "", "cm, 소수 1자리"),
], [("CHECK", "measurement_length", "> 0"), ("삭제", "product_id", "CASCADE(D48)")], [])

table("product_material", "상품소재", "소재 구성", "부위별 섬유와 비율(D28)", [
    ("상품번호", "product_id", "PK,FK", "Y", "번호", "", "product.product_id", ""),
    ("소재부위코드", "material_part_code", "PK", "Y", "코드", "", "code(MATR_PART)", "겉감·안감·배색(D40)"),
    ("섬유코드", "fiber_code", "PK", "Y", "코드", "", "code(FIBR)", "면·폴리에스터…"),
    ("소재비율", "material_rate", "", "Y", "율", "", "", "%"),
], [("CHECK", "material_rate", "1 ~ 100"),
    ("규칙", "product_id, material_part_code", "부위마다 합계 100(앱에서 검사)"),
    ("삭제", "product_id", "CASCADE(D48)")], [])

table("product_price_history", "상품가격이력", "가격 이력", "정상가격·할인과 적용 기간(선분 이력, D29)", [
    ("상품번호", "product_id", "PK,FK", "Y", "번호", "", "product.product_id", ""),
    ("가격시작일시", "price_start_at", "PK", "Y", "일시", "", "", "이때부터 적용"),
    ("가격종료일시", "price_end_at", "", "", "일시", "", "", "이때 전까지. 비면 계속"),
    ("정상가격", "normal_price", "", "Y", "금액", "", "", "정가(D20)"),
    ("할인방법코드", "discount_method_code", "", "Y", "코드", "'NONE'", "code(DC_MTHD)", "없음·%·할인가(D4)"),
    ("할인율", "discount_rate", "", "", "율", "", "", "% 할인일 때 1~99(D35, D47)"),
    ("할인가격", "discount_price", "", "", "금액", "", "", "할인가일 때(D47). % 할인가는 원 단위 잘라 계산(D4)"),
    ("작업자번호", "worker_id", "", "", "번호", "", "관리자 영역", "가격을 바꾼 관리자"),
], [("CHECK", "normal_price", "> 0"),
    ("CHECK", "discount_method_code·discount_rate·discount_price", "NONE이면 둘 다 비움 / RATE면 discount_rate 1~99, discount_price 비움 / PRICE면 discount_price < normal_price, discount_rate 비움"),
    ("CHECK", "price_end_at", "비었거나 > price_start_at"),
    ("EXCLUDE", "product_id, 기간", "같은 상품의 기간이 겹치지 않음(PostgreSQL btree_gist 배제 제약)"),
    ("규칙", "지금 가격", "price_start_at <= 지금 < price_end_at(비면 계속)"),
    ("삭제", "product_id", "RESTRICT")], [])

table("sale_status_history", "판매상태이력", "판매 상태 기록", "판매 상태가 바뀐 일시와 작업자(점 이력, D31)", [
    ("상품번호", "product_id", "PK,FK", "Y", "번호", "", "product.product_id", ""),
    ("판매상태변경일시", "sale_status_changed_at", "PK", "Y", "일시", "now()", "", ""),
    ("이전판매상태코드", "before_sale_status_code", "", "", "코드", "", "code(SALE_STAT)", "처음 등록이면 비어 있음"),
    ("이후판매상태코드", "after_sale_status_code", "", "Y", "코드", "", "code(SALE_STAT)", ""),
    ("작업자번호", "worker_id", "", "", "번호", "", "관리자 영역", "오픈 일시 자동 전환이면 비어 있음"),
], [("삭제", "product_id", "RESTRICT")], [])

table("stock_change_history", "재고변동이력", "재고 변동 기록", "단품 재고가 늘고 준 내역과 사유(D14)", [
    ("재고변동번호", "stock_change_id", "PK", "Y", "번호", "자동(identity)", "", ""),
    ("단품번호", "product_variant_id", "FK", "Y", "번호", "", "product_variant.product_variant_id", ""),
    ("재고변동수량", "stock_change_quantity", "", "Y", "수량", "", "", "늘면 +, 줄면 -"),
    ("재고변동사유코드", "stock_change_reason_code", "", "Y", "코드", "", "code(STCK_CHG_RSN)", "입고·판매·취소·반품·불량·실사조정"),
    ("재고변동일시", "stock_changed_at", "", "Y", "일시", "now()", "", ""),
    ("주문번호", "order_id", "", "", "번호", "", "주문 영역", "판매·취소·반품이면 관련 주문"),
    ("작업자번호", "worker_id", "", "", "번호", "", "관리자 영역", "판매면 손님이라 비어 있음"),
], [("CHECK", "stock_change_quantity", "<> 0"), ("삭제", "product_variant_id", "RESTRICT")],
  [("idx_stock_change_variant", "product_variant_id, stock_changed_at", "단품별 변동 내역 보기"),
   ("idx_stock_change_order", "order_id", "주문으로 재고 기록 찾기")])

table("display_group", "진열묶음", "진열 묶음", "카테고리(2단)와 기획전(D27)", [
    ("진열묶음번호", "display_group_id", "PK", "Y", "번호", "자동(identity)", "", ""),
    ("진열묶음명", "display_group_name", "", "Y", "명", "", "", "OUTER, JACKET, WINTER DROP…"),
    ("진열유형코드", "display_type_code", "", "Y", "코드", "", "code(DISP_TP)", "카테고리·기획전"),
    ("상위진열묶음번호", "parent_display_group_id", "FK", "", "번호", "", "display_group.display_group_id", "맨 위면 비어 있음(D34)"),
    ("진열시작일시", "display_start_at", "", "", "일시", "", "", "기획전만"),
    ("진열종료일시", "display_end_at", "", "", "일시", "", "", "기획전만"),
    ("정렬순번", "sort_sequence", "", "Y", "순번", "0", "", "메뉴에 보이는 순서"),
], [("CHECK", "display_end_at", "비었거나 > display_start_at"),
    ("CHECK", "display_type_code·기간", "카테고리(CAT)면 기간 비움"),
    ("규칙", "parent_display_group_id", "2단까지(앱에서 검사, D34)"),
    ("삭제", "parent_display_group_id", "RESTRICT")],
  [("idx_display_group_parent", "parent_display_group_id", "하위 카테고리 찾기")])

table("display_product", "진열상품", "진열 상품", "진열 묶음에 넣은 상품과 순서(D8, D11)", [
    ("진열묶음번호", "display_group_id", "PK,FK", "Y", "번호", "", "display_group.display_group_id", ""),
    ("상품번호", "product_id", "PK,FK", "Y", "번호", "", "product.product_id", "한 상품이 여러 묶음에(D8)"),
    ("진열순번", "display_sequence", "", "Y", "순번", "", "", "관리자가 정한 순서(D11)"),
], [("삭제", "display_group_id, product_id", "RESTRICT")],
  [("idx_display_product_product", "product_id", "상품이 들어간 묶음 찾기")])

table("common_notice", "공통고시", "공통 고시 정보", "모든 상품에 같은 상품정보고시 항목. 한 줄만(D38)", [
    ("공통고시번호", "common_notice_id", "PK", "Y", "번호", "1", "", "늘 1"),
    ("품질보증기준내용", "quality_warranty_standard_content", "", "Y", "내용", "", "", ""),
    ("AS담당자명", "as_manager_name", "", "Y", "명", "", "", ""),
    ("AS전화번호", "as_phone_number", "", "Y", "전화번호", "", "", ""),
], [("CHECK", "common_notice_id", "= 1 (한 줄만)")], [])

table("code_group", "코드그룹", "코드 사전", "코드 묶음(D45)", [
    ("코드그룹코드", "code_group_code", "PK", "Y", "코드", "", "", "SALE_STAT, COLR…"),
    ("코드그룹명", "code_group_name", "", "Y", "명", "", "", "판매상태, 색상…"),
    ("사용여부", "is_used", "", "Y", "여부", "true", "", ""),
], [], [])

table("code", "코드", "코드 사전", "코드 값(D45)", [
    ("코드그룹코드", "code_group_code", "PK,FK", "Y", "코드", "", "code_group.code_group_code", ""),
    ("코드", "code", "PK", "Y", "코드", "", "", "ON_SALE, BK, M…"),
    ("코드명", "code_name", "", "Y", "명", "", "", "판매중, 블랙…"),
    ("정렬순번", "sort_sequence", "", "Y", "순번", "0", "", "보이는 순서(S<M<L)"),
    ("사용여부", "is_used", "", "Y", "여부", "true", "", "안 쓰는 코드는 false(지우지 않음)"),
], [("UK", "code_group_code, code_name", "그룹 안에서 이름 겹치지 않음"),
    ("삭제", "code_group_code", "RESTRICT")], [])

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
    row(ws, r, {2: f"pk_{t['name']}", 3: ", ".join(c[1] for c in t["cols"] if "PK" in c[2]), 6: "기본키(자동 인덱스)"}); r += 1
    for nm, cl, why in t["idx"]: row(ws, r, {2: nm, 3: cl, 6: why}); r += 1
    for c, w in enumerate(W, 1): ws.column_dimensions[chr(64 + c)].width = w
    ws.freeze_panes = "C2"

wb.save(XLSX)
# ---------- Numbers ----------
if os.path.exists(NUMBERS):
    os.rename(NUMBERS, NUMBERS + ".bak")
scr = f'''tell application "Numbers"
  activate
  delay 1
  set d to open POSIX file "{XLSX}"
  delay 2
  repeat with s in sheets of d
    set header row count of table 1 of s to 1
    set header column count of table 1 of s to 0
  end repeat
  save d in POSIX file "{NUMBERS}"
  close d saving no
end tell'''
res = subprocess.run(["osascript", "-e", scr], capture_output=True, text=True)
if res.returncode != 0:
    if os.path.exists(NUMBERS + ".bak") and not os.path.exists(NUMBERS):
        os.rename(NUMBERS + ".bak", NUMBERS)  # 실패하면 예전 파일을 되돌림
    sys.exit("Numbers 변환 실패: " + res.stderr)
if os.path.exists(NUMBERS + ".bak"):
    import shutil; shutil.rmtree(NUMBERS + ".bak") if os.path.isdir(NUMBERS + ".bak") else os.remove(NUMBERS + ".bak")
print("ok", len(T), "tables,", sum(len(t["cols"]) for t in T), "columns →", NUMBERS)
