"""로그인 실패 급증 → 경보까지 걸린 시간 재기(관측·경보 1단계). 로컬 서버에만 보냄, 없는 아이디만 써서 회원이 잠기지 않음.
쓰는 법: python3 login_spike.py <회차> <실패 횟수>   결과 한 줄을 CSV 모양으로 찍음"""
import json, sys, time, urllib.request

SHOP = "http://127.0.0.1:8081/api/auth/login"
PROM = "http://127.0.0.1:9090/api/v1/alerts"
run, n = sys.argv[1], int(sys.argv[2])

def state():
    """Prometheus 경보 목록에서 LoginFailureSpike 경보의 상태를 읽어 돌려준다. 없으면 "inactive"."""
    a = json.load(urllib.request.urlopen(PROM))["data"]["alerts"]
    s = [x["state"] for x in a if x["labels"].get("alertname") == "LoginFailureSpike"]
    return s[0] if s else "inactive"

assert state() == "inactive", "앞 회차 경보가 아직 꺼지지 않음"
t0 = time.time()
codes = {}
for i in range(n):
    req = urllib.request.Request(SHOP, data=json.dumps({"loginId": f"spike-none-{run}-{i}", "password": "Wrong12345!"}).encode(),
                                 headers={"Content-Type": "application/json", "Origin": "http://127.0.0.1:8081"}, method="POST")
    try:
        c = urllib.request.urlopen(req).status
    except urllib.error.HTTPError as e:
        c = e.code
    codes[c] = codes.get(c, 0) + 1
t_sent = time.time() - t0
t_pending = t_firing = None
while time.time() - t0 < 180:
    s = state()
    if s == "pending" and t_pending is None: t_pending = time.time() - t0
    if s == "firing":
        t_firing = time.time() - t0
        if t_pending is None: t_pending = t_firing
        break
    time.sleep(0.5)
print(f"{run},{n},{json.dumps(codes)},{t_sent:.1f},{'' if t_firing is None else f'{t_firing:.1f}'}")
