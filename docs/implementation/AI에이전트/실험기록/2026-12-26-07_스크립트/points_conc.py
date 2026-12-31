from lib import *; import json, re, threading, subprocess
def q(sql):
    r=subprocess.run(["docker","exec","shoppingmall2-impl-mysql","sh","-c",f'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot -N shoppingmall_agent07 -e "{sql}"'],capture_output=True,text=True); return (r.stdout+r.stderr).strip()
U="gm00612"; mid=q(f"SELECT member_id FROM member WHERE member_login_id='{U}'")
cols=q("SELECT GROUP_CONCAT(COLUMN_NAME) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA='shoppingmall_agent07' AND TABLE_NAME='point_history'")
print("member",mid,"| point_history cols:",cols[:300])
cnt0=q(f"SELECT COUNT(*) FROM point_history WHERE member_id={mid}")
a=S("owner"); b=S("owner")
st,r=a.call("POST","/api/admin/agent/messages",{"text":f"회원 {U} 적립금 1000원 지급해줘 사유 시험","consent":True}); print("요청",st,str(r)[-300:])
st,stat=a.call("GET","/api/admin/agent/status"); pend=(stat or {}).get("pending") or []; print("대기",json.dumps(pend,ensure_ascii=False)[:250])
if pend:
    e=pend[0].get("eventId") or pend[0].get("id"); res=[]; L=threading.Lock()
    def go(s):
        st,_=s.call("POST",f"/api/admin/agent/calls/{e}",{"allow":True})
        with L: res.append(st)
    ths=[threading.Thread(target=go,args=(a if i%2==0 else b,)) for i in range(8)]
    [t.start() for t in ths]; [t.join() for t in ths]
    print("동시 승인 8번:",sorted(res))
print("point_history 줄 수 전→후",cnt0,"→",q(f"SELECT COUNT(*) FROM point_history WHERE member_id={mid}"))
print("최근 줄",q(f"SELECT * FROM point_history WHERE member_id={mid} ORDER BY 1 DESC LIMIT 2"))
