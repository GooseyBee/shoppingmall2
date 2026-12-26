import sys; sys.path.insert(0,'.')
import threading,time,uuid,random,collections,urllib.request,re,json
from lib import *
DUR=int(sys.argv[1]) if len(sys.argv)>1 else 1200
end=time.time()+DUR; stats=collections.Counter(); lat=[]; lock=threading.Lock(); samples=[]
def metric():
    t=urllib.request.urlopen("http://127.0.0.1:9091/actuator/prometheus",timeout=5).read().decode()
    old=sum(float(x) for x in re.findall(r'jvm_memory_used_bytes\{[^}]*area="heap",id="G1 Old Gen"\} (\S+)',t))
    heap=sum(float(x) for x in re.findall(r'jvm_memory_used_bytes\{[^}]*area="heap"[^}]*\} (\S+)',t))
    th=float(re.search(r'jvm_threads_live_threads\{[^}]*\} (\S+)',t).group(1))
    hk=float(re.search(r'hikaricp_connections_active\{[^}]*\} (\S+)',t).group(1))
    return {"t":round(time.time()),"heapMB":round(heap/1e6),"oldMB":round(old/1e6),"threads":th,"dbActive":hk}
def orders(u):
    s=S(); s.call("POST","/api/auth/login",{"loginId":u,"password":PW})
    while time.time()<end:
        t=time.time(); st,_=s.call("POST","/api/orders",{"orderRequestKey":"soak07-"+uuid.uuid4().hex[:10],"orderChannel":"PC","orderSource":"DIRECT","paymentMethod":"CARD",
            "items":[{"productVariantId":random.choice([6,13,45]),"quantity":1}],"recipient":{"name":"받는분","mobilePhone":"01012345678","postalCode":"04524","baseAddress":"서울 중구 세종대로 1"}})
        with lock: stats[f"order_{st}"]+=1; lat.append((time.time()-t)*1000)
        time.sleep(1)
def agents():
    a=S("owner")
    while time.time()<end:
        c,b=random.choice([("PRIVACY",{}),("RECONCILE",{}),("SECURITY",{}),("GOVERNANCE",{}),("INCIDENT",{}),("TWIN",{"scenario":"LOSS","confirm":True}),("RELEASE",{"scenario":"DRIFT"}),("RECONCILE",{"orderId":random.randint(7906,44000)})])
        st,r=a.call("POST",f"/api/admin/agents/{c}/runs",b)
        if st==200:
            st2,t=a.call("GET",f"/api/admin/agent-runs/{r['id']}/events",timeout=40)   # SSE로 끝날 때까지
            done=re.search(r"event:done\s*data:\s*(\S+)",t if isinstance(t,str) else "")
            with lock: stats[f"agent_{done.group(1) if done else 'NO_DONE'}"]+=1
        else:
            with lock: stats[f"agent_http_{st}"]+=1
        time.sleep(2)
def chat(u):
    m=S(); m.call("POST","/api/auth/login",{"loginId":u,"password":PW}); n=0
    while time.time()<end and n<28:
        st,_=m.call("POST","/api/agent/messages",{"text":random.choice(["내 주문 보여줘","적립금 얼마야?","반품 배송비 얼마야?"]),"consent":True}); n+=1
        with lock: stats[f"chat_{st}"]+=1
        time.sleep(40)
ths=[threading.Thread(target=orders,args=(f"gm00{400+i}",)) for i in range(5)]+[threading.Thread(target=agents) for _ in range(2)]+[threading.Thread(target=chat,args=(f"gm00{500+i}",)) for i in range(3)]
[t.start() for t in ths]
while time.time()<end:
    samples.append(metric()); time.sleep(60)
[t.join() for t in ths]
samples.append(metric())
lat.sort()
out={"dur":DUR,"stats":stats,"order_p50":round(lat[len(lat)//2],1),"order_p95":round(lat[int(len(lat)*.95)],1),"order_max":round(lat[-1],1),"samples":samples}
json.dump(out,open("soak.json","w"),indent=1); print(json.dumps({k:v for k,v in out.items() if k!="samples"})); print(samples[0],samples[len(samples)//2],samples[-1])
