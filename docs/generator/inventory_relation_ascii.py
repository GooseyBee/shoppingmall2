"""재고 관련 테이블 관계도(글자 그림). 결과: docs/design/erd/재고_관계도.txt, docs/design/erd/재고_관계도.pdf
관계(FK)와 관계수, 재고 칸이 바뀌는 때는 *_tables.py의 FK·조건·칸 설명에서 확인한 것만 그렸다(2026-12-13, D247~D257).
실행: python3 docs/generator/inventory_relation_ascii.py
"""
import os
from ascii_grid import Grid

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "design", "erd")  # 관계도 모음 폴더(사용자가 정함)
G = Grid(150, 64)
put, box, hline, vline, g = G.put, G.box, G.hline, G.vline, G.g

HUB = 62
# ── 상품 → 단품 ───────────────────────────────────
box(48, 0, 28, ["product 상품"])
g[2][HUB] = "┬"; vline(HUB, 3, 4); put(HUB + 2, 3, "1"); put(HUB + 2, 4, "0..N"); g[5][HUB] = "▼"
box(42, 6, 40, ["product_variant 단품 (재고 단위)",
                "stock_quantity        창고",
                "reserved_quantity     잡아 둔",
                "held_quantity         묶인",
                "stock_alert_quantity  알림 기준"])
put(84, 8, "팔 수 있는 개수 = 창고 − 잡아 둔 − 묶인")
put(84, 9, "0 이하면 품절로 보여 줌 (품절 칸 없음, D256)")
put(84, 10, "알림 기준 이하가 되면 관리자에게 알림 (D249)")

# ── 단품을 가리키는 6개 ───────────────────────────
g[12][HUB] = "┬"; vline(HUB, 13, 14); put(HUB + 2, 13, "1")
KIDS = [("stock_change_", "재고변동이력", "1 : 0..N", ["창고·묶인 개수가", "바뀔 때마다 1줄"]),
        ("order_item", "주문상품", "1 : 0..N", ["주문하면 잡아 둠", "모자라면 재고대기", "BACKORDERED"]),
        ("delivery_item", "배송상품", "1 : 0..N", ["보낸 단품", "sent_product_", "variant_id"]),
        ("return_item", "반품상품", "0..1 : 0..N", ["교환으로 받을 단품", "exchange_product_", "variant_id"]),
        ("cart_item", "장바구니상품", "1 : 0..N", ["담기만 함", "잡아 두지 않음"]),
        ("restock_alert", "재입고알림", "1 : 0..N", ["회원만, 품절", "단품만 신청"])]
SECOND = {0: "history"}
BW, GAP, Y0 = 20, 1, 18
centers = [i * (BW + GAP) + BW // 2 for i in range(len(KIDS))]
hline(centers[0], centers[-1], 15)
g[15][centers[0]] = "┌"; g[15][centers[-1]] = "┐"
for i, (name, kor, card, note) in enumerate(KIDS):
    x, c = i * (BW + GAP), centers[i]
    if 0 < i < len(KIDS) - 1:
        g[15][c] = "┬"
    vline(c, 16, 16); put(c + 2, 16, card); g[17][c] = "▼"
    lines = [name] + ([SECOND[i]] if i in SECOND else []) + [kor]
    box(x, Y0, BW, lines)
    for j, s in enumerate(note):
        put(x + 1, Y0 + len(lines) + 2 + j, ("(" if j == 0 else " ") + s + (")" if j == len(note) - 1 else ""))
g[15][HUB] = "┴" if HUB not in centers else "┼"

# ── 그 표들이 다른 표와 이어지는 곳 ────────────────
y = 28
put(2, y, "── 그 표들이 다른 표와 이어지는 곳 " + "─" * 62)
for i, s in enumerate([
        "stock_change_history 0..N >── 0..1  orders 주문   (출고·송장 취소·반품만 주문번호, 입고·불량·폐기·실사는 빈칸, D98)",
        "order_item 1..N >── 1  orders 주문   ·   order_item 1 ──< 0..N  delivery_item   ·   order_item 1 ──< 0..N  return_item",
        "cart_item 0..N >── 1  cart 장바구니   ·   restock_alert 0..N >── 1  member 회원 (기다리는 신청은 회원·단품당 1개)"]):
    put(4, y + 2 + i, s)

# ── 재고 칸이 바뀌는 때 ───────────────────────────
y = 34
put(2, y, "── 재고 칸이 바뀌는 때 (product_tables.py 칸 설명 그대로) " + "─" * 40)
for i, s in enumerate([
        "창고 stock_quantity       : 송장을 뽑을 때 −, 송장을 취소하면 +. 재고변동이력의 창고 ± 합계와 같음 (D30, D247, D251)",
        "잡아 둔 reserved_quantity : 주문할 때 +, 송장을 뽑거나 출고 전에 취소하면 −. 받아 준 교환품도 포함.",
        "                            이력은 남기지 않음. 누가 잡았는지는 주문상품·반품상품에서 앎 (D247, D255)",
        "묶인 held_quantity        : 반품 도착·불량 발견 +, 검수 합격·불합격 반송·폐기 −. 재고변동이력의 묶인 ± 합계와 같음 (D252, D253)",
        "모자랄 때                 : 실사·불량으로 팔 수 있는 개수가 0 미만이면 가장 늦은 주문상품부터 골라 알림.",
        "                            고객이 기다리기(BACKORDERED, 잡아 둔 개수 그대로, 재입고 때 먼저 보냄)나 취소를 고름 (조건 241, D254, D257)"]):
    put(4, y + 2 + i, s)

# ── 읽는 법 ──────────────────────────────────────
y = 43
put(2, y, "읽는 법")
for i, s in enumerate([
        "A : B      : 위 한 줄에 붙는 아래 줄 수가 B, 아래 한 줄이 가리키는 위의 줄 수가 A",
        "1 ──< 0..N : 왼쪽 1줄에 오른쪽이 0줄 이상 붙음. 화살표 끝(<, >)이 여러 줄 쪽. 그림의 ▼는 부모 → 자식",
        "0..1       : 가리키는 칸이 빌 수 있음 (교환이 아닌 반품, 주문과 무관한 재고 변동)",
        "재고변동사유 : IN 입고, OUT 출고, OUT_CNCL 송장취소, DLV_BACK 반송도착, RTN 반품도착, RTN_OK 검수합격, RTN_BACK 불합격반송, DFCT 불량, DISP 폐기, ADJ 실사"]):
    put(4, y + 1 + i, s)

print(G.save(os.path.join(OUT, "재고_관계도"), "재고 관련 테이블 관계도",
             "단품·재고변동이력 + 단품을 가리키는 주문·배송·반품·장바구니·재입고알림. FK와 칸 설명은 docs/generator/*_tables.py에서 확인(2026-12-13)."))
