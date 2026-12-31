from lib import *; import json, re, uuid, threading, subprocess
def q(sql):
    return subprocess.run(["docker","exec","shoppingmall2-impl-mysql","sh","-c",f'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot -N shoppingmall_agent07 -e "{sql}"'],capture_output=True,text=True).stdout.strip()
U="gm00611"
m=S(); m.call("POST","/api/auth/login",{"loginId":U,"password":PW})
m2=S(); m2.call("POST","/api/auth/login",{"loginId":U,"password":PW})
st,o=m.call("POST","/api/orders",{"orderRequestKey":"cc07-"+uuid.uuid4().hex[:8],"orderChannel":"PC","orderSource":"DIRECT","paymentMethod":"CARD",
   "items":[{"productVariantId":13,"quantity":2}],"recipient":{"name":"받는분","mobilePhone":"01012345678","postalCode":"04524","baseAddress":"서울 중구 세종대로 1"}})
num=o["orderNumber"]; oid=q(f"SELECT order_id FROM orders WHERE order_number='{num}'")
before=q("SELECT stock_quantity, held_quantity FROM product_variant WHERE product_variant_id=13") 
print("주문",st,num,oid,"단품13 재고·보류 전",before, "상태",q(f"SELECT order_status_code FROM orders WHERE order_id={oid}"))
st,r=m.call("POST","/api/agent/messages",{"text":f"주문 {num} 취소해줘","consent":True}); print("취소 요청",st,str(r)[-200:])
st,stat=m.call("GET","/api/agent/status"); pend=stat.get("pending") or []; print("대기",json.dumps(pend,ensure_ascii=False)[:200])
e=pend[0].get("eventId") or pend[0].get("id")
res=[]; L=threading.Lock()
def go(s):
    st,r=s.call("POST",f"/api/agent/calls/{e}",{"allow":True})
    with L: res.append((st,re.findall(r'"(?:code|message|status)"\s*:\s*"([^"]{0,40})',str(r))[:2]))
ths=[threading.Thread(target=go,args=(m if i%2==0 else m2,)) for i in range(8)]
[t.start() for t in ths]; [t.join() for t in ths]
print("동시 승인 8번:",sorted(str(x) for x in res))
print("주문 상태",q(f"SELECT order_status_code FROM orders WHERE order_id={oid}"))
print("상태 이력",q(f"SELECT COUNT(*) FROM order_item_status_history h JOIN order_item i USING(order_item_id) WHERE i.order_id={oid} AND h.order_item_status_code='CANCELED'"))
print("단품13 재고·보류 후",q("SELECT stock_quantity, held_quantity FROM product_variant WHERE product_variant_id=13"))
print("재고 기록(이 주문)",q(f"SELECT stock_change_reason_code, SUM(stock_change_quantity), SUM(held_change_quantity), COUNT(*) FROM stock_change_history WHERE order_id={oid} GROUP BY 1"))
print("도구 호출 결과",q(f"SELECT agent_tool_call_status_code, COUNT(*) FROM agent_tool_call WHERE agent_tool_call_input LIKE '%{num}%' GROUP BY 1"))
