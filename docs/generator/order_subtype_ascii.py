"""주문 표에 비회원 칸을 두는 세 방법(자료 67쪽 슈퍼타입·서브타입) 비교 그림.
결과: docs/design/methods/주문_비회원칸_세방법.txt, docs/design/methods/주문_비회원칸_세방법.pdf
실행: python3 docs/generator/order_subtype_ascii.py
"""
import os
from ascii_grid import Grid

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
G = Grid(150, 40)
put, box, vline, g = G.put, G.box, G.vline, G.g


def down(x, y1, y2, label):
    """부모(위) → 자식(아래) 선. y1은 부모 상자의 밑줄."""
    g[y1][x] = "┬"
    vline(x, y1 + 1, y2 - 1)
    g[y2][x] = "▼"
    put(x + 2, (y1 + y2) // 2, label)


# ① 슈퍼타입 기준 (지금)
put(0, 0, "① 슈퍼타입 기준 (지금)")
box(0, 2, 44, ["orders 주문",
               "order_id PK",
               "member_id 선택 (비회원은 빈칸)",
               "member_linked_at 선택",
               "주문자 4칸 (이름·휴대전화·해시·이메일)",
               "guest_password_hash 선택 *",
               "guest_lookup_failure_count *",
               "guest_lookup_locked_until_at 선택 *",
               "personal_data_removed_at 선택",
               "금액 7칸",
               "* 회원 주문에서는 쓰지 않음(빈칸 또는 0)"])
down(22, 14, 18, "1 : 0..N")
box(0, 19, 44, ["order_item · payment_collection",
                "delivery 등",
                "→ orders 하나만 가리킴 (FK 1개)"])

# ② 서브타입 기준
put(50, 0, "② 서브타입 기준")
box(50, 2, 21, ["member_order", "회원주문", "order_id PK", "member_id 필수", "주문자 4칸", "금액 7칸"])
box(73, 2, 23, ["guest_order", "비회원주문", "order_id PK", "주문자 4칸", "조회 3칸", "금액 7칸"])
down(60, 9, 13, "1 : 0..N")
down(84, 9, 13, "1 : 0..N")
box(50, 14, 46, ["order_item 주문상품",
                 "member_order_id 선택 ┐ 둘 중 하나만",
                 "guest_order_id  선택 ┘ 채움 (상호배타)"])
put(50, 20, "payment · delivery 도 FK가 2개씩")

# ③ 슈퍼타입/서브타입
put(100, 0, "③ 슈퍼타입/서브타입")
box(100, 2, 44, ["orders 주문", "order_id PK", "member_id 선택", "member_linked_at 선택", "주문자 4칸",
                 "personal_data_removed_at 선택", "금액 7칸"])
down(122, 10, 13, "1 : 0..1")
box(100, 14, 44, ["order_guest_access 비회원조회 (새 표)",
                  "order_id PK = FK",
                  "guest_password_hash",
                  "guest_lookup_failure_count",
                  "guest_lookup_locked_until_at",
                  "비회원 주문에만 1줄"])
put(100, 23, "order_item · payment · delivery → orders (FK 1개)")

# 비교
y = 25
for x, lines in [
        (0, ["장점: 표 1개, 조회가 한 표로 끝남",
             "단점: 회원 주문은 3칸을 쓰지 않음",
             "판단: 추천 (비회원만 쓰는 칸이 3개뿐)"]),
        (50, ["장점: 표마다 쓰지 않는 칸이 없음",
              "단점: 주문을 가리키는 표마다 FK 2개,",
              "      가입 뒤 이어붙이면(D224) 줄을 옮김",
              "판단: 비추천"]),
        (100, ["장점: 회원 주문에 빈칸 없음, 지울 때 줄 삭제",
               "단점: 표 1개 늘고 조회 때 두 표를 합쳐 읽음",
               "판단: 가능"])]:
    for i, s in enumerate(lines):
        put(x, y + i, s)

y = 31
put(0, y, "읽는 법")
put(2, y + 1, "▼ : 부모 → 자식(FK를 가진 쪽).  1 : 0..N = 주문 1건에 자식 0줄 이상.  1 : 0..1 = 주문 1건에 비회원조회 0줄 또는 1줄")
put(2, y + 2, "출처: 세 방법은 수업 자료 67쪽 '테이블 설계'(그림 4-1-4, 고객 → 개인·법인). 어느 것을 고를지의 판단은 출처 없음(Claude 생각)")

print(G.save(os.path.join(ROOT, "주문_비회원칸_세방법"), "주문 표의 비회원 칸: 세 가지 방법",
             "자료 67쪽의 슈퍼타입 기준 · 서브타입 기준 · 슈퍼타입/서브타입을 우리 주문 표에 대입(2026-12-03)."))
