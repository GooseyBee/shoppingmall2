"""결제 테이블 탭 맨 아래의 예시 데이터 표(D120, D156). 주문 예시(example_data)의 주문에 맞춤.
실행: python3 docs/generator/payment_example.py <열린 문서 이름> [테이블 ...]   인자 없이 실행하면 점검만.
눈으로 보는 예시이며 DB 시험이 아님(D116). 사람·번호는 지어낸 값, 대행사는 TOSS_PAYMENTS(D179), 카드사·은행 코드는 토스 기관 코드(D183).
"""
import sys
import datetime as dt
import payment_tables as M, example_data as X
N, TBD = None, "(미정)"
PG = "TOSS_PAYMENTS"  # 대행사는 토스페이먼츠 한 곳(D179)
X.TABLES.update({t["name"]: t for t in M.T})
ORD = {r[0]: dict(zip([c[1] for c in X.TABLES["orders"]["cols"]], r)) for r in X.DATA["orders"]}
ARC = {r[0]: r for r in X.DATA["order_archive"]}
# 일시 글자 t에 n분을 더해 "YYYY-MM-DD HH:MM" 글자로 돌려준다.
def later(t, n): return (dt.datetime.fromisoformat(t) + dt.timedelta(minutes=n)).strftime("%Y-%m-%d %H:%M")
# 시스템 컬럼 4개 값(등록일시, 등록자, 수정일시, 수정자)을 만든다. 수정일시가 없으면 등록일시와 같게 한다.
def sysc(a, u=N, by=N, uby=N): return [a, by, u or a, uby]
D = {t["name"]: [] for t in M.T}
ITEMS = {}
for r in X.DATA["order_item"]: ITEMS.setdefault(r[1], []).append(r)
def escrow(i, o, esc, ok, st):
    """에스크로 키·상태·확정일시(D174). 입금 전에는 거래가 없고, 주문상품이 모두 구매확정이면 그 마지막 일시에 확정"""
    if not (esc and ok): return [N, N, N]
    if st == "CANCELED": return [f"ek{i:02d}", "CANCELED", N]
    its = ITEMS[o]
    if all(r[-5] == "CONFIRMED" for r in its): return [f"ek{i:02d}", "CONFIRMED", max(r[-2] for r in its)]
    return [f"ek{i:02d}", "IN_PROGRESS", N]
def pay(i, o, method, at, steps, ok=N, cancel=0, fail=(N, N), amount=N, by=N, req=N):
    """steps: (상태, 일시, 주체, 작업자)"""
    esc = method in ("TRANSFER", "VIRTUAL_ACCOUNT")
    first = [("READY", at, "CUSTOMER", N)]
    prev = (first + steps)[-1][0]; when = {st: t for st, t, _, _ in first + steps}
    D["payment"].append([i, o, f"pr{i:02d}", PG, N if method == "VIRTUAL_ACCOUNT" and not ok and prev == "READY" else f"pk{i:02d}", method, prev, str(esc).lower(), *escrow(i, o, esc, ok, prev),
        req or ORD[o]["expected_payment_amount"], (amount or req or ORD[o]["expected_payment_amount"]) if ok else N, 0, cancel, N if not ok else str(not esc).lower(), "20" if method == "TRANSFER" else N, at, ok, when.get("FAILED"), when.get("EXPIRED"), *fail,
        f"https://pay.example.com/s/{i}" if ok else N, N, *sysc(at, steps[-1][1], N, by)])
# 결제 상태 단계 '승인중(IN_PROGRESS)'을 고객이 바꾼 한 줄로 만든다.
def go(at): return ("IN_PROGRESS", at, "CUSTOMER", N)
# 결제 상태 단계 '완료(PAID)'를 시스템이 바꾼 한 줄로 만든다.
def paid(t): return ("PAID", t, "SYSTEM", N)
def new(i, m, ok, *more, **k):
    """주문 i의 결제 예시 1건을 더한다. 주문일시에 준비 → 승인중 → 완료(ok 일시) 순서로 상태를 쌓고, more로 뒤 단계를 더한다."""
    at = ORD[i]["ordered_at"]; pay(i, i, m, at, [go(at), paid(ok), *more], ok, **k)
d = "2026-11-25 "
new(1, "CARD", d + "10:05", ("PARTIAL_CANCELED", d + "18:00", "SYSTEM", N), cancel=111200)
new(2, "CARD", d + "10:25")
new(3, "CARD", d + "11:05", ("PARTIAL_CANCELED", d + "16:00", "SYSTEM", N), cancel=38667)
pay(5, 5, "VIRTUAL_ACCOUNT", d + "11:30", [("WAITING_DEPOSIT", d + "11:30", "SYSTEM", N)])
pay(22, 6, "KAKAOPAY", d + "12:00", [go(d + "12:00"), ("FAILED", d + "12:01", "SYSTEM", N)], fail=("LIMIT", "한도 초과"))
pay(24, 6, "KAKAOPAY", d + "12:01", [go(d + "12:01"), paid(d + "12:02"), ("CANCELED", d + "12:02", "SYSTEM", N)], d + "12:02", 30000, amount=30000)
pay(6, 6, "KAKAOPAY", d + "12:02", [go(d + "12:02"), paid(d + "12:03")], d + "12:03")
pay(7, 7, "CARD", d + "12:10", [go(d + "12:10"), ("FAILED", d + "12:11", "SYSTEM", N)], fail=("LIMIT", "한도 초과"))
pay(23, 7, "NAVERPAY", d + "12:20", [("EXPIRED", d + "12:40", "SYSTEM", N)])
# 반품·교환 예시 주문(D212)과 주문 4번의 추가배송비. 번호는 아래에서 시간순으로 다시 붙음
pay(125, 22, "KAKAOPAY", "2026-11-10 10:00", [go("2026-11-10 10:00"), paid("2026-11-10 10:05"), ("PARTIAL_CANCELED", "2026-11-18 16:05", "SYSTEM", N)], "2026-11-10 10:05", 105200)
pay(126, 23, "NAVERPAY", "2026-11-12 11:00", [go("2026-11-12 11:00"), paid("2026-11-12 11:05"), ("CANCELED", "2026-11-17 13:05", "SYSTEM", N)], "2026-11-12 11:05", 223200)
pay(127, 24, "TOSSPAY", "2026-11-13 12:00", [go("2026-11-13 12:00"), paid("2026-11-13 12:05")], "2026-11-13 12:05")
pay(128, 4, "PAYCO", d + "11:10", [go(d + "11:10"), paid(d + "11:10")], d + "11:10")
for i, o, t, m in ((129, 25, "2026-11-17 10:", "TOSSPAY"), (130, 27, "2026-11-18 11:", "KAKAOPAY"), (131, 28, "2026-11-19 12:", "NAVERPAY")): pay(i, o, m, t + "00", [go(t + "00"), paid(t + "05")], t + "05")
new(9, "TRANSFER", "2020-11-10 15:05"); new(10, "CARD", d + "13:05", ("CANCELED", d + "18:40", "SYSTEM", N), cancel=111200); new(11, "TOSSPAY", d + "13:25"); new(12, "CARD", d + "13:45", ("CANCELED", "2026-11-26 10:30", "SYSTEM", N), cancel=87200)
for o, m in ((29, "CARD"), (30, "KAKAOPAY"), (31, "TOSSPAY"), (32, "NAVERPAY"), (33, "CARD"), (34, "CARD"), (35, "PAYCO")): new(o, m, X.DATA["orders"][o - 1][3][:14] + "05")   # 비회원 주문 예시(D227)
OLD = sorted(ARC)
CANCEL15 = X.DATA["order_item"][[r[1] for r in X.DATA["order_item"]].index(15)][-2]
for o in OLD:
    at = ORD[o]["ordered_at"]; ok = later(at, 5)
    s = [("WAITING_DEPOSIT", at, "SYSTEM", N), ("PAID", ok, "PROVIDER", N)]
    if o == 15: s.append(("CANCELED", CANCEL15, "ADMIN", 3))
    pay(o, o, "VIRTUAL_ACCOUNT", at, s, ok, ORD[o]["expected_payment_amount"] if o == 15 else 0, by=3 if o == 15 else N)
    D["payment_virtual_account"].append([o, "88", N, N, ORD[o]["payment_expires_at"], ok, *sysc(at, ARC[o][2])])
    D["payment_archive"].append([o, *ARC[o][1:4], f"{o:014d}", ARC[o][4], *sysc(ARC[o][2])])
D["payment_virtual_account"].insert(0, [5, "81", f"{5:014d}", N, ORD[5]["payment_expires_at"], N, *sysc(d + "11:30")])
# 결제수납(D219~D222): 결제가 있는 주문마다 ORDER 1건 + 교환 왕복 배송비(반품요청 7·9번, delivery_example과 같은 번호·금액)
EXCH = {7: (24, 6000, "2026-11-17 09:00"), 9: (27, 6000, "2026-11-24 09:00")}
pay(132, 24, "CARD", "2026-11-17 09:05", [go("2026-11-17 09:05"), paid("2026-11-17 09:06")], "2026-11-17 09:06", req=6000)   # 반품요청 7번 교환 배송비
XPAY = {132: 7}
D["payment_collection"] = []
for o in sorted({r[1] for r in D["payment"] if r[0] not in XPAY}):
    ps = [r for r in D["payment"] if r[1] == o and r[0] not in XPAY]; sts = {r[6] for r in ps}
    st = "PAID" if sts & {"PAID", "PARTIAL_CANCELED", "CANCELED"} else "PENDING" if sts & {"READY", "IN_PROGRESS", "WAITING_DEPOSIT"} else "CANCELED" if "VOIDED" in sts else "EXPIRED"
    PC = [c[1] for c in M.T[[t["name"] for t in M.T].index("payment")]["cols"]]; ap = PC.index("payment_approved_at")
    done = min(r[ap] for r in ps if r[ap]) if st == "PAID" else N; canc = max(r[-2] for r in ps) if st == "CANCELED" else N
    D["payment_collection"].append([("O", o), o, "ORDER", ORD[o]["expected_payment_amount"], N, st, N, done, canc, N, *sysc(ORD[o]["ordered_at"], max(r[-2] for r in ps) if st != "PENDING" else N)])
for rr, (o, amt, at) in EXCH.items():
    st = "PAID" if rr in XPAY.values() else "PENDING"
    D["payment_collection"].append([("X", rr), o, "EXCHANGE_DELIVERY", amt, rr, st, later(at, 3 * 1440), "2026-11-17 09:06" if st == "PAID" else N, N, 3, *sysc(at, "2026-11-17 09:06" if st == "PAID" else N, 3)])
D["payment_collection"].sort(key=lambda r: (r[-4], str(r[0])))
CID = {r[0]: i for i, r in enumerate(D["payment_collection"], 1)}
for r in D["payment_collection"]: r[0] = CID[r[0]]
COL = {r[0]: r for r in D["payment_collection"]}
for r in D["payment"]: r[1] = CID[("X", XPAY[r[0]])] if r[0] in XPAY else CID[("O", r[1])]
D["payment"].sort()
OF = lambda p: COL[p[1]][1]   # 결제 → 주문(결제수납을 거쳐)
P = {r[0]: r for r in D["payment"]}
for i, part, kind, mon, free in ((1, 397600, "CREDIT", 3, "true"), (2, 87200, "DEBIT", 0, "false"), (6, 35000, "CREDIT", 0, "false"), (3, 116000, "CREDIT", 0, "false"), (10, 111200, "CREDIT", 2, "false"), (12, 87200, "GIFT", 0, "false"), (24, 30000, N, 0, "false"), (125, 111200, "CREDIT", 0, "false"), (126, 223200, "CREDIT", 6, "true"), (127, 63200, "DEBIT", 0, "false"), (128, 3000, "CREDIT", 0, "false"), (130, 63200, "CREDIT", 2, "false"), (131, 220200, "CREDIT", 3, "true")):
    D["payment_card"].append([i, {1: "41", 2: "11", 3: "61", 6: "51", 10: "21", 12: "71", 24: "91"}.get(i, "41"), kind, part, f"1234-****-****-{5677 + i}", mon, free, f"{1233 + i:08d}", *sysc(P[i][18])])
D["payment_card"].append([132, "41", "CREDIT", 6000, "1234-****-****-5809", 0, "false", "00001365", *sysc(P[132][18])])
for i, part, kind in ((29, 63200, "CREDIT"), (33, 87200, "DEBIT"), (34, 223200, "CREDIT")):   # 비회원 주문 예시(D227)
    D["payment_card"].append([i, "41", kind, part, f"1234-****-****-{5677 + i}", 0, "false", f"{1233 + i:08d}", *sysc(P[i][18])])
D["payment_easy"] = [[i, a, b, *sysc(P[i][18])] for i, a, b in ((6, 0, 0), (11, 60200, 3000), (24, 0, 0), (125, 0, 0), (126, 0, 0), (127, 0, 0), (128, 0, 0), (129, 84200, 3000), (130, 0, 0), (131, 0, 3000), (30, 42000, 0), (31, 111200, 0), (32, 79000, 0), (35, 42000, 0))]   # 0 = 카드로 냄(카드 표에 금액)
def cancel(i, p, amt, left, st, rsn, who, t, w=N, n=1, f=(N, N), txt=N):
    """결제취소(payment_cancel) 예시 한 줄을 더한다. 상태가 DONE이면 완료 일시·키를 채우고, 아니면 비워 둔다."""
    done = t if st == "DONE" else N
    D["payment_cancel"].append([i, p, N, f"cr{i:02d}", f"ck{i:02d}" if done else N, amt, left, 0 if done else N, 0 if done else N, st, "COMPLETED" if done and P[p][5] == "VIRTUAL_ACCOUNT" else N, rsn, txt, who, w, t, done, n, *f, *sysc(t, t, w, w)])
cancel(1, 1, 111200, 286400, "DONE", "CUSTOMER", "CUSTOMER", d + "18:00")
cancel(2, 3, 38667, 77333, "DONE", "CUSTOMER", "CUSTOMER", d + "16:00", n=2, f=("TIMEOUT", "응답 없음"))
cancel(3, 15, 42000, 0, "DONE", "OUT_OF_STOCK", "ADMIN", CANCEL15, 3)
cancel(4, 24, 30000, 0, "DONE", "AMOUNT_MISMATCH", "SYSTEM", d + "12:02")
cancel(5, 2, 87200, N, "FAILED", "CUSTOMER", "CUSTOMER", d + "18:10", n=3, f=("BANK_ERROR", "카드사 점검 중"))
cancel(6, 11, 63200, N, "REQUESTED", "ETC", "ADMIN", d + "18:20", 3, txt="고객 전화 요청")
cancel(7, 125, 105200, 6000, "DONE", "RETURN", "ADMIN", "2026-11-18 16:05", 3)   # 반품요청 5번: 111,200 − 반품 배송비 3,000 − 처음 배송비 3,000
cancel(8, 126, 223200, 0, "DONE", "RETURN", "ADMIN", "2026-11-17 13:05", 3)
cancel(9, 10, 111200, 0, "DONE", "FRAUD", "ADMIN", d + "18:40", 3, txt="주문자와 카드 주인이 달라 확인했으나 연락이 안 됨")
cancel(10, 12, 87200, 0, "DONE", "CUSTOMER", "CUSTOMER", "2026-11-26 10:30")
cancel(11, 129, 87200, N, "REQUESTED", "RETURN", "ADMIN", "2026-11-25 15:00", 3)   # 반품요청 8번: 불량, 창고 도착 뒤 환불 요청     # 반품요청 4번: 파손, 우리 책임이라 전액
# 결제보류(payment_hold) 예시 한 줄을 더한다. b(해제일시)가 있으면 해제한 관리자도 채운다.
def hold(i, p, a, why, b=N, rel=N): D["payment_hold"].append([i, p, a, 3, why, b, 3 if b else N, rel, *sysc(a, b, 3, 3)])
hold(1, 12, d + "14:00", "도난 카드 의심", d + "15:00", "본인 사용 확인"); hold(2, 2, d + "10:30", "같은 카드로 잇따라 결제", d + "10:50", "고객과 통화해 확인")
hold(3, 10, d + "13:10", "주문자와 카드 주인이 다름", d + "18:40", "결제를 취소해 보류를 끝냄"); hold(4, 2, d + "17:00", "카드사에서 확인 요청")
for i, p_, a, why, b, rel in ((5, 125, "2026-11-10 10:10", "배송지가 자주 바뀐 계정", "2026-11-10 11:00", "고객과 통화해 확인"), (6, 126, "2026-11-12 11:10", "고액 결제", "2026-11-12 11:40", "같은 카드로 예전에 산 기록 확인"),
                              (7, 127, "2026-11-13 12:10", "해외 접속에서 결제", "2026-11-13 13:00", "고객이 여행 중이라고 확인"), (8, 129, "2026-11-17 10:10", "짧은 시간에 결제를 여러 번 시도", "2026-11-17 10:40", "고객과 통화해 확인"),
                              (9, 130, "2026-11-18 11:10", "새로 가입한 계정의 결제", "2026-11-18 11:30", "본인 인증 확인"), (10, 131, "2026-11-19 12:10", "고액 결제", "2026-11-19 13:00", "같은 카드로 예전에 산 기록 확인")):
    hold(i, p_, a, why, b, rel)
def noti(i, p, typ, t, st, raw="(암호문)", n=1, fail=N, upd=N):
    """결제대행사 알림(payment_provider_notification) 예시 한 줄을 더한다. 원문 보관기한은 받은 일시 + 90일."""
    D["payment_provider_notification"].append([i, p, PG, f"nk{i:02d}", typ, raw, t, n, st, t if st == "DONE" else N, fail, later(t, 90 * 1440), *sysc(t, upd)])
noti(1, 1, "PAYMENT", d + "10:05", "DONE"); noti(2, 3, "PAYMENT", d + "11:05", "DONE", n=3, upd=d + "11:09")
noti(3, 8, "DEPOSIT", P[8][18], "DONE", N, upd=ARC[8][2]); noti(4, 14, "DEPOSIT", P[14][18], "DONE", N, upd=ARC[14][2])
noti(5, N, "PAYMENT", d + "12:30", "UNMATCHED"); noti(6, 6, "PAYMENT", d + "12:03", "DONE"); noti(7, 24, "PAYMENT", d + "12:02", "DONE")
noti(8, 3, "PAYMENT", d + "16:00", "DONE"); noti(9, 1, "PAYMENT", d + "18:00", "FAILED", fail="서명이 맞지 않음"); noti(10, 11, "ETC", d + "18:20", "RECEIVED")
def receipt(i, p, t, amt, tel, st="DONE", c=N, o=N, use="INCOME"):
    """현금영수증(cash_receipt) 예시 한 줄을 더한다. o(원래 영수증)가 있으면 취소 발급, 없으면 발급으로 적는다."""
    ok = st == "DONE"
    D["cash_receipt"].append([i, p, c, o, f"cq{i:02d}", use, "CANCEL" if o else "ISSUE", tel, amt, st, f"rk{i:02d}" if ok else N, f"ta{i:02d}" if ok else N, f"https://pay.example.com/r/{i}" if ok else N, t, t if ok else N, N if ok else "INVALID_NUMBER", N if ok else "발급번호를 확인할 수 없음", *sysc(t)])
receipt(1, 9, P[9][18], 79000, "010-****-0099"); receipt(2, 8, P[8][18], 111200, "010-****-0006")
receipt(3, 13, P[13][18], 42000, "123-**-***01", use="EXPENSE"); receipt(4, 14, P[14][18], 42000, "010-****-0009")
receipt(5, 15, P[15][18], 42000, "010-****-0009"); receipt(6, 15, CANCEL15, 42000, "010-****-0009", c=3, o=5)
receipt(7, 19, P[19][18], 42000, "010-****-0019"); receipt(8, 17, P[17][18], 42000, "010-****-0010", "FAILED")
receipt(9, 17, later(P[17][18], 10), 42000, "010-****-0010"); receipt(10, 18, P[18][18], 42000, "010-****-0011")
FIRST = ["CARD", "TRANSFER", "VIRTUAL_ACCOUNT", "KAKAOPAY", "TOSSPAY", "PAYCO", "NAVERPAY"]
D["payment_policy"] = [[i, m, "2020-01-01 00:00", 30, 30 if m == "VIRTUAL_ACCOUNT" else N, *sysc("2019-12-20 10:00", N, 3, 3)] for i, m in enumerate(FIRST, 1)] + \
    [[8, "VIRTUAL_ACCOUNT", "2026-11-20 00:00", 30, 1440, *sysc("2026-11-10 10:00", N, 3, 3)], [9, "CARD", "2027-01-01 00:00", 20, N, *sysc("2026-11-24 10:00", N, 3, 3)], [10, "VIRTUAL_ACCOUNT", "2027-01-01 00:00", 30, 2880, *sysc("2026-11-24 10:00", N, 3, 3)]]

# 번호는 DB가 자동으로 붙이므로 시간순(D157)
def renumber(t, at, own, refs):
    rows = sorted(D[t], key=lambda r: (r[at], r[0])); m = {r[0]: i for i, r in enumerate(rows, 1)}
    D[t] = rows
    for r in rows:
        for k, pre in own.items():
            if r[k] is not N and str(r[k]).startswith(pre): r[k] = f"{pre}{m[r[0]]:02d}" if "/" not in pre else f"{pre}{m[r[0]]}"
        r[0] = m[r[0]]
    for t2, k in refs:
        for r in D[t2]:
            if r[k] is not N: r[k] = m[r[k]]
    return m
cols = lambda t: [c[1] for c in X.TABLES[t]["cols"]]
ix = lambda t, c: cols(t).index(c)
renumber("payment", ix("payment", "payment_requested_at"), {2: "pr", 4: "pk", ix("payment", "provider_escrow_key"): "ek", ix("payment", "sales_slip_url"): "https://pay.example.com/s/"}, [(t, cols(t).index("payment_id")) for t in D if t != "payment" and "payment_id" in cols(t)])
for t in ("payment_card", "payment_virtual_account", "payment_easy", "payment_archive"): D[t].sort()
renumber("payment_cancel", ix("payment_cancel", "cancel_requested_at"), {3: "cr", 4: "ck"}, [("cash_receipt", 2)])
# 환불(D185): 금액이 달라 바로 취소한 것(AMOUNT_MISMATCH)을 빼고 결제취소마다 환불 1건, 주문상품은 예시 주문에서 금액이 맞는 것
def bday(t, n):
    d = dt.datetime.fromisoformat(t)
    while n:
        d += dt.timedelta(days=1); n -= d.weekday() < 5
    return d.strftime("%Y-%m-%d %H:%M")
IT = {1: [3], 3: [10], 15: [18], 2: [4], 11: [14], 22: [25], 23: [26], 10: [13], 12: [15], 25: [28]}
# 반품 환불(D197): 주문 → (반품요청번호, 반품도착일시, 반품 배송비 차감, 처음 배송비 차감). 반품요청 번호는 delivery_example과 같음
RET = {22: (5, "2026-11-18 14:00", 3000, 3000), 23: (4, "2026-11-17 11:00", 0, 0), 25: (8, "2026-11-25 11:00", 0, 0)}
OI = {r[0]: r for r in X.DATA["order_item"]}
C = {c: k for k, c in enumerate(cols("payment_cancel"))}
for x in D["payment_cancel"]:
    if x[C["cancel_reason_code"]] == "AMOUNT_MISMATCH": continue
    p = {r[0]: r for r in D["payment"]}[x[1]]; o = OF(p); items = [OI[k] for k in IT[o]]; part = sum(r[14] for r in items); ship = x[C["cancel_amount"]] - part
    rid = len(D["refund"]) + 1; at = x[C["cancel_requested_at"]]; st = {"DONE": "DONE", "FAILED": "IN_PROGRESS", "REQUESTED": "IN_PROGRESS"}[x[C["cancel_status_code"]]]
    va = p[5] == "VIRTUAL_ACCOUNT"; old = o in ARC
    rr, arrived, ret, init = RET.get(o, (N, at, 0, 0))
    if rr: ship = 0
    D["refund"].append([rid, o, rr, x[C["cancel_reason_code"]] if x[C["cancel_reason_code"]] != "ETC" else "CUSTOMER", part, ship, ret, init, 0, x[C["cancel_amount"]], bday(arrived, 3), st,
        ("88" if not old else N) if va else N, ("(암호문)" if not old else N) if va else N, ("(암호문)" if not old else N) if va else N, at,
        x[C["cancel_completed_at"]] if st == "DONE" else N, x[C["worker_id"]], *sysc(at, x[-2], x[C["worker_id"]], x[C["worker_id"]])])
    for r in items: D["refund_item"].append([rid, r[0], r[8], r[14], *sysc(at)])
    x[C["refund_id"]] = rid
renumber("payment_hold", 2, {}, [])
renumber("payment_provider_notification", 6, {3: "nk"}, [])
renumber("cash_receipt", ix("cash_receipt", "issue_requested_at"), {4: "cq", ix("cash_receipt", "provider_receipt_key"): "rk", ix("cash_receipt", "tax_approval_number"): "ta", ix("cash_receipt", "cash_receipt_url"): "https://pay.example.com/r/"}, [("cash_receipt", 3)])
P = {r[0]: r for r in D["payment"]}
# 결제대행사요청(D242): 번호를 다시 붙인 뒤의 결제·취소에서 만든다. 응답 없음 1건은 재조회로 확정(조건 233)
PR, Cx = {c: k for k, c in enumerate(cols("payment"))}, {c: k for k, c in enumerate(cols("payment_cancel"))}
def req(p, typ, t, res, c=N, code=N, back=0):
    """결제대행사 요청 기록(payment_provider_request) 예시 한 줄을 더한다. 보관기한이 지난 원문과 응답 없는 줄의 응답은 비운다."""
    gone = later(t, 90 * 1440) < "2026-12-04"   # 기한이 지난 원문은 비움(조건 124)
    D["payment_provider_request"].append([0, p, c, typ, N if gone else "(암호문)", N if res == "NO_RESPONSE" or gone else "(암호문)", code, res, t, N if res == "NO_RESPONSE" else later(t, back), later(t, 90 * 1440), *sysc(t)])
ok = [r for r in D["payment"] if r[PR["payment_approved_at"]] and r[PR["payment_method_code"]] != "VIRTUAL_ACCOUNT"]
lost = ok[1]
for r in ok[:6]:
    if r is lost: continue
    req(r[0], "APPROVE", r[PR["payment_requested_at"]], "SUCCESS")
t = lost[PR["payment_requested_at"]]; req(lost[0], "APPROVE", t, "NO_RESPONSE"); req(lost[0], "LOOKUP", later(t, 1), "SUCCESS")
bad = next(r for r in D["payment"] if r[PR["payment_failure_code"]])
req(bad[0], "APPROVE", bad[PR["payment_requested_at"]], "FAILED", code=bad[PR["payment_failure_code"]])
va = next(r for r in D["payment"] if r[PR["payment_method_code"]] == "VIRTUAL_ACCOUNT")
req(va[0], "VIRTUAL_ACCOUNT", va[PR["payment_requested_at"]], "SUCCESS")
for c in [c for c in D["payment_cancel"] if c[Cx["cancel_status_code"]] in ("DONE", "FAILED")][:3]:
    ok_ = c[Cx["cancel_status_code"]] == "DONE"
    req(c[Cx["payment_id"]], "CANCEL", c[Cx["cancel_requested_at"]], "SUCCESS" if ok_ else "FAILED", c[0], N if ok_ else c[Cx["cancel_failure_code"]])
# 결제대행사상점(D244): 예시는 10줄 규칙(D237)에 맞춰 토스 상점아이디가 9번 바뀐 것으로 둠. 결제·통지는 그 일시의 상점을 가리킴(조건 236)
MER = [("2014-01-01 00:00", "2015-07-01 00:00"), ("2015-07-01 00:00", "2017-01-01 00:00"), ("2017-01-01 00:00", "2018-01-01 00:00"), ("2018-01-01 00:00", "2019-01-01 00:00"),
       ("2019-01-01 00:00", "2020-07-01 00:00"), ("2020-07-01 00:00", "2023-01-01 00:00"), ("2023-01-01 00:00", "2025-01-01 00:00"), ("2025-01-01 00:00", "2026-01-01 00:00"),
       ("2026-01-01 00:00", "2026-11-01 00:00"), ("2026-11-01 00:00", N)]
D["payment_provider_merchant"] = [[k, PG, f"shopmid{k:02d}", a_, b_, *sysc(a_, b_, 3, 3 if b_ else N)] for k, (a_, b_) in enumerate(MER, 1)]
# 일시 t에 쓰던 대행사 상점(MER 목록의 몇 번째인지) 번호를 찾아 돌려준다.
def mer(t): return next(k for k, (a_, b_) in enumerate(MER, 1) if a_ <= t and (b_ is N or t < b_))
for r in D["payment"]: r[PR["payment_provider_merchant_id"]] = mer(r[PR["payment_requested_at"]])
for r in D["payment"]: r[PR["payment_ip_address"]] = f"203.0.113.{r[0] % 250 + 1}" if later(r[PR["payment_requested_at"]], 90 * 1440) >= "2026-12-04" else N   # 90일 지나면 비움(조건 238)
NX = {c: k for k, c in enumerate(cols("payment_provider_notification"))}
for r in D["payment_provider_notification"]: r[NX["payment_provider_merchant_id"]] = mer(r[NX["notification_received_at"]])
D["payment_provider_request"].sort(key=lambda r: r[8])
for k, r in enumerate(D["payment_provider_request"], 1): r[0] = k

def check():
    """결제 예시 데이터가 설계 규칙에 맞는지 assert로 점검한다(줄 길이·필수 칸·PK 중복·FK·조건 번호별 규칙). 끝에 표마다 줄 수를 출력한다."""
    R = {}
    for t in M.T:
        cs = [c[1] for c in t["cols"]]; R[t["name"]] = rs = [dict(zip(cs, r)) for r in D[t["name"]]]
        assert all(len(r) == len(cs) for r in D[t["name"]]), t["name"]
        for r in rs:
            for c in t["cols"]: assert not (c[3] and r[c[1]] is N), (t["name"], c[1], r)
        pk = [c[1] for c in t["cols"] if "PK" in c[2]]; assert len({tuple(r[k] for k in pk) for r in rs}) == len(rs), t["name"]
        for c in t["cols"]:
            if "FK" in c[2] and c[6].split(".")[0] in D and t["name"] != "payment":
                ks = {x[0] for x in D[c[6].split(".")[0]]}; assert all(r[c[1]] is N or r[c[1]] in ks for r in rs), (t["name"], c[1])
    for f in R["refund"]:                                                                                                 # 147·149·153
        assert f["refund_amount"] == f["refund_item_total_amount"] + f["delivery_fee_refund_amount"] - f["return_delivery_fee_deduction_amount"] - f["initial_delivery_fee_deduction_amount"] + f["delay_compensation_amount"] >= 0, f
        assert sum(i["refund_item_amount"] for i in R["refund_item"] if i["refund_id"] == f["refund_id"]) == f["refund_item_total_amount"], f
        done = sum(c["cancel_amount"] for c in R["payment_cancel"] if c["refund_id"] == f["refund_id"] and c["cancel_status_code"] == "DONE")
        assert (f["refund_status_code"] == "DONE") == (f["refund_completed_at"] is not N) and (f["refund_status_code"] != "DONE" or done == f["refund_amount"]), f
        assert len({f["refund_bank_code"] is N, f["refund_account_number"] is N, f["refund_account_holder_name"] is N}) == 1, f
    MR = R["payment_provider_merchant"]                                                                                    # 235·236·237
    for m in MR: assert m["merchant_end_at"] is N or m["merchant_end_at"] > m["merchant_start_at"], m
    for x, y in zip(MR, MR[1:]): assert x["merchant_end_at"] == y["merchant_start_at"], (x, y)
    MM = {m["payment_provider_merchant_id"]: m for m in MR}
    for q, t in [(x, x["payment_requested_at"]) for x in R["payment"]] + [(x, x["notification_received_at"]) for x in R["payment_provider_notification"]]:
        m = MM[q["payment_provider_merchant_id"]]; assert m["merchant_start_at"] <= t and (m["merchant_end_at"] is N or t < m["merchant_end_at"]), q
    for q in R["payment_provider_request"]:                                                                              # 231·232·233
        assert (q["payment_cancel_id"] is not N) == (q["provider_request_type_code"] == "CANCEL") and q["raw_text_destroy_due_at"] > q["provider_requested_at"], q
        assert (q["provider_request_result_code"] == "NO_RESPONSE") == (q["provider_responded_at"] is N) and (q["provider_responded_at"] is N or q["provider_responded_at"] >= q["provider_requested_at"]), q
        assert q["provider_request_result_code"] != "NO_RESPONSE" or (q["provider_response_raw_text"] is N and q["provider_response_code"] is N), q
        if q["provider_request_result_code"] == "NO_RESPONSE":
            assert any(x["payment_id"] == q["payment_id"] and x["provider_request_type_code"] == "LOOKUP" and x["provider_requested_at"] > q["provider_requested_at"] for x in R["payment_provider_request"]), q
    act = [p["payment_collection_id"] for p in R["payment"] if p["payment_status_code"] in ("IN_PROGRESS", "WAITING_DEPOSIT", "PAID", "PARTIAL_CANCELED")]
    assert len(act) == len(set(act))                                                                                      # 87
    CL = {c["payment_collection_id"]: c for c in R["payment_collection"]}
    assert len([c["order_id"] for c in CL.values() if c["collection_reason_code"] == "ORDER"]) == len({c["order_id"] for c in CL.values() if c["collection_reason_code"] == "ORDER"})   # 210
    for c in CL.values():
        o, k = ORD[c["order_id"]], c["collection_reason_code"]; ps = [p for p in R["payment"] if p["payment_collection_id"] == c["payment_collection_id"]]
        assert c["collection_amount"] >= 1 and (c["return_request_id"] is not N) == (k == "EXCHANGE_DELIVERY") and (c["collection_due_at"] is N) == (k == "ORDER"), c   # 211·212
        st = c["collection_status_code"]; assert (c["collection_completed_at"] is not N) == (st == "PAID") and (c["collection_canceled_at"] is not N) == (st == "CANCELED") and all(x is N or x >= c["created_at"] for x in (c["collection_completed_at"], c["collection_canceled_at"])), c   # 230
        assert k != "ORDER" or c["collection_amount"] == o["expected_payment_amount"], c                                 # 213
        assert all(p["requested_payment_amount"] == c["collection_amount"] for p in ps), c                                # 95
        assert (c["collection_status_code"] == "PAID") == any(p["payment_status_code"] in ("PAID", "PARTIAL_CANCELED", "CANCELED") for p in ps), c   # 215
        assert k == "ORDER" or all(p["is_escrow"] == "false" and p["payment_requested_at"] <= c["collection_due_at"] for p in ps), c   # 214·95
    card = {r["payment_id"]: r["card_paid_amount"] for r in R["payment_card"]}; easy = {r["payment_id"]: r["easy_payment_paid_amount"] + r["easy_payment_discount_amount"] for r in R["payment_easy"]}
    va = {r["payment_id"]: r for r in R["payment_virtual_account"]}; arc = {r["payment_id"] for r in R["payment_archive"]}
    for p in R["payment"]:
        i, s, a, c, m = p["payment_id"], p["payment_status_code"], p["approved_payment_amount"], p["canceled_total_amount"], p["payment_method_code"]
        assert (a is not N) == (s in ("PAID", "PARTIAL_CANCELED", "CANCELED")) and (a or 0) >= c                           # 89·90
        assert {"PAID": c == 0, "PARTIAL_CANCELED": 0 < c < (a or 0), "CANCELED": c == a}.get(s, c == 0), p                # 91
        assert (p["payment_bank_code"] is not N) == (m == "TRANSFER") and (s != "FAILED" or p["payment_failure_code"])     # 92·94
        assert (p["payment_failed_at"] is not N) == (s == "FAILED") and (p["payment_expired_at"] is not N) == (s == "EXPIRED"), i   # 138
        assert all(t is N or t >= p["payment_requested_at"] for t in (p["payment_failed_at"], p["payment_expired_at"])), i
        assert (p["is_partial_cancelable"] is not N) == (a is not N) and not (s == "PARTIAL_CANCELED" and p["is_partial_cancelable"] != "true"), i   # 141
        done = [x for x in R["payment_cancel"] if x["payment_id"] == i and x["cancel_status_code"] == "DONE"]
        assert sum(x["cancel_amount"] for x in done) == c and (not done or done[-1]["remaining_amount"] == a - c)          # 117
        live = sum(x["cancel_amount"] for x in R["payment_cancel"] if x["payment_id"] == i and x["cancel_status_code"] != "FAILED"); assert live <= (a or 0)
        if a and m not in ("TRANSFER", "VIRTUAL_ACCOUNT"): assert card.get(i, 0) + easy.get(i, 0) == a, i                 # 108
        assert (i in va) == (m == "VIRTUAL_ACCOUNT") and not (i in arc and va[i]["virtual_account_number"])                 # 106·129
        cc = CL[p["payment_collection_id"]]; first = cc["collection_reason_code"] == "ORDER"
        if i in va and first: assert va[i]["deposit_expires_at"] == ORD[cc["order_id"]]["payment_expires_at"]
        ok = s in ("PAID", "PARTIAL_CANCELED", "CANCELED"); amt = p["approved_payment_amount"]                                     # 88·89·91·94 (D165)
        assert (amt is not N) == ok == (p["payment_approved_at"] is not N) and (amt is N or amt >= 1) and p["instant_discount_amount"] <= (amt or 0), i
        assert p["provider_payment_key"] is not N or not (ok or s in ("WAITING_DEPOSIT", "VOIDED")), i
        assert s not in ("WAITING_DEPOSIT", "VOIDED") or p["payment_method_code"] == "VIRTUAL_ACCOUNT", i
        assert (s == "FAILED") == (p["payment_failure_code"] is not N or p["payment_failure_content"] is not N), i
        assert not (p["is_escrow"] == "true" and s == "PARTIAL_CANCELED"), i                                                  # D161
        k, e, c = p["provider_escrow_key"], p["escrow_status_code"], p["escrow_confirmed_at"]
        assert p["is_escrow"] == "true" or k is e is c is N, i                                                                 # 139
        assert (k is N) == (e is N) and (c is not N) == (e == "CONFIRMED") and (c is N or c >= p["payment_approved_at"]), i   # 139
        if not first: continue
        o = ORD[cc["order_id"]]; assert p["payment_requested_at"] <= o["payment_expires_at"] and (p["payment_approved_at"] or "") <= o["payment_expires_at"]
        pol = max((x for x in R["payment_policy"] if x["payment_method_code"] == m and x["policy_start_at"] <= o["ordered_at"]), key=lambda x: x["policy_start_at"])
        if m == "VIRTUAL_ACCOUNT":                                                                                         # D166
            assert i not in va or later(va[i]["created_at"], pol["deposit_limit_minute_count"]) == va[i]["deposit_expires_at"], i
        else: assert later(o["ordered_at"], pol["payment_limit_minute_count"]) == o["payment_expires_at"], (i, pol)              # PAY-07
    for x in R["payment_card"]:                                                                                         # 104 (D167)
        m, d = x["installment_month_count"], sum(ch.isdigit() for ch in x["masked_card_number"])
        assert m != 1 and not (m and x["card_type_code"] in ("DEBIT", "GIFT")) and "*" in x["masked_card_number"] and d <= 12, x
    for x in R["payment_policy"]: assert x["policy_start_at"] > x["created_at"] and (x["payment_method_code"] == "VIRTUAL_ACCOUNT") == (x["deposit_limit_minute_count"] is not N)                                            # 102
    for x in R["payment_cancel"]: assert (x["worker_id"] is not N) == ((x.get("cancel_actor_code") or x.get("change_actor_code")) == "ADMIN")   # 109·115
    op = [x["payment_id"] for x in R["payment_hold"] if not x["hold_released_at"]]; assert len(op) == len(set(op))          # 118
    for x in R["cash_receipt"]:
        assert "*" in x["masked_issue_number"] and P[x["payment_id"]][5] in ("TRANSFER", "VIRTUAL_ACCOUNT") and (x["cash_receipt_issue_type_code"] == "CANCEL") == (x["origin_cash_receipt_id"] is not N)
        assert (x["cash_receipt_status_code"] == "FAILED") == (x["issue_failure_code"] is not N)                            # 126
    for pid in P:                                                                                                         # 136
        q = [x for x in R["cash_receipt"] if x["payment_id"] == pid and x["cash_receipt_status_code"] != "FAILED"]
        assert sum(x["cash_receipt_amount"] * (1 if x["cash_receipt_issue_type_code"] == "ISSUE" else -1) for x in q) <= (P[pid][12] or 0) - P[pid][14], pid
    for t, c in (("payment", "payment_requested_at"), ("payment_cancel", "cancel_requested_at"), ("payment_hold", "held_at"), ("payment_provider_notification", "notification_received_at"), ("cash_receipt", "issue_requested_at")):
        v = [x[c] for x in R[t]]; assert v == sorted(v) and [r[0] for r in D[t]] == list(range(1, len(v) + 1)), t
    for x in R["cash_receipt"]:
        if x["origin_cash_receipt_id"]: assert x["origin_cash_receipt_id"] < x["cash_receipt_id"] and R["cash_receipt"][x["origin_cash_receipt_id"] - 1]["payment_id"] == x["payment_id"]
    print({k: len(v) for k, v in D.items()})

check()
def sync(doc):
    """열린 Numbers 문서에서 설계 자료·예시와 다른 칸만 고친다(사용자가 바꾼 이름·너비는 그대로, D157)."""
    import difflib
    X.DATA.update(D); SEP, ROW = "\x1f", "\x1e"
    esc = lambda x: x.replace("\\", "\\\\").replace('"', '\\"')
    def grid(ref):
        """Numbers 표(ref)의 모든 칸 값을 AppleScript로 읽어 줄 × 칸 목록으로 돌려준다(빈칸은 빈 글자)."""
        out = X.osa(f"""tell application "Numbers"
set t to {ref}
set o to ""
repeat with r from 1 to row count of t
set v to value of every cell of row r of t
repeat with x in v
if contents of x is missing value then
set o to o & (character id 31)
else
set o to o & (contents of x as text) & (character id 31)
end if
end repeat
set o to o & (character id 30)
end repeat
return o & "END"
end tell""")
        return [[c[:-2] if c.endswith(".0") and c[:-2].isdigit() else c for c in r.split(SEP)[:-1]] for r in out.split(ROW)[:-1]]
    for t in M.T:
        n = t["name"]; sh = f'(first sheet of document "{esc(doc)}" whose name starts with "{n} ")'; ref = f"table 1 of {sh}"
        want = [[str(i), c[1], c[0], ", ".join(x for x in ("PK", "FK", "UK") if x in c[2].split(",")), "Y" if c[3] else "", c[7], __import__("table_builder").DOM[c[4]], c[5], c[6], c[4]] for i, c in enumerate(t["cols"], 1)]
        line = lambda a, b, f: ["", a, b, "", "", f, "", "", "", ""]
        want += [[""] * 10, line("무결성 · 구분", "대상", "규칙")] + [line(*x) for x in t["checks"]] + [[""] * 10, line("인덱스 · 이름", "컬럼", "이유")]
        want += [line(f"pk_{n}", ", ".join(c[1] for c in t["cols"] if "PK" in c[2]), "기본키(자동 생성 인덱스)")] + [line(*x) for x in t["idx"]]
        cur = grid(ref)[3:]; L = [f'tell application "Numbers"', f"set t to {ref}"]; new = [list(r) for r in cur]; at = 0
        key = lambda g: [(r[1], r[5][:4] if not r[0] and r[5][:1].isdigit() else "") for r in g]
        for op, a1, a2, b1, b2 in difflib.SequenceMatcher(None, key(cur), key(want), autojunk=False).get_opcodes():
            if op == "equal": continue
            assert op == "insert", (n, op, cur[a1:a2], want[b1:b2])
            for k in range(b1, b2):
                L.append(f"add row below row {k + 3} of t"); new.insert(k, [""] * 10)
        assert len(new) == len(want)
        for r, (x, y) in enumerate(zip(new, want)):
            for c in range(10):
                if x[c] != y[c]: L.append(f'set value of cell {c + 1} of row {r + 4} of t to "{esc(y[c])}"'); at += 1
        L += ["save document \"" + esc(doc) + '"', "end tell"]
        if at: X.osa("\n".join(L))
        bad = [(r + 4, c + 1) for r, (x, y) in enumerate(zip(grid(ref)[3:], want)) for c in range(10) if x[c] != y[c]]; assert not bad, (n, bad)
        # 예시 표
        ref = f'(first table of {sh} whose name starts with "예시 데이터")'
        g = [[c[1] for c in t["cols"]], [c[0] for c in t["cols"]]] + [["NULL" if v is N else str(v) for v in r] for r in X.view(n, D[n], t["cols"])]  # 10~15줄만(D237)
        cur = grid(ref)[1:]; L = [f'tell application "Numbers"', f"set t to {ref}", f"set y to (item 2 of (position of (table 1 of {sh}) as list)) + (height of (table 1 of {sh})) + {X.AREA}", "set position of t to {0, y}"]
        for k, c in enumerate(g[0]):
            if c not in cur[0]:
                L += [f"add column after column {k} of t", f"set width of column {k + 1} of t to 150"]
                for r in cur: r.insert(k, "")
        assert cur[0].__len__() == len(g[0]) and len(cur) == len(g), n
        e = 0
        for r, (x, y) in enumerate(zip(cur, g)):
            for c in range(len(y)):
                if x[c] != y[c]: L.append(f'set value of cell {c + 1} of row {r + 2} of t to "{esc(y[c])}"'); e += 1
        L += ["save document \"" + esc(doc) + '"', "end tell"]; X.osa("\n".join(L))
        assert grid(ref)[1:] == g, n
        print(n, "본 표", at, "칸, 예시", e, "칸", flush=True)

if __name__ == "__main__" and "--sync" in sys.argv: sync(sys.argv[1])
elif __name__ == "__main__" and len(sys.argv) > 1:
    X.DATA.update(D)
    for t in sys.argv[2:] or [t["name"] for t in M.T]: print(t, X.add(sys.argv[1], t), flush=True)
