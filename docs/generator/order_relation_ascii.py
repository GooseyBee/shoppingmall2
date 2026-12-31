"""주문 관련 테이블 관계도(글자 그림). 결과: docs/design/erd/주문_관계도.txt, docs/design/erd/주문_관계도.pdf
관계(FK)와 관계수는 *_tables.py의 FK·PK·UK·조건·테이블 설명에서 확인한 것만 그렸다(2026-12-04, D227·D228 반영).
실행: python3 docs/generator/order_relation_ascii.py
"""
import os
from ascii_grid import Grid

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "design", "erd")  # 관계도 모음 폴더(사용자가 정함)
G = Grid(150, 60)
put, box, hline, vline, g = G.put, G.box, G.hline, G.vline, G.g

# ── 장바구니 ─────────────────────────────────────
box(0, 2, 22, ["cart", "장바구니"])
box(34, 2, 22, ["cart_item", "장바구니상품"])
hline(22, 32, 3); g[3][21] = "├"; g[3][33] = "►"
put(23, 2, "1"); put(29, 2, "0..N")
put(0, 7, "회원 1개, 비회원은 브라우저마다 1개")

# ── 주문 ─────────────────────────────────────────
put(62, 0, "member 0..1 ──< 0..N  (비회원은 빈칸, D224)")
box(62, 2, 28, ["orders 주문", "member_id: 회원 주문만", "주문자 칸 없음 (D227)"])
box(100, 2, 30, ["order_policy 주문정책", "FK 없음, 주문일시로 찾음"])

# 주문에 붙는 6개
HUB = 76
g[6][HUB] = "┬"; vline(HUB, 7, 9); put(HUB + 2, 8, "1")
KIDS = [("order_item", "주문상품", "1 : 1..N", ["1개 이상", "조건 28"]),
        ("order_address", "주문배송지", "1 : 0..1", ["파기하면 0줄", "조건 28·54"]),
        ("guest_order", "비회원주문", "1 : 0..1", ["비회원 주문만", "D227"]),
        ("order_terms_", "주문약관동의", "1 : 0..N", ["비회원 주문만", "약관 3줄"]),
        ("order_memo", "주문메모", "1 : 0..N", ["관리자·상담사", "메모"]),
        ("order_archive", "주문분리보관", "1 : 0..1", ["탈퇴·동의 철회", "때만, D102"])]
SECOND = {3: "agreement"}
BW, GAP, Y0 = 20, 1, 13
centers = [i * (BW + GAP) + BW // 2 for i in range(len(KIDS))]
hline(centers[0], centers[-1], 10)
g[10][centers[0]] = "┌"; g[10][centers[-1]] = "┐"
for i, (name, kor, card, note) in enumerate(KIDS):
    x, c = i * (BW + GAP), centers[i]
    if 0 < i < len(KIDS) - 1:
        g[10][c] = "┬"
    vline(c, 11, 11); put(c + 2, 11, card); g[12][c] = "▼"
    lines = [name] + ([SECOND[i]] if i in SECOND else []) + [kor]
    box(x, Y0, BW, lines)
    for j, s in enumerate(note):
        put(x + 1, Y0 + len(lines) + 2 + j, ("(" if j == 0 else " ") + s + (")" if j == len(note) - 1 else ""))
g[10][HUB] = "┴" if HUB not in centers else "┼"

# ── 주문 영역 안의 다른 관계 ──────────────────────
y = 24
put(2, y, "── 주문 영역 안의 다른 관계 " + "─" * 70)
for i, s in enumerate([
        "order_item 1 ──< 1..N  order_item_status_history 주문상품상태이력 (주문할 때 첫 줄, 상태가 바뀔 때마다 1줄)",
        "order_item 0..1 ──< 0..N  order_item 자기 참조 (일부 취소로 나눈 줄이 원래 줄을 가리킴, origin_order_item_id)",
        "product_variant 1 ──< 0..N  order_item (주문 당시 상품명·가격을 복사, D88)",
        "terms 1 ──< 0..N  order_terms_agreement (이용약관·비회원 개인정보·14세 이상)",
        "member 0..1 ── 0..1  cart (member_id UK)   ·   product_variant 1 ──< 0..N  cart_item (장바구니·단품당 1줄)"]):
    put(4, y + 2 + i, s)

# ── 다른 영역이 주문을 가리킴 ─────────────────────
y = 33
put(2, y, "── 다른 영역이 주문을 가리킴 " + "─" * 69)
for i, s in enumerate([
        "orders 1 ──< 0..N  payment_collection 결제수납 (주문 결제 1건 + 교환 왕복·추가 배송비, D219)  → payment 결제",
        "orders 1 ──< 0..N  refund 환불              ·   order_item 1 ──< 0..N  refund_item 환불상품",
        "orders 1 ──< 0..N  delivery 배송            ·   order_item 1 ──< 0..N  delivery_item 배송상품",
        "orders 1 ──< 0..N  return_request 반품요청  ·   order_item 1 ──< 0..N  return_item 반품상품",
        "orders 0..1 ──< 0..N  stock_change_history 재고변동이력 (주문과 관련 없는 변동은 빈칸, D98)"]):
    put(4, y + 2 + i, s)

# ── 읽는 법 ──────────────────────────────────────
y = 42
put(2, y, "읽는 법")
for i, s in enumerate([
        "A : B      : 위(왼쪽) 한 줄에 붙는 아래(오른쪽) 줄 수가 B, 아래 한 줄이 가리키는 위의 줄 수가 A",
        "1 ──< 0..N : 왼쪽 1줄에 오른쪽이 0줄 이상 붙음. 화살표 끝(<, >)이 여러 줄 쪽. 그림의 ►·▼는 부모 → 자식",
        "0..1       : 비회원 주문은 member_id가 빔. 1 : 0..1 은 주문 1건에 0줄 또는 1줄(PK = FK)",
        "회원 주문의 주문자 : 주문에 복사하지 않고 member에서 읽음. 비회원만 guest_order (D227)",
        "개인정보 파기 : 끝나고 5년 뒤 주문배송지·비회원주문 줄을 지우고 orders.personal_data_removed_at에 남김 (D228)"]):
    put(4, y + 1 + i, s)

print(G.save(os.path.join(OUT, "주문_관계도"), "주문 관련 테이블 관계도",
             "주문 영역 11개 + 다른 영역 연결. FK는 docs/generator/*_tables.py에서 확인(2026-12-04, D227·D228 반영)."))
