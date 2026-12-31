import json, os, time, urllib.request, http.cookiejar
B=os.environ.get("BASE","http://127.0.0.1:8091"); D=os.path.dirname(os.path.abspath(__file__))
CODE=[l.split("=",1)[1].strip() for l in open(os.path.expanduser("~/shoppingmall2/backend/.env")) if l.startswith("ADMIN_TWO_FACTOR_DEV_CODE=")][0]
PW=open(D+"/pw").read()
class S:
    def __init__(s, login=None):
        s.op=urllib.request.build_opener(urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar())); s.login=login
        if login:
            s.st=(s.call("POST","/api/admin/auth/login",{"loginId":login,"password":PW})[0], s.call("POST","/api/admin/auth/two-factor",{"code":CODE})[0])
    def call(s,m,p,body=None,timeout=120):
        r=urllib.request.Request(B+p,method=m,data=None if body is None else json.dumps(body).encode(),headers={"Content-Type":"application/json","Origin":B})
        t0=time.time()
        try:
            with s.op.open(r,timeout=timeout) as x:
                t=x.read().decode(); s.ms=(time.time()-t0)*1000
                try: return x.status,json.loads(t)
                except Exception: return x.status,t
        except urllib.error.HTTPError as e:
            s.ms=(time.time()-t0)*1000; t=e.read().decode()
            try: return e.code,json.loads(t)
            except Exception: return e.code,t[:300]
    def run(s,code,body,wait=600):
        t0=time.time(); st,r=s.call("POST",f"/api/admin/agents/{code}/runs",body)
        if st!=200: return {"http":st,"body":r}
        rid=r["id"]
        while time.time()-t0<wait:
            st,d=s.call("GET",f"/api/admin/agent-runs/{rid}")
            if st==200 and d["status"]!="RUNNING": d["sec"]=round(time.time()-t0,2); return d
            time.sleep(0.3)
        return {"id":rid,"status":"TIMEOUT","sec":wait}
