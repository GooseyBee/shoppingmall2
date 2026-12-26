# 개발 서버(8081) API 응답 시간: 각 10번(첫 1번은 데우기로 따로), 읽기만
import json, os, time, statistics, urllib.request, urllib.error, http.cookiejar
B = "http://127.0.0.1:8081"
env = lambda f, k: [l.split("=", 1)[1].strip() for l in open(os.path.expanduser(f)) if l.startswith(k + "=")][0]
CODE = env("~/shoppingmall2/backend/.env", "ADMIN_TWO_FACTOR_DEV_CODE")
MEMBER_PW = env("~/shoppingmall2-zdd/deploy/zdd/.env", "ZDD_MEMBER_PASSWORD")
ADMIN_PW = "Test12345!"   # 개발용 시드 V7__admin_seed.sql 주석의 예시 비밀번호

def opener():
    return urllib.request.build_opener(urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))
def call(op, m, p, body=None):
    r = urllib.request.Request(B + p, method=m, data=None if body is None else json.dumps(body).encode(),
                               headers={"Content-Type": "application/json", "Origin": B})
    t = time.perf_counter()
    try:
        with op.open(r, timeout=120) as x:
            n = len(x.read()); return x.status, (time.perf_counter() - t) * 1000, n
    except urllib.error.HTTPError as e:
        e.read(); return e.code, (time.perf_counter() - t) * 1000, 0

guest = opener()
mem = opener(); s = call(mem, "POST", "/api/auth/login", {"loginId": "user14", "password": MEMBER_PW})[0]
if s != 200: s = call(mem, "POST", "/api/auth/login", {"loginId": "user14", "password": ADMIN_PW})[0]
print("member login", s)
adm = opener(); print("admin login", call(adm, "POST", "/api/admin/auth/login", {"loginId": "owner", "password": ADMIN_PW})[0],
                      call(adm, "POST", "/api/admin/auth/two-factor", {"code": CODE})[0])

T = [
    ("손님", guest, "/api/display-groups/49/products"), ("손님", guest, "/api/products/11"),
    ("손님", guest, "/api/products/11/reviews"), ("손님", guest, "/api/products/11/inquiries"),
    ("손님", guest, "/api/faqs/search?q=%EB%B0%B0%EC%86%A1"),
    ("회원", mem, "/api/members/me/orders"), ("회원", mem, "/api/members/me/orders/7663"),
    ("회원", mem, "/api/members/me/points"), ("회원", mem, "/api/members/me/consultations"),
    ("관리자", adm, "/api/admin/orders"), ("관리자", adm, "/api/admin/orders/7663"), ("관리자", adm, "/api/admin/orders/7663/timeline"),
    ("관리자", adm, "/api/admin/members"), ("관리자", adm, "/api/admin/members/14"),
    ("관리자", adm, "/api/admin/consultations"), ("관리자", adm, "/api/admin/inquiries"), ("관리자", adm, "/api/admin/reviews"),
    ("관리자", adm, "/api/admin/returns"), ("관리자", adm, "/api/admin/refunds"), ("관리자", adm, "/api/admin/deliveries"),
    ("관리자", adm, "/api/admin/shippable-orders"), ("관리자", adm, "/api/admin/stock"), ("관리자", adm, "/api/admin/products"),
    ("관리자", adm, "/api/admin/stats/sales"), ("관리자", adm, "/api/admin/stats/orders"), ("관리자", adm, "/api/admin/stats/members"),
    ("관리자", adm, "/api/admin/stats/products"), ("관리자", adm, "/api/admin/stats/returns"),
    ("관리자", adm, "/api/admin/access-logs"), ("관리자", adm, "/api/admin/agent-runs"), ("관리자", adm, "/api/admin/incidents"),
]
rows = []
for who, op, p in T:
    first = call(op, "GET", p)
    xs = [call(op, "GET", p) for _ in range(10)]
    ms = sorted(x[1] for x in xs)
    rows.append(dict(who=who, path=p, status=first[0], first_ms=round(first[1]), median_ms=round(statistics.median(ms)), max_ms=round(ms[-1]), kb=round(first[2] / 1024, 1)))
    print(f"{who}\t{first[0]}\t{rows[-1]['median_ms']:>6}ms\t(첫 {rows[-1]['first_ms']}ms, 최대 {rows[-1]['max_ms']}ms, {rows[-1]['kb']}KB)\t{p}", flush=True)
json.dump(rows, open(os.path.join(os.path.dirname(__file__), "result.json"), "w"), ensure_ascii=False, indent=1)
