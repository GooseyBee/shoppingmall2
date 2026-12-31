"""CRUD 표: 장면마다 각 테이블을 만듦(C)·읽음(R)·고침(U)·지움(D)·개인정보 비움(X) 중 무엇을 하는지(D234).
칸마다 근거(조건 번호·D번호·설명)를 적는다. 근거가 없으면 '출처 없음(Claude 생각)'.
그리고 개인정보 칸이 두 길(탈퇴·철회한 사람 / 탈퇴하지 않은 사람) 모두에서 언젠가 비워지는지 프로그램으로 본다.
실행: python3 docs/generator/crud_matrix.py   결과: docs/reviews/CRUD_표.md
"""
import importlib, os
from collections import defaultdict

HERE = os.path.dirname(os.path.abspath(__file__))
AREAS = ["common", "customer", "product", "order", "payment", "delivery", "admin"]
TB, AREA = {}, {}
for a in AREAS:
    for t in importlib.import_module(a + "_tables").T: TB[t["name"]], AREA[t["name"]] = t, a
NS = "출처 없음(Claude 생각)"

# 장면: (코드, 이름, 길) 길 = 흐름 / W(탈퇴·동의 철회한 사람) / N(탈퇴하지 않은 사람) / 둘(W·N 모두)
SCENES = [
    ("S1", "가입", "흐름"), ("S2", "로그인", "흐름"), ("S3", "장바구니", "흐름"), ("S4", "주문(회원·비회원)", "흐름"),
    ("S5", "결제·입금", "흐름"), ("S6", "미결제 기한 취소", "흐름"), ("S7", "출고·배송", "흐름"), ("S8", "구매확정", "흐름"),
    ("S9", "반품", "흐름"), ("S10", "교환", "흐름"), ("S11", "비회원 조회·이어붙이기", "흐름"),
    ("P1", "정기 정리(기간 지난 것)", "둘"),
    ("W1", "탈퇴(즉시)", "W"), ("W2", "주문이 끝나 분리보관(탈퇴·철회)", "W"), ("W3", "분리보관 기한 뒤", "W"),
    ("N1", "주문이 끝나고 5년(탈퇴 안 함)", "N"),
]
# 칸: (장면, 테이블) → (동작, 근거, 비우는 칸들)  비우는 칸: "행"이면 줄을 지움
C = {}
def put(s, t, op, src, cols=()):
    """장면 s에서 테이블 t에 하는 일(op: C·R·U·D·X)과 근거(src), 관련 칸(cols)을 CRUD 표 C에 적는다."""
    assert t in TB, t; C[(s, t)] = (op, src, tuple(cols))

# ── 흐름 ──
put("S1", "member", "C", "member 설명 '생김: 가입할 때'"); put("S1", "member_login", "C", "member_login 생김")
put("S1", "member_password", "C", "member_password 생김(아이디 가입)"); put("S1", "member_verification", "CU", "member_verification 생김(가입 인증)")
put("S1", "member_terms_agreement", "C", "member_terms_agreement 생김(가입)"); put("S1", "member_status_history", "C", "member_status_history 생김(가입)")
put("S1", "member_grade_history", "C", "member_grade_history 생김(가입)"); put("S1", "terms", "R", "가입 때 약관을 보여 줌(" + NS + ")")
put("S1", "member_grade", "R", "기본 등급(member_grade 규칙 '기본 등급')"); put("S1", "member_address", "C", "member_address 생김(가입 때 주소)")
put("S2", "login_history", "C", "login_history 생김"); put("S2", "member_password", "RU", "실패 횟수·잠금(member_password)")
put("S2", "member", "U", "last_login_at"); put("S2", "member_login", "R", "로그인 수단")
put("S3", "cart", "CU", "cart 생김"); put("S3", "cart_item", "CUD", "cart_item 생김, 수량 변경·빼기"); put("S3", "product_variant", "R", "담는 단품")
put("S4", "orders", "C", "주문하기"); put("S4", "order_item", "C", "주문상품 1개 이상(조건 28)"); put("S4", "order_item_status_history", "C", "첫 이력")
put("S4", "order_address", "C", "주문배송지(조건 28)"); put("S4", "guest_order", "C", "비회원만(guest_order 생김)"); put("S4", "order_terms_agreement", "C", "비회원 약관 3줄(조건 31)")
put("S4", "order_policy", "R", "주문일시의 정책(조건 83)"); put("S4", "member", "R", "회원 주문자 정보(D227)"); put("S4", "member_address", "R", "배송지 고르기")
put("S4", "cart_item", "D", "주문한 상품 빼기(" + NS + ")"); put("S4", "payment_collection", "C", "ORDER 수납(D220)"); put("S4", "payment", "C", "결제 시도")
put("S4", "product_variant", "RU", "단품·가격, 잡아 둔 개수 늘림(조건 240, D247)"); put("S4", "product_price_history", "R", "주문 당시 가격(D88)"); put("S4", "delivery_fee_policy", "R", "배송비")
put("S4", "extra_delivery_fee_area", "R", "도서산간 추가배송비"); put("S4", "payment_policy", "R", "결제 기한")
put("S5", "payment", "U", "승인"); put("S5", "payment_card", "C", "수단별 상세(조건 108)"); put("S5", "payment_virtual_account", "CU", "가상계좌 발급·입금")
put("S5", "payment_easy", "C", "수단별 상세(조건 108)"); put("S5", "payment_provider_merchant", "R", "지금 쓰는 상점(조건 236)"); put("S5", "payment_provider_notification", "C", "입금 통지(D183)"); put("S5", "payment_provider_request", "C", "승인·가상계좌 발급 요청(D242)"); put("S5", "payment_collection", "U", "완료")
put("S5", "order_item", "U", "PREPARING"); put("S5", "order_item_status_history", "C", "상태 변경"); put("S5", "cash_receipt", "C", "현금영수증")

put("S6", "order_item", "U", "CANCELED"); put("S6", "order_item_status_history", "C", "상태 변경"); put("S6", "payment", "U", "만료")
put("S6", "payment_collection", "U", "취소"); put("S6", "product_variant", "U", "잡아 둔 개수 되돌림(조건 38)")
put("S7", "delivery", "C", "송장 출력(delivery 설명)"); put("S7", "product_variant", "U", "잡아 둔·창고 개수 뺌(조건 243, D251)"); put("S7", "stock_change_history", "C", "OUT 출고(조건 243)"); put("S7", "delivery_item", "C", "송장에 담은 상품"); put("S7", "carrier", "R", "택배사")
put("S7", "order_item", "U", "SHIPPING·DELIVERED"); put("S7", "order_item_status_history", "C", "상태 변경"); put("S7", "escrow_delivery", "C", "에스크로 배송 등록")
put("S7", "delivery_issue", "C", "배송 문제"); put("S7", "order_address", "R", "받는 곳 복사(D160)"); put("S7", "holiday", "R", "영업일 계산(" + NS + ")")
put("S8", "order_item", "U", "CONFIRMED(조건 39)"); put("S8", "order_item_status_history", "C", "상태 변경"); put("S8", "order_policy", "R", "자동 확정 일수(조건 83)")
put("S9", "return_request", "C", "반품 신청"); put("S9", "product_variant", "U", "도착 때 창고·묶인 개수 늘림, 검수 뒤 풂(조건 244·245)"); put("S9", "stock_change_history", "C", "RTN·RTN_OK·RTN_BACK(조건 244·245)"); put("S9", "return_item", "C", "반품상품"); put("S9", "return_image", "C", "사진(RFD-03)")
put("S9", "return_request_status_history", "C", "상태 변경"); put("S9", "delivery", "C", "회수 송장 PICKUP"); put("S9", "refund", "C", "환불"); put("S9", "refund_item", "C", "환불상품")
put("S9", "payment_cancel", "C", "결제 취소"); put("S9", "payment_provider_request", "C", "취소 요청(D242)"); put("S9", "order_item", "U", "RETURNED"); put("S9", "return_policy", "R", "반품 배송비")
put("S10", "return_request", "C", "교환 신청(EXCHANGE)"); put("S10", "payment_collection", "C", "교환 왕복 배송비(D220)"); put("S10", "delivery", "C", "회수·교환품 송장")
put("S10", "delivery_item", "C", "교환 단품(D206)"); put("S10", "product_variant", "U", "교환 단품 잡아 둠(조건 245, D255)"); put("S10", "stock_change_history", "C", "RTN·OUT(조건 244·243)"); put("S10", "order_item", "U", "EXCHANGED")
put("S11", "guest_order", "RUD", "조회 실패 횟수(조건 40), 이어붙이면 줄 지움(조건 226)", ["행"]); put("S11", "orders", "U", "member_id·member_linked_at(D224)")

# ── 정기 정리 ──
put("P1", "login_history", "D", "로그인 3개월 뒤 삭제(D266)", ["행"])
put("P1", "member_verification", "D", "만료 3개월 뒤 삭제(D266)", ["행"])
put("P1", "member", "X", "탈퇴휴대전화해시 30일 뒤(D75)", ["withdrawn_phone_hash"])
put("P1", "refund", "X", "환불 마친 날 + 90일(조건 151)", ["refund_account_number", "refund_account_holder_name"])
put("P1", "payment_provider_notification", "X", "예정일 지나면 원문 비움(조건 124)", ["notification_raw_text"])
put("P1", "payment", "X", "결제 90일 뒤 IP 비움(조건 238, D245)", ["payment_ip_address"])
put("P1", "payment_provider_request", "X", "예정일 지나면 원문 비움(조건 124, D242)", ["provider_request_raw_text", "provider_response_raw_text"])
put("P1", "cart", "D", "비회원 장바구니 만료(조건 11)", ["행"])
put("P1", "payment_virtual_account", "X", "미결제 주문 파기 30일(조건 132)", ["virtual_account_number", "depositor_name"])
put("P1", "admin_access_log", "D", "2년 지나면 삭제(조건 263, D273)", ["행"])
put("P1", "admin_permission_change_history", "D", "3년 지나면 삭제(조건 259)", ["행"])
put("P1", "admin", "X", "중지 3년 뒤 이름을 '퇴사자'로, 2단계 인증 값 비움(조건 251, D279)", ["admin_name", "two_factor_secret", "two_factor_created_at"])

# ── 탈퇴·철회한 사람(W) ──
for t in ("member_login", "member_password", "member_address", "member_verification", "product_like", "wishlist", "restock_alert", "cart"):
    put("W1", t, "D", "탈퇴 처리 때 함께 삭제(D75)" if t != "cart" else "탈퇴하면 삭제(조건 11)", ["행"])
put("W1", "member", "U", "WITHDRAWN, 진행 중 주문이 없으면 바로 비움(D231)")
put("W1", "member_status_history", "C", "상태 변경"); put("W1", "member_change_history", "X", "이전값·이후값 비움(D75)", ["previous_value", "changed_value"])
put("W2", "member", "X", "마지막 주문이 끝날 때 비움(D231)", ["member_name", "mobile_phone_number", "mobile_phone_hash", "email", "email_hash"])
put("W2", "order_archive", "C", "주문자·받는 사람 복사(조건 41, D227)"); put("W2", "order_address", "D", "옮기면 삭제(조건 41)", ["행"])
put("W2", "guest_order", "D", "옮기면 삭제(조건 226)", ["행"]); put("W2", "orders", "U", "개인정보제거일시(조건 41)")
put("W2", "delivery", "X", "수령인 칸·배송메시지 비움(조건 183, D235)", ["recipient_name", "recipient_mobile_phone_number", "recipient_phone_number", "base_address", "detail_address", "delivery_message"])
put("W2", "delivery_archive", "C", "송장 수령인 옮김(조건 183)")
put("W2", "return_request", "X", "회수지 비움(조건 205)", ["pickup_recipient_name", "pickup_recipient_mobile_phone_number", "pickup_recipient_phone_number", "pickup_base_address", "pickup_detail_address"])
put("W2", "payment_virtual_account", "X", "계좌번호 옮기고 비움(조건 129)", ["virtual_account_number", "depositor_name"])
put("W2", "payment_archive", "C", "가상계좌 옮김(조건 129)")
put("W2", "payment_provider_notification", "X", "탈퇴·철회하면 원문 비움(조건 124)", ["notification_raw_text"])
put("W2", "payment", "X", "탈퇴·철회하면 IP 비움(조건 238, D245)", ["payment_ip_address"])
put("W2", "payment_provider_request", "X", "탈퇴·철회하면 원문 비움(조건 124, D242)", ["provider_request_raw_text", "provider_response_raw_text"])
put("W2", "refund", "X", "탈퇴하면 환불 마친 뒤 곧바로 비움(조건 151)", ["refund_account_number", "refund_account_holder_name"])
put("W2", "order_terms_agreement", "U", "철회일시(D135, 비회원)")
for t in ("order_archive", "delivery_archive", "payment_archive"):
    put("W3", t, "D", "보존기한일자가 지나면 삭제", ["행"])

# ── 탈퇴하지 않은 사람(N) ──
put("N1", "order_address", "D", "끝나고 5년 뒤 지움(조건 54, D228)", ["행"]); put("N1", "guest_order", "D", "끝나고 5년 뒤 지움(조건 54)", ["행"])
put("N1", "orders", "U", "개인정보제거일시(조건 54)")
put("N1", "delivery", "X", "수령인 칸·배송메시지 비움(조건 54, D235)", ["recipient_name", "recipient_mobile_phone_number", "recipient_phone_number", "base_address", "detail_address", "delivery_message"])
put("N1", "return_request", "X", "회수지 비움(조건 54·205, D235)", ["pickup_recipient_name", "pickup_recipient_mobile_phone_number", "pickup_recipient_phone_number", "pickup_base_address", "pickup_detail_address"])
PAYX = {"payment": ["payment_failure_content"], "payment_cancel": ["cancel_reason_content", "cancel_failure_content"],
        "payment_hold": ["hold_reason_content", "release_reason_content"], "payment_provider_notification": ["process_failure_content"],
        "cash_receipt": ["masked_issue_number", "issue_failure_content"], "payment_card": ["masked_card_number"]}
PAYX.update({"order_item_status_history": ["change_reason_content"], "order_memo": ["memo_content"], "escrow_delivery": ["request_failure_content"],
             "delivery_issue": ["handling_content", "carrier_check_content"], "return_request": ["return_reason_content"],
             "return_item": ["inspection_reject_reason_content"], "return_request_status_history": ["change_reason_content"]})  # 조건 228(D236)
for s in ("W2", "N1"): put(s, "return_image", "D", "사진 파일과 줄을 지움(조건 229, D236)", ["행"])
for t, cols in PAYX.items():
    for s in ("W2", "N1"):
        old = C.get((s, t)); put(s, t, "X", ((old[1] + " / ") if old else "") + "파기할 때 글·가린 번호 바꿈(조건 131·145·228, D235·D236)", (old[2] if old else ()) + tuple(cols))

# '개인정보를 파기할 때' 글을 바꾸는 규칙(때가 장면에 매여 있지 않음) → 확인 필요로만 표시
WHEN_UNSET = {}  # order_memo 설명 "개인정보를 파기할 때만 내용을 바꾼다"(때가 장면에 매여 있지 않음)

# 개인정보 칸: 관리자가 만드는 기준 표·상품 표는 뺌
MASTER = {"code_group", "code", "holiday", "member_grade", "terms", "product", "product_image", "display_group", "product_notice",
          "common_notice", "carrier", "extra_delivery_fee_area", "order_item",
          "admin_role", "admin_permission"}  # 관리자 역할·권한 이름은 사람 정보가 아님(D281)
PD_DOM = {"암호문", "해시값", "전화번호", "IP주소", "긴암호문", "가린번호", "URL"}
NOT_PD = {"sales_slip_url", "cash_receipt_url", "admin_password_hash"}  # 영수증 주소는 개인정보로 보지 않음(D236, 출처 없음). 퇴사 관리자의 비밀번호 해시는 이름을 지운 뒤 사람을 알아볼 수 없고 계정이 남아 비울 수 없음(D281, 출처 없음(Claude 생각))
def personal(t):
    """테이블 t에서 개인정보로 보는 칸 이름 목록을 돌려준다(개인정보 도메인, _content·_name으로 끝나는 칸 등)."""
    return [c[1] for c in TB[t]["cols"] if c[1] not in NOT_PD and (c[4] in PD_DOM or c[1].endswith("_content") or c[1].endswith("_name") and c[4] != "코드")]
ARCH = {"order_archive", "delivery_archive", "payment_archive"}
MEMBER_ONLY = {"member", "member_login", "member_password", "member_address", "member_verification", "member_change_history",
               "login_history", "product_like", "wishlist", "restock_alert"}

def covered(t, path):
    """테이블 t의 칸 가운데, 길(path)이나 '둘' 모두에 속한 장면에서 다룬 칸들을 모아 돌려준다."""
    got = set()
    for (s, tt), (op, src, cols) in C.items():
        if tt != t: continue
        p = next(x[2] for x in SCENES if x[0] == s)
        if p in (path, "둘"): got |= set(cols)
    return got

lines, gaps, unset = [], [], []
for t in TB:
    if t in MASTER: continue
    pc = personal(t)
    if not pc: continue
    for path, label in (("W", "탈퇴·철회"), ("N", "탈퇴 안 함")):
        if path == "N" and (t in MEMBER_ONLY or t in ARCH): continue  # 회원이 남아 있는 동안은 쓰는 정보 / 분리보관은 W에서만 생김
        got = covered(t, path)
        if "행" in got: continue
        left = [c for c in pc if c not in got]
        later = [c for c in left if c in WHEN_UNSET.get(t, [])]
        left = [c for c in left if c not in later]
        if left: gaps.append((t, label, left))
        if later: unset.append((t, label, later))

# 테이블별: 만드는 장면이 있는지
noc = [t for t in TB if not any(op.find("C") >= 0 for (s, tt), (op, _, _) in C.items() if tt == t)]

# ── md ──
out = ["# CRUD 표 (D234)", "",
       "장면마다 각 테이블에 하는 일: C 만듦 · R 읽음 · U 고침 · D 지움 · X 개인정보 칸 비움. 칸마다 근거는 아래 '근거' 절에 있다.",
       f"생성기: `docs/generator/crud_matrix.py`. 근거가 없는 칸은 '{NS}'.", "",
       "## 1. 자동 점검 결과", "",
       "### 개인정보가 끝까지 남는 칸 (어느 장면에서도 비우지 않음)", "", "| 테이블 | 길 | 남는 칸 |", "|---|---|---|"]
out += [f"| {t} | {l} | {', '.join(c)} |" for t, l, c in gaps] or ["| (없음) | | |"]
out += ["", "### 비우는 규칙은 있으나 '언제'가 장면에 매여 있지 않은 칸 (order_memo)", "", "| 테이블 | 길 | 칸 |", "|---|---|---|"]
out += [f"| {t} | {l} | {', '.join(c)} |" for t, l, c in unset] or ["| (없음) | | |"]
out += ["", "### 만드는 장면이 없는 테이블 (관리자가 미리 등록하는 기준 표는 정상)", "", ", ".join(noc), ""]
out += ["## 2. CRUD 표", ""]
groups = [[s for s in SCENES if s[2] == "흐름"][:6], [s for s in SCENES if s[2] == "흐름"][6:], [s for s in SCENES if s[2] != "흐름"]]
for a in AREAS:
    out += [f"### {a}", ""]
    for g in groups:
        rows = [t for t in TB if AREA[t] == a and any((s[0], t) in C for s in g)]
        if not rows: continue
        out += ["| 테이블 | " + " | ".join(f"{s[0]} {s[1]}" for s in g) + " |", "|---" * (len(g) + 1) + "|"]
        out += [f"| {t} | " + " | ".join(C.get((s[0], t), ("",))[0] for s in g) + " |" for t in rows]
        out += [""]
    left = [t for t in TB if AREA[t] == a and not any(tt == t for (_, tt) in C)]
    if left: out += [f"장면에 나오지 않는 표: {', '.join(left)}", ""]
out += ["## 3. 근거", "", "| 장면 | 테이블 | 동작 | 근거 | 비우는 칸 |", "|---|---|---|---|---|"]
for (s, t), (op, src, cols) in C.items(): out.append(f"| {s} | {t} | {op} | {src} | {', '.join(cols)} |")
out += ["", "## 4. 이 표가 보지 못한 것", "",
        "- 장면은 16개입니다. 관리자 화면(상품 등록·진열·정책 변경), 회원정보 변경, 결제 보류, 일부 취소는 넣지 않았습니다.",
        "- 읽음(R)은 대표적인 것만 적었습니다.", "- 개인정보 칸은 도메인(암호문·해시값·전화번호·IP주소·가린번호·URL)과 이름(…_name, …_content)으로 골랐습니다. 법 기준으로 고른 것은 아닙니다."]
P = os.path.join(os.path.dirname(HERE), "reviews", "CRUD_표.md"); open(P, "w").write("\n".join(out) + "\n")
print(f"장면 {len(SCENES)}개, 칸 {len(C)}개 → {P}")
print("끝까지 남는 칸:"); [print(" ", t, l, c) for t, l, c in gaps]
print("때가 안 정해진 칸:"); [print(" ", t, l, c) for t, l, c in unset]
print("만드는 장면 없음:", noc)
