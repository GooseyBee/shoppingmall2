"""배송 테이블 탭 맨 아래의 예시 데이터 표(D120, D212). 주문·결제 예시(example_data, payment_example)의 주문에 맞춤.
실행: python3 docs/generator/delivery_example.py <열린 문서 이름> [테이블 ...]   인자 없이 실행하면 점검만.
      휴일(공통)은 python3 docs/generator/delivery_example.py 공통_테이블.numbers holiday
눈으로 보는 예시이며 DB 시험이 아님(D116). 사람·주소·송장번호는 지어낸 값.
택배사 코드, 우편번호 범위, 정책 금액, 휴일은 예시 값(원문 확인 안 함). 단품 2번은 '레이어드 후드 네이비 M'으로 가정(상품 예시 없음).
"""
import sys, contextlib, io
import datetime as dt
with contextlib.redirect_stdout(io.StringIO()):
    import delivery_tables as M, common_tables as CM, example_data as X, payment_example as PE
N = None
X.TABLES.update({t["name"]: t for t in M.T})
T = {t["name"]: t for t in M.T + CM.T}
cols = lambda t: [c[1] for c in T[t]["cols"]]
ORD = PE.ORD
OI = {r[0]: dict(zip(cols("order_item") if "order_item" in T else [c[1] for c in X.TABLES["order_item"]["cols"]], r)) for r in X.DATA["order_item"]}
ADDR = {r[0]: dict(zip([c[1] for c in X.TABLES["order_address"]["cols"]], r)) for r in X.DATA["order_address"]}
ARC = {r[0]: dict(zip([c[1] for c in X.TABLES["order_archive"]["cols"]], r)) for r in X.DATA["order_archive"]}
HIST = [dict(zip([c[1] for c in X.TABLES["order_item_status_history"]["cols"]], r)) for r in X.DATA["order_item_status_history"]]
D = {n: [] for n in list(T) if n in [t["name"] for t in M.T]}
D["holiday"] = []
def put(t, **kw):
    """칸 이름으로 한 줄을 넣는다. 시스템 칸은 at·up·by·uby로"""
    at, up, by, uby = kw.pop("at"), kw.pop("up", N), kw.pop("by", N), kw.pop("uby", N)
    kw.update(created_at=at, created_by=by, updated_at=up or at, updated_by=uby)
    assert set(kw) == set(cols(t)), (t, set(kw) ^ set(cols(t)))
    D[t].append([kw[c] for c in cols(t)])
REC = ("recipient_name", "recipient_mobile_phone_number", "recipient_phone_number", "postal_code", "base_address", "detail_address")
# 원본 줄(src)에서 수령인 칸(REC)들의 값을 뽑아 사전으로 돌려준다(pre: 칸 이름 앞말). src가 없으면 모두 비운다.
def rec(src, pre=""): return {k: src[pre + k] if src else N for k in REC}

# 택배사(코드는 예시, 원문 확인 안 함). 쓰지 않는 택배사는 사용여부만 끔
for i, (name, code, used, at) in enumerate((("CJ대한통운", "CJ", "true", "2020-01-02 09:00"), ("롯데택배", "LOTTE", "true", "2025-01-02 09:00"), ("우체국택배", "EPOST", "false", "2020-01-02 09:00"),
                                            ("한진택배", "HANJIN", "true", "2025-01-02 09:00"), ("로젠택배", "LOGEN", "false", "2020-01-02 09:00"), ("경동택배", "KDEXP", "false", "2021-03-02 09:00"),
                                            ("대신택배", "DAESIN", "false", "2021-03-02 09:00"), ("일양로지스", "ILYANG", "false", "2022-05-02 09:00"), ("합동택배", "HDEXP", "false", "2022-05-02 09:00"),
                                            ("편의점택배", "CVSNET", "true", "2026-02-02 09:00")), 1):
    put("carrier", carrier_id=i, carrier_name=name, provider_carrier_code=code, delivery_lookup_url=f"https://trace.example.com/{code.lower()}/{{tracking_number}}", is_used=used,
        at=at, by=3, up="2025-01-02 09:00" if code == "EPOST" else N, uby=3)

# 반품요청(번호는 신청 시간순). 회수지는 처음에 주문배송지를 보여 주고 고객이 고칠 수 있음(조건 205). 분리보관한 주문은 회수지를 비움
S, A_, CU = "SYSTEM", "ADMIN", "CUSTOMER"
def flow(pick, hand, arr, insp, done, done_rsn=N):
    """배송 상태 단계 목록(집화 → 도착 → 검수 → 완료)을 만든다. 검수·완료 일시가 없으면 그 단계는 뺀다."""
    return [("PICKING_UP", pick, S), ("ARRIVED", arr, S)] + ([("INSPECTED", insp, A_)] if insp else []) + ([("COMPLETED", done, S, done_rsn)] if done else [])
RR = [
    dict(order=13, item=16, type="RETURN", rsn="NOT_AS_DESCRIBED", txt="사진과 색이 달라요", resp="SELLER", at="2026-09-25 10:00", imgs=2,
         steps=[("REJECTED", "2026-09-26 10:00", A_, "ETC", "사진을 보니 상품 설명과 같음")]),
    dict(order=26, item=29, type="RETURN", rsn="DEFECT", txt="보풀이 심해요", resp="CUSTOMER", at="2026-10-15 20:00", imgs=2, pick="2026-10-16 10:00", hand="2026-10-16 13:00",
         arr="2026-10-17 11:00", insp=("REJECT", 0, "세탁한 흔적이 있음. 고객에게 알리고 반송", "2026-10-17 15:00"),
         steps=flow("2026-10-16 10:00", N, "2026-10-17 11:00", "2026-10-17 15:00", "2026-10-18 15:00", "INSPECTION_REJECT"), back=("2026-10-18 10:00", "2026-10-18 15:00", "2026-10-20 14:00")),
    dict(order=8, item=11, type="RETURN", rsn="CHANGE_OF_MIND", txt="마음이 바뀌었어요", resp="CUSTOMER", at="2026-10-20 10:00",
         steps=[("REJECTED", "2026-10-20 11:00", A_, "OVERDUE", "배송완료(10-04)부터 7일이 지남")]),
    dict(order=23, item=26, type="RETURN", rsn="DAMAGED", txt="상자가 눌리고 소매가 찢어져 왔어요", resp="SELLER", at="2026-11-14 20:00", imgs=3, pick="2026-11-15 10:00", hand="2026-11-16 13:00",
         arr="2026-11-17 11:00", insp=("PASS", 1, N, "2026-11-17 11:30"), steps=flow("2026-11-15 10:00", N, "2026-11-17 11:00", "2026-11-17 11:30", "2026-11-17 13:05")),
    dict(order=22, item=25, type="RETURN", rsn="CHANGE_OF_MIND", txt="생각한 핏이 아니에요", resp="CUSTOMER", at="2026-11-16 10:00", pick="2026-11-16 15:00", hand="2026-11-17 13:00",
         arr="2026-11-18 14:00", insp=("PASS", 1, N, "2026-11-18 15:00"), steps=flow("2026-11-16 15:00", N, "2026-11-18 14:00", "2026-11-18 15:00", "2026-11-18 16:05"),
         pickup=dict(recipient_name="김하늘", recipient_mobile_phone_number="01000000001", recipient_phone_number=N, postal_code="06164", base_address="서울 강남구 예시로 100", detail_address="5층 안내데스크")),
    dict(order=24, item=27, type="RETURN", rsn="CHANGE_OF_MIND", txt="생각보다 커요", resp="CUSTOMER", at="2026-11-16 20:00",
         steps=[("REVOKED", "2026-11-16 22:00", CU, "CUSTOMER_REVOKE", "반품 대신 교환하기로 함")]),
    dict(order=24, item=27, type="EXCHANGE", rsn="SIZE_COLOR", txt="M으로 바꿔 주세요", resp="CUSTOMER", at="2026-11-17 09:00", ex=2, pick="2026-11-17 15:00", hand="2026-11-18 13:00",
         arr="2026-11-19 14:00", insp=("PASS", 1, N, "2026-11-19 15:00"), steps=flow("2026-11-17 15:00", N, "2026-11-19 14:00", "2026-11-19 15:00", "2026-11-20 15:00")),
    dict(order=25, item=28, type="RETURN", rsn="DEFECT", txt="지퍼가 안 잠겨요", resp="SELLER", at="2026-11-22 10:00", imgs=3, pick="2026-11-22 15:00", hand="2026-11-23 13:00",
         arr="2026-11-25 11:00", steps=flow("2026-11-22 15:00", N, "2026-11-25 11:00", N, N)),
    dict(order=27, item=30, type="EXCHANGE", rsn="SIZE_COLOR", txt="한 치수 큰 것으로 주세요", resp="CUSTOMER", at="2026-11-24 09:00", ex=2, pick="2026-11-24 15:00", hand="2026-11-25 13:00",
         steps=[("PICKING_UP", "2026-11-24 15:00", S)]),
    dict(order=28, item=31, type="RETURN", rsn="CHANGE_OF_MIND", txt="색이 화면과 느낌이 달라요", resp="CUSTOMER", at="2026-11-26 09:00", steps=[]),
]
RR.sort(key=lambda r: r["at"])
pol0 = lambda rows, at: max((x for x in rows if x[0] <= at), key=lambda x: x[0])
RPOL = [("2020-01-01 00:00", 7, 2500, 5000, "2019-12-20 10:00"), ("2021-01-01 00:00", 7, 2500, 5000, "2020-12-20 10:00"), ("2022-01-01 00:00", 7, 2800, 5600, "2021-12-20 10:00"),
        ("2023-01-01 00:00", 7, 2800, 5600, "2022-12-20 10:00"), ("2024-01-01 00:00", 7, 3000, 6000, "2023-12-20 10:00"), ("2025-01-01 00:00", 7, 3000, 6000, "2024-12-20 10:00"),
        ("2026-01-01 00:00", 7, 3000, 6000, "2025-12-20 10:00"), ("2026-07-01 00:00", 7, 3000, 6000, "2026-06-20 10:00"), ("2027-01-01 00:00", 7, 3300, 6600, "2026-11-20 10:00"),
        ("2027-07-01 00:00", 10, 3300, 6600, "2026-11-24 10:00")]
H, IMG = [], []
for i, r in enumerate(RR, 1):
    r["id"] = i; st = {x[0]: x[1] for x in r["steps"]}; last = r["steps"][-1][0] if r["steps"] else "REQUESTED"
    p = pol0(RPOL, r["at"]); cust = r["resp"] == "CUSTOMER"
    fee = (p[2] if cust and r["type"] == "RETURN" else 0, p[3] if cust and r["type"] == "EXCHANGE" else 0)
    r["pickup"] = N if r["order"] in ARC else r.get("pickup") or ADDR[r["order"]]
    up = r["steps"][-1][1] if r["steps"] else r["at"]
    put("return_request", return_request_id=i, order_id=r["order"], return_request_type_code=r["type"], return_reason_code=r["rsn"], return_reason_content=r["txt"],
        responsibility_code=r["resp"], request_actor_code="CUSTOMER", return_requested_at=r["at"], return_request_status_code=last, return_arrived_at=st.get("ARRIVED"),
        return_request_revoked_at=st.get("REVOKED"), return_completed_at=st.get("COMPLETED"), return_delivery_fee_amount=fee[0], exchange_round_trip_delivery_fee_amount=fee[1],
        **{"pickup_" + k: v for k, v in rec(r["pickup"]).items()}, at=r["at"], up=ARC[r["order"]]["archived_at"] if r["order"] in ARC else up,
        uby=3 if r["steps"] and r["steps"][-1][2] == A_ and r["order"] not in ARC else N)
    ins = r.get("insp") or (N, N, N, N)
    put("return_item", return_request_id=i, order_item_id=r["item"], return_request_quantity=1, exchange_product_variant_id=r.get("ex"), inspection_result_code=ins[0],
        inspection_pass_quantity=ins[1], inspection_reject_reason_content=ins[2], inspected_at=ins[3], inspection_worker_id=3 if ins[0] else N, at=r["at"], up=ins[3], uby=3 if ins[0] else N)
    IMG += [(r["at"], i, k) for k in range(1, r.get("imgs", 0) + 1)]
    prev = N
    for x in [("REQUESTED", r["at"], CU)] + r["steps"]:
        who = x[2]
        H.append(dict(return_request_id=i, previous_status_code=prev, changed_status_code=x[0], status_changed_at=x[1] + ":00.000000", change_actor_code=who,
                      worker_id=3 if who == A_ else N, change_reason_code=x[3] if len(x) > 3 else N, change_reason_content=x[4] if len(x) > 4 else N, at=x[1], by=3 if who == A_ else N, uby=3 if who == A_ else N))
        prev = x[0]
for n, (at, rid, k) in enumerate(sorted(IMG), 1):
    put("return_image", return_image_id=n, return_request_id=rid, return_image_url=f"https://img.example.com/return/{rid}-{k}.jpg", return_image_sequence=k, at=at)
for i, h in enumerate(sorted(H, key=lambda h: h["status_changed_at"]), 1): put("return_request_status_history", return_request_status_history_id=i, **h)
RID = {(r["order"], r["type"], r["steps"][-1][0] if r["steps"] else "REQUESTED"): r["id"] for r in RR}

# 송장. 옛 주문은 주문상품상태이력의 배송중·배송완료 일시에 맞춤
def ship(o):
    return [h for h in HIST if OI[h["order_item_id"]]["order_id"] == o]
DL = []
def dl(key, o, items, why, printed, hand=N, done=N, st=N, origin=N, rr=N, carrier=1, to=N, place=N, cancel=N, worker=3, up=N):
    """배송 예시 1건의 정보를 DL 목록에 더한다. 상태를 주지 않으면 취소·배송완료·배송중·출력 중에서 일시를 보고 정한다."""
    st = st or ("CANCELED" if cancel else "DELIVERED" if done else "IN_TRANSIT" if hand else "PRINTED")
    DL.append(dict(key=key, o=o, items=items, why=why, printed=printed, hand=hand, done=done, st=st, origin=origin, rr=rr, carrier=carrier, to=to, place=place, cancel=cancel, worker=worker, up=up))
for o in sorted(set(ARC) | {9}):
    h = {x["changed_status_code"]: x["status_changed_at"][:16] for x in ship(o)}
    if "SHIPPING" not in h: continue                                               # 15번은 출고 전 취소
    it = [x["order_item_id"] for x in ship(o)][0]
    dl(f"F{o}", o, [(it, 1)], "FIRST", h["SHIPPING"][:10] + " 10:00", h["SHIPPING"], h["DELIVERED"], carrier=3 if o in (9, 20, 21) else 1,
       place="경비실" if o == 17 else N, up=ARC[o]["archived_at"] if o in ARC else "2025-11-26 03:00")
dl("F22", 22, [(25, 1)], "FIRST", "2026-11-11 10:00", "2026-11-11 15:00", st="RETURNED", to=dict(ADDR[22], detail_address=N), up="2026-11-12 18:00")
dl("R22", 22, [(25, 1)], "RESEND", "2026-11-13 10:00", "2026-11-13 15:00", "2026-11-14 14:00", origin="F22")
dl("F23", 23, [(26, 1)], "FIRST", "2026-11-13 10:10", "2026-11-13 15:00", "2026-11-14 14:00")
dl("F24", 24, [(27, 1)], "FIRST", "2026-11-14 10:00", "2026-11-14 15:00", "2026-11-16 14:00")
dl("F25", 25, [(28, 1)], "FIRST", "2026-11-18 10:00", "2026-11-18 15:00", "2026-11-20 14:00")
dl("F27", 27, [(30, 1)], "FIRST", "2026-11-19 10:00", "2026-11-19 15:00", "2026-11-21 14:00")
dl("F28", 28, [(31, 1)], "FIRST", "2026-11-23 10:00", "2026-11-23 15:00", "2026-11-24 14:00", place="문 앞")
for r in RR:
    if r.get("pick"):
        dl(f"P{r['order']}", r["order"], [(r["item"], 1)], "PICKUP", r["pick"], r["hand"], r.get("arr"), rr=r["id"], carrier=2, to=r["pickup"], worker=N,
           up=ARC[r["order"]]["archived_at"] if r["order"] in ARC else N)
    if r.get("back"):
        dl(f"B{r['order']}", r["order"], [(r["item"], 1)], "RETURN_BACK", r["back"][0], r["back"][1], r["back"][2], rr=r["id"], up=ARC[r["order"]]["archived_at"])
dl("E24", 24, [(27, 1)], "EXCHANGE", "2026-11-20 10:00", "2026-11-20 15:00", "2026-11-21 14:00", rr=RID[(24, "EXCHANGE", "COMPLETED")])
dl("C12", 12, [(15, 1)], "FIRST", "2026-11-26 10:00", cancel="2026-11-26 10:10")          # 잘못 뽑아 취소한 송장
dl("F1", 1, [(1, 1)], "FIRST", "2026-11-26 11:00", "2026-11-26 15:00")                   # 1번의 자켓(2번 상품)은 아직 배송준비중이라 나눠 보냄
DL.sort(key=lambda x: x["printed"])
ID = {x["key"]: i for i, x in enumerate(DL, 1)}
for i, x in enumerate(DL, 1):
    o = x["o"]; gone = o in ARC or o == 9                                              # 분리보관(9번은 5년 지나 파기)
    to = x["to"] or ADDR.get(o)
    put("delivery", delivery_id=i, order_id=o, carrier_id=x["carrier"], tracking_number=f"{[0, 6, 2, 4][x['carrier']]}{20000000000 + i * 7919:011d}", delivery_reason_code=x["why"],
        origin_delivery_id=ID.get(x["origin"]), return_request_id=x["rr"], **rec(N if gone else to),
        delivery_message=N if gone or x["why"] == "PICKUP" else ADDR.get(o, {}).get("delivery_message"), delivery_status_code=x["st"], tracking_printed_at=x["printed"],
        carrier_handover_at=x["hand"], delivery_completed_at=x["done"], delivery_completed_actor_code="ADMIN" if x["done"] else N, receive_place=x["place"],
        delivery_canceled_at=x["cancel"], delivery_cancel_reason_content="받는 분 주소를 잘못 골라 다시 뽑음" if x["cancel"] else N, worker_id=x["worker"], at=x["printed"], by=x["worker"], up=x["up"] or x["cancel"] or x["done"] or x["hand"], uby=3 if x["cancel"] else N)
    for it, q in x["items"]:
        v = RR[x["rr"] - 1]["ex"] if x["why"] == "EXCHANGE" else OI[it]["product_variant_id"]
        put("delivery_item", delivery_id=i, order_item_id=it, sent_product_variant_id=v, delivery_quantity=q, at=x["printed"], by=x["worker"])
    if o in ARC:
        a = ARC[o]
        put("delivery_archive", delivery_id=i, archive_reason_code=a["archive_reason_code"], archived_at=a["archived_at"], retention_until_date=a["retention_until_date"],
            **rec(a), at=a["archived_at"])
    pay = [p for p in PE.D["payment"] if PE.OF(p) == o and p[7] == "true" and p[6] in ("PAID", "PARTIAL_CANCELED")]
    if pay and x["why"] == "FIRST":                                                    # 에스크로 결제는 인계할 때 토스에 등록(조건 176)
        n = len(D["escrow_delivery"]) + 1; two = o == 17
        put("escrow_delivery", delivery_id=i, order_item_id=x["items"][0][0], provider_escrow_product_key=f"ep{n:02d}", provider_delivery_key=f"dk{n:02d}",
            escrow_delivery_method_code="SHIPMENT", escrow_delivery_status_code="COMPLETED", escrow_delivery_request_status_code="DONE", request_attempt_count=2 if two else 1,
            request_failure_code=N, request_failure_content=N, escrow_delivery_requested_at=x["hand"], escrow_delivery_request_completed_at=x["hand"],
            at=x["hand"], up=x["done"])

# 배송문제(번호는 발견 시간순)
NC = (N, N, N, N)
IS = [dict(d=ID["F17"], rr=N, type="ABSENT", found="2025-12-04 13:00", resp=N, how="NONE", txt="고객과 통화해 경비실에 맡김(택배 약관 15조 2항)", chk=N, claim=NC, end="2025-12-04 14:00"),
      dict(d=ID["F16"], rr=N, type="DELAY", found="2026-05-13 09:00", resp=N, how="NONE", txt="고객 문의. 약관 기한(인계 + 2일) 안이라 도착 예정을 안내", chk=N, claim=NC, end="2026-05-13 14:00"),
      dict(d=ID["F19"], rr=N, type="NOT_RECEIVED", found="2026-07-10 20:00", resp="CARRIER", how="NONE", txt="찾아서 전달함", chk="기사가 옆집 문 앞에 둠, 다음 날 찾아 전달", claim=NC, end="2026-07-11 10:00"),
      dict(d=ID["F18"], rr=N, type="ADDRESS_ERROR", found="2026-08-10 09:00", resp="CUSTOMER", how="NONE", txt="고객이 동·호수를 빠뜨림. 기사와 통화해 바로 전달", chk=N, claim=NC, end="2026-08-11 14:00"),
      dict(d=ID["F22"], rr=N, type="ADDRESS_ERROR", found="2026-11-12 18:00", resp="SELLER", how="RESEND", txt="송장 출력 때 나머지주소(101호)가 빠짐. 우리 비용으로 다시 보냄", chk=N, claim=NC, end="2026-11-14 14:00"),
      dict(d=ID["F23"], rr=RID[(23, "RETURN", "COMPLETED")], type="DAMAGED", found="2026-11-14 20:00", resp="CARRIER", how="REFUND", txt="고객에게 전액 환불, 택배사에 배상 청구", chk="상자 눌림 확인",
           claim=("2026-11-17 10:00", 223200, 150000, "2026-11-24 10:00"), end="2026-11-24 10:00"),
      dict(d=ID["E24"], rr=N, type="NOT_RECEIVED", found="2026-11-21 19:00", resp=N, how="NONE", txt="경비실에 있다고 안내", chk="경비실 보관 확인", claim=NC, end="2026-11-21 20:00"),
      dict(d=ID["P25"], rr=N, type="DELAY", found="2026-11-23 10:00", resp="CARRIER", how="NONE", txt="회수 기사가 약속한 날 오지 않음. 다음 날 가져감", chk=N, claim=NC, end="2026-11-23 13:00"),
      dict(d=ID["F28"], rr=N, type="ABSENT", found="2026-11-24 11:00", resp=N, how="NONE", txt="고객 요청대로 문 앞에 둠", chk=N, claim=NC, end="2026-11-24 14:00"),
      dict(d=ID["F1"], rr=N, type="DELAY", found="2026-11-28 10:00", resp="CARRIER", how="NONE", txt="터미널 적체. 고객에게 안내 문자", chk="터미널 적체 확인", claim=NC, end=N)]
for i, x in enumerate(sorted(IS, key=lambda x: x["found"]), 1):
    put("delivery_issue", delivery_issue_id=i, delivery_id=x["d"], return_request_id=x["rr"], issue_type_code=x["type"], issue_found_at=x["found"], responsibility_code=x["resp"],
        handling_method_code=x["how"], handling_content=x["txt"], carrier_check_content=x["chk"], compensation_claimed_at=x["claim"][0], compensation_claim_amount=x["claim"][1],
        compensation_received_amount=x["claim"][2], compensation_completed_at=x["claim"][3], issue_resolved_at=x["end"], box_arrived_at=N, worker_id=3, at=x["found"], by=3, up=x["end"], uby=3)

# 정책(예시 값). 무료 배송은 5만 원 이상(사용자 지시 2026-11-27, D214). 기본 배송비만 해마다 바뀐 것으로 둠
FPOL = [("2020-01-01 00:00", 2500, "2019-12-20 10:00"), ("2021-01-01 00:00", 2500, "2020-12-20 10:00"), ("2022-01-01 00:00", 2800, "2021-12-20 10:00"),
        ("2023-01-01 00:00", 2800, "2022-12-20 10:00"), ("2024-01-01 00:00", 3000, "2023-12-20 10:00"), ("2025-01-01 00:00", 3000, "2024-12-20 10:00"),
        ("2026-01-01 00:00", 3000, "2025-12-20 10:00"), ("2026-07-01 00:00", 3000, "2026-06-20 10:00"), ("2027-01-01 00:00", 3300, "2026-11-20 10:00"), ("2027-07-01 00:00", 3500, "2026-11-24 10:00")]
for i, (start, base, at) in enumerate(FPOL, 1):
    put("delivery_fee_policy", delivery_fee_policy_id=i, policy_start_at=start, free_delivery_standard_amount=50000, base_delivery_fee_amount=base, at=at, by=3, uby=3)
# 추가배송비 지역: 이름은 실제 지역이지만 우편번호 범위는 지어낸 값(원문 확인 안 함)
for i, (name, a, b, fee, s_, e, at) in enumerate((("제주", "63000", "63644", 2500, "2020-01-01 00:00", "2024-01-01 00:00", "2019-12-20 10:00"),
                                                  ("제주", "63000", "63644", 3000, "2024-01-01 00:00", N, "2023-12-20 10:00"),
                                                  ("울릉도", "40200", "40240", 5000, "2020-01-01 00:00", N, "2019-12-20 10:00"),
                                                  ("옹진군 섬", "23100", "23136", 6000, "2020-01-01 00:00", N, "2019-12-20 10:00"),
                                                  ("신안군 섬", "58800", "58866", 5000, "2020-01-01 00:00", N, "2019-12-20 10:00"),
                                                  ("완도군 섬", "59100", "59166", 5000, "2020-01-01 00:00", N, "2019-12-20 10:00"),
                                                  ("진도군 섬", "58900", "58944", 5000, "2021-01-01 00:00", N, "2020-12-20 10:00"),
                                                  ("통영시 섬", "53000", "53040", 5000, "2021-01-01 00:00", N, "2020-12-20 10:00"),
                                                  ("보령시 섬", "33400", "33420", 5000, "2022-01-01 00:00", N, "2021-12-20 10:00"),
                                                  ("군산시 섬", "54000", "54020", 5000, "2022-01-01 00:00", N, "2021-12-20 10:00")), 1):
    put("extra_delivery_fee_area", extra_delivery_fee_area_id=i, area_name=name, start_postal_code=a, end_postal_code=b, extra_delivery_fee_amount=fee, area_start_at=s_, area_end_at=e,
        at=at, by=3, up="2023-12-20 10:00" if e else N, uby=3)
for i, (start, days, ret, ex, at) in enumerate(RPOL, 1):
    put("return_policy", return_policy_id=i, policy_start_at=start, change_of_mind_return_day_count=days, return_delivery_fee_amount=ret, exchange_round_trip_delivery_fee_amount=ex,
        at=at, by=3, uby=3)
# 휴일(공통, 예시): 날짜가 정해진 공휴일과 회사 휴무만. 설·추석·대체공휴일은 원문을 읽지 않아 넣지 않음
for day, name, kind in (("2026-01-01", "신정", "PUBLIC"), ("2026-03-01", "삼일절", "PUBLIC"), ("2026-04-15", "창립기념일", "COMPANY"), ("2026-05-05", "어린이날", "PUBLIC"),
                        ("2026-06-06", "현충일", "PUBLIC"), ("2026-08-15", "광복절", "PUBLIC"), ("2026-10-03", "개천절", "PUBLIC"), ("2026-10-09", "한글날", "PUBLIC"),
                        ("2026-12-25", "성탄절", "PUBLIC"), ("2026-12-31", "연말 재고조사", "COMPANY")):
    put("holiday", holiday_date=day, holiday_name=name, holiday_type_code=kind, at="2025-12-15 10:00", by=3)


def check():
    """배송 예시 데이터가 설계 규칙에 맞는지 assert로 점검한다(줄 길이, PK 중복, 필수 칸, FK, 조건 번호별 규칙)."""
    R = {t: [dict(zip(cols(t), r)) for r in D[t]] for t in D}
    for t in D:
        assert all(len(r) == len(cols(t)) for r in D[t]), t
        pk = [c[1] for c in T[t]["cols"] if "PK" in c[2]]; assert len({tuple(r[k] for k in pk) for r in R[t]}) == len(R[t]), t
        for c in T[t]["cols"]:
            assert not (c[3] and any(r[c[1]] is N for r in R[t])), (t, c[1])
            if "FK" in c[2]:
                p, pc = c[6].split(".")
                have = {tuple(x) for x in (([r[pc]] for r in R[p]) if p in R else ([r[0]] for r in X.DATA[p]) if p in X.DATA else [])}
                if p in R or p in X.DATA: assert all(r[c[1]] is N or (r[c[1]],) in have for r in R[t]), (t, c[1])
    dv = {r["delivery_id"]: r for r in R["delivery"]}; rq = {r["return_request_id"]: r for r in R["return_request"]}
    assert len({(r["carrier_id"], r["tracking_number"]) for r in R["delivery"]}) == len(R["delivery"])                       # 157
    for r in R["delivery"]:
        assert (r["origin_delivery_id"] is not N) == (r["delivery_reason_code"] == "RESEND")                                     # 158
        assert (r["return_request_id"] is not N) == (r["delivery_reason_code"] in ("EXCHANGE", "RETURN_BACK", "PICKUP"))        # 159
        s = r["delivery_status_code"]                                                                                            # 160
        assert (s in ("IN_TRANSIT", "DELIVERED", "RETURNED")) <= (r["carrier_handover_at"] is not N) and (s == "DELIVERED") == (r["delivery_completed_at"] is not N)
        assert (s == "CANCELED") == (r["delivery_canceled_at"] is not N) and not (s == "CANCELED" and r["carrier_handover_at"])
        t = [x for x in (r["tracking_printed_at"], r["carrier_handover_at"], r["delivery_completed_at"]) if x]; assert t == sorted(t)  # 161
        arc = any(a["delivery_id"] == r["delivery_id"] for a in R["delivery_archive"]); gone = ORD[r["order_id"]]["personal_data_removed_at"] and not arc
        assert all(r[k] is not N for k in REC if k not in ("recipient_phone_number", "detail_address")) != (arc or bool(gone)), r     # 162·183
        assert r["postal_code"] is N or (len(r["postal_code"]) == 5 and r["postal_code"].isdigit())                              # 163
        if r["delivery_reason_code"] == "FIRST" and s != "CANCELED":                                                            # 165
            assert any(PE.OF(p) == r["order_id"] and p[6] in ("PAID", "PARTIAL_CANCELED", "CANCELED") for p in PE.D["payment"])
    for it in OI:                                                                                                                # 174 (처음·다시 보냄만)
        out = [x for x in R["delivery_item"] if x["order_item_id"] == it and dv[x["delivery_id"]]["delivery_reason_code"] in ("FIRST", "RESEND")
               and dv[x["delivery_id"]]["delivery_status_code"] != "CANCELED" and not any(y["origin_delivery_id"] == x["delivery_id"] for y in R["delivery"])]
        assert sum(x["delivery_quantity"] for x in out) <= OI[it]["order_quantity"], it
        h = {x["changed_status_code"]: x["status_changed_at"][:16] for x in HIST if x["order_item_id"] == it}                      # 168
        if out or "SHIPPING" in h:
            first = min(dv[x["delivery_id"]]["carrier_handover_at"] for x in R["delivery_item"] if x["order_item_id"] == it and dv[x["delivery_id"]]["delivery_reason_code"] == "FIRST" and dv[x["delivery_id"]]["carrier_handover_at"])
            assert h["SHIPPING"] == first, it
            if "DELIVERED" in h: assert h["DELIVERED"] == max(dv[x["delivery_id"]]["delivery_completed_at"] for x in out), it
    for x in R["delivery_item"]:                                                                                                # 173·175
        d = dv[x["delivery_id"]]; assert x["delivery_quantity"] >= 1
        want = [y for y in R["return_item"] if y["return_request_id"] == d["return_request_id"]][0]["exchange_product_variant_id"] if d["delivery_reason_code"] == "EXCHANGE" else OI[x["order_item_id"]]["product_variant_id"]
        assert x["sent_product_variant_id"] == want, x
    for e in R["escrow_delivery"]:                                                                                              # 176·177
        o = dv[e["delivery_id"]]["order_id"]; assert any(PE.OF(p) == o and p[7] == "true" for p in PE.D["payment"])
        assert (e["escrow_delivery_request_status_code"] == "DONE") <= (e["provider_delivery_key"] is not N and e["escrow_delivery_request_completed_at"] is not N) and e["request_attempt_count"] >= 1
    for x in R["delivery_issue"]:                                                                                               # 179·206
        assert all(v is N or v >= 0 for v in (x["compensation_claim_amount"], x["compensation_received_amount"])) and (x["compensation_received_amount"] is N or x["compensation_claimed_at"])
        assert x["issue_resolved_at"] is N or x["issue_resolved_at"] >= x["issue_found_at"]
        if x["issue_type_code"] == "DAMAGED" and x["compensation_claimed_at"]:                                                    # 180: 받은 날부터 14일
            got = dv[x["delivery_id"]]["delivery_completed_at"]; assert x["compensation_claimed_at"] <= (dt.datetime.fromisoformat(got) + dt.timedelta(days=14)).strftime("%Y-%m-%d %H:%M")
    for a in R["delivery_archive"]: assert a["retention_until_date"] == ARC[dv[a["delivery_id"]]["order_id"]]["retention_until_date"]   # 183
    pol = lambda t, at: max((x for x in R[t] if x["policy_start_at"] <= at), key=lambda x: x["policy_start_at"])
    for r in R["return_request"]:
        assert (r["return_arrived_at"] is not N) == (r["return_request_status_code"] in ("ARRIVED", "INSPECTED", "COMPLETED")) and (r["return_completed_at"] is not N) == (r["return_request_status_code"] == "COMPLETED")  # 185
        assert (r["return_request_revoked_at"] is not N) == (r["return_request_status_code"] == "REVOKED")
        f, e = r["return_delivery_fee_amount"], r["exchange_round_trip_delivery_fee_amount"]; p = pol("return_policy", r["return_requested_at"])                                                # 186
        assert (f, e) == ((0, 0) if r["responsibility_code"] == "SELLER" else (p["return_delivery_fee_amount"], 0) if r["return_request_type_code"] == "RETURN" else (0, p["exchange_round_trip_delivery_fee_amount"])), r
        assert r["responsibility_code"] in ("SELLER", "CUSTOMER") and all(bool(r["pickup_" + k]) != (r["order_id"] in ARC) for k in ("recipient_name", "recipient_mobile_phone_number", "postal_code", "base_address"))  # 204·205
        items = [x for x in R["return_item"] if x["return_request_id"] == r["return_request_id"]]
        got = max(dv[x["delivery_id"]]["delivery_completed_at"] for x in R["delivery_item"] for i in items if x["order_item_id"] == i["order_item_id"] and dv[x["delivery_id"]]["delivery_reason_code"] in ("FIRST", "RESEND") and dv[x["delivery_id"]]["delivery_completed_at"])
        if r["return_reason_code"] in ("CHANGE_OF_MIND", "SIZE_COLOR") and r["return_request_status_code"] != "REJECTED":                                                       # 187
            assert r["return_requested_at"] <= (dt.datetime.fromisoformat(got) + dt.timedelta(days=p["change_of_mind_return_day_count"])).strftime("%Y-%m-%d %H:%M")
        for i in items:                                                                                                          # 193·194·195
            assert 1 <= i["return_request_quantity"] and (i["inspection_pass_quantity"] or 0) <= i["return_request_quantity"]
            assert (i["exchange_product_variant_id"] is not N) == (r["return_request_type_code"] == "EXCHANGE")
        ref = [f for f in PE.D["refund"] if f[2] == r["return_request_id"]]                                                     # 192·202
        if ref: assert ref[0][10] == PE.bday(r["return_arrived_at"], 3), ref
    assert all(R["return_request"][rr - 1]["order_id"] == o for o, (rr, *_) in PE.RET.items())                                # 결제 예시의 반품요청 번호
    for c in PE.D["payment_collection"]:                                                                                       # 결제수납 213·216(D222)
        if c[2] != "EXCHANGE_DELIVERY": continue
        r = R["return_request"][c[4] - 1]; assert r["order_id"] == c[1] and r["return_request_type_code"] == "EXCHANGE" and r["exchange_round_trip_delivery_fee_amount"] == c[3], c
        sent = [d["created_at"] for d in R["delivery"] if d["return_request_id"] == c[4] and d["delivery_reason_code"] == "EXCHANGE"]
        assert not sent or (c[5] == "PAID" and all(t >= c[-2] for t in sent)), (c, sent)
    assert all(c[4] in [x[4] for x in PE.D["payment_collection"]] for c in [[*([N] * 4), r["return_request_id"]] for r in R["return_request"] if r["return_request_type_code"] == "EXCHANGE" and r["exchange_round_trip_delivery_fee_amount"]])
    assert len({(x["return_request_id"], x["return_image_sequence"]) for x in R["return_image"]}) == len(R["return_image"])   # 196
    for x in R["return_request_status_history"]:                                                                               # 197
        assert x["previous_status_code"] != x["changed_status_code"] and (x["worker_id"] is not N) == (x["change_actor_code"] == "ADMIN")
    for o, v in ORD.items():                                                                                                     # 배송비·추가배송비가 정책과 맞나
        p = pol("delivery_fee_policy", v["ordered_at"]); base = v["normal_total_amount"] - v["product_discount_total_amount"] - v["coupon_discount_total_amount"]
        assert v["delivery_fee_amount"] == (0 if base >= p["free_delivery_standard_amount"] else p["base_delivery_fee_amount"]), (o, base, p)
        post = (ADDR.get(o) or ARC.get(o) or {}).get("postal_code")
        area = [a for a in R["extra_delivery_fee_area"] if post and a["start_postal_code"] <= post <= a["end_postal_code"] and a["area_start_at"] <= v["ordered_at"] and (a["area_end_at"] is N or v["ordered_at"] < a["area_end_at"])]
        assert v["extra_delivery_fee_amount"] == (area[0]["extra_delivery_fee_amount"] if area else 0), o
    for a in R["extra_delivery_fee_area"]: assert a["start_postal_code"] <= a["end_postal_code"] and a["extra_delivery_fee_amount"] >= 1   # 199
    for t, c in (("delivery", "tracking_printed_at"), ("delivery_issue", "issue_found_at"), ("return_request", "return_requested_at"), ("return_request_status_history", "status_changed_at")):
        v = [x[c] for x in R[t]]; assert v == sorted(v), t                                                                     # 번호는 시간순(D157)
    print({k: len(v) for k, v in D.items()})

check()
if __name__ == "__main__" and len(sys.argv) > 1:
    X.TABLES.update({t["name"]: t for t in M.T}); X.DATA.update(D)
    for t in sys.argv[2:] or [t["name"] for t in M.T]: print(t, X.add(sys.argv[1], t), flush=True)
