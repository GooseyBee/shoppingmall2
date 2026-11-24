"""7. 물리 모델링 — 상품·전시 테이블을 xlsx로 만들고 Numbers로 바꿈.
실행: python3 docs/generator/product_tables.py  → docs/상품_전시_테이블.numbers
근거: docs/설계_기록.md (D1~D50)
"""
import os, subprocess, sys
from openpyxl import Workbook
from openpyxl.styles import Font, PatternFill, Alignment, Border, Side

HERE = os.path.dirname(os.path.abspath(__file__))
DOCS = os.path.dirname(HERE)
XLSX = os.path.join(os.environ.get("TMPDIR", "/tmp"), "상품_전시_테이블.xlsx")
NUMBERS = os.path.join(DOCS, "상품_전시_테이블.numbers")

# 표준도메인(D46 PostgreSQL)
DOM = {"번호": "bigint", "코드": "varchar(30)", "명": "varchar(100)", "내용": "text", "여부": "char(1)",
       "일시": "timestamp", "연월": "char(6)", "수량": "integer", "금액": "integer", "율": "smallint",
       "길이": "numeric(5,1)", "순번": "smallint", "전화번호": "varchar(20)", "URL": "varchar(500)"}

# 컬럼: (논리, 물리, 키, 필수, 도메인, 기본값, 참조, 설명)  키: PK/FK/UK 조합
SYS = [("등록일시", "reg_dtm", "", "Y", "일시", "now()", "", "처음 넣은 일시(D44)"),
       ("등록사용자번호", "reg_usr_no", "", "", "번호", "", "관리자 영역", "넣은 관리자. 시스템·손님이면 비어 있음(D44)"),
       ("수정일시", "upd_dtm", "", "Y", "일시", "now()", "", "마지막으로 고친 일시(D44)"),
       ("수정사용자번호", "upd_usr_no", "", "", "번호", "", "관리자 영역", "고친 관리자(D44)")]

T = []
def table(name, kor, ent, desc, cols, checks, idx):
    T.append(dict(name=name, kor=kor, ent=ent, desc=desc, cols=cols + SYS, checks=checks, idx=idx))

table("prd", "상품", "상품", "옷 한 모델. 색상·사이즈가 달라도 하나(D3). 지우지 않고 판매종료로만(D33)", [
    ("상품번호", "prd_no", "PK", "Y", "번호", "자동(identity)", "", "상품을 구별하는 번호(D50)"),
    ("상품코드", "prd_cd", "UK", "Y", "코드", "", "", "관리자가 넣는 품번. 겹치지 않음(D37)"),
    ("상품명", "prd_nm", "", "Y", "명", "", "", "한글 상품명"),
    ("상품영문명", "prd_eng_nm", "", "Y", "명", "", "", "영문 상품명"),
    ("상품설명", "prd_desc", "", "", "내용", "", "", "DETAIL 글"),
    ("판매상태코드", "sale_stat_cd", "", "Y", "코드", "'READY'", "cd(SALE_STAT)", "준비중·판매중·일시중지·판매종료(D7)"),
    ("판매시작일시", "sale_strt_dtm", "", "", "일시", "", "", "오픈 일시. 되면 자동 판매중, 신상품 정렬 기준(D12)"),
    ("제조회사명", "mfg_co_nm", "", "Y", "명", "", "", "상품정보고시(D9)"),
    ("제조국가명", "mfg_natn_nm", "", "Y", "명", "", "", "상품정보고시(D9)"),
    ("제조연월", "mfg_ym", "", "Y", "연월", "", "", "YYYYMM, 상품에 하나(D36)"),
    ("세탁방법내용", "wash_mthd_cn", "", "Y", "내용", "", "", "상품정보고시(D9)"),
], [("CHECK", "mfg_ym", "6자리 숫자, 월 01~12"),
    ("규칙", "sale_stat_cd", "값은 cd 테이블 SALE_STAT 그룹 안에서(앱에서 검사)"),
    ("삭제", "prd", "지우지 않음(D33). 자식이 있으면 RESTRICT")],
  [("idx_prd_list", "sale_stat_cd, sale_strt_dtm", "목록: 판매중 상품을 신상품순으로(D10, D12)")])

table("item", "단품", "단품", "상품의 색상×사이즈 조합. 팔리고 재고가 있는 단위", [
    ("단품번호", "item_no", "PK", "Y", "번호", "자동(identity)", "", "단품을 구별하는 번호(D32)"),
    ("상품번호", "prd_no", "FK", "Y", "번호", "", "prd.prd_no", "어느 상품의 단품인지"),
    ("색상코드", "colr_cd", "", "Y", "코드", "", "cd(COLR)", "색상(D26)"),
    ("사이즈코드", "size_cd", "", "Y", "코드", "", "cd(SIZE)", "사이즈(D26)"),
    ("단품코드", "item_cd", "UK", "Y", "코드", "", "", "상품코드+색상코드+사이즈코드 자동, 이후 안 바뀜(D39)"),
    ("재고수량", "stck_qty", "", "Y", "수량", "0", "", "남은 개수. 0이면 품절·선택 불가(D6, D30)"),
], [("UK", "prd_no, colr_cd, size_cd", "같은 조합은 하나(D32)"),
    ("CHECK", "stck_qty", ">= 0"),
    ("규칙", "stck_qty", "stck_chg_hist 합계와 맞는지 정기 점검(D30)"),
    ("삭제", "prd_no", "RESTRICT")],
  [("uk_item_combo", "prd_no, colr_cd, size_cd", "UK가 상품별 단품 찾기도 맡음")])

table("prd_img", "상품이미지", "상품 이미지", "상품 사진과 순서. 색상이 있으면 그 색상 사진(D41)", [
    ("상품번호", "prd_no", "PK,FK", "Y", "번호", "", "prd.prd_no", ""),
    ("이미지순번", "img_seq", "PK", "Y", "순번", "", "", "1 = 대표 이미지"),
    ("이미지URL", "img_url", "", "Y", "URL", "", "", "사진 주소"),
    ("색상코드", "colr_cd", "", "", "코드", "", "cd(COLR)", "비면 모든 색상 공통 사진(D41)"),
], [("CHECK", "img_seq", ">= 1"),
    ("규칙", "colr_cd", "그 상품의 단품에 있는 색상만(앱에서 검사)"),
    ("삭제", "prd_no", "CASCADE(상품과 같이, D48)")], [])

table("prd_msr", "상품실측", "실측 사이즈", "사이즈마다 부위별 실측 cm", [
    ("상품번호", "prd_no", "PK,FK", "Y", "번호", "", "prd.prd_no", ""),
    ("사이즈코드", "size_cd", "PK", "Y", "코드", "", "cd(SIZE)", ""),
    ("실측부위코드", "msr_part_cd", "PK", "Y", "코드", "", "cd(MSR_PART)", "총장·어깨·가슴…(D40)"),
    ("실측길이", "msr_len", "", "Y", "길이", "", "", "cm, 소수 1자리"),
], [("CHECK", "msr_len", "> 0"), ("삭제", "prd_no", "CASCADE(D48)")], [])

table("prd_matr", "상품소재", "소재 구성", "부위별 섬유와 비율(D28)", [
    ("상품번호", "prd_no", "PK,FK", "Y", "번호", "", "prd.prd_no", ""),
    ("소재부위코드", "matr_part_cd", "PK", "Y", "코드", "", "cd(MATR_PART)", "겉감·안감·배색(D40)"),
    ("섬유코드", "fibr_cd", "PK", "Y", "코드", "", "cd(FIBR)", "면·폴리에스터…"),
    ("소재비율", "matr_rt", "", "Y", "율", "", "", "%"),
], [("CHECK", "matr_rt", "1 ~ 100"),
    ("규칙", "prd_no, matr_part_cd", "부위마다 합계 100(앱에서 검사)"),
    ("삭제", "prd_no", "CASCADE(D48)")], [])

table("prd_prc_hist", "상품가격이력", "가격 이력", "정상가격·할인과 적용 기간(선분 이력, D29)", [
    ("상품번호", "prd_no", "PK,FK", "Y", "번호", "", "prd.prd_no", ""),
    ("가격시작일시", "prc_strt_dtm", "PK", "Y", "일시", "", "", "이때부터 적용"),
    ("가격종료일시", "prc_end_dtm", "", "", "일시", "", "", "이때 전까지. 비면 계속"),
    ("정상가격", "nrml_prc", "", "Y", "금액", "", "", "정가(D20)"),
    ("할인방법코드", "dc_mthd_cd", "", "Y", "코드", "'NONE'", "cd(DC_MTHD)", "없음·%·할인가(D4)"),
    ("할인율", "dc_rt", "", "", "율", "", "", "% 할인일 때 1~99(D35, D47)"),
    ("할인가격", "dc_prc", "", "", "금액", "", "", "할인가일 때(D47). % 할인가는 원 단위 잘라 계산(D4)"),
    ("작업자번호", "wrkr_no", "", "", "번호", "", "관리자 영역", "가격을 바꾼 관리자"),
], [("CHECK", "nrml_prc", "> 0"),
    ("CHECK", "dc_mthd_cd·dc_rt·dc_prc", "NONE이면 둘 다 비움 / RATE면 dc_rt 1~99, dc_prc 비움 / PRICE면 dc_prc < nrml_prc, dc_rt 비움"),
    ("CHECK", "prc_end_dtm", "비었거나 > prc_strt_dtm"),
    ("EXCLUDE", "prd_no, 기간", "같은 상품의 기간이 겹치지 않음(PostgreSQL btree_gist 배제 제약)"),
    ("규칙", "지금 가격", "prc_strt_dtm <= 지금 < prc_end_dtm(비면 계속)"),
    ("삭제", "prd_no", "RESTRICT")], [])

table("sale_stat_hist", "판매상태이력", "판매 상태 기록", "판매 상태가 바뀐 일시와 작업자(점 이력, D31)", [
    ("상품번호", "prd_no", "PK,FK", "Y", "번호", "", "prd.prd_no", ""),
    ("판매상태변경일시", "sale_stat_chg_dtm", "PK", "Y", "일시", "now()", "", ""),
    ("이전판매상태코드", "bfr_sale_stat_cd", "", "", "코드", "", "cd(SALE_STAT)", "처음 등록이면 비어 있음"),
    ("이후판매상태코드", "aft_sale_stat_cd", "", "Y", "코드", "", "cd(SALE_STAT)", ""),
    ("작업자번호", "wrkr_no", "", "", "번호", "", "관리자 영역", "오픈 일시 자동 전환이면 비어 있음"),
], [("삭제", "prd_no", "RESTRICT")], [])

table("stck_chg_hist", "재고변동이력", "재고 변동 기록", "단품 재고가 늘고 준 내역과 사유(D14)", [
    ("재고변동번호", "stck_chg_no", "PK", "Y", "번호", "자동(identity)", "", ""),
    ("단품번호", "item_no", "FK", "Y", "번호", "", "item.item_no", ""),
    ("재고변동수량", "stck_chg_qty", "", "Y", "수량", "", "", "늘면 +, 줄면 -"),
    ("재고변동사유코드", "stck_chg_rsn_cd", "", "Y", "코드", "", "cd(STCK_CHG_RSN)", "입고·판매·취소·반품·불량·실사조정"),
    ("재고변동일시", "stck_chg_dtm", "", "Y", "일시", "now()", "", ""),
    ("주문번호", "ord_no", "", "", "번호", "", "주문 영역", "판매·취소·반품이면 관련 주문"),
    ("작업자번호", "wrkr_no", "", "", "번호", "", "관리자 영역", "판매면 손님이라 비어 있음"),
], [("CHECK", "stck_chg_qty", "<> 0"), ("삭제", "item_no", "RESTRICT")],
  [("idx_stck_chg_item", "item_no, stck_chg_dtm", "단품별 변동 내역 보기"),
   ("idx_stck_chg_ord", "ord_no", "주문으로 재고 기록 찾기")])

table("disp_grp", "진열묶음", "진열 묶음", "카테고리(2단)와 기획전(D27)", [
    ("진열묶음번호", "disp_grp_no", "PK", "Y", "번호", "자동(identity)", "", ""),
    ("진열묶음명", "disp_grp_nm", "", "Y", "명", "", "", "OUTER, JACKET, WINTER DROP…"),
    ("진열유형코드", "disp_tp_cd", "", "Y", "코드", "", "cd(DISP_TP)", "카테고리·기획전"),
    ("상위진열묶음번호", "upr_disp_grp_no", "FK", "", "번호", "", "disp_grp.disp_grp_no", "맨 위면 비어 있음(D34)"),
    ("진열시작일시", "disp_strt_dtm", "", "", "일시", "", "", "기획전만"),
    ("진열종료일시", "disp_end_dtm", "", "", "일시", "", "", "기획전만"),
    ("정렬순번", "sort_seq", "", "Y", "순번", "0", "", "메뉴에 보이는 순서"),
], [("CHECK", "disp_end_dtm", "비었거나 > disp_strt_dtm"),
    ("CHECK", "disp_tp_cd·기간", "카테고리(CAT)면 기간 비움"),
    ("규칙", "upr_disp_grp_no", "2단까지(앱에서 검사, D34)"),
    ("삭제", "upr_disp_grp_no", "RESTRICT")],
  [("idx_disp_grp_upr", "upr_disp_grp_no", "하위 카테고리 찾기")])

table("disp_prd", "진열상품", "진열 상품", "진열 묶음에 넣은 상품과 순서(D8, D11)", [
    ("진열묶음번호", "disp_grp_no", "PK,FK", "Y", "번호", "", "disp_grp.disp_grp_no", ""),
    ("상품번호", "prd_no", "PK,FK", "Y", "번호", "", "prd.prd_no", "한 상품이 여러 묶음에(D8)"),
    ("진열순번", "disp_seq", "", "Y", "순번", "", "", "관리자가 정한 순서(D11)"),
], [("삭제", "disp_grp_no, prd_no", "RESTRICT")],
  [("idx_disp_prd_prd", "prd_no", "상품이 들어간 묶음 찾기")])

table("cmn_ntc", "공통고시", "공통 고시 정보", "모든 상품에 같은 상품정보고시 항목. 한 줄만(D38)", [
    ("공통고시번호", "cmn_ntc_no", "PK", "Y", "번호", "1", "", "늘 1"),
    ("품질보증기준내용", "qlty_wrnt_std_cn", "", "Y", "내용", "", "", ""),
    ("AS담당자명", "as_mgr_nm", "", "Y", "명", "", "", ""),
    ("AS전화번호", "as_telno", "", "Y", "전화번호", "", "", ""),
], [("CHECK", "cmn_ntc_no", "= 1 (한 줄만)")], [])

table("cd_grp", "코드그룹", "코드 사전", "코드 묶음(D45)", [
    ("코드그룹코드", "cd_grp_cd", "PK", "Y", "코드", "", "", "SALE_STAT, COLR…"),
    ("코드그룹명", "cd_grp_nm", "", "Y", "명", "", "", "판매상태, 색상…"),
    ("사용여부", "use_yn", "", "Y", "여부", "'Y'", "", ""),
], [("CHECK", "use_yn", "'Y' 또는 'N'")], [])

table("cd", "코드", "코드 사전", "코드 값(D45)", [
    ("코드그룹코드", "cd_grp_cd", "PK,FK", "Y", "코드", "", "cd_grp.cd_grp_cd", ""),
    ("코드", "cd", "PK", "Y", "코드", "", "", "ON_SALE, BK, M…"),
    ("코드명", "cd_nm", "", "Y", "명", "", "", "판매중, 블랙…"),
    ("정렬순번", "sort_seq", "", "Y", "순번", "0", "", "보이는 순서(S<M<L)"),
    ("사용여부", "use_yn", "", "Y", "여부", "'Y'", "", "안 쓰는 코드는 N(지우지 않음)"),
], [("UK", "cd_grp_cd, cd_nm", "그룹 안에서 이름 겹치지 않음"),
    ("CHECK", "use_yn", "'Y' 또는 'N'"),
    ("삭제", "cd_grp_cd", "RESTRICT")], [])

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

H = ["No", "컬럼(논리)", "컬럼(물리)", "PK", "FK", "UK", "필수", "도메인", "데이터 타입", "기본값", "참조", "설명"]
for t in T:
    ws = wb.create_sheet(f"{t['name']} {t['kor']}"[:31])
    ws.cell(row=1, column=1, value=f"{t['name']} ({t['kor']}) — {t['desc']}").font = Font(bold=True, size=13)
    write(ws, 3, H, True); r = 4
    for i, (lg, ph, k, nn, dm, df, ref, ds) in enumerate(t["cols"], 1):
        ks = k.split(",") if k else []
        write(ws, r, [i, lg, ph, "PK" if "PK" in ks else "", "FK" if "FK" in ks else "", "UK" if "UK" in ks else "",
                      "Y" if nn else "", dm, DOM[dm], df, ref, ds])
        if ph in ("reg_dtm", "reg_usr_no", "upd_dtm", "upd_usr_no"):
            for c in range(1, 13): ws.cell(row=r, column=c).fill = SF
        r += 1
    r += 1; ws.cell(row=r, column=1, value="무결성").font = B; r += 1
    write(ws, r, ["구분", "대상", "규칙"], True); r += 1
    for g, tg, rule in t["checks"]: write(ws, r, [g, tg, rule]); r += 1
    r += 1; ws.cell(row=r, column=1, value="인덱스").font = B; r += 1
    write(ws, r, ["이름", "컬럼", "이유"], True); r += 1
    write(ws, r, [f"pk_{t['name']}", ", ".join(c[1] for c in t["cols"] if "PK" in c[2]), "기본키(자동 인덱스)"]); r += 1
    for nm, cl, why in t["idx"]: write(ws, r, [nm, cl, why]); r += 1
    for col, w in zip("ABCDEFGHIJKL", [9, 18, 20, 5, 5, 5, 6, 9, 14, 14, 22, 50]): ws.column_dimensions[col].width = w

wb.save(XLSX)
# ---------- Numbers ----------
if os.path.exists(NUMBERS):
    os.rename(NUMBERS, NUMBERS + ".bak")
scr = f'''tell application "Numbers"
  set d to open POSIX file "{XLSX}"
  save d in POSIX file "{NUMBERS}"
  close d saving no
end tell'''
res = subprocess.run(["osascript", "-e", scr], capture_output=True, text=True)
if res.returncode != 0:
    sys.exit("Numbers 변환 실패: " + res.stderr)
if os.path.exists(NUMBERS + ".bak"):
    import shutil; shutil.rmtree(NUMBERS + ".bak") if os.path.isdir(NUMBERS + ".bak") else os.remove(NUMBERS + ".bak")
print("ok", len(T), "tables,", sum(len(t["cols"]) for t in T), "columns →", NUMBERS)
