from lib import *; import json, subprocess, concurrent.futures as cf
def sql(q): return subprocess.run(["docker","exec","-i","shoppingmall2-impl-mysql","sh","-c",'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot -N shoppingmall_agent07'],input=q,capture_output=True,text=True).stdout.strip()
s=S('owner')
def plan(): 
    r=s.run('RECOVERY',{'orderId':8337}); return r['id'],r.get('eventId')
# 1 승인 4건 동시
rid,ev=plan()
with cf.ThreadPoolExecutor(4) as p: rs=list(p.map(lambda _: s.call('POST',f'/api/admin/agent/calls/{ev}',{'allow':True}),range(4)))
print('동시 승인',[x[0] for x in rs]); r0=rs[0][1]; print('결과 일부',json.dumps(r0,ensure_ascii=False)[:400] if not isinstance(r0,str) else r0[:300])
print('recovery_result 줄',sql(f"SELECT COUNT(*) FROM recovery_plan WHERE agent_run_id={rid} AND recovery_result IS NOT NULL"))
print('실제 적립금 이력(복원 줄 수, 모의라 0이어야)',sql("SELECT COUNT(*) FROM point_history WHERE order_id=8337 AND point_change_type_code='USE_CNCL'"))
print('재검사',[f['code'] for f in s.run('RECONCILE',{'orderId':8337})['report']['findings']])
# 2 기한 지남
rid,ev=plan(); sql(f"UPDATE recovery_plan SET recovery_expires_at=NOW(6)-INTERVAL 1 SECOND WHERE agent_run_id={rid}")
print('기한 지난 승인',s.call('POST',f'/api/admin/agent/calls/{ev}',{'allow':True}))
# 3 계획 뒤 상태가 바뀜(복원 줄이 생김)
rid,ev=plan(); sql("INSERT INTO point_history SELECT * FROM zz_inject_backup")
print('상태 바뀐 뒤 승인',s.call('POST',f'/api/admin/agent/calls/{ev}',{'allow':True}))
sql("DELETE FROM point_history WHERE point_history_id=422")
# 4 입력 변조
rid,ev=plan(); sql(f"UPDATE agent_tool_call SET agent_tool_input_content=REPLACE(agent_tool_input_content,'RESTORE_POINTS','RESTORE_POINTS ') WHERE anthropic_event_identifier='{ev}'")
st,h=s.call('GET','/api/admin/agent-runs'); print('변조 뒤 목록 승인 상태',[x['approval'] for x in h if x['id']==rid])
print('변조 뒤 승인',s.call('POST',f'/api/admin/agent/calls/{ev}',{'allow':True}))
# 5 거절 뒤 승인
rid,ev=plan(); print('거절',s.call('POST',f'/api/admin/agent/calls/{ev}',{'allow':False})); print('거절 뒤 승인',s.call('POST',f'/api/admin/agent/calls/{ev}',{'allow':True}))
g=s.run('GOVERNANCE',{}); fs=[(f['code'],f['evidence']) for f in g['report']['findings']]; print('행동 감사 발견',fs)
