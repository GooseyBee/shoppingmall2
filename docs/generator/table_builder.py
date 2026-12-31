"""7. 물리 모델링 — 테이블 정의를 xlsx로 만들고 Numbers로 바꾸는 공통 부분.
영역별 생성기(product_tables.py, customer_tables.py)가 build(T, 파일이름)을 부른다.
"""
import os, shutil, subprocess, sys, time
from openpyxl import Workbook
from table_summary import SUMMARY, split
from openpyxl.styles import Font, PatternFill, Alignment, Border, Side

HERE = os.path.dirname(os.path.abspath(__file__))
DOCS = os.path.dirname(HERE)

# 표준도메인(D80 MySQL 8.4)
DOM = {"번호": "bigint", "코드": "varchar(30)", "명": "varchar(100)", "내용": "text", "여부": "boolean",
       "일시": "datetime", "연월": "char(6)", "수량": "int", "금액": "int", "율": "smallint",
       "길이": "decimal(5,1)", "순번": "smallint", "전화번호": "varchar(20)", "URL": "varchar(500)",
       "일자": "date", "정밀일시": "datetime(6)", "식별키": "varchar(64)", "우편번호": "char(5)", "율소수": "decimal(4,1)", "암호문": "varchar(500)", "해시값": "varchar(255)", "IP주소": "varchar(45)", "외부키": "varchar(200)", "가린번호": "varchar(30)", "긴암호문": "mediumtext"}

# 컬럼: (논리, 물리, 키, 필수, 도메인, 기본값, 참조, 설명)  키: PK/FK/UK 조합
SYS = [("등록일시", "created_at", "", "Y", "일시", "now()", "", "행을 최초로 등록한 일시(D44)"),
       ("등록사용자번호", "created_by", "FK", "", "번호", "", "admin.admin_id", "행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)"),
       ("수정일시", "updated_at", "", "Y", "일시", "now()", "", "행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)"),
       ("수정사용자번호", "updated_by", "FK", "", "번호", "", "admin.admin_id", "행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)")]


# ---------- xlsx ----------
HF = PatternFill("solid", fgColor="DDE7F3"); SF = PatternFill("solid", fgColor="F2F2F2")
FS = 14  # 모든 표 글자 크기(사용자 지시 2026-11-27, D215)
B = Font(bold=True, size=FS); BLUE = Font(color="1D4ED8", size=FS); thin = Side(style="thin", color="BBBBBB"); BOX = Border(top=thin, bottom=thin, left=thin, right=thin)
def write(ws, r, vals, head=False):
    """엑셀 시트 ws의 r번째 줄에 값들을 차례로 쓰고 테두리·줄바꿈·글꼴을 맞춘다. head이면 머리글 모양(굵게·배경색)으로 한다."""
    for c, v in enumerate(vals, 1):
        x = ws.cell(row=r, column=c, value=v); x.border = BOX
        x.alignment = Alignment(vertical="top", wrap_text=True); x.font = Font(size=FS)
        if head: x.font = B; x.fill = HF

# 레이아웃(사용자 요청 2026-11-24): 이름 → 키·필수 → 설명을 왼쪽에, 기술 정보(타입·기본값·참조·도메인)는 오른쪽.
# 1행 = 테이블 이름, 2행 = 자세한 설명(사용자 요청 2026-11-25), 3행 = 머리글, 무결성·인덱스는 같은 열 위치(B·C·F)에 맞춰 아래에.
H = ["No", "컬럼(물리)", "컬럼(논리)", "키", "필수", "설명", "데이터 타입", "기본값", "참조", "도메인"]
W = [6, 34, 22, 11, 8, 66, 18, 16, 28, 11]
NC = len(H)
def row(ws, r, cells, head=False, fill=None):
    """cells: {열번호: 값}. 빈 칸도 테두리를 그려 표가 끊기지 않게."""
    for c in range(1, NC + 1):
        x = ws.cell(row=r, column=c, value=cells.get(c, "")); x.border = BOX
        x.alignment = Alignment(vertical="top", wrap_text=True, horizontal="center" if c in (1, 4, 5) else None); x.font = Font(size=FS)
        if head: x.font = B; x.fill = HF
        elif fill: x.fill = fill


def make_xlsx(T, XLSX, base=""):
    # 테이블 목록: 1행 제목, 엔티티 칸 없음, 핵심 테이블은 글자를 파란색으로(사용자 지시 2026-11-27, D215)
    """테이블 목록 T로 xlsx 파일을 만든다. 첫 시트는 테이블 목록, 그 뒤로 테이블마다 시트 하나(컬럼·무결성·인덱스)를 두고 XLSX 경로에 저장한다."""
    wb = Workbook(); ws = wb.active; ws.title = "테이블 목록"
    write(ws, 1, [f"{base.replace('_', ' ')} 목록 ({len(T)}개)"] + [""] * 6, True)
    ws["A1"].font = Font(bold=True, size=20); ws["A1"].alignment = Alignment(vertical="center"); ws.merge_cells("A1:G1"); ws.row_dimensions[1].height = 36
    write(ws, 2, ["No", "테이블", "한글 이름", "구분", "유형", "설명", "컬럼 수"], True)
    for i, t in enumerate(T, 1):
        write(ws, i + 2, [i, t["name"], t["kor"], *split(t)[:2], SUMMARY[t["name"]], len(t["cols"])])
        if split(t)[0] == "핵심":
            for c in range(1, 8): ws.cell(row=i + 2, column=c).font = BLUE
    for col, w in zip("ABCDEFG", [6, 34, 22, 9, 14, 80, 10]): ws.column_dimensions[col].width = w

    for t in T:
        ws = wb.create_sheet(f"{t['name']} {t['kor']}"[:31])
        row(ws, 1, {1: f"{t['name']} {t['kor']}"}, head=True)
        ws["A1"].font = Font(bold=True, size=20); ws["A1"].alignment = Alignment(vertical="center")
        ws.merge_cells("A1:J1"); ws.row_dimensions[1].height = 36
        detail = split(t)[2]
        row(ws, 2, {1: detail}); ws.merge_cells("A2:J2"); ws.row_dimensions[2].height = 20 * (detail.count("\n") + 1) + 10
        ws["A2"].alignment = Alignment(vertical="center", horizontal="left", wrap_text=True)
        row(ws, 3, dict(enumerate(H, 1)), head=True); r = 4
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
        ws.freeze_panes = "C4"

    wb.save(XLSX)


# 임시 이름으로 변환한 뒤 내용만 교체한다. 다른 문서는 닫지 않고 파일도 삭제하지 않는다.
# 이 파일이 열려 있으면: 저장하지 않은 수정이 있을 때 멈추고, 없으면 같은 창 위치·탭으로 다시 연다.
NUMBERS_APP = 'application id "com.apple.Numbers"'
def osa(script):
    """AppleScript 글을 osascript로 실행해 결과 글자를 돌려준다. 실패하면 Numbers 오류를 보이고 멈춘다."""
    script = script.replace('application "Numbers"', NUMBERS_APP)  # 문서를 여는 앱은 Numbers Creator Studio(com.apple.Numbers)
    r = subprocess.run(["osascript", "-e", script], capture_output=True, text=True, timeout=90)
    if r.returncode:
        sys.exit("Numbers 오류: " + r.stderr.strip())
    return r.stdout.strip()


def build(T, base):
    """docs/design/tables/<base>.numbers를 만든다. 그 파일이 Numbers에 열려 있으면 멈춘다(--reopen이면 닫고 바꾼 뒤 다시 연다)."""
    XLSX = os.path.join(os.environ.get("TMPDIR", "/tmp"), base + ".xlsx")
    NUMBERS = os.path.join(DOCS, "design", "tables", base + ".numbers")
    make_xlsx(T, XLSX, base)
    if "--xlsx" in sys.argv:
        return print("xlsx only →", XLSX)
    APP = 'tell application "Numbers"'
    if "--reopen" not in sys.argv and subprocess.run(["pgrep", "-f", "Numbers.*\\.app"], capture_output=True).returncode == 0:
        opened = osa(f'''{APP}
      repeat with i from 1 to count of documents
        set p to ""
        try
          set p to POSIX path of (file of document i as alias)
        end try
        if p is "{NUMBERS}" then return "open"
      end repeat
      return "closed"
    end tell''')
        if opened == "open":
            sys.exit("이 파일이 Numbers에 열려 있어 멈췄습니다. 사용자에게 먼저 묻고 --reopen으로 실행하세요.")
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
        if name of s is "테이블 목록" then
          set header row count of table 1 of s to 2
        else
          set header row count of table 1 of s to 3
        end if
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
    add_examples(base, NUMBERS, app_path, view)


# 예시 표를 넣는 프로그램(D237). 설계 Numbers를 다시 만들면 예시 표가 사라지므로 build가 이어서 넣는다.
EXAMPLES = {"주문_테이블": "example_data.py", "결제_테이블": "payment_example.py", "배송_테이블": "delivery_example.py",
            "고객_테이블": "customer_product_example.py", "상품_전시_테이블": "customer_product_example.py",
            "관리자_테이블": "admin_example.py"}


def add_examples(base, NUMBERS, app_path, view):
    """영역에 예시 데이터 스크립트(EXAMPLES)가 있으면 그것을 실행해 Numbers 문서에 예시 표를 넣고 결과를 출력한다. --no-examples이면 건너뛴다."""
    if base not in EXAMPLES or "--no-examples" in sys.argv:
        return
    if view == "closed":  # 예시는 열린 문서에 넣으므로 연다(넣은 뒤에도 열어 둠)
        subprocess.run(["open", "-a", app_path, NUMBERS], check=True); time.sleep(5)
    r = subprocess.run([sys.executable, os.path.join(HERE, EXAMPLES[base]), base + ".numbers"], capture_output=True, text=True)
    added = [l for l in r.stdout.splitlines() if "Table 1" in l]  # add()가 '표 수, 첫 표 이름'을 돌려줌
    print("예시 표:", ("실패 " + (r.stderr.strip().splitlines() or ["?"])[-1]) if r.returncode else f"{len(added)}개 넣음")
