"""관리자 테이블 탭 맨 아래의 예시 데이터 표(D216, D237, D281).
다른 영역 예시의 등록·수정사용자번호·작업자번호가 쓰는 관리자 1·3·5·8번에 맞춤(1 대표·상품, 3 운영 매니저, 5·8 상담).
- 권한변경이력은 3년, 접속기록은 2년 안의 줄만 둠(오늘 2026-12-17 기준, 그보다 오래된 줄은 지워졌어야 함, D273)
- 역할은 설계상 4개(D272)라 줄 수 규칙 밖
- 역할은 관리자역할배정에(D316). 5번 배상담은 연말에 출고도 맡아 역할이 2개
사람 이름·아이디·IP는 지어낸 값(IP는 문서용 대역 203.0.113.0/24). 해시·암호문 칸은 자리만 보이는 값.
실행: python3 docs/generator/admin_example.py                → 점검만
      python3 docs/generator/admin_example.py <열린 문서 이름> [테이블 ...]  → 그 문서에 있는 표의 탭에 넣음
"""
import sys
N = None
PW = "$2y$10$kfMM1zcWT2HTbsQJmoFECOZdk2caJBES3oFC7xaTJV7dDLb4jNwo6"   # 시험 비밀번호 Test12345!
ENC = lambda k: f"enc:v1:otp{k:02d}…"                                  # 암호화된 2단계 인증 비밀값(자리만)
# 시스템 컬럼 4개 값(등록일시, 등록자, 수정일시, 수정자)을 만든다. 수정일시가 없으면 등록일시와 같게 한다.
def sysc(at, by=N, upd=N, uby=N): return [at, by, upd or at, uby]

D = {}
# 역할(번호, 코드, 이름, 설명, 사용)
D["admin_role"] = [
    [1, "FULL", "전체 관리", "모든 메뉴. 계정 발급·역할·권한 관리", "true", *sysc("2019-12-01 09:00")],
    [2, "PRODUCT", "상품", "상품·전시·재고", "true", *sysc("2019-12-01 09:00")],
    [3, "CS", "상담", "회원·주문 상담, 반품 접수", "true", *sysc("2019-12-01 09:00")],
    [4, "SHIPPING", "출고", "송장·출고·회수·검수", "true", *sysc("2019-12-01 09:00")],
]
FULL, PROD, CS, SHIP = 1, 2, 3, 4

# 관리자(번호, 아이디, 이름, 비밀번호변경일시, 변경필요, 역할, 상태, 실패, 잠금끝, 2FA, 2FA등록, 최종로그인, 이름지움, 만든날, 만든이, 고친날, 고친이)
A = [
    (1, "owner", "한대표", "2026-06-01 09:00", False, FULL, "ACTIVE", 0, N, True, "2019-12-01 09:10", "2026-12-16 09:00:01", N, "2019-12-01 09:00", N, "2026-12-16 09:00", N),
    (2, "product02", "윤상품", "2026-03-02 10:00", False, PROD, "ACTIVE", 0, N, True, "2020-03-02 10:00", "2026-12-15 10:00", N, "2020-03-02 09:30", 1, "2026-12-15 10:00", N),
    (3, "manager03", "서운영", "2026-09-01 09:00", False, FULL, "ACTIVE", 0, N, True, "2019-12-15 09:10", "2026-12-16 09:30:00", N, "2019-12-15 09:00", 1, "2026-12-16 09:30", N),
    (4, "shipping04", "고출고", "2026-02-01 09:00", False, SHIP, "ACTIVE", 0, N, True, "2021-02-01 09:00", "2026-12-16 11:00:00", N, "2021-02-01 08:50", 1, "2026-12-16 11:00", N),
    (5, "cs05", "배상담", "2026-04-01 09:00", False, CS, "ACTIVE", 0, N, True, "2022-04-01 09:00", "2026-12-16 10:10:00", N, "2022-04-01 08:50", 1, "2026-12-16 10:10", N),
    (6, "product06", "임진열", "2026-06-01 09:00", False, PROD, "ACTIVE", 0, N, True, "2023-06-01 09:00", "2026-12-14 14:00", N, "2023-06-01 08:50", 1, "2024-03-04 10:00", 1),
    (7, "shipping07", "신포장", "2026-06-01 09:00", False, SHIP, "ACTIVE", 2, N, True, "2024-01-02 09:00", "2026-12-13 17:00", N, "2024-01-02 08:50", 1, "2026-12-16 10:01", N),
    (8, "cs08", "노문의", "2026-09-02 09:00", False, CS, "ACTIVE", 0, N, True, "2024-09-02 09:00", "2026-12-16 10:40:00", N, "2024-09-02 08:50", 1, "2026-12-16 10:40", N),
    (9, "cs09", "황퇴사", "2025-06-01 09:00", False, CS, "SUSPENDED", 0, N, True, "2023-01-02 09:00", "2025-12-30 18:00", N, "2023-01-02 08:50", 1, "2025-12-31 18:00", 1),
    (10, "shipping10", "퇴사자", "2021-06-01 09:00", False, SHIP, "SUSPENDED", 0, N, False, N, "2022-06-29 18:00", "2025-07-01 03:00", "2020-06-01 08:50", 1, "2025-07-01 03:00", N),
    (11, "product11", "조신입", "2026-12-15 14:00", True, PROD, "ACTIVE", 0, N, False, N, N, N, "2026-12-15 14:00", 3, "2026-12-15 14:00", 3),
]
SUSP = {9: "2025-12-31 18:00", 10: "2022-06-30 18:00"}   # 중지일시(D284). 7번은 휴직 뒤 복직해 비움
import datetime as _dt
STEP = lambda s: int(_dt.datetime.fromisoformat(s).replace(tzinfo=_dt.timezone(_dt.timedelta(hours=9))).timestamp()) // 30  # 마지막 로그인 때의 30초 단계
D["admin"] = [[i, lid, nm, PW, pwd, "true" if req else "false", st, SUSP.get(i), fail, lock, ENC(i) if tf else N, tfat, STEP(last) if tf else N, last, rem, *sysc(c, cb, u, ub)]
              for i, lid, nm, pwd, req, role, st, fail, lock, tf, tfat, last, rem, c, cb, u, ub in A]

# 권한: 메뉴 10 × 작업 4 = 40줄(개발자가 넣음)
MENUS = [("PRODUCT", "상품"), ("DISPLAY", "전시"), ("STOCK", "재고"), ("ORDER", "주문"), ("PAYMENT", "결제"),
         ("DELIVERY", "배송"), ("RETURN", "반품"), ("MEMBER", "회원"), ("INQUIRY", "상담"), ("ADMIN", "관리자")]
TASKS = [("VIEW", "보기"), ("EDIT", "등록수정"), ("DELETE", "삭제"), ("DOWNLOAD", "내려받기")]
PERM = {}
D["admin_permission"] = []
for m, mk in MENUS:
    for t, tk in TASKS:
        k = len(D["admin_permission"]) + 1; PERM[(m, t)] = k
        D["admin_permission"].append([k, f"{mk} {tk}", m, t, *sysc("2019-12-01 09:00")])

# 역할권한: FULL은 전부(조건 255), 나머지는 맡은 일만
GIVE = {FULL: list(PERM),
        PROD: [(m, t) for m in ("PRODUCT", "DISPLAY") for t in ("VIEW", "EDIT", "DELETE")] + [("STOCK", "VIEW"), ("STOCK", "EDIT")],
        CS: [("MEMBER", "VIEW"), ("MEMBER", "EDIT"), ("ORDER", "VIEW"), ("ORDER", "EDIT"), ("INQUIRY", "VIEW"), ("INQUIRY", "EDIT"), ("INQUIRY", "DELETE"),
             ("RETURN", "VIEW"), ("RETURN", "EDIT"), ("PAYMENT", "VIEW"), ("DELIVERY", "VIEW")],
        SHIP: [("ORDER", "VIEW"), ("DELIVERY", "VIEW"), ("DELIVERY", "EDIT"), ("DELIVERY", "DOWNLOAD"), ("RETURN", "VIEW"), ("RETURN", "EDIT"), ("STOCK", "VIEW"), ("STOCK", "EDIT")]}
ADDED = {(CS, ("INQUIRY", "DELETE")): "2023-12-20 10:00", (SHIP, ("DELIVERY", "DOWNLOAD")): "2025-02-03 10:00", (CS, ("PAYMENT", "VIEW")): "2026-08-10 10:00"}
D["admin_role_permission"] = [[r, PERM[p], *sysc(ADDED.get((r, p), "2019-12-01 09:00"), 1 if (r, p) in ADDED else N)] for r in (PROD, CS, SHIP, FULL) for p in GIVE[r]]

# 권한변경이력(번호, 유형, 대상관리자, 대상역할, 권한, 사유, 일시, 작업자) — 3년 안(2023-12-17 이후)
def H(k, kind, at, worker=1, admin=N, role=N, perm=N, why=N):
    return [k, kind, admin, role, PERM.get(perm) if perm else N, why, at, worker, *sysc(at, worker)]
D["admin_permission_change_history"] = [
    H(1, "PERMISSION_ADD", "2023-12-20 10:00:00", role=CS, perm=("INQUIRY", "DELETE"), why="스팸 문의 삭제 업무를 상담에 맡김"),
    H(2, "ACCOUNT_CREATE", "2024-01-02 08:50:00", admin=7, role=SHIP),
    H(3, "ROLE_ADD", "2024-03-04 10:00:00", admin=6, role=PROD, why="출고에서 상품 등록으로 업무 변경"),
    H(4, "ROLE_REMOVE", "2024-03-04 10:00:01", admin=6, role=SHIP, why="출고에서 상품 등록으로 업무 변경"),
    H(5, "ACCOUNT_CREATE", "2024-09-02 08:50:00", admin=8, role=CS),
    H(6, "PERMISSION_ADD", "2025-02-03 10:00:00", role=SHIP, perm=("DELIVERY", "DOWNLOAD"), why="송장 목록을 택배사에 넘기려고 내려받기"),
    H(7, "PERMISSION_REMOVE", "2025-05-12 10:00:00", role=PROD, perm=("STOCK", "DELETE"), why="재고 기록은 지우지 않으므로 뺌"),
    H(8, "SUSPEND", "2025-12-31 18:00:00", admin=9, why="퇴사"),
    H(9, "SUSPEND", "2026-03-03 09:00:00", admin=7, why="3개월 휴직"),
    H(10, "REACTIVATE", "2026-06-01 09:00:00", admin=7, why="복직"),
    H(11, "PERMISSION_ADD", "2026-08-10 10:00:00", role=CS, perm=("PAYMENT", "VIEW"), why="결제 문의 답변에 결제 상태 확인 필요"),
    H(12, "PERMISSION_REMOVE", "2026-09-01 10:00:00", role=CS, perm=("MEMBER", "DELETE"), why="회원 삭제는 전체 관리만"),
    H(13, "ROLE_ADD", "2026-12-01 09:00:00", admin=5, role=SHIP, why="연말에 출고 일도 함께 맡음"),
    H(14, "ACCOUNT_CREATE", "2026-12-15 14:00:00", worker=3, admin=11, role=PROD),
]

# 역할배정(관리자, 역할): 계정을 만들 때 준 역할 + 나중에 더한 역할. 6번은 출고에서 상품으로 바뀜(이력 3·4), 5번은 상담 + 출고(이력 13)
D["admin_role_assignment"] = [[i, role, *sysc("2024-03-04 10:00" if i == 6 else c, 1 if i == 6 else cb)] for i, lid, nm, pwd, req, role, st, fail, lock, tf, tfat, last, rem, c, cb, u, ub in A]
D["admin_role_assignment"].append([5, SHIP, *sysc("2026-12-01 09:00", 1)])

# 접속기록(번호, 관리자, 입력아이디, 일시, IP, 작업, 메뉴, 정보주체유형, 정보주체번호, 조회조건, 대상수량, 거부, 열람사유) — 2년 안(2024-12-17 이후)
def L(k, admin, lid, at, ip, task, menu=N, st=N, sid=N, cond=N, qty=N, why=N, denied=False):
    return [k, admin, lid, at, f"203.0.113.{ip}", task, menu, st, sid, cond, qty, "true" if denied else "false", why, *sysc(at)]
D["admin_access_log"] = [
    L(1, 9, "cs09", "2025-03-02 09:00:00", 21, "LOGIN"),
    L(2, 3, "manager03", "2026-12-15 13:58:00", 13, "LOGIN"),
    L(3, 3, "manager03", "2026-12-15 14:00:00", 13, "EDIT", "ADMIN", "ADMIN", 11),
    L(4, 1, "owner", "2026-12-16 09:00:01", 10, "LOGIN"),
    L(5, 1, "owner", "2026-12-16 09:05:00", 10, "VIEW", "MEMBER", "MEMBER", 3),
    L(6, 1, "owner", "2026-12-16 09:20:00", 10, "DOWNLOAD", "ORDER", cond="주문일 2026-12-01~2026-12-15, 상태 배송준비중", qty=42),
    L(7, 3, "manager03", "2026-12-16 09:30:00", 13, "LOGIN"),
    L(8, 3, "manager03", "2026-12-16 09:31:00", 13, "VIEW", "ORDER", "ARCHIVE", 8, why="분쟁 문의로 분리보관한 주문 기록 확인"),
    L(9, N, "shiping07", "2026-12-16 10:00:00", 17, "LOGIN_FAIL"),
    L(10, 7, "shipping07", "2026-12-16 10:01:00", 17, "LOGIN_FAIL"),
    L(11, 5, "cs05", "2026-12-16 10:10:00", 15, "DELETE", "MEMBER", "MEMBER", 4, denied=True),
    L(12, 5, "cs05", "2026-12-16 10:12:00", 15, "EDIT", "ORDER", "ORDER", 2),
    L(13, 8, "cs08", "2026-12-16 10:40:00", 18, "VIEW", "MEMBER", cond="이름에 '김' 포함", qty=12),
    L(14, 4, "shipping04", "2026-12-16 11:05:00", 14, "DOWNLOAD", "DELIVERY", cond="송장출력일 2026-12-16", qty=18),
    L(15, 1, "owner", "2026-12-16 18:00:00", 10, "LOGOUT"),
]
DATA = D


def check():
    """관리자 예시 데이터가 설계(admin_tables)에 맞는지 assert로 점검한다(줄 길이, 필수 칸 등)."""
    import contextlib, io
    with contextlib.redirect_stdout(io.StringIO()):
        import admin_tables as AT
    TB = {t["name"]: t for t in AT.T}
    for t, rows in D.items():
        cols = TB[t]["cols"]
        assert all(len(r) == len(cols) for r in rows), (t, len(cols), {len(r) for r in rows})
        for c in cols:
            if c[3] == "Y":
                k = [x[1] for x in cols].index(c[1])
                assert all(r[k] is not N for r in rows), (t, c[1])
    act = {r[0] for r in D["admin"] if r[6] == "ACTIVE"}; has = {}
    for a, r, *_ in D["admin_role_assignment"]: has.setdefault(a, set()).add(r)
    assert all(has.get(a) for a in act), "사용 중인 관리자는 역할 1개 이상(조건 281)"
    full = {a for a in act if FULL in has[a]}
    assert full, "사용 중인 FULL 관리자 1명 이상(조건 255)"
    have = {(r, p) for r, p, *_ in D["admin_role_permission"]}
    assert all((FULL, k) in have for k in PERM.values()), "FULL은 모든 권한(조건 255)"
    return {t: len(r) for t, r in D.items()}


if __name__ == "__main__":
    print(check())
    if len(sys.argv) > 1:
        import example_data as X, admin_tables as AT
        X.TABLES.update({t["name"]: t for t in AT.T}); X.DATA.update(DATA)
        for n in sys.argv[2:] or [t["name"] for t in AT.T]:
            print(n, X.add(sys.argv[1], n), flush=True)
