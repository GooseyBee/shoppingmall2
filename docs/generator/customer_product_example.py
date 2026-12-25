"""고객·상품 테이블 탭 맨 아래의 예시 데이터 표(D216, D237, D261).
출처: 구현 창이 만든 backend/db/seed_customer_product.py(2026-12-13)를 그대로 옮기고 설계에 맞게 고침(D261).
- 단품 품번은 상품코드+색상코드+사이즈코드(D39), 프리 사이즈 코드는 00F(표준코드 SIZE)라 T2GR00F처럼 씀
- 색상 NV·GR·PK·IV는 표준코드 COLR에 더함(D261)
- 창고·묶인 개수는 재고변동이력 ± 합계와 같게(D30, D253), 잡아 둔 개수는 주문 예시의 PENDING·PREPARING·BACKORDERED 주문상품 수량 합(D247)
주문 예시가 가리키는 번호에 맞춤: 회원 1~16, 단품 1~9, 약관 1~6(example_data.py).
사람 이름·연락처는 지어낸 값. 암호화·해시 칸은 자리만 보이는 값.
실행: python3 docs/generator/customer_product_example.py              → 점검만
      python3 docs/generator/customer_product_example.py <열린 문서 이름> [테이블 ...]  → 그 문서에 있는 표의 탭에 넣음
"""
N = None
ADMIN = 1          # 관리자 번호(관리자 영역 테이블이 아직 없어 FK 없음)
PW = "$2y$10$kfMM1zcWT2HTbsQJmoFECOZdk2caJBES3oFC7xaTJV7dDLb4jNwo6"   # 모든 시험 계정 비밀번호: Test12345! (설계 규칙 10~16자)


def sysc(at, by=N, upd=N, uby=N):
    """시스템 컬럼 4개 값(등록일시, 등록자, 수정일시, 수정자)을 만든다. 수정일시가 없으면 등록일시와 같게 한다."""
    return [at, by, upd or at, uby]


D = {}

# ---------------- 고객 ----------------
D["member_grade"] = [
    [1, "일반", 0, N, 0.0, 1, True, *sysc("2020-01-01 00:00", ADMIN)],
    [2, "실버", 300000, 6, 0.5, 2, True, *sysc("2020-01-01 00:00", ADMIN)],
    [3, "골드", 1000000, 6, 1.0, 3, True, *sysc("2020-01-01 00:00", ADMIN)],
    [4, "VIP", 3000000, 12, 2.0, 4, True, *sysc("2020-01-01 00:00", ADMIN)],
    [5, "VVIP", 5000000, 12, 3.0, 5, True, *sysc("2020-01-01 00:00", ADMIN)],
    [6, "웰컴", 0, N, 0.0, 0, False, *sysc("2020-01-01 00:00", ADMIN, "2022-01-01 00:00", ADMIN)],
    [7, "프렌즈", 100000, 3, 0.3, 0, False, *sysc("2020-01-01 00:00", ADMIN, "2022-01-01 00:00", ADMIN)],
    [8, "블랙", 10000000, 12, 5.0, 6, False, *sysc("2021-01-01 00:00", ADMIN, "2023-01-01 00:00", ADMIN)],
    [9, "스태프", 0, N, 0.0, 0, False, *sysc("2021-03-01 00:00", ADMIN, "2023-01-01 00:00", ADMIN)],
    [10, "앰배서더", 0, N, 2.0, 0, False, *sysc("2022-05-01 00:00", ADMIN, "2024-01-01 00:00", ADMIN)],
]

# (번호, 이름, 전화, 이메일, 생일, 성별, 상태, 등급, 가입, 마지막로그인, 탈퇴, 개인정보비움)
M = [
    (1, "김하늘", "01011110001", "sky@example.com", "1995-04-09", "F", "ACTIVE", 2, "2026-03-02 10:00", "2026-12-10 21:00", N, N),
    (2, "이바다", "01011110002", "sea@example.com", "1990-07-21", "M", "ACTIVE", 2, "2026-04-10 11:00", "2026-12-09 08:30", N, N),
    (3, "박구름", "01011110003", "cloud@example.com", "1998-01-30", N, "ACTIVE", 1, "2026-05-01 09:00", "2026-11-30 19:00", N, N),
    (4, "최별", "01011110004", "star@example.com", "2001-11-02", "F", "ACTIVE", 1, "2026-06-12 14:00", "2026-12-01 12:00", N, N),
    (5, "정하람", "01011110005", "haram@example.com", "1988-03-15", "M", "ACTIVE", 1, "2026-07-07 07:00", "2026-11-28 22:10", N, N),
    (6, "송여섯", N, N, N, N, "WITHDRAWN", 1, "2025-05-01 10:00", "2026-10-15 10:00", "2026-10-20 10:00", "2026-11-10 21:00"),
    (7, "강노을", "01011110007", "noeul@example.com", "1996-09-09", "F", "ACTIVE", 1, "2026-11-26 09:00", "2026-11-26 09:00", N, N),
    (8, "윤정지", "01011110008", "jeongji@example.com", "1993-12-25", "M", "SUSPENDED", 1, "2026-01-05 13:00", "2026-08-01 10:00", N, N),
    (9, "유아홉", N, N, N, N, "WITHDRAWN", 1, "2025-10-01 10:00", "2026-05-01 10:00", "2026-05-20 10:00", "2026-06-01 10:00"),
    (10, "조열", N, N, N, N, "WITHDRAWN", 1, "2025-06-01 10:00", "2026-01-10 10:00", "2026-01-20 10:00", "2026-02-10 09:00"),
    (11, "차열하나", N, N, N, N, "WITHDRAWN", 1, "2026-07-01 10:00", "2026-08-08 09:00", "2026-08-10 10:00", "2026-08-18 14:00"),
    (12, "하열둘", N, N, N, N, "WITHDRAWN", 3, "2024-05-01 10:00", "2025-12-30 10:00", "2026-01-10 10:00", "2026-01-15 13:00"),
    (13, "서지우", "01011110013", N, N, N, "ACTIVE", 1, "2026-06-15 20:00", "2026-12-05 20:00", N, N),
    (14, "한도윤", "01011110014", "doyun@example.com", "2000-02-29", "M", "ACTIVE", 1, "2026-12-01 15:00", N, N, N),
    (15, "오세린", "01011110015", "serin@example.com", "1999-05-05", "F", "ACTIVE", 1, "2026-09-01 10:00", "2026-12-11 09:00", N, N),
    (16, "문태오", "01011110016", "taeo@example.com", "1985-10-10", "M", "ACTIVE", 1, "2026-10-05 10:00", "2026-12-12 18:00", N, N),
]
ACTIVE_ID = [1, 2, 3, 4, 5, 7, 8, 14, 15, 16]          # 아이디로 가입(비밀번호 있음)
LIVE = [m[0] for m in M if m[6] != "WITHDRAWN"]


def h(kind, v):
    """해시값 자리 글자("hmac-종류-값")를 만든다. 값이 None이면 None을 돌려준다."""
    return None if v is None else f"hmac-{kind}-{v}"   # 해시 자리(앱에서 실제 HMAC으로 바꿈)


# 적립금(D319~D329): 변동이력의 회원별 마지막 잔액과 회원 적립금잔액이 같게(조건 291)
# (회원, 유형, 금액, 일시, 주문, 주문상품, 사유, 작업자) — 적립 금액 = 주문 예시의 상품적립예정 + 회원적립예정
PH = [
    (12, "EARN", 690, "2024-06-11 09:00", 20, 23, N, N),
    (12, "EARN", 690, "2025-02-12 09:00", 21, 24, N, N),
    (12, "EXPIRE", -1380, "2026-01-10 10:00", N, N, "탈퇴로 소멸", N),
    (10, "EARN", 690, "2025-12-08 09:00", 17, 20, N, N),
    (10, "EXPIRE", -690, "2026-01-20 10:00", N, N, "탈퇴로 소멸", N),
    (9, "EARN", 690, "2026-03-15 09:00", 14, 17, N, N),
    (9, "EXPIRE", -690, "2026-05-20 10:00", N, N, "탈퇴로 소멸", N),
    (11, "EARN", 690, "2026-08-09 09:00", 18, 21, N, N),
    (11, "EXPIRE", -690, "2026-08-10 10:00", N, N, "탈퇴로 소멸", N),
    (6, "EARN", 690, "2026-09-20 09:00", 13, 16, N, N),
    (6, "EARN", 2212, "2026-10-10 09:00", 8, 11, N, N),
    (6, "EARN", 690, "2026-10-19 09:00", 26, 29, N, N),
    (6, "EXPIRE", -3592, "2026-10-20 10:00", N, N, "탈퇴로 소멸", N),
    (3, "ADJ", 100000, "2026-11-01 10:00", N, N, "오픈 기념 이벤트 지급", ADMIN),
    (2, "ADJ", 10000, "2026-11-02 10:00", N, N, "배송 지연 보상", ADMIN),
    (3, "USE", -63200, "2026-11-25 11:10", 4, N, N, N),
    (2, "USE", -5000, "2026-11-25 12:00", 6, N, N, N),
]
POINT_BALANCE = {}
D["point_history"] = []
for k, (m, typ, amt, at, o, oi, why, by) in enumerate(PH, 1):
    POINT_BALANCE[m] = POINT_BALANCE.get(m, 0) + amt
    assert POINT_BALANCE[m] >= 0                                   # 조건 285
    D["point_history"].append([k, m, typ, amt, POINT_BALANCE[m], at, o, oi, why, by, *sysc(at, by)])
D["point_policy"] = [[i, at, rate, 0, 100, 36, *sysc(w, ADMIN)] for i, at, rate, w in [
    (1, "2020-01-01 00:00", 0.5, "2019-12-20 10:00"), (2, "2021-01-01 00:00", 0.5, "2020-12-20 10:00"), (3, "2022-01-01 00:00", 0.8, "2021-12-20 10:00"),
    (4, "2023-01-01 00:00", 0.8, "2022-12-20 10:00"), (5, "2024-01-01 00:00", 1.0, "2023-12-20 10:00"), (6, "2025-01-01 00:00", 1.0, "2024-12-20 10:00"),
    (7, "2026-01-01 00:00", 1.0, "2025-12-20 10:00"), (8, "2026-07-01 00:00", 1.0, "2026-06-20 10:00"), (9, "2027-01-01 00:00", 1.0, "2026-11-20 10:00"),
    (10, "2027-07-01 00:00", 1.5, "2026-11-24 10:00")]]

D["member"] = []
for i, name, tel, mail, birth, gender, st, grade, joined, last, wd, removed in M:
    gone = removed is not None
    D["member"].append([i, N if gone else name, tel, h("tel", tel), N if tel is None else joined, mail, h("mail", mail),
                        birth, gender, st, grade, POINT_BALANCE.get(i, 0), joined, last, wd, N, removed, *sysc(joined, N, removed or last or joined)])

D["member_login"] = []
k = 0
for i in ACTIVE_ID:
    k += 1
    D["member_login"].append([k, i, "ID", f"user{i:02d}", dict((m[0], m[8]) for m in M)[i], *sysc(dict((m[0], m[8]) for m in M)[i])])
for i, method, ident, at in [(13, "KAKAO", "3812456701", "2026-06-15 20:00"), (1, "NAVER", "nv_9a8b7c6d", "2026-05-01 12:00"),
                             (2, "KAKAO", "3812456702", "2026-06-01 09:00"), (4, "GOOGLE", "108234567890123456789", "2026-07-01 18:00")]:
    k += 1
    D["member_login"].append([k, i, method, ident, at, *sysc(at)])

JOIN = {m[0]: m[8] for m in M}
D["member_password"] = [[i, PW, JOIN[i], 0, N, *sysc(JOIN[i])] for i in ACTIVE_ID]
D["member_password"][7][3:5] = [5, "2026-12-13 23:59"]   # 14번: 5번 틀려 잠김

D["member_verification"] = [
    [1, N, "JOIN", "SMS", "01011110014", "vh01", 0, "2026-12-01 14:58", "2026-12-01 14:56", *sysc("2026-12-01 14:55")],
    [2, N, "JOIN", "SMS", "01011110016", "vh02", 1, "2026-10-05 09:58", "2026-10-05 09:57", *sysc("2026-10-05 09:55")],
    [3, N, "JOIN", "SMS", "01011110015", "vh03", 0, "2026-09-01 09:58", "2026-09-01 09:56", *sysc("2026-09-01 09:55")],
    [4, 3, "FIND_ID", "SMS", "01011110003", "vh04", 0, "2026-11-01 10:03", "2026-11-01 10:01", *sysc("2026-11-01 10:00")],
    [5, 5, "RESET_PASSWORD", "EMAIL", "haram@example.com", "vh05", 0, "2026-11-02 11:30", "2026-11-02 11:10", *sysc("2026-11-02 11:00")],
    [6, 2, "CHANGE_CONTACT", "SMS", "01011110002", "vh06", 0, "2026-10-10 10:03", "2026-10-10 10:02", *sysc("2026-10-10 10:00")],
    [7, N, "JOIN", "SMS", "01099990001", "vh07", 5, "2026-11-20 10:03", N, *sysc("2026-11-20 10:00")],   # 5번 틀리고 실패
    [8, 14, "RESET_PASSWORD", "SMS", "01011110014", "vh08", 0, "2026-12-13 10:03", N, *sysc("2026-12-13 10:00")],  # 아직 입력 안 함
    [9, 1, "FIND_ID", "EMAIL", "sky@example.com", "vh09", 0, "2026-08-01 10:30", N, *sysc("2026-08-01 10:00")],  # 만료
    [10, N, "JOIN", "SMS", "01011110007", "vh10", 0, "2026-11-26 08:58", "2026-11-26 08:56", *sysc("2026-11-26 08:55")],
]

ADDR = [  # (회원, 이름, 받는사람, 휴대전화, 우편번호, 주소, 상세, 기본, 고정)
    (1, "집", "김하늘", "01011110001", "06236", "서울 강남구 테헤란로 1", "101동 1001호", True, False),
    (1, "회사", "김하늘", "01011110001", "04524", "서울 중구 세종대로 2", "8층", False, True),
    (2, "기본 배송지", "이바다", "01011110002", "48058", "부산 해운대구 해운대로 3", "202호", True, False),
    (3, "기본 배송지", "박구름", "01011110003", "61452", "광주 동구 금남로 4", N, True, False),
    (4, "기본 배송지", "최별", "01011110004", "34126", "대전 유성구 대학로 5", "기숙사 3동", True, False),
    (4, "부모님 댁", "최영희", "01022220004", "63122", "제주 제주시 연동 6", N, False, False),
    (5, "기본 배송지", "정하람", "01011110005", "21554", "인천 남동구 예술로 7", "1503호", True, False),
    (7, "기본 배송지", "강노을", "01011110007", "16490", "경기 수원시 팔달구 효원로 8", N, True, False),
    (8, "기본 배송지", "윤정지", "01011110008", "41911", "대구 중구 동성로 9", "3층", True, False),
    (13, "기본 배송지", "서지우", "01011110013", "44677", "울산 남구 삼산로 10", N, True, False),
    (15, "기본 배송지", "오세린", "01011110015", "03187", "서울 종로구 종로 11", "501호", True, False),
    (16, "기본 배송지", "문태오", "01011110016", "13529", "경기 성남시 분당구 판교역로 12", "A동 7층", True, False),
]
D["member_address"] = [[i, m, n, r, t, N, p, a, dt, df, fx, *sysc(JOIN[m])] for i, (m, n, r, t, p, a, dt, df, fx) in enumerate(ADDR, 1)]

D["member_grade_history"] = [[m[0], m[8] + ":00.000000", N, 1, "JOIN", *sysc(m[8])] for m in M]
for mid, start, grade, by in [(1, "2026-12-01 00:00", 2, N), (2, "2026-12-01 00:00", 2, N), (12, "2025-01-01 00:00", 3, N)]:
    for r in D["member_grade_history"]:
        if r[0] == mid and r[2] is None:
            r[2] = start + ":00.000000"
            r[7] = start
    D["member_grade_history"].append([mid, start + ":00.000000", N, grade, "REGULAR", *sysc(start, by)])

D["member_status_history"] = [[m[0], m[8] + ":00.000000", N, "ACTIVE", N, *sysc(m[8])] for m in M]
D["member_status_history"] += [[m[0], m[10] + ":00.000000", "ACTIVE", "WITHDRAWN", "회원 요청으로 탈퇴", *sysc(m[10])] for m in M if m[10]]
D["member_status_history"].append([8, "2026-08-02 10:00:00.000000", "ACTIVE", "SUSPENDED", "부정 구매 의심으로 정지", *sysc("2026-08-02 10:00", ADMIN)])

T_ = "약관 전문(예시)."
D["terms"] = [
    [1, "USE", 2, "이용약관", T_, True, "2024-01-01 00:00", *sysc("2023-12-01 00:00", ADMIN)],
    [2, "GUEST_PRIVACY", 2, "비회원 개인정보 수집·이용 동의", T_, True, "2024-01-01 00:00", *sysc("2023-12-01 00:00", ADMIN)],
    [3, "AGE14", 2, "만 14세 이상 확인", T_, True, "2024-01-01 00:00", *sysc("2023-12-01 00:00", ADMIN)],
    [4, "USE", 1, "이용약관", T_, True, "2020-01-01 00:00", *sysc("2019-12-01 00:00", ADMIN)],
    [5, "GUEST_PRIVACY", 1, "비회원 개인정보 수집·이용 동의", T_, True, "2020-01-01 00:00", *sysc("2019-12-01 00:00", ADMIN)],
    [6, "AGE14", 1, "만 14세 이상 확인", T_, True, "2020-01-01 00:00", *sysc("2019-12-01 00:00", ADMIN)],
    [7, "PRIVACY", 1, "개인정보 수집·이용 동의", T_, True, "2020-01-01 00:00", *sysc("2019-12-01 00:00", ADMIN)],
    [8, "SMS", 1, "문자 수신 동의", T_, False, "2020-01-01 00:00", *sysc("2019-12-01 00:00", ADMIN)],
    [9, "EMAIL", 1, "이메일 수신 동의", T_, False, "2020-01-01 00:00", *sysc("2019-12-01 00:00", ADMIN)],
    [10, "PRIVACY", 2, "개인정보 수집·이용 동의", T_, True, "2024-01-01 00:00", *sysc("2023-12-01 00:00", ADMIN)],
    [11, "SMS", 2, "문자 수신 동의", T_, False, "2026-12-20 00:00", *sysc("2026-12-01 00:00", ADMIN)],  # 시행 예정
]
D["member_terms_agreement"] = []
for m in M:
    terms = [1, 10, 3] + ([8] if m[0] in (1, 2, 5, 15) else []) + ([9] if m[0] in (1, 4) else [])
    for t in terms:
        D["member_terms_agreement"].append([len(D["member_terms_agreement"]) + 1, m[0], t, True, m[8],
                                            m[8] if t in (8, 9) else N, N, *sysc(m[8])])
D["member_terms_agreement"].append([len(D["member_terms_agreement"]) + 1, 2, 8, False, "2026-10-01 09:00", "2026-10-01 09:00", N, *sysc("2026-10-01 09:00")])

D["member_change_history"] = [
    [1, 2, "MOBILE", "01033330002", "01011110002", "2026-10-10 10:03", *sysc("2026-10-10 10:03")],
    [2, 5, "PASSWORD", N, N, "2026-11-02 11:12", *sysc("2026-11-02 11:12")],
    [3, 1, "EMAIL", "sky.old@example.com", "sky@example.com", "2026-06-01 10:00", *sysc("2026-06-01 10:00")],
    [4, 3, "GENDER", "F", N, "2026-07-01 10:00", *sysc("2026-07-01 10:00")],
    [5, 4, "NAME", "최별님", "최별", "2026-08-01 10:00", *sysc("2026-08-01 10:00")],
    [6, 15, "BIRTH", "1999-05-06", "1999-05-05", "2026-09-02 10:00", *sysc("2026-09-02 10:00")],
    [7, 16, "PASSWORD", N, N, "2026-11-11 10:00", *sysc("2026-11-11 10:00")],
    [8, 6, "MOBILE", N, N, "2026-09-01 10:00", *sysc("2026-09-01 10:00")],   # 탈퇴해서 값 비움
    [9, 1, "PASSWORD", N, N, "2026-09-09 09:09", *sysc("2026-09-09 09:09")],
    [10, 13, "EMAIL", N, N, "2026-07-01 11:00", *sysc("2026-07-01 11:00")],
]

D["login_history"] = [
    [1, 1, "ID", "2026-12-10 21:00", True, "203.0.113.10", "Mozilla/5.0 (iPhone)", *sysc("2026-12-10 21:00")],
    [2, 2, "KAKAO", "2026-12-09 08:30", True, "203.0.113.11", "Mozilla/5.0 (Android)", *sysc("2026-12-09 08:30")],
    [3, 14, "ID", "2026-12-13 09:50", False, "198.51.100.7", "Mozilla/5.0 (Macintosh)", *sysc("2026-12-13 09:50")],
    [4, 14, "ID", "2026-12-13 09:51", False, "198.51.100.7", "Mozilla/5.0 (Macintosh)", *sysc("2026-12-13 09:51")],
    [5, N, "ID", "2026-12-12 03:00", False, "192.0.2.99", N, *sysc("2026-12-12 03:00")],       # 없는 아이디
    [6, 13, "KAKAO", "2026-12-05 20:00", True, "203.0.113.13", "Mozilla/5.0 (iPhone)", *sysc("2026-12-05 20:00")],
    [7, 8, "ID", "2026-08-03 10:00", False, "203.0.113.8", "Mozilla/5.0 (Windows)", *sysc("2026-08-03 10:00")],  # 정지 회원
    [8, 15, "ID", "2026-12-11 09:00", True, "2001:db8::15", "Mozilla/5.0 (iPad)", *sysc("2026-12-11 09:00")],
    [9, 16, "ID", "2026-12-12 18:00", True, "203.0.113.16", "Mozilla/5.0 (Windows)", *sysc("2026-12-12 18:00")],
    [10, 4, "GOOGLE", "2026-12-01 12:00", True, "203.0.113.4", "Mozilla/5.0 (Android)", *sysc("2026-12-01 12:00")],
    [11, 3, "ID", "2026-11-30 19:00", True, "203.0.113.3", "Mozilla/5.0 (iPhone)", *sysc("2026-11-30 19:00")],
    [12, 5, "ID", "2026-11-28 22:10", True, "203.0.113.5", "Mozilla/5.0 (Macintosh)", *sysc("2026-11-28 22:10")],
]

D["product_like"] = [[m, p, *sysc(at)] for m, p, at in [
    (1, 1, "2026-11-01 10:00"), (1, 7, "2026-11-02 10:00"), (2, 2, "2026-11-03 10:00"), (3, 3, "2026-11-04 10:00"), (4, 5, "2026-11-05 10:00"),
    (5, 6, "2026-11-06 10:00"), (7, 1, "2026-11-27 10:00"), (13, 8, "2026-11-08 10:00"), (15, 7, "2026-11-09 10:00"), (16, 4, "2026-11-10 10:00")]]
D["wishlist"] = [[m, p, *sysc(at)] for m, p, at in [
    (1, 2, "2026-11-01 11:00"), (1, 10, "2026-11-02 11:00"), (2, 7, "2026-11-03 11:00"), (3, 1, "2026-11-04 11:00"), (4, 6, "2026-11-05 11:00"),
    (5, 3, "2026-11-06 11:00"), (7, 5, "2026-11-28 11:00"), (13, 2, "2026-11-08 11:00"), (15, 9, "2026-11-09 11:00"), (16, 7, "2026-11-10 11:00")]]
D["restock_alert"] = [[i, m, v, at, nt, cn, *sysc(at, N, nt or cn or at)] for i, (m, v, at, nt, cn) in enumerate([
    (1, 12, "2026-11-20 10:00", N, N), (2, 12, "2026-11-21 10:00", N, N), (3, 7, "2026-10-01 10:00", "2026-10-15 09:00", N),
    (4, 14, "2026-11-22 10:00", N, N), (5, 12, "2026-11-23 10:00", N, "2026-11-24 10:00"), (7, 12, "2026-11-27 10:00", N, N),
    (13, 3, "2026-09-01 10:00", "2026-09-10 09:00", N), (15, 12, "2026-11-25 10:00", N, N), (16, 14, "2026-11-26 10:00", N, N),
    (5, 12, "2026-11-30 10:00", N, N)], 1)]

# ---------------- 상품 ----------------
WASH = "드라이클리닝 권장. 표백제 사용 금지."
# (번호, 품번, 이름, 영문, 시즌, 상태, 판매시작, 판매종료, 대표진열, 최대수량, 고시품목, 제조사, 수입자, 제조국, 제조연월, 세탁)
P = [
    (1, "T1", "레이어드 후드", "LAYERED HOODIE", N, "ON_SALE", "2020-09-01 10:00", N, 5, N, "CLOTHING", "(주)예시봉제", N, "KR", "202609", WASH),
    (2, "T2", "소프트 자켓", "SOFT JACKET", N, "ON_SALE", "2020-09-01 10:00", N, 2, 2, "CLOTHING", "예시가먼트", "(주)예시무역", "VN", "202608", WASH),
    (3, "T3", "데님 팬츠", "DENIM PANTS", N, "ON_SALE", "2020-09-01 10:00", N, 9, N, "CLOTHING", "(주)예시봉제", N, "KR", "202607", "단독 세탁, 뒤집어서 세탁."),
    (4, "T4", "볼캡", "BALL CAP", N, "ON_SALE", "2020-09-01 10:00", N, 11, N, "FASHION_ACC", "예시캡", "(주)예시무역", "CN", N, "물세탁 금지."),
    (5, "T5", "플리스 아노락", "FLEECE ANORAK", "26FW", "ON_SALE", "2026-09-01 10:00", N, 2, N, "CLOTHING", "예시가먼트", "(주)예시무역", "VN", "202608", WASH),
    (6, "T6", "니트", "KNIT", "26FW", "ON_SALE", "2026-09-01 10:00", N, 6, N, "CLOTHING", "(주)예시니트", N, "KR", "202608", "손세탁 권장."),
    (7, "T7", "울 코트", "WOOL COAT", "26FW", "PAUSE", "2026-10-01 10:00", N, 3, 1, "CLOTHING", "(주)예시봉제", N, "KR", "202609", WASH),
    (8, "T8", "옥스포드 셔츠", "OXFORD SHIRT", "26SS", "ON_SALE", "2026-03-01 10:00", "2027-02-28 23:59", 7, N, "CLOTHING", "(주)예시봉제", N, "KR", "202602", "세탁기 사용 가능."),
    (9, "T9", "머플러", "MUFFLER", "26FW", "READY", N, N, N, N, N, N, N, N, N, N),
    (10, "T10", "레더 벨트", "LEATHER BELT", "26SS", "END", "2026-03-01 10:00", "2026-09-30 23:59", 10, N, "FASHION_ACC", "예시피혁", N, "KR", N, "물에 닿지 않게 보관."),
]
FUNC, KC = {5}, {2, 4, 6, 7, 10}   # 고시 해당여부(D294). 굽 사용 여성화는 없음
D["product"] = [[i, c, n, e, "상품 설명(예시).", f"https://img.example.com/products/{c}_video.mp4" if i == 1 else N, s, st, ss, se, rep, mx, nt, mf, im, mc, ym, ws, "false", "true" if i in FUNC else "false", "true" if i in KC else "false", *sysc(ss or "2026-11-01 10:00", ADMIN)]
                for i, c, n, e, s, st, ss, se, rep, mx, nt, mf, im, mc, ym, ws in P]

# (번호, 상품, 색상, 사이즈, 품번, 창고, 잡아둔, 묶인, 알림기준)
V = [(1, 1, "NV", "S", "T1NVS", 20, 2, 0, 5), (2, 1, "NV", "M", "T1NVM", 15, 1, 0, 5), (3, 2, "GR", "00F", "T2GR00F", 8, 1, 1, 3),
     (4, 3, "BK", "S", "T3BKS", 10, 0, 0, 3), (5, 3, "BK", "M", "T3BKM", 12, 1, 0, 3), (6, 4, "BK", "00F", "T4BK00F", 30, 2, 0, 10),
     (7, 5, "PK", "00F", "T5PK00F", 6, 1, 0, 2), (8, 6, "IV", "00F", "T6IV00F", 9, 0, 0, 2), (9, 6, "BK", "00F", "T6BK00F", 4, 0, 0, 2),
     (10, 1, "NV", "L", "T1NVL", 5, 0, 0, 2), (11, 7, "BK", "M", "T7BKM", 3, 1, 0, 1), (12, 7, "BK", "L", "T7BKL", 0, 0, 0, 1),
     (13, 8, "WH", "M", "T8WHM", 25, 0, 0, N), (14, 9, "GR", "00F", "T9GR00F", 0, 0, 0, N), (15, 10, "BK", "00F", "T10BK00F", 2, 0, 0, N)]
STOPPED = {10: "2026-11-20 10:00"}   # 단품 판매중지(D293): 네이비 L만 더 팔지 않음
D["product_variant"] = [[i, p, c, s, code, st, rv, hd, al, "true" if i in STOPPED else "false", *sysc("2020-09-01 09:00" if p <= 4 else "2026-08-20 09:00", ADMIN, STOPPED.get(i), ADMIN if i in STOPPED else N)]
                        for i, p, c, s, code, st, rv, hd, al in V]

IMG = "https://img.example.com/products"
D["product_image"] = [[p, n, f"{IMG}/T{p}_{n}.jpg", c, *sysc("2026-08-20 09:00", ADMIN)] for p, n, c in [
    (1, 1, N), (1, 2, "NV"), (2, 1, N), (3, 1, N), (3, 2, "BK"), (4, 1, N), (5, 1, N), (5, 2, "PK"), (6, 1, N), (6, 2, "IV"),
    (6, 3, "BK"), (7, 1, N), (8, 1, N), (9, 1, N), (10, 1, N)]]
D["product_measurement"] = [[p, s, part, ln, *sysc("2026-08-20 09:00", ADMIN)] for p, s, part, ln in [
    (1, "S", "TOTAL", 68.0), (1, "S", "CHEST", 58.0), (1, "M", "TOTAL", 70.0), (1, "M", "CHEST", 60.5), (1, "L", "TOTAL", 72.0),
    (2, "00F", "TOTAL", 75.0), (2, "00F", "SHLDR", 52.0), (3, "S", "WAIST", 38.0), (3, "M", "WAIST", 40.0), (3, "M", "RISE", 30.5),
    (5, "00F", "TOTAL", 71.0), (6, "00F", "CHEST", 62.0), (7, "M", "TOTAL", 110.0), (7, "L", "TOTAL", 112.5), (8, "M", "SLV", 84.0)]]
D["product_material"] = [[p, part, f, r, *sysc("2026-08-20 09:00", ADMIN)] for p, part, f, r in [
    (1, "OUTER", "CTN", 100), (2, "OUTER", "PES", 70), (2, "OUTER", "NYL", 30), (2, "LINING", "PES", 100), (3, "OUTER", "CTN", 98),
    (3, "OUTER", "PU", 2), (5, "OUTER", "PES", 100), (6, "OUTER", "WOOL", 60), (6, "OUTER", "ACR", 40), (7, "OUTER", "WOOL", 80),
    (7, "OUTER", "NYL", 20), (7, "LINING", "PES", 100), (8, "OUTER", "CTN", 100)]]

D["product_price_history"] = []
for p, normal, start, sale_from in [(1, 79000, "2020-09-01 10:00", "2026-11-01 00:00"), (2, 279000, "2020-09-01 10:00", "2026-11-01 00:00"),
                                    (3, 139000, "2020-09-01 10:00", "2026-11-01 00:00"), (4, 39000, "2020-09-01 10:00", N),
                                    (5, 109000, "2026-09-01 10:00", "2026-11-01 00:00"), (6, 79000, "2026-09-01 10:00", N),
                                    (7, 459000, "2026-10-01 10:00", N), (8, 89000, "2026-03-01 10:00", N), (9, 59000, "2027-01-01 10:00", N),
                                    (10, 49000, "2026-03-01 10:00", N)]:
    us = lambda t: t + ":00.000000"
    D["product_price_history"].append([p, us(start), us(sale_from) if sale_from else N, normal, "NONE", N, N, ADMIN, *sysc(start, ADMIN)])
    if sale_from:
        D["product_price_history"].append([p, us(sale_from), N, normal, "RATE", 20, N, ADMIN, *sysc(sale_from, ADMIN)])
D["product_price_history"].append([10, "2026-07-01 00:00:00.000000", "2026-09-30 23:59:00.000000", 49000, "PRICE", N, 29000, ADMIN, *sysc("2026-07-01 00:00", ADMIN)])
D["product_price_history"][-2][2] = "2026-07-01 00:00:00.000000"   # 벨트 정상가는 할인가 시작 전까지

D["sale_status_history"] = [[p, at + ":00.000000", pv, nw, w, *sysc(at, w)] for p, at, pv, nw, w in [
    (1, "2020-08-20 09:00", N, "READY", ADMIN), (1, "2020-09-01 10:00", "READY", "ON_SALE", N), (5, "2026-08-20 09:00", N, "READY", ADMIN),
    (5, "2026-09-01 10:00", "READY", "ON_SALE", N), (7, "2026-09-20 09:00", N, "READY", ADMIN), (7, "2026-10-01 10:00", "READY", "ON_SALE", N),
    (7, "2026-12-01 10:00", "ON_SALE", "PAUSE", ADMIN), (9, "2026-11-01 10:00", N, "READY", ADMIN), (10, "2026-02-20 09:00", N, "READY", ADMIN),
    (10, "2026-03-01 10:00", "READY", "ON_SALE", N), (10, "2026-09-30 23:59", "ON_SALE", "END", N), (8, "2026-03-01 10:00", N, "ON_SALE", ADMIN)]]

D["stock_change_history"] = [[i, v, s, hd, rsn, at, o, w, *sysc(at, w)] for i, (v, s, hd, rsn, at, o, w) in enumerate([
    (1, 30, 0, "IN", "2026-08-25 10:00", N, ADMIN), (2, 20, 0, "IN", "2026-08-25 10:00", N, ADMIN), (3, 10, 0, "IN", "2026-08-25 10:00", N, ADMIN),
    (7, 10, 0, "IN", "2026-08-25 10:00", N, ADMIN), (1, -1, 0, "OUT", "2026-11-26 15:00", 1, N), (3, -1, 0, "OUT", "2026-11-26 15:00", 4, N),
    (1, 1, 1, "RTN", "2026-11-20 14:00", 22, ADMIN), (1, 0, -1, "RTN_OK", "2026-11-21 10:00", 22, ADMIN), (3, 0, 1, "DFCT", "2026-11-22 10:00", N, ADMIN),
    (12, -2, 0, "ADJ", "2026-12-01 18:00", N, ADMIN), (13, 25, 0, "IN", "2026-02-25 10:00", N, ADMIN), (5, 1, 0, "OUT_CNCL", "2026-11-27 09:00", 3, N)], 1)]

# (번호, 이름, 유형, 상위, 노출시작, 노출종료, 순서)
D["display_group"] = [[i, n, t, p, a, b, s, *sysc("2020-08-01 09:00", ADMIN)] for i, n, t, p, a, b, s in [
    (1, "OUTER", "CAT", N, N, N, 1), (2, "JACKET", "CAT", 1, N, N, 1), (3, "COAT", "CAT", 1, N, N, 2), (4, "TOP", "CAT", N, N, N, 2),
    (5, "HOODIE", "CAT", 4, N, N, 1), (6, "KNIT", "CAT", 4, N, N, 2), (7, "SHIRT", "CAT", 4, N, N, 3), (8, "BOTTOM", "CAT", N, N, N, 3),
    (9, "PANTS", "CAT", 8, N, N, 1), (10, "ACC", "CAT", N, N, N, 4), (11, "CAP", "CAT", 10, N, N, 1), (12, "MUFFLER", "CAT", 10, N, N, 2),
    (13, "WINTER DROP", "EXH", N, "2026-11-01 00:00", "2027-01-31 23:59", 5), (14, "HOLIDAY GIFT", "EXH", N, "2026-12-01 00:00", "2026-12-31 23:59", 6)]]
D["display_product"] = [[g, p, s, *sysc("2026-08-20 09:00", ADMIN)] for g, p, s in [
    (5, 1, 1), (2, 2, 1), (2, 5, 2), (9, 3, 1), (11, 4, 1), (6, 6, 1), (3, 7, 1), (7, 8, 1), (12, 9, 1), (10, 10, 1),
    (13, 5, 1), (13, 6, 2), (13, 7, 3), (14, 4, 1), (14, 9, 2)]]
D["product_link"] = [[p, q, "STYLING", s, *sysc("2026-09-01 09:00", ADMIN)] for p, q, s in [
    (1, 3, 1), (1, 4, 2), (2, 3, 1), (2, 6, 2), (3, 1, 1), (5, 3, 1), (6, 3, 1), (7, 6, 1), (7, 9, 2), (8, 3, 1)]]
D["product_notice"] = [[p, k, c, *sysc("2026-08-20 09:00", ADMIN)] for p, k, c in [
    (4, "KIND", "볼캡"), (4, "MATERIAL", "면 100%"), (10, "KIND", "벨트"), (10, "MATERIAL", "소가죽"), (10, "CERTIFICATION", "KC 마크, 안전확인 신고번호 EX-26-0010(지어낸 값)"),
    (5, "FUNCTIONAL", "보온 기능 시험성적서 보유"), (2, "CERTIFICATION", "KC 마크, 안전확인 신고번호 EX-20-0002(지어낸 값)"), (6, "CERTIFICATION", "개별법에 따라 KC 인증 면제 품목(지어낸 예시)"),
    (7, "CERTIFICATION", "KC 마크, 안전확인 신고번호 EX-26-0007(지어낸 값)"), (4, "CERTIFICATION", "KC 마크, 안전확인 신고번호 EX-20-0004(지어낸 값)")]]
D["common_notice"] = [[1, "관련 법 및 소비자분쟁해결기준에 따름", "고객센터", "0212345678", *sysc("2020-08-01 09:00", ADMIN)]]   # 한 행만 허용(설계)


# ---------------- 재고 개수를 이력·주문 예시에 맞춤 ----------------
import sys
import example_data as X
ITEM_COLS = [c[1] for c in X.TABLES["order_item"]["cols"]]
WAIT = ("PENDING", "PREPARING", "BACKORDERED")
RESERVED = {}
for r in X.DATA["order_item"]:
    o = dict(zip(ITEM_COLS, r))
    if o["order_item_status_code"] in WAIT:
        RESERVED[o["product_variant_id"]] = RESERVED.get(o["product_variant_id"], 0) + o["order_quantity"]
WANT = {r[0]: r[5] for r in D["product_variant"]}          # 구현 예시의 창고 개수(바라는 값)
SH = D["stock_change_history"]
# 재고변동이력(SH)에서 단품 v의 col번째 칸 값을 더한 합계를 돌려준다(col이 2이면 입고(IN) 줄은 뺀다).
def moved(v, col): return sum(r[col] for r in SH if r[1] == v and not (col == 2 and r[4] == "IN"))
for r in D["product_variant"]:
    v = r[0]
    need = max(WANT[v], RESERVED.get(v, 0) + moved(v, 3)) - moved(v, 2)   # 들어온 개수: 팔 수 있는 개수가 0 미만이 되지 않게
    ins = [h for h in SH if h[1] == v and h[4] == "IN"]
    if ins: ins[0][2] = need
    elif need > 0: SH.append([0, v, need, 0, "IN", "2026-08-25 10:00", N, ADMIN, *sysc("2026-08-25 10:00", ADMIN)])
    r[5] = moved(v, 2) + sum(h[2] for h in SH if h[1] == v and h[4] == "IN")
    r[6] = RESERVED.get(v, 0)
    r[7] = moved(v, 3)
SH.sort(key=lambda h: (h[5], h[1]))
for k, h in enumerate(SH, 1): h[0] = k


def clean(v):
    """값을 표에 보이는 글자 모양으로 바꾼다(True/False → "true"/"false", 일시 끝의 ":00.000000"은 잘라 냄)."""
    if v is True: return "true"
    if v is False: return "false"
    if isinstance(v, str) and v.endswith(":00.000000"): return v[:-10]
    return v


DATA = {t: [[clean(v) for v in r] for r in rows] for t, rows in D.items()}


def check():
    """고객·상품 예시 데이터가 설계에 맞는지 assert로 점검한다(줄 길이, 필수 칸, 재고 조건 등)."""
    for t, rows in DATA.items():
        cols = X.TABLES[t]["cols"]
        assert all(len(r) == len(cols) for r in rows), (t, len(cols), {len(r) for r in rows})
        for c in cols:
            if c[3] == "Y":
                k = [x[1] for x in cols].index(c[1])
                assert all(r[k] is not N for r in rows), (t, c[1])
    for r in DATA["product_variant"]:
        assert r[5] - r[6] - r[7] >= 0 and r[7] <= r[5], r              # 조건 239·240
    return {t: len(r) for t, r in DATA.items()}


if __name__ == "__main__":
    print(check())
    if len(sys.argv) > 1:
        X.DATA.update(DATA)
        import customer_tables as CT, product_tables as PT
        area = CT.T if sys.argv[1].startswith("고객") else PT.T   # 표 이름이 없으면 문서 이름으로 영역을 고름
        names = sys.argv[2:] or [t["name"] for t in area if t["name"] in DATA]
        for n in names:
            print(n, X.add(sys.argv[1], n), flush=True)
