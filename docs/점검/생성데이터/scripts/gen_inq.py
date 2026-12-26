# 문의 생성 데이터: consultation(1:1 문의·상담) + product_inquiry(상품 문의). 비율은 Claude 추정(◆)
# 쓰는 법: python3 -I gen_inq.py <dir> > out.sql   (dir에 orders.tsv, members.tsv)
import random, sys
from datetime import datetime, timedelta

D = sys.argv[1]
R = random.Random(20261226)
END = datetime(2026, 12, 25, 23, 0)
START = datetime(2023, 12, 26)
P = lambda s: datetime.strptime(s, "%Y-%m-%d %H:%M:%S")

orders = []
for line in open(f"{D}/orders.tsv", encoding="utf-8"):
    oid, mid, at, joined, pid, pname, size, color, rt, ra = line.rstrip("\n").split("\t")
    at = P(at)
    if not (START <= at < END):
        continue
    orders.append(dict(oid=int(oid), mid=int(mid), at=at, joined=P(joined), pid=int(pid), pname=pname,
                       size=size, color=color, rt=None if rt == "NULL" else rt, ra=None if ra == "NULL" else P(ra)))
members = [(int(a), P(b), P(c)) for a, b, c in (l.rstrip("\n").split("\t") for l in open(f"{D}/members.tsv"))]

def handlers(t):  # 그때 상담을 맡던 관리자(admin 표의 입사·정지 일시 기준)
    h = [5]
    if t < datetime(2025, 12, 31, 18): h.append(9)
    if t >= datetime(2024, 9, 2, 9): h.append(8)
    return h

def pick_handler(t):
    return 1 if R.random() < 0.05 else R.choice(handlers(t))

def work_time(t):  # 상담사가 일하는 시간(평일 10~18시)으로 밀기
    while t.weekday() >= 5 or not (10 <= t.hour < 18):
        t = (t + timedelta(days=1)).replace(hour=10, minute=R.randint(0, 50)) if t.hour >= 18 or t.weekday() >= 5 else t.replace(hour=10, minute=R.randint(0, 50))
    return t

def customer_time(base, lo_h, hi_h, floor=None):  # 손님이 쓴 시각: base+lo 이후, floor(가입일 등) 이후
    t = base + timedelta(minutes=R.randint(int(lo_h * 60), int(hi_h * 60)))
    h = R.choices(range(24), weights=[1,1,0,0,0,0,1,2,4,5,6,6,7,6,6,6,6,6,6,7,8,8,6,3])[0]
    t = t.replace(hour=h, minute=R.randint(0, 59), second=R.randint(0, 59))
    low = max(base + timedelta(hours=lo_h), floor or base)
    while t < low: t += timedelta(days=1)
    return t

def q(s):
    return "NULL" if s is None else "'" + str(s).replace("\\", "\\\\").replace("'", "''") + "'"
def ts(t):
    return "NULL" if t is None else "'" + t.strftime("%Y-%m-%d %H:%M:%S") + "'"

# ---- 1:1 문의 주제(주문 있음) ----
ORDER_TOPICS = [  # (제목, [(질문, [어울리는 답...])...], 비중)
    ("배송 문의", [("주문한 지 {d}일 지났는데 아직 배송 준비중으로 나와요. 언제 받을 수 있나요?", ["확인해 보니 {n} 출고 예정입니다. 출고되면 문자로 송장번호가 갑니다."]),
                 ("{p} 언제 출고되나요? 주말 전에 받고 싶어요.", ["오늘 출고되었습니다. 송장번호는 주문 상세에서 보실 수 있습니다.", "{n} 출고 예정이라 주말 전에 받으실 수 있습니다."]),
                 ("배송 조회가 이틀째 그대로예요. 확인 부탁드립니다.", ["택배사 물량이 많아 하루 정도 늦어지고 있습니다. 내일 중 도착 예정입니다."])], 30),
    ("사이즈 교환", [("{p} {s} 사이즈를 받았는데 조금 커요. 한 치수 작은 걸로 바꿀 수 있나요?", ["원하시는 사이즈 재고가 있어 교환 가능합니다. 주문 상세에서 신청해 주세요."]),
                   ("{p} {s} 사이즈가 작아서 한 치수 큰 걸로 교환하고 싶어요.", ["주문 상세에서 교환 신청해 주시면 회수 후 바로 새 상품을 보내 드립니다."]),
                   ("사이즈 교환하면 배송비가 드나요?", ["단순 사이즈 교환은 왕복 배송비가 듭니다. 신청 화면에서 금액을 보실 수 있습니다."])], 18),
    ("반품 문의", [("{p} 반품하고 싶어요. 어떻게 하나요?", ["주문 상세에서 반품 신청하시면 택배 기사님이 2~3일 안에 방문합니다."]),
                 ("반품 신청했는데 언제 회수하러 오나요?", ["회수 요청은 접수되어 있습니다. 내일 중 기사님이 방문 예정입니다."]),
                 ("반품 보냈는데 환불은 언제 되나요?", ["상품이 도착해 검수가 끝나면 결제 수단으로 환불됩니다. 카드는 3~5영업일 걸립니다."])], 16),
    ("불량 문의", [("{p} 받았는데 박음질이 풀린 곳이 있어요.", ["불편을 드려 죄송합니다. 반품 신청 때 사진을 올려 주시면 배송비 없이 처리해 드립니다."]),
                 ("{p}에 얼룩이 있어요. 사진은 어디로 보내나요?", ["반품·교환 신청 화면에 사진을 올려 주시면 됩니다. 배송비는 저희가 부담합니다."]),
                 ("지퍼가 잘 안 올라가요. 불량인 것 같아요.", ["확인했습니다. 같은 상품으로 교환해 드리며 배송비는 저희가 부담합니다."])], 8),
    ("배송지 변경", [("출고 전에 주소를 바꾸고 싶어요.", ["아직 출고 전이라 배송지를 바꿔 드렸습니다.", "이미 출고되어 바꿀 수 없습니다. 택배사에 직접 연락해 주세요."]),
                   ("회사 주소로 받고 싶은데 바꿀 수 있나요?", ["주문 상세에서 출고 전까지 직접 바꾸실 수 있습니다."]),
                   ("배송지를 잘못 적었어요. 동 호수가 틀렸어요.", ["아직 출고 전이라 바로 고쳐 드렸습니다."])], 8),
    ("주문 취소", [("주문을 취소하고 싶어요.", ["출고 전이라 주문 상세에서 바로 취소하실 수 있습니다."]),
                 ("옵션을 잘못 골랐어요. 취소하고 다시 주문해도 되나요?", ["취소 후 다시 주문하시면 됩니다. 사용한 포인트는 돌려드립니다."]),
                 ("결제는 했는데 취소하면 바로 환불되나요?", ["카드는 취소 후 3~5영업일 안에 환불됩니다."])], 8),
    ("영수증 발급", [("회사 제출용 영수증이 필요해요.", ["주문 상세의 결제 영수증을 쓰시면 됩니다."]),
                   ("현금영수증 발급되나요?", ["계좌이체 주문은 현금영수증을 발급해 드립니다. 주문 상세에서 신청해 주세요."]),
                   ("거래명세서 받을 수 있나요?", ["이메일로 보내 드렸습니다."])], 6),
    ("적립금 문의", [("구매확정했는데 적립금이 안 보여요.", ["구매확정 다음 날 적립됩니다. 내일 다시 확인 부탁드립니다."]),
                   ("포인트가 생각보다 적게 들어왔어요.", ["할인된 금액 기준으로 적립되어 차이가 있습니다."]),
                   ("반품했는데 쓴 포인트는 돌려받나요?", ["반품이 끝나면 쓰신 포인트도 함께 돌려드립니다."])], 6),
]
NOORDER_TOPICS = [
    ("회원 등급 문의", ["다음 등급이 되려면 얼마나 사야 하나요?", "등급은 언제 바뀌나요?"], ["회원 등급 안내 화면에서 기준 금액을 보실 수 있습니다.", "매달 1일에 지난 실적으로 다시 정해집니다."]),
    ("비밀번호 변경", ["비밀번호 바꾸는 메뉴가 어디 있나요?", "비밀번호를 잊어버렸어요."], ["내 정보 > 비밀번호 변경에서 바꾸실 수 있습니다.", "로그인 화면의 비밀번호 찾기를 이용해 주세요."]),
    ("재입고 문의", ["품절된 상품 재입고 예정이 있나요?", "지난 시즌 상품 다시 나오나요?"], ["다음 달 중 다시 들어올 예정입니다.", "아쉽지만 다시 만들 계획이 없습니다."]),
    ("대량 구매", ["단체로 {k}벌 사고 싶어요.", "회사 단체복 주문 가능한가요?"], ["담당자가 이메일로 견적을 보내 드리겠습니다.", "수량과 사이즈를 알려 주시면 확인 후 연락드리겠습니다."]),
    ("매장 문의", ["오프라인 매장이 있나요?", "직접 입어 보고 살 수 있는 곳이 있나요?"], ["온라인으로만 판매하고 있습니다.", "지금은 매장이 없습니다. 사이즈표를 참고해 주세요."]),
    ("회원 탈퇴", ["탈퇴하면 포인트는 어떻게 되나요?", "탈퇴는 어디서 하나요?"], ["탈퇴하면 남은 포인트는 없어집니다.", "내 정보 맨 아래에서 탈퇴하실 수 있습니다."]),
]
PI_TEMPLATES = [  # ([(질문, [답...])...], 비중)
    ([("키 {h}에 {w}kg인데 {a}, {b} 중 어느 쪽이 맞을까요?", ["{a} 사이즈를 권해 드립니다. 넉넉하게 입으시려면 {b}도 괜찮습니다.", "실측 기준으로 {b} 사이즈를 권해 드립니다."]),
      ("평소 {a} 입는데 이 상품도 {a} 사면 될까요?", ["정사이즈로 나와 평소 사이즈를 고르시면 됩니다.", "조금 작게 나와 {b} 사이즈를 권해 드립니다."]),
      ("어깨가 넓은 편인데 {b} 사이즈가 나을까요?", ["어깨가 넓으시면 {b} 사이즈가 편하실 겁니다."])], 35),
    ([("세탁기에 돌려도 되나요?", ["찬물 단독 세탁을 권합니다. 세탁망에 넣어 주세요."]),
      ("드라이클리닝만 되나요?", ["드라이클리닝을 권합니다.", "손세탁도 괜찮습니다. 찬물에 가볍게 빨아 주세요."]),
      ("건조기 써도 줄지 않나요?", ["건조기를 쓰면 조금 줄 수 있어 자연 건조를 권합니다."])], 15),
    ([("{c} {a} 재입고 예정 있나요?", ["다음 달 중순 들어올 예정입니다.", "이번 주 안에 다시 들어옵니다.", "이번 시즌은 다시 들어오지 않습니다."]),
      ("{c} 색상 다시 들어오나요?", ["다음 달 중순 들어올 예정입니다.", "이번 시즌은 다시 들어오지 않습니다."])], 15),
    ([("소재가 뭔가요? 따가운지 궁금해요.", ["면 100%라 따갑지 않습니다.", "울이 섞여 있어 맨살에는 조금 따가울 수 있습니다."]),
      ("안감이 있나요? 비침이 걱정돼요.", ["안감은 없고 밝은 색은 조금 비칠 수 있습니다.", "안감이 있어 비치지 않습니다."]),
      ("두께감이 어느 정도인가요?", ["봄가을에 입기 좋은 중간 두께입니다.", "얇은 편이라 여름에도 입기 좋습니다."])], 20),
    ([("{c} 색이 화면보다 어두운가요?", ["화면보다 조금 차분한 색입니다.", "화면과 거의 같습니다."]),
      ("로고는 자수인가요, 프린트인가요?", ["가슴 로고는 자수입니다.", "등판 로고는 프린트입니다."]),
      ("기장이 몇 cm인가요?", ["상세 페이지 실측표에 사이즈별 기장이 나와 있습니다."])], 15),
]
SIZES = ["XS", "S", "M", "L", "XL"]

def fill(s, o, **kw):
    a = o["size"] if o["size"] in SIZES else "M"
    i = SIZES.index(a); b = SIZES[min(i + 1, 4)] if i < 4 else SIZES[3]
    return s.format(p=o["pname"], s=o["size"], c=o["color"], d=R.randint(3, 6), n=R.choice(["내일", "모레"]),
                    h=R.randint(155, 188), w=R.randint(45, 90), a=a, b=b, k=R.randint(20, 60), **kw)

def status_for(t, answer_lag):
    age = (END - t).total_seconds() / 86400
    if t + answer_lag <= END and (age > 3 or R.random() < 0.4):
        return "DONE" if age > 90 or R.random() > 0.03 else R.choice(["RECEIVED", "IN_PROGRESS"])  # 최근 90일 안 3%는 아직 못 끝낸 문의
    return R.choice(["RECEIVED", "IN_PROGRESS"])

out = ["SET autocommit=0;"]
rows = []
n_order = round(len(orders) * 0.06 * 0.85)
for o in R.sample(orders, n_order):
    topic = R.choices(ORDER_TOPICS, weights=[t[2] for t in ORDER_TOPICS])[0]
    if o["rt"] and R.random() < 0.6:
        topic = ORDER_TOPICS[1] if o["rt"] == "EXCHANGE" else ORDER_TOPICS[2]
        base = o["ra"]
    else:
        base = o["at"]
    method = R.choices(["BOARD", "PHONE", "CHAT", "EMAIL"], weights=[50, 20, 20, 10])[0]
    t = customer_time(base, 2, 96, o["joined"])
    if method in ("PHONE", "CHAT"): t = work_time(t)
    if t >= END: continue
    qa = R.choice(topic[1])
    rows.append((method, o["mid"], o["oid"], topic[0], fill(qa[0], o), fill(R.choice(qa[1]), o), t))
n_none = round(len(orders) * 0.06 * 0.15)
for _ in range(n_none):
    mid, joined, gone = R.choice(members)
    lo, hi = max(joined, START), min(gone, END)
    if hi <= lo: continue
    t = lo + timedelta(seconds=R.randint(0, int((hi - lo).total_seconds())))
    method = R.choices(["BOARD", "PHONE", "CHAT", "EMAIL"], weights=[50, 20, 20, 10])[0]
    if method in ("PHONE", "CHAT"): t = work_time(t)
    if t >= END: continue
    if method == "PHONE" and R.random() < 0.2: mid = None   # 비회원 전화
    topic = R.choice(NOORDER_TOPICS); k = R.randrange(len(topic[1]))
    dummy = dict(pname="", size="M", color="", oid=None)
    rows.append((method, mid, None, topic[0], fill(topic[1][k], dummy), fill(topic[2][k], dummy), t))

for method, mid, oid, title, content, answer, t in sorted(rows, key=lambda r: r[6]):
    lag = {"PHONE": timedelta(minutes=R.randint(3, 15)), "CHAT": timedelta(minutes=R.randint(5, 25)),
           "EMAIL": timedelta(hours=R.randint(2, 8)), "BOARD": timedelta(hours=R.randint(1, 26))}[method]
    st = status_for(t, lag)
    h = pick_handler(t)
    if method in ("PHONE", "CHAT"):
        content = content + (" (전화 문의)" if method == "PHONE" else " (채팅 문의)")
    ans_at = work_time(t + lag) if st == "DONE" and method in ("BOARD", "EMAIL") else (t + lag if st == "DONE" else None)
    if ans_at and ans_at > END: ans_at = t + lag
    ans = answer if st == "DONE" else None
    handler = h if st != "RECEIVED" else None
    created_by = None if method == "BOARD" else h
    upd_at = ans_at or t
    upd_by = handler if st != "RECEIVED" else created_by
    out.append("INSERT INTO consultation(consultation_method_code,consultation_status_code,member_id,order_id,consultation_title,consultation_content,"
               "consultation_received_at,consultation_answer_content,consultation_answered_at,handler_admin_id,created_at,created_by,updated_at,updated_by) VALUES("
               f"{q(method)},{q(st)},{'NULL' if mid is None else mid},{'NULL' if oid is None else oid},{q(title)},{q(content)},{ts(t)},{q(ans)},{ts(ans_at)},"
               f"{'NULL' if handler is None else handler},{ts(t)},{'NULL' if created_by is None else created_by},{ts(upd_at)},{'NULL' if upd_by is None else upd_by});")

# ---- 상품 문의 ----
pis = []
for o in R.sample(orders, round(len(orders) * 0.03)):
    t = customer_time(o["at"] - timedelta(hours=72), 0, 70, o["joined"])   # 사기 전 0~3일 사이에 물음(가입 뒤)
    if t >= END: continue
    tpl = R.choices(PI_TEMPLATES, weights=[x[1] for x in PI_TEMPLATES])[0]
    qa = R.choice(tpl[0])
    pis.append((o, t, fill(qa[0], o), fill(R.choice(qa[1]), o)))
for o, t, content, answer in sorted(pis, key=lambda r: r[1]):
    lag = timedelta(hours=R.randint(2, 30))
    age = (END - t).total_seconds() / 86400
    answered = (t + lag <= END) and (age > 5 or R.random() < 0.3) and (age > 90 or R.random() > 0.05)
    ans_at = work_time(t + lag) if answered else None
    if ans_at and ans_at > END: ans_at = t + lag
    adm = pick_handler(t) if answered else None
    secret = 1 if R.random() < 0.2 else 0
    out.append("INSERT INTO product_inquiry(product_id,member_id,inquiry_content,is_inquiry_secret,inquiry_written_at,inquiry_answer_content,inquiry_answered_at,"
               "answer_admin_id,created_at,created_by,updated_at,updated_by) VALUES("
               f"{o['pid']},{o['mid']},{q(content)},{secret},{ts(t)},{q(answer if answered else None)},{ts(ans_at)},{'NULL' if adm is None else adm},"
               f"{ts(t)},NULL,{ts(ans_at or t)},{'NULL' if adm is None else adm});")
out.append("COMMIT;")
print("\n".join(out))
print(f"-- consultation {len(rows)}, product_inquiry {len(pis)}", file=sys.stderr)
