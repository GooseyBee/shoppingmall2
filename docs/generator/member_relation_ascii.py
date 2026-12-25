"""회원 관련 테이블 관계도(글자 그림). 한글이 2칸을 차지해도 줄이 어긋나지 않게
칸(격자) 단위로 그린다. 결과: 테이블간 관계도/회원_관계도.txt, 회원_관계도.pdf
PDF는 글자를 한 칸씩 위치를 정해 찍으므로 어떤 글꼴에서도 깨지지 않는다.
관계(FK)는 *_tables.py에서 확인한 것만 그렸다(2026-12-03).
실행: python3 docs/generator/member_relation_ascii.py
"""
import html, os, subprocess, tempfile, unicodedata

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(os.path.dirname(ROOT), "테이블간 관계도")  # 관계도 모음 폴더(사용자가 정함)
W, H = 150, 60
grid = [[" "] * W for _ in range(H)]
CONT = None  # 넓은 글자의 둘째 칸


def wide(ch):
    """글자 ch가 화면에서 2칸을 차지하는 넓은 글자(한글 등)인지 돌려준다."""
    return unicodedata.east_asian_width(ch) in ("W", "F")


def put(x, y, s):
    """격자 grid의 (x, y)부터 글 s를 한 글자씩 찍는다. 넓은 글자는 다음 칸을 CONT로 채운다. 다음 x 위치를 돌려준다."""
    for ch in s:
        grid[y][x] = ch
        if wide(ch):
            grid[y][x + 1] = CONT
            x += 2
        else:
            x += 1
    return x


def dw(s):
    """글 s가 차지하는 칸 수(넓은 글자는 2칸)를 돌려준다."""
    return sum(2 if wide(c) else 1 for c in s)


def box(x, y, w, lines):
    """(x, y)에 너비 w인 상자를 그리고 안에 lines를 한 줄씩 적는다."""
    put(x, y, "┌" + "─" * (w - 2) + "┐")
    for i, s in enumerate(lines):
        assert dw(s) <= w - 4, s
        put(x, y + 1 + i, "│ " + s + " " * (w - 4 - dw(s)) + " │")
    put(x, y + 1 + len(lines), "└" + "─" * (w - 2) + "┘")


def hline(x1, x2, y):
    """y줄의 x1부터 x2까지 가로선(─)을 긋는다."""
    for x in range(x1, x2 + 1):
        grid[y][x] = "─"


def vline(x, y1, y2):
    """x칸의 y1부터 y2까지 세로선(│)을 긋는다."""
    for y in range(y1, y2 + 1):
        grid[y][x] = "│"


# ── 등급 ─────────────────────────────────────────
box(31, 0, 22, ["member_grade", "회원등급"])
grid[3][42] = "┬"
vline(42, 4, 4); put(44, 4, "1")
hline(19, 65, 5); grid[5][19] = "┌"; grid[5][65] = "┐"; grid[5][42] = "┴"
vline(19, 6, 6); put(21, 6, "0..N")
vline(65, 6, 6); put(67, 6, "0..N")

box(8, 7, 23, ["member", "회원"])
box(52, 7, 27, ["member_grade_history", "회원등급이력"])
grid[7][19] = "┴"; grid[7][65] = "┴"
hline(31, 50, 8); grid[8][30] = "├"; grid[8][51] = "►"
put(33, 7, "1"); put(47, 7, "0..N")

# ── 회원에 붙는 7개 ───────────────────────────────
grid[10][19] = "┬"
vline(19, 11, 12); put(21, 11, "1")
KIDS = [("member_password", "비밀번호", "1 : 0..1", ["PK=FK, 소셜만 쓰면", "줄 없음"]),
        ("member_login", "로그인수단", "1 : 1..N", []),
        ("member_address", "배송지", "1 : 0..10", []),
        ("member_status_", "회원상태이력", "1 : 0..N", []),
        ("member_change_", "회원정보변경이력", "1 : 0..N", []),
        ("login_history", "로그인이력", "0..1 : 0..N", ["실패 시도는", "회원 없음"]),
        ("member_", "인증요청", "0..1 : 0..N", ["가입 전 인증은", "회원 없음"])]
SECOND = {3: "history", 4: "history", 6: "verification"}
BW, GAP, Y0 = 20, 1, 16
centers = [i * (BW + GAP) + BW // 2 for i in range(len(KIDS))]
hline(centers[0], centers[-1], 13)
grid[13][centers[0]] = "┌"; grid[13][centers[-1]] = "┐"; grid[13][19] = "┴"
for i, (name, kor, card, note) in enumerate(KIDS):
    x, c = i * (BW + GAP), centers[i]
    if c != 19:
        grid[13][c] = "┬" if 0 < i < len(KIDS) - 1 else grid[13][c]
    vline(c, 14, 14); put(c + 2, 14, card)
    grid[15][c] = "▼"
    lines = [name] + ([SECOND[i]] if i in SECOND else []) + [kor]
    box(x, Y0, BW, lines)
    for j, s in enumerate(note):
        put(x + 1, Y0 + len(lines) + 2 + j, ("(" if j == 0 else " ") + s + (")" if j == len(note) - 1 else ""))

# ── 약관·상품 ─────────────────────────────────────
y = 26
put(4, y, "member 1 ──< 0..N  member_terms_agreement 약관동의이력  0..N >── 1  terms 약관")
put(80, y + 1, "│ 1")
put(80, y + 2, "└──< 0..N  order_terms_agreement 주문약관동의 (주문 영역)")
y = 31
put(4, y,     "member 1 ──< 0..N  product_like  좋아요      (member_id+product_id = PK)  0..N >── 1  product")
put(4, y + 1, "member 1 ──< 0..N  wishlist      위시리스트  (member_id+product_id = PK)  0..N >── 1  product")
put(4, y + 2, "member 1 ──< 0..N  restock_alert 재입고알림  (기다리는 신청은 회원·단품당 1개)  0..N >── 1  product_variant")

# ── 다른 영역 ─────────────────────────────────────
y = 36
put(2, y, "── 다른 영역 (주문) " + "─" * 66)
put(4, y + 2, "member 0..1 ── 0..1  cart   장바구니 (member_id UK, 비회원 장바구니는 빈칸)")
put(4, y + 3, "member 0..1 ──< 0..N orders 주문 (아래 상자. 비회원 주문은 member_id 빈칸, 가입 뒤 붙이면 채움 D224)")
box(4, y + 5, 34, ["orders 주문", "member_id : 회원 주문만 채움", "주문자 칸 없음 (D227)"])
box(54, y + 5, 40, ["guest_order 비회원주문 (D227)", "주문자 이름·휴대전화·해시·이메일", "조회 비밀번호·실패횟수·잠금"])
hline(38, 52, y + 7); grid[y + 7][37] = "├"; grid[y + 7][53] = "►"
put(40, y + 6, "1"); put(48, y + 6, "0..1")
put(40, y + 8, "비회원 주문만")
put(96, y + 6, "← 회원 주문의 주문자는 여기 없고")
put(96, y + 7, "   member에서 읽음. 지난 값은")
put(96, y + 8, "   member_change_history (D227)")
put(4, y + 11, "orders 1 ──< 0..N payment_collection 결제수납 1 ──< 0..N payment 결제 …(결제 영역)")

# ── 읽는 법 ──────────────────────────────────────
y = 50
put(2, y, "읽는 법")
for i, s in enumerate([
        "A : B      : 왼쪽(회원) 한 줄에 붙는 오른쪽 줄 수가 B, 오른쪽 한 줄의 주인 회원 수가 A",
        "1 ──< 0..N : 왼쪽 1줄에 오른쪽이 0줄 이상 붙음. 화살표 끝(<, >)이 여러 줄 쪽",
        "0..1       : 회원 칸이 빌 수 있음 (비회원 주문·장바구니, 없는 아이디로 로그인 시도, 가입 전 인증). guest_order는 회원 주문이면 0줄",
        "PK=FK      : member_password는 회원 1명에 많아야 1줄 (1:1 관계, 소셜만 쓰면 0줄)",
        "좋아요·위시리스트 : (회원번호+상품번호)가 기본키라 같은 상품에 한 번만",
        "결제는 회원을 직접 가리키지 않음 : 주문 → 결제수납 → 결제 (D219)"]):
    put(4, y + 1 + i, s)

last = max(i for i, r in enumerate(grid) if any(c not in (" ", CONT) for c in r))
rows = grid[:last + 1]

# 텍스트(고정폭 + 한글 2칸 글꼴에서 맞음)
txt = "\n".join("".join(c for c in r if c is not CONT).rstrip() for r in rows) + "\n"
open(os.path.join(OUT, "회원_관계도.txt"), "w").write(txt)

# PDF: 칸마다 위치를 정해 찍음
CW, LH = 7.2, 15
svg = []
for yy, r in enumerate(rows):
    for xx, c in enumerate(r):
        if c in (" ", CONT):
            continue
        cx = xx * CW + (CW if wide(c) else CW / 2)
        svg.append(f'<text x="{cx:.1f}" y="{(yy + 1) * LH:.1f}">{html.escape(c)}</text>')
sw, sh = W * CW, (len(rows) + 1) * LH
page = f"""<!doctype html><meta charset="utf-8"><title>회원 관계도</title>
<style>@page {{ size: A4 landscape; margin: 10mm; }} body {{ margin: 0; font-family: 'Apple SD Gothic Neo', sans-serif; }}
h1 {{ font-size: 16px; margin: 0 0 6px; }} p {{ font-size: 10px; color: #555; margin: 0 0 8px; }}
svg {{ display: block; width: 100%; height: 172mm; }} text {{ font-family: Menlo, 'Apple SD Gothic Neo', monospace; font-size: 12px; text-anchor: middle; fill: #111; }}</style>
<h1>회원 관련 테이블 관계도</h1><p>고객 영역 15개 + 다른 영역 연결. FK는 docs/generator/*_tables.py에서 확인(2026-12-04, D227 반영).</p>
<svg viewBox="0 0 {sw:.0f} {sh:.0f}" xmlns="http://www.w3.org/2000/svg">{''.join(svg)}</svg>"""
h = os.path.join(tempfile.mkdtemp(), "m.html"); open(h, "w").write(page)
out = os.path.join(OUT, "회원_관계도.pdf")
subprocess.run(["/Applications/Google Chrome.app/Contents/MacOS/Google Chrome", "--headless", "--disable-gpu",
                "--no-pdf-header-footer", f"--user-data-dir={tempfile.mkdtemp()}", f"--print-to-pdf={out}", "file://" + h],
               check=True, stderr=subprocess.DEVNULL, timeout=90)
print(txt)
print("저장:", out)
