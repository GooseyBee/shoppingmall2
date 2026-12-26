import sys; sys.path.insert(0,'.')
import threading,time,uuid,random,statistics,collections
from lib import *
users=["gm00392","gm00393","gm00394","gm00395","gm00396","gm00397"]
sess=[]
for u in users:
    s=S(); s.call("POST","/api/auth/login",{"loginId":u,"password":PW}); sess.append(s)
def order(s):
    t=time.time(); st,_=s.call("POST","/api/orders",{"orderRequestKey":"load07-"+uuid.uuid4().hex[:10],"orderChannel":"PC","orderSource":"DIRECT","paymentMethod":"CARD",
        "items":[{"productVariantId":random.choice([6,13,45]),"quantity":1}],"recipient":{"name":"받는분","mobilePhone":"01012345678","postalCode":"04524","baseAddress":"서울 중구 세종대로 1"}})
    return st,(time.time()-t)*1000
def phase(name,sec,rate=12):
    res=[]; lock=threading.Lock(); end=time.time()+sec; ths=[]
    def w(i):
        s=sess[i%len(sess)]
        while time.time()<end:
            st,ms=order(s)
            with lock: res.append((st,ms))
            time.sleep(max(0,len(sess)/rate-ms/1000))
    for i in range(len(sess)):
        t=threading.Thread(target=w,args=(i,)); t.start(); ths.append(t)
    for t in ths: t.join()
    ms=sorted(m for _,m in res); c=collections.Counter(s for s,_ in res)
    print(name,"주문",len(res),dict(c),"p50",round(statistics.median(ms),1),"p95",round(ms[int(len(ms)*0.95)],1),"max",round(ms[-1],1),flush=True)
stop=False; runs=collections.Counter()
def agents():
    a=S("owner")
    while not stop:
        for c,b in [("PRIVACY",{}),("RECONCILE",{}),("SECURITY",{}),("GOVERNANCE",{}),("INCIDENT",{})]:
            if stop: break
            r=a.run(c,b); runs[(c,r.get('status'))]+=1
phase("에이전트 없음",40)
th=[threading.Thread(target=agents) for _ in range(2)]
[t.start() for t in th]
phase("에이전트 2줄 계속 실행",40)
stop=True; [t.join() for t in th]
print("에이전트 실행",dict(runs))
phase("다시 없음",40)
