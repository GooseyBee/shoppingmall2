"""테이블 탭 맨 아래에 예시 데이터 표(10줄)를 넣는다(사용자 요청 2026-11-25, D120).
실행: python3 docs/generator/example_data.py <Numbers에 열린 문서 이름> <테이블>
DB에 넣는 시험이 아니라 눈으로 보는 예시(D116). 사람 이름·연락처는 지어낸 값.
생성기로 파일을 다시 만들면 이 표는 없어지므로 다시 실행한다.
"""
import sys, subprocess
import product_tables as P, customer_tables as C, order_tables as O, common_tables as CM

N = None
TABLES = {t["name"]: t for t in CM.T + P.T + C.T + O.T}
AREA = 24  # 본 표와 예시 표 사이 간격

# 예시 사람 i의 이름·휴대전화번호·해시·이메일 4칸 목록을 만든다(지어낸 값).
def who(i, name): return [name, f"0100000{i:04d}", f"mh{i:02d}", f"user{i:02d}@example.com"]
NOBODY = [N, N, N, N]
CHANNEL = ["PC", "MOBILE", "MOBILE", "APP", "PC", "MOBILE", "PC", "MOBILE", "PC", "MOBILE", "APP", "MOBILE"]
GUEST = {}   # 비회원주문(D227): 주문 → [주문자 4칸, 조회비밀번호, 실패횟수, 잠금, 수정일시]
def order(i, no, member, person, pw, at, until, money, fail=0, lock=N, removed=N, updated=N, extra=0, linked=N, gupdated=N):
    """person·pw·fail·lock은 비회원주문 칸. 회원 주문은 주문자를 저장하지 않음(D227).
    비회원주문 줄은 개인정보를 지웠거나(removed) 회원에 이어붙이면(linked) 없음(조건 226)"""
    if member is N and removed is N and linked is N:
        GUEST[i] = [i, *person, pw, fail, lock, at, N, gupdated or at, N]
    return [i, no, f"req{i:02d}", at, CHANNEL[i - 1], "DIRECT" if i % 4 == 0 else "CART", until, member, linked, removed, *money[:4], extra, *money[4:], at, N, updated or at, N]   # extra = 추가배송비(D200)

# 비회원 개인정보 동의를 철회한 주문(2번은 진행 중, 16·19번은 바로 분리보관)
REVOKED = {(2, 2): "2026-11-25 14:00", (16, 2): "2026-07-01 11:00", (19, 2): "2026-08-01 15:00"}
HOOD = ["레이어드 후드", "네이비", "S", "T1NVS"]
JACKET = ["소프트 자켓", "그레이", "프리", "T2GR00F"]
PANTS = ["데님 팬츠", "블랙", "M", "T3BKM"]
CAP = ["볼캡", "블랙", "프리", "T4BK00F"]
KNIT = ["니트", "아이보리", "프리", "T6IV00F"]
ANORAK = ["플리스 아노락", "핑크", "프리", "T5PK00F"]
def item(i, order_id, variant, origin, name, qty, normal, sale, coupon, point, earn, status, at, updated):
    """주문상품(order_item) 예시 한 줄을 만든다. 할인금액·결제금액은 정상가·판매가·수량·쿠폰·적립금으로 계산해 넣는다."""
    return [i, order_id, variant, origin, *name, qty, normal, sale, (normal - sale) * qty, coupon, point, sale * qty - coupon - point, *earn, status, at, N, updated, N]

def hist(i, item_id, prev, now, at, actor, reason=N, content=N, by=N):
    """주문상품 상태이력(order_item_status_history) 한 줄을 만든다(이전 상태 → 바뀐 상태, 일시, 주체)."""
    return [i, item_id, prev, now, at, actor, by, reason, content, at[:16], by, at[:16], by]

C, SY, AD = "CUSTOMER", "SYSTEM", "ADMIN"
def chain(items):
    """주문상품마다 상태 단계 목록을 받아, 이전 상태를 이어 붙인 상태이력 줄들을 번호 순서대로 만들어 돌려준다."""
    out = []
    for item_id, steps in items:
        prev = N
        for st in steps:
            now, at, actor = st[:3]
            out.append(hist(len(out) + 1, item_id, prev, now, at, actor, st[3] if len(st) > 3 else N, st[4] if len(st) > 4 else N, by=3 if actor == AD else N)); prev = now
    return out
def addr(order_id, i, name, tel, post, base, detail, msg, at, updated=N):
    """주문배송지(order_address) 예시 한 줄을 만든다."""
    return [order_id, name, f"0100000{i:04d}", tel, post, base, detail, msg, at, N, updated or at, N]

DATA = {
    "orders": [
        order(1, "20261125-7K3F9Q", 1, who(1, "김하늘"), N, "2026-11-25 10:00", "2026-11-25 10:30", (497000, 99400, 0, 0, 0, 397600)),
        order(2, "20261125-M2X8PA", N, who(2, "이나무"), "pw02", "2026-11-25 10:20", "2026-11-25 10:50", (109000, 21800, 0, 0, 0, 87200)),
        order(3, "20261125-Q9T4LC", 2, who(3, "박바다"), N, "2026-11-25 11:00", "2026-11-25 11:30", (117000, 0, 1000, 0, 0, 116000)),
        order(4, "20261125-B6R1ZE", 3, who(4, "최구름"), N, "2026-11-25 11:10", "2026-11-25 11:40", (79000, 15800, 0, 0, 63200, 3000), extra=3000),   # 제주라 추가배송비 3,000원은 카드로(적립금은 상품에만, D105·D212)
        order(5, "20261125-H5W7NU", N, who(5, "정소리"), "pw05", "2026-11-25 11:30", "2026-11-26 11:30", (39000, 0, 0, 3000, 0, 42000)),
        order(6, "20261125-D8J2VK", 2, who(3, "박바다"), N, "2026-11-25 12:00", "2026-11-25 12:30", (39000, 0, 2000, 3000, 5000, 35000)),
        order(7, "20261125-F3Y6SG", 4, who(7, "한별"), N, "2026-11-25 12:10", "2026-11-25 12:40", (279000, 55800, 0, 0, 0, 223200)),
        order(8, "20261001-T7C9XB", 6, NOBODY, N, "2026-10-01 09:00", "2026-10-01 09:30", (139000, 27800, 0, 0, 0, 111200), removed="2026-11-10 21:00", updated="2026-11-10 21:00"),
        order(9, "20201110-P4N5HD", N, NOBODY, N, "2020-11-10 15:00", "2020-11-10 15:30", (79000, 0, 0, 0, 0, 79000), removed="2025-11-26 03:00", updated="2025-11-26 03:00"),
        order(10, "20261125-W1L8QR", N, who(10, "오산들"), "pw10", "2026-11-25 13:00", "2026-11-25 13:30", (139000, 27800, 0, 0, 0, 111200), fail=5, lock="2026-11-25 13:40", gupdated="2026-11-25 13:10"),
        order(11, "20261125-Z5E2MY", 5, who(11, "문하나"), N, "2026-11-25 13:20", "2026-11-25 13:50", (79000, 15800, 0, 0, 0, 63200)),
        order(12, "20261125-A9U6KT", 7, who(12, "강두리"), N, "2026-11-25 13:40", "2026-11-25 14:10", (109000, 21800, 0, 0, 0, 87200), linked="2026-11-26 09:00", updated="2026-11-26 09:00"),   # 비회원으로 주문 → 다음 날 가입해 이어붙임(D225)
    ],
    "order_item": [
        item(1, 1, 1, N, HOOD, 1, 79000, 63200, 0, 0, (600, 632, 0), "SHIPPING", "2026-11-25 10:00", "2026-11-26 15:00"),
        item(2, 1, 3, N, JACKET, 1, 279000, 223200, 0, 0, (2200, 2232, 0), "PREPARING", "2026-11-25 10:00", "2026-11-25 10:05"),
        item(3, 1, 5, N, PANTS, 1, 139000, 111200, 0, 0, (1100, 1112, 0), "CANCELED", "2026-11-25 10:00", "2026-11-25 18:00"),
        item(4, 2, 7, N, ANORAK, 1, 109000, 87200, 0, 0, (0, 0, 0), "PREPARING", "2026-11-25 10:20", "2026-11-25 10:25"),
        item(5, 3, 6, N, CAP, 2, 39000, 39000, 667, 0, (600, 774, 0), "PREPARING", "2026-11-25 11:00", "2026-11-25 16:00"),
        item(6, 4, 1, N, HOOD, 1, 79000, 63200, 0, 63200, (600, 0, 0), "PREPARING", "2026-11-25 11:10", "2026-11-25 11:10"),
        item(7, 5, 6, N, CAP, 1, 39000, 39000, 0, 0, (0, 0, 0), "PENDING", "2026-11-25 11:30", "2026-11-25 11:30"),
        item(8, 6, 6, N, CAP, 1, 39000, 39000, 2000, 5000, (300, 320, 0), "PREPARING", "2026-11-25 12:00", "2026-11-25 12:03"),
        item(9, 7, 3, N, JACKET, 1, 279000, 223200, 0, 0, (2200, 2232, 0), "CANCELED", "2026-11-25 12:10", "2026-11-25 12:40"),
        item(10, 3, 6, 5, CAP, 1, 39000, 39000, 333, 0, (300, 386, 0), "CANCELED", "2026-11-25 16:00", "2026-11-25 16:00"),
        item(11, 8, 5, N, PANTS, 1, 139000, 111200, 0, 0, (1100, 1112, 0), "CONFIRMED", "2026-10-01 09:00", "2026-10-11 14:00"),
        item(12, 9, 8, N, KNIT, 1, 79000, 79000, 0, 0, (0, 0, 0), "CONFIRMED", "2020-11-10 15:00", "2020-11-25 14:00"),
        item(13, 10, 5, N, PANTS, 1, 139000, 111200, 0, 0, (0, 0, 0), "CANCELED", "2026-11-25 13:00", "2026-11-25 18:40"),
        item(14, 11, 1, N, HOOD, 1, 79000, 63200, 0, 0, (600, 632, 0), "PREPARING", "2026-11-25 13:20", "2026-11-25 13:25"),
        item(15, 12, 7, N, ANORAK, 1, 109000, 87200, 0, 0, (0, 0, 0), "CANCELED", "2026-11-25 13:40", "2026-11-26 10:30"),
    ],
    "order_item_status_history": chain([
        (1, [("PENDING", "2026-11-25 10:00:00.120000", C), ("PREPARING", "2026-11-25 10:05:00.300000", SY), ("SHIPPING", "2026-11-26 15:00:00.000000", AD)]),
        (2, [("PENDING", "2026-11-25 10:00:00.120000", C), ("PREPARING", "2026-11-25 10:05:00.300000", SY)]),
        (3, [("PENDING", "2026-11-25 10:00:00.120000", C), ("PREPARING", "2026-11-25 10:05:00.300000", SY), ("CANCELED", "2026-11-25 18:00:00.000000", C, "CHANGE_OF_MIND")]),
        (4, [("PENDING", "2026-11-25 10:20:00.000000", C), ("PREPARING", "2026-11-25 10:25:00.000000", SY)]),
        (5, [("PENDING", "2026-11-25 11:00:00.000000", C), ("PREPARING", "2026-11-25 11:05:00.000000", SY)]),
        (6, [("PENDING", "2026-11-25 11:10:00.000001", C), ("PREPARING", "2026-11-25 11:10:00.000002", SY)]),
        (7, [("PENDING", "2026-11-25 11:30:00.000000", C)]),
        (8, [("PENDING", "2026-11-25 12:00:00.000000", C), ("PREPARING", "2026-11-25 12:03:00.000000", SY)]),
        (9, [("PENDING", "2026-11-25 12:10:00.000000", C), ("CANCELED", "2026-11-25 12:40:00.000000", SY, "PAYMENT_EXPIRED")]),
        (10, [("PREPARING", "2026-11-25 16:00:00.000001", C), ("CANCELED", "2026-11-25 16:00:00.000002", C, "CHANGE_OF_MIND")]),
        (11, [("PENDING", "2026-10-01 09:00:00.000000", C), ("PREPARING", "2026-10-01 09:05:00.000000", SY), ("SHIPPING", "2026-10-02 15:00:00.000000", AD), ("DELIVERED", "2026-10-04 14:00:00.000000", SY), ("CONFIRMED", "2026-10-11 14:00:00.000000", SY)]),
        (12, [("PENDING", "2020-11-10 15:00:00.000000", C), ("PREPARING", "2020-11-10 15:05:00.000000", SY), ("SHIPPING", "2020-11-16 15:00:00.000000", AD), ("DELIVERED", "2020-11-18 14:00:00.000000", SY), ("CONFIRMED", "2020-11-25 14:00:00.000000", SY)]),
        (13, [("PENDING", "2026-11-25 13:00:00.000000", C), ("PREPARING", "2026-11-25 13:05:00.000000", SY), ("CANCELED", "2026-11-25 18:40:00.000000", AD, "ETC", "사기 의심 주문이라 관리자가 취소")]),   # 사기 의심으로 관리자가 취소(D216)
        (14, [("PENDING", "2026-11-25 13:20:00.000000", C), ("PREPARING", "2026-11-25 13:25:00.000000", SY)]),
        (15, [("PENDING", "2026-11-25 13:40:00.000000", C), ("PREPARING", "2026-11-25 13:45:00.000000", SY), ("CANCELED", "2026-11-26 10:30:00.000000", C, "CHANGE_OF_MIND")]),   # 송장을 뽑았다 취소한 뒤 고객 취소(D216)
    ]),
    "order_address": [
        addr(1, 1, "김하늘", N, "06236", "서울 강남구 예시로 1", "101호", "문 앞에 놓아 주세요", "2026-11-25 10:00"),
        addr(2, 2, "이나무", N, "48058", "부산 해운대구 예시로 2", "202호", N, "2026-11-25 10:20"),
        addr(3, 21, "선물받는이", "0210000021", "34126", "대전 유성구 예시로 3", "303호", "선물이에요", "2026-11-25 11:00"),
        addr(4, 4, "최구름", N, "63122", "제주 제주시 예시로 4", N, N, "2026-11-25 11:10"),
        addr(5, 5, "정소리", N, "13494", "경기 성남시 예시로 5", "505호", "경비실에 맡겨 주세요", "2026-11-25 11:30"),
        addr(6, 3, "박바다", N, "34126", "대전 유성구 예시로 6", "606호", N, "2026-11-25 12:00"),
        addr(7, 7, "한별", N, "61475", "광주 동구 예시로 7", "707호", N, "2026-11-25 12:10"),
        addr(10, 10, "오산들", "0310000010", "18453", "경기 화성시 예시로 10", N, N, "2026-11-25 13:00"),
        addr(11, 11, "문하나", N, "21554", "인천 남동구 예시로 12", "1102호", N, "2026-11-25 13:20", "2026-11-25 15:00"),
        addr(12, 12, "강두리", N, "24341", "강원 춘천시 예시로 12", N, "배송 전 연락 주세요", "2026-11-25 13:40"),
    ],
    # 약관번호: 1 이용약관, 2 비회원 개인정보, 3 14세 이상 (4~6은 2020년 버전)
    "order_terms_agreement": [[o, t, at, REVOKED.get((o, t)), at, N, REVOKED.get((o, t), at), N] for o, ts, at in [
        (2, (1, 2, 3), "2026-11-25 10:20"), (5, (1, 2, 3), "2026-11-25 11:30"), (9, (4, 5, 6), "2020-11-10 15:00"),
        (10, (1, 2, 3), "2026-11-25 13:00"), (12, (1, 2, 3), "2026-11-25 13:40")] for t in ts],
    # 작성자: 3 관리자, 5 상담사, 8 상담사
    "order_memo": [[i, o, w, m, at, w, *(("2025-11-26 03:00", N) if o == 9 else (at, w))] for i, o, w, m, at in [
        (1, 1, 5, "사이즈 문의 전화 옴", "2026-11-25 10:30"), (2, 1, 5, "S로 안내함", "2026-11-25 10:40"),
        (3, 1, 3, "팬츠 취소 확인, 나머지 먼저 출고", "2026-11-25 18:20"), (4, 3, 8, "선물 포장 문의, 포장 서비스 없다고 안내", "2026-11-25 11:20"),
        (5, 3, 3, "볼캡 1개 취소 확인", "2026-11-25 16:10"), (6, 5, 8, "가상계좌 입금 기한 문의, 내일까지 안내", "2026-11-25 11:50"),
        (7, 8, 5, "배송 문의, 배송완료 확인해 드림", "2026-10-05 14:00"), (8, 9, 5, "(개인정보 파기)", "2020-11-15 11:00"),
        (9, 10, 8, "조회 비밀번호를 잊었다고 전화 옴", "2026-11-25 13:15"), (10, 11, 5, "배송지 변경 요청, 고객이 직접 변경함", "2026-11-25 15:05")]],
    "cart": [[i, m, h, e, at, N, up, N] for i, m, h, e, at, up in [
        (1, 1, N, N, "2026-11-20 10:00", "2026-11-25 10:05"), (2, 2, N, N, "2026-11-21 09:30", "2026-11-21 09:30"),
        (3, N, "h3a9", "2026-12-25 14:00", "2026-11-25 14:00", "2026-11-25 14:00"), (4, N, "h7c2", "2026-12-20 08:00", "2026-11-19 08:00", "2026-11-20 08:00"),
        (5, 3, N, N, "2026-11-22 20:10", "2026-11-22 20:10"), (6, N, "h1f5", "2026-11-24 23:00", "2026-10-25 23:00", "2026-10-25 23:00"),
        (7, 4, N, N, "2026-11-23 11:00", "2026-11-23 11:00"), (8, 5, N, N, "2026-11-24 16:45", "2026-11-24 16:45"),
        (9, N, "h9e0", "2026-12-24 12:00", "2026-11-24 12:00", "2026-11-24 12:00"), (10, 7, N, N, "2026-11-25 09:00", "2026-11-25 09:00")]],
    "cart_item": [[i, c, v, q, at, N, at, N] for i, c, v, q, at in [
        (1, 1, 6, 2, "2026-11-20 10:00"), (2, 1, 2, 1, "2026-11-24 10:00"), (3, 2, 2, 2, "2026-11-21 09:30"), (4, 3, 1, 1, "2026-11-25 14:00"),
        (5, 3, 4, 1, "2026-11-25 14:00"), (6, 5, 9, 1, "2026-11-22 20:10"), (7, 7, 3, 1, "2026-11-23 11:00"), (8, 8, 5, 12, "2026-11-24 16:45"),
        (9, 9, 3, 1, "2026-11-24 12:00"), (10, 10, 2, 3, "2026-11-25 09:00")]],
}

# 분리보관 예시용 옛 주문 9개(13~21). (주문, 회원, 주문일, 끝난 일시, 보관일시, 이름) 회원이 없으면 비회원의 동의 철회
OLD = [(13, 6, "2026-09-10", "2026-09-20 14:00", "2026-11-10 21:00", "송여섯"), (14, 9, "2026-03-05", "2026-03-15 14:00", "2026-06-01 10:00", "유아홉"),
       (15, 9, "2026-04-01", "2026-04-01 20:00", "2026-06-01 10:00", "유아홉"), (16, N, "2026-05-10", "2026-05-20 14:00", "2026-07-01 11:00", "임비회"),
       (17, 10, "2025-12-01", "2025-12-11 14:00", "2026-02-10 09:00", "조열"), (18, 11, "2026-08-08", "2026-08-18 14:00", "2026-08-18 14:00", "차열하나"),
       (19, N, "2026-07-07", "2026-07-17 14:00", "2026-08-01 15:00", "표손님"), (20, 12, "2024-06-01", "2024-06-11 14:00", "2026-01-15 13:00", "하열둘"),
       (21, 12, "2025-02-02", "2025-02-12 14:00", "2026-01-15 13:00", "하열둘")]
def arch(order_id, member, i, name, end, at, post, base):
    """분리보관 주문(order_archive) 예시 한 줄을 만든다. 회원이면 탈퇴(WITHDRAWN), 아니면 동의 철회로 적고, 보존기한은 끝난 날 + 5년."""
    return [order_id, "WITHDRAWN" if member else "CONSENT_REVOKED", at, f"{int(end[:4]) + 5}{end[4:10]}", name, f"0100000{i:04d}", f"mh{i:02d}", f"user{i:02d}@example.com",
            name, f"0100000{i:04d}", N, post, base, N, at, N, at, N]
def plus_days(d, n):
    """날짜 글자 d에 n일을 더한 날짜 글자를 돌려준다."""
    import datetime
    return str(datetime.date.fromisoformat(d) + datetime.timedelta(days=n))
# 주문이 끝난 날(조건 227)이 반품 거절일인 주문: 보존기한은 이날 + 5년(설계에_알릴것 35)
RR_END = {13: "2026-09-26 10:00"}
def add_old():
    """분리보관 예시용 옛 주문(OLD 목록)의 주문·주문상품·상태이력·약관동의·분리보관 줄을 DATA에 더한다."""
    steps = []
    DATA["order_archive"] = [arch(8, 6, 6, "송여섯", "2026-10-20 11:00", "2026-11-10 21:00", "06236", "서울 강남구 예시로 8")]
    for o, m, day, end, at, name in OLD:
        cancel, oi, start = o == 15, o + 3, day + " 09:00"
        CHANNEL.append("PC")
        DATA["orders"].append(order(o, day.replace("-", "") + f"-OLD{o}XA", m, NOBODY, N, start, day + " 09:30", (39000, 0, 0, 3000, 0, 42000), removed=at, updated=at))
        DATA["order_item"].append(item(oi, o, 6, N, CAP, 1, 39000, 39000, 0, 0, (300, 390, 0) if m else (0, 0, 0), "CANCELED" if cancel else "CONFIRMED", start, end))
        s = [("PENDING", start + ":00.000000", C), ("PREPARING", day + " 09:05:00.000000", SY)]
        if cancel: s.append(("CANCELED", end + ":00.000000", AD, "OUT_OF_STOCK"))
        else:
            s += [("SHIPPING", plus_days(day, 1) + " 15:00:00.000000", AD), ("DELIVERED", plus_days(day, 3) + " 14:00:00.000000", SY), ("CONFIRMED", plus_days(day, 10) + " 14:00:00.000000", SY)]
        steps.append((oi, s))
        if not m: DATA["order_terms_agreement"] += [[o, t, start, REVOKED.get((o, t)), start, N, REVOKED.get((o, t), start), N] for t in (1, 2, 3)]
        DATA["order_archive"].append(arch(o, m, 30 + o if not m else m, name, RR_END.get(o, end), at, "48058", f"부산 해운대구 예시로 {o}"))
    n = len(DATA["order_item_status_history"])
    DATA["order_item_status_history"] += [[n + h[0], *h[1:]] for h in chain(steps)]
add_old()

# 반품·교환 예시용 주문(D213). 22 변심 반품(송장에 나머지주소가 빠져 다시 보냄), 23 파손 반품(택배사 청구), 24 사이즈 교환(S → M),
# 25 불량 반품(창고 도착), 26 불량 신청이 검수 불합격으로 반송(뒤에 탈퇴해 분리보관), 27 교환 회수 중, 28 변심 반품 신청만
def add_returns():
    CHANNEL.extend(["PC", "MOBILE", "APP", "MOBILE", "PC", "APP", "MOBILE"])
    DATA["orders"] += [
        order(22, "20261110-R2D7KM", 1, who(1, "김하늘"), N, "2026-11-10 10:00", "2026-11-10 10:30", (139000, 27800, 0, 0, 0, 111200), updated="2026-11-10 10:05"),
        order(23, "20261112-J8V3PW", 4, who(7, "한별"), N, "2026-11-12 11:00", "2026-11-12 11:30", (279000, 55800, 0, 0, 0, 223200), updated="2026-11-12 11:05"),
        order(24, "20261113-C5N9TB", 2, who(3, "박바다"), N, "2026-11-13 12:00", "2026-11-13 12:30", (79000, 15800, 0, 0, 0, 63200), updated="2026-11-13 12:05"),
        order(25, "20261117-K4P7DS", 3, who(4, "최구름"), N, "2026-11-17 10:00", "2026-11-17 10:30", (109000, 21800, 0, 0, 0, 87200), updated="2026-11-17 10:05"),
        order(26, "20261012-G6H2XN", 6, NOBODY, N, "2026-10-12 10:00", "2026-10-12 10:30", (79000, 0, 0, 0, 0, 79000), removed="2026-11-10 21:00", updated="2026-11-10 21:00"),
        order(27, "20261118-T3W8LQ", 5, who(11, "문하나"), N, "2026-11-18 11:00", "2026-11-18 11:30", (79000, 15800, 0, 0, 0, 63200), updated="2026-11-18 11:05"),
        order(28, "20261119-N8B5VY", 1, who(1, "김하늘"), N, "2026-11-19 12:00", "2026-11-19 12:30", (279000, 55800, 0, 0, 0, 223200), updated="2026-11-19 12:05")]
    DATA["order_item"] += [
        item(25, 22, 5, N, PANTS, 1, 139000, 111200, 0, 0, (1100, 1112, 0), "RETURNED", "2026-11-10 10:00", "2026-11-18 16:00"),
        item(26, 23, 3, N, JACKET, 1, 279000, 223200, 0, 0, (2200, 2232, 0), "RETURNED", "2026-11-12 11:00", "2026-11-17 13:00"),
        item(27, 24, 1, N, HOOD, 1, 79000, 63200, 0, 0, (600, 632, 0), "EXCHANGED", "2026-11-13 12:00", "2026-11-20 15:00"),
        item(28, 25, 7, N, ANORAK, 1, 109000, 87200, 0, 0, (800, 872, 0), "DELIVERED", "2026-11-17 10:00", "2026-11-20 14:00"),
        item(29, 26, 8, N, KNIT, 1, 79000, 79000, 0, 0, (300, 390, 0), "CONFIRMED", "2026-10-12 10:00", "2026-10-27 14:00"),
        item(30, 27, 1, N, HOOD, 1, 79000, 63200, 0, 0, (600, 632, 0), "DELIVERED", "2026-11-18 11:00", "2026-11-21 14:00"),
        item(31, 28, 3, N, JACKET, 1, 279000, 223200, 0, 0, (2200, 2232, 0), "DELIVERED", "2026-11-19 12:00", "2026-11-24 14:00")]
    steps = [(25, [("PENDING", "2026-11-10 10:00:00.000000", C), ("PREPARING", "2026-11-10 10:05:00.000000", SY), ("SHIPPING", "2026-11-11 15:00:00.000000", AD),
                   ("DELIVERED", "2026-11-14 14:00:00.000000", SY), ("RETURNED", "2026-11-18 16:00:00.000000", AD, "CHANGE_OF_MIND")]),
             (26, [("PENDING", "2026-11-12 11:00:00.000000", C), ("PREPARING", "2026-11-12 11:05:00.000000", SY), ("SHIPPING", "2026-11-13 15:00:00.000000", AD),
                   ("DELIVERED", "2026-11-14 14:00:00.000000", SY), ("RETURNED", "2026-11-17 13:00:00.000000", AD, "ETC", "고객센터 전화 요청으로 관리자가 반품 처리")]),
             (27, [("PENDING", "2026-11-13 12:00:00.000000", C), ("PREPARING", "2026-11-13 12:05:00.000000", SY), ("SHIPPING", "2026-11-14 15:00:00.000000", AD),
                   ("DELIVERED", "2026-11-16 14:00:00.000000", SY), ("EXCHANGED", "2026-11-20 15:00:00.000000", AD, "CHANGE_OF_MIND")])]
    for it, o, ship, got, conf in ((28, "2026-11-17 10:00", "2026-11-18 15:00", "2026-11-20 14:00", N), (29, "2026-10-12 10:00", "2026-10-13 15:00", "2026-10-15 14:00", "2026-10-27 14:00"),
                                   (30, "2026-11-18 11:00", "2026-11-19 15:00", "2026-11-21 14:00", N), (31, "2026-11-19 12:00", "2026-11-23 15:00", "2026-11-24 14:00", N)):
        s = [("PENDING", o + ":00.000000", C), ("PREPARING", o[:14] + "05:00.000000", SY), ("SHIPPING", ship + ":00.000000", AD), ("DELIVERED", got + ":00.000000", SY)]
        steps.append((it, s + ([("CONFIRMED", conf + ":00.000000", SY)] if conf else [])))   # 26번은 반품이 끝난 뒤 자동 구매확정(조건 191)
    n = len(DATA["order_item_status_history"])
    DATA["order_item_status_history"] += [[n + h[0], *h[1:]] for h in chain(steps)]
    DATA["order_address"] += [
        addr(22, 1, "김하늘", N, "06236", "서울 강남구 예시로 1", "101호", "문 앞에 놓아 주세요", "2026-11-10 10:00"),
        addr(23, 7, "한별", N, "61475", "광주 동구 예시로 7", "707호", N, "2026-11-12 11:00"),
        addr(24, 3, "박바다", N, "34126", "대전 유성구 예시로 6", "606호", N, "2026-11-13 12:00"),
        addr(25, 4, "최구름", N, "04001", "서울 마포구 예시로 25", "2층", N, "2026-11-17 10:00"),
        addr(27, 11, "문하나", N, "21554", "인천 남동구 예시로 12", "1102호", N, "2026-11-18 11:00"),
        addr(28, 1, "김하늘", N, "06236", "서울 강남구 예시로 1", "101호", "문 앞에 놓아 주세요", "2026-11-19 12:00")]
    DATA["order_archive"].append(arch(26, 6, 6, "송여섯", "2026-10-27 14:00", "2026-11-10 21:00", "06236", "서울 강남구 예시로 26"))
add_returns()
# 비회원 주문 예시 7개(29~35, D227). 비회원주문 표를 10줄로 채우려고 더함. 모두 결제를 마치고 배송준비중
NEWG = [(29, "20261126-G2K7MA", "윤가람", "2026-11-26 10:", HOOD, 1, (79000, 15800, 0, 0, 0, 63200), 63200, "06236", "서울 강남구 예시로 29", 0, N, N),
        (30, "20261127-G5P3RB", "서다온", "2026-11-27 11:", CAP, 6, (39000, 0, 0, 3000, 0, 42000), 39000, "13494", "경기 성남시 예시로 30", 2, N, "2026-11-28 09:12"),
        (31, "20261128-G8T1SC", "남보라", "2026-11-28 14:", PANTS, 5, (139000, 27800, 0, 0, 0, 111200), 111200, "04001", "서울 마포구 예시로 31", 0, N, N),
        (32, "20261129-G3W6TD", "백하람", "2026-11-29 09:", KNIT, 8, (79000, 0, 0, 0, 0, 79000), 79000, "21554", "인천 남동구 예시로 32", 5, "2026-12-01 10:40", "2026-12-01 10:10"),
        (33, "20261130-G6Y4UE", "진소윤", "2026-11-30 20:", ANORAK, 7, (109000, 21800, 0, 0, 0, 87200), 87200, "34126", "대전 유성구 예시로 33", 1, N, "2026-12-01 08:00"),
        (34, "20261201-G9B2VF", "구나래", "2026-12-01 13:", JACKET, 3, (279000, 55800, 0, 0, 0, 223200), 223200, "61475", "광주 동구 예시로 34", 0, N, N),
        (35, "20261202-G4D8WG", "엄이슬", "2026-12-02 16:", CAP, 6, (39000, 0, 0, 3000, 0, 42000), 39000, "48058", "부산 해운대구 예시로 35", 0, N, N)]
def add_guests():
    """비회원 주문 예시(NEWG 목록)의 주문·주문상품·상태이력·배송지·약관동의 줄을 DATA에 더한다."""
    CHANNEL.extend(["MOBILE", "PC", "MOBILE", "APP", "MOBILE", "PC", "MOBILE"])
    steps = []
    for o, no, name, t, prod, var, money, sale, post, base, fail, lock, gup in NEWG:
        at, ok = t + "00", t + "05"
        DATA["orders"].append(order(o, no, N, who(o, name), f"pw{o}", at, t + "30", money, fail=fail, lock=lock, gupdated=gup, updated=ok))
        DATA["order_item"].append(item(o + 3, o, var, N, prod, 1, money[0], sale, 0, 0, (0, 0, 0), "PREPARING", at, ok))
        steps.append((o + 3, [("PENDING", at + ":00.000000", C), ("PREPARING", ok + ":00.000000", SY)]))
        DATA["order_address"].append(addr(o, o, name, N, post, base, N, N, at))
        DATA["order_terms_agreement"] += [[o, k, at, N, at, N, at, N] for k in (1, 2, 3)]
    n = len(DATA["order_item_status_history"])
    DATA["order_item_status_history"] += [[n + h[0], *h[1:]] for h in chain(steps)]
add_guests()
DATA["guest_order"] = [GUEST[o] for o in sorted(GUEST)]
DATA["order_policy"] = [[i, at, d, k, 30, w, 3, w, 3] for i, at, d, k, w in [
    (1, "2020-01-01 00:00", 7, 7, "2019-12-20 10:00"), (2, "2021-01-01 00:00", 7, 10, "2020-12-20 10:00"), (3, "2022-01-01 00:00", 7, 14, "2021-12-20 10:00"),
    (4, "2023-01-01 00:00", 7, 14, "2022-12-20 10:00"), (5, "2024-01-01 00:00", 7, 20, "2023-12-20 10:00"), (6, "2025-01-01 00:00", 7, 20, "2024-12-20 10:00"),
    (7, "2026-01-01 00:00", 7, 25, "2025-12-20 10:00"), (8, "2026-07-01 00:00", 7, 30, "2026-06-20 10:00"), (9, "2027-01-01 00:00", 8, 30, "2026-11-20 10:00"),
    (10, "2027-07-01 00:00", 10, 45, "2026-11-24 10:00")]]



NUMBERS_APP = 'application id "com.apple.Numbers"'
def osa(s):
    """AppleScript 글을 osascript로 실행하고 결과 글자를 돌려준다. 실패하면 오류를 보이고 멈춘다."""
    s = s.replace('application "Numbers"', NUMBERS_APP)  # 문서를 여는 앱은 Numbers Creator Studio(com.apple.Numbers)
    r = subprocess.run(["osascript", "-e", s], capture_output=True, text=True, timeout=280)
    if r.returncode: sys.exit("오류 " + r.stderr)
    return r.stdout.strip()


MAXROW, MINROW = 15, 10  # 예시 표는 10~15줄(D216, D237)


def _all():
    """주문·결제·배송 예시 전체(보여 줄 줄을 고를 때 주문마다 몇 표에 나오는지 셈)."""
    import contextlib, io, importlib
    d, tb = dict(DATA), dict(TABLES)
    with contextlib.redirect_stdout(io.StringIO()):
        for m in ("payment_example", "delivery_example"):
            try:
                mod = importlib.import_module(m); d.update(mod.D); tb.update({t["name"]: t for t in mod.M.T})
            except Exception:
                pass
    return d, tb


def view(name, rows, cols):
    """보여 줄 줄(D237): 15줄 이하면 모두. 넘으면 '여러 표에 나오는 주문'의 줄부터 15줄. 표 안의 원래 순서는 지킴.
    전체 예시(조건 점검에 쓰는 것)는 그대로 두고, Numbers에 넣는 줄만 고른다."""
    if len(rows) <= MAXROW: return rows
    d, tb = _all()
    names = lambda t: [c[1] for c in tb[t]["cols"]]
    # 표마다 줄 → 주문번호
    up = {"order_item": "order_id", "payment_collection": "order_id", "refund": "order_id", "delivery": "order_id", "return_request": "order_id"}
    idx = {t: {r[0]: r[names(t).index(c)] for r in d.get(t, [])} for t, c in up.items() if t in tb}
    pay = {r[0]: idx.get("payment_collection", {}).get(r[names("payment").index("payment_collection_id")]) for r in d.get("payment", [])} if "payment" in tb else {}
    def oid(t, r):
        """표 t의 줄 r이 어느 주문에 속하는지 주문번호를 찾는다(주문번호 칸이 없으면 주문상품·배송·결제 등을 거쳐 찾음). 못 찾으면 None."""
        c = names(t)
        if "order_id" in c: return r[c.index("order_id")]
        for k, m in (("order_item_id", idx.get("order_item")), ("delivery_id", idx.get("delivery")), ("return_request_id", idx.get("return_request")),
                     ("refund_id", idx.get("refund")), ("payment_collection_id", idx.get("payment_collection")), ("payment_id", pay)):
            if k in c and m: return m.get(r[c.index(k)])
        return None
    rich = {}
    for t, rs in d.items():
        if t not in tb: continue
        for o in {oid(t, r) for r in rs} - {None}: rich[o] = rich.get(o, 0) + 1
    rank = {o: i for i, o in enumerate(sorted(rich, key=lambda o: (-rich[o], o)))}
    tc = [c[1] for c in cols]
    # 주문 하나의 줄은 통째로 넣음(흐름이 중간에 끊기지 않게). 넣으면 15줄을 넘는 주문은 건너뜀
    groups = {}
    for i, r in enumerate(rows): groups.setdefault(oid(name, r) if name in tb else i, []).append(i)
    pick = []
    for o in sorted(groups, key=lambda o: (rank.get(o, 10 ** 6), groups[o][0])):
        if len(pick) + len(groups[o]) <= MAXROW: pick += groups[o]
    if len(pick) < MINROW:  # 큰 주문 때문에 10줄이 안 되면 순서대로 채움
        pick += [i for i in range(len(rows)) if i not in pick][:MAXROW - len(pick)]
    pick = sorted(pick)
    return [rows[i] for i in pick]


def add(doc, name):
    """열린 Numbers 문서 doc의 테이블 name 시트에 예시 데이터 표(제목·영문 칸 이름·한글 칸 이름·데이터 줄)를 만들어 넣는다."""
    t = TABLES[name]; cols = t["cols"]; full = DATA[name]
    assert all(len(r) == len(cols) for r in full)
    rows = view(name, full, cols)
    title = f"예시 데이터 {name} {t['kor']}" + (f" (일부만 보임: 전체 {len(full)}줄 중 {len(rows)}줄)" if len(rows) < len(full) else "")
    grid = [[title] + [""] * (len(cols) - 1), [c[1] for c in cols], [c[0] for c in cols]] + [["NULL" if v is N else str(v) for v in r] for r in rows]
    R, K = len(grid), len(cols)
    esc = lambda x: x.replace("\\", "\\\\").replace('"', '\\"')
    L = [f'tell application "Numbers"', f'set d to document "{esc(doc)}"', 'if modified of d then return "modified"',
         f'set s to first sheet of d whose (name is "{name}" or name starts with "{name} ")',  # 시트 이름은 31자에서 잘림(admin_permission_change_history)
         'if (count of (tables of s whose name starts with "예시 데이터")) > 0 then return "이미 있음"',
         'set a to table 1 of s', f'set y to (item 2 of (position of a as list)) + (height of a) + {AREA}',
         'tell s', f'set t to make new table with properties {{row count:{R}, column count:{K}}}', 'end tell', f'set name of t to "{title}"',
         'set footer row count of t to 0', 'set header column count of t to 1', 'set header columns frozen of t to true', 'set header row count of t to 3',
         'set position of t to {0, y}', 'set format of cell range of t to text', 'set font size of cell range of t to 14']
    # 글자 폭에 맞춘 칸 너비(한글은 2배)
    w = lambda x: sum(2 if ord(ch) > 255 else 1 for ch in x)
    for c in range(K):
        L.append(f"set width of column {c+1} of t to {max(84, 8.5 * max([w(g[c]) for g in grid[2:]] + [len(grid[1][c]) * 0.62]) + 18)}")
    for r, g in enumerate(grid, 1):
        for c, v in enumerate(g, 1):
            if v: L.append(f'set value of cell {c} of row {r} of t to "{esc(v)}"')
    head = "{56797, 59367, 62451}"
    L += ["repeat with r from 1 to 3", f"set background color of row r of t to {head}", "set font name of row r of t to \"Helvetica-Bold\"", "end repeat",
          "set font size of cell 1 of row 1 of t to 20", "set alignment of cell 1 of row 1 of t to left", f"set background color of column 1 of t to {head}",
          f'set text wrap of cell 1 of row 1 of t to false',
          "set text wrap of row 2 of t to true", "set height of row 2 of t to 44", "set height of row 1 of t to 36", "save d", 'return (count of tables of s) & " " & (name of table 1 of s)', "end tell"]
    return osa("\n".join(L))


if __name__ == "__main__":
    for n in sys.argv[2:] or list(DATA):  # 표 이름이 없으면 주문 예시 전부
        print(n, add(sys.argv[1], n), flush=True)
