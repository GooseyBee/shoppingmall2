"""상품 관련 테이블 관계도(글자 그림). 결과: docs/design/erd/상품_관계도.txt, docs/design/erd/상품_관계도.pdf
관계(FK)와 관계수는 *_tables.py의 FK·PK·UK·조건·테이블 설명에서 확인한 것만 그렸다(2026-12-03, product_link 2026-12-13).
실행: python3 docs/generator/product_relation_ascii.py
"""
import os
from ascii_grid import Grid

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "design", "erd")  # 관계도 모음 폴더(사용자가 정함)
G = Grid(150, 64)
put, box, hline, vline, g = G.put, G.box, G.hline, G.vline, G.g

# ── 진열 ─────────────────────────────────────────
# 화살표(►, ▲)는 부모에서 자식(FK를 가진 쪽)으로 향한다
box(6, 0, 26, ["display_group", "진열묶음", "카테고리·기획전"])
box(56, 0, 28, ["display_product", "진열상품", "(묶음+상품 = PK)"])
hline(32, 54, 2); g[2][31] = "├"; g[2][55] = "►"
put(34, 1, "1"); put(50, 1, "0..N")
# 상품 → 진열상품
g[4][70] = "┬"; g[5][70] = "▲"; vline(70, 6, 8); put(72, 6, "0..N"); put(72, 8, "1")
box(56, 9, 28, ["product", "상품"])
g[9][70] = "┴"
# 대표 카테고리: 진열묶음 0..1 ── 상품 0..N
g[4][19] = "┬"; vline(19, 5, 9); put(21, 6, "0..1")
g[10][19] = "└"; hline(20, 54, 10); g[10][55] = "►"
put(24, 9, "대표 카테고리 (D55)"); put(50, 9, "0..N")

# ── 상품에 붙는 7개 ───────────────────────────────
g[12][70] = "┬"; vline(70, 13, 15); put(72, 13, "1")
KIDS = [("product_variant", "단품", "1 : 0..N", ["색상×사이즈", "조합마다 1줄"]),
        ("product_image", "상품이미지", "1 : 0..N", ["1번이 대표"]),
        ("product_", "상품실측", "1 : 0..N", ["상품×사이즈×", "부위마다 1줄"]),
        ("product_", "상품소재", "1 : 0..N", ["상품×부위×", "섬유마다 1줄"]),
        ("product_price_", "상품가격이력", "1 : 0..N", ["기간 겹침 금지"]),
        ("sale_status_", "판매상태이력", "1 : 1..N", ["등록할 때", "첫 줄이 생김"]),
        ("product_notice", "상품고시", "1 : 0..N", ["상품×항목", "마다 1줄"])]
SECOND = {2: "measurement", 3: "material", 4: "history", 5: "history"}
BW, GAP, Y0 = 20, 1, 19
centers = [i * (BW + GAP) + BW // 2 for i in range(len(KIDS))]
hline(centers[0], centers[-1], 16)
g[16][centers[0]] = "┌"; g[16][centers[-1]] = "┐"
for i, (name, kor, card, note) in enumerate(KIDS):
    x, c = i * (BW + GAP), centers[i]
    if 0 < i < len(KIDS) - 1:
        g[16][c] = "┬"
    vline(c, 17, 17); put(c + 2, 17, card); g[18][c] = "▼"
    lines = [name] + ([SECOND[i]] if i in SECOND else []) + [kor]
    box(x, Y0, BW, lines)
    for j, s in enumerate(note):
        put(x + 1, Y0 + len(lines) + 2 + j, ("(" if j == 0 else " ") + s + (")" if j == len(note) - 1 else ""))
g[16][70] = "┴" if 70 not in centers else "┼"
put(2, 28, "판매를 시작하려면 고시·적용 가격·단품·대표 이미지가 모두 있어야 함(D64). 그 전에는 0줄일 수 있음")

# ── 단품을 가리키는 표 ───────────────────────────
y = 31
put(2, y, "── 단품(product_variant)을 가리키는 표 " + "─" * 60)
rows = [
    "product_variant 1 ──< 0..N  stock_change_history 재고변동이력  0..N >── 0..1  orders 주문  (주문과 관련 없는 변동은 빈칸, D98)",
    "product_variant 1 ──< 0..N  restock_alert  재입고알림  0..N >── 1  member   (기다리는 신청은 회원·단품당 1개)",
    "product_variant 1 ──< 0..N  cart_item      장바구니상품 0..N >── 1  cart     (장바구니·단품당 1줄)",
    "product_variant 1 ──< 0..N  order_item     주문상품    1..N >── 1  orders   (주문 당시 상품명·가격을 복사, D88)",
    "product_variant 1 ──< 0..N  delivery_item  배송상품    (보낸 단품)",
    "product_variant 0..1 ──< 0..N  return_item 반품상품    (교환으로 받을 단품, 교환일 때만)"]
for i, s in enumerate(rows):
    put(4, y + 2 + i, s)

# ── 상품을 가리키는 표 ───────────────────────────
y = 40
put(2, y, "── 상품(product)을 가리키는 표 " + "─" * 66)
put(4, y + 2, "product 1 ──< 0..N  product_like  좋아요      (회원+상품 = PK)  0..N >── 1  member")
put(4, y + 3, "product 1 ──< 0..N  wishlist      위시리스트  (회원+상품 = PK)  0..N >── 1  member")
put(4, y + 4, "product 1 ──< 0..N  product_link  상품연결    (상품+연결상품+종류 = PK)  0..N >── 1  product (이어진 상품, 한 방향·자기 연결 금지, D259)")

y = 46
put(2, y, "── 그 밖 " + "─" * 88)
put(4, y + 3, "display_group 진열묶음 자기 참조 : 상위 0..1 ──< 0..N 하위 (3단계까지, D34, D258). 대표 카테고리는 상품이 진열된 카테고리 중 하나(D55)")
put(4, y + 2, "common_notice 공통고시 : FK 없음. 쇼핑몰에 1줄, 모든 상품에 같은 품질보증·A/S 안내(D38)")

# ── 읽는 법 ──────────────────────────────────────
y = 52
put(2, y, "읽는 법")
for i, s in enumerate([
        "A : B      : 위(왼쪽) 한 줄에 붙는 아래(오른쪽) 줄 수가 B, 아래 한 줄이 가리키는 위의 줄 수가 A",
        "1 ──< 0..N : 왼쪽 1줄에 오른쪽이 0줄 이상 붙음. 화살표 끝(<, >)이 여러 줄 쪽. 그림의 ►·▲는 부모 → 자식",
        "0..1       : 가리키는 칸이 빌 수 있음 (주문과 무관한 재고 변동, 교환이 아닌 반품, 최상위 묶음, 대표 카테고리 미지정)",
        "(…= PK)    : 둘을 합친 것이 기본키라 같은 짝은 1줄뿐",
        "단품이 재고 단위 : 장바구니·주문·배송·재고는 상품이 아니라 단품(색상×사이즈)을 가리킴"]):
    put(4, y + 1 + i, s)

print(G.save(os.path.join(OUT, "상품_관계도"), "상품 관련 테이블 관계도",
             "상품·전시 영역 13개 + 다른 영역 연결. FK는 docs/generator/*_tables.py에서 확인(2026-12-13)."))
