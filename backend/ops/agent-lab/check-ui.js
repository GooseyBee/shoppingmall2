const assert = require('node:assert/strict'), vm=require('node:vm'),fs=require('node:fs')
// 시험용 가짜 화면 요소(DOM 노드). 자식 목록·값·클릭 함수만 흉내 낸다.
class Node {
 // 태그 이름으로 빈 요소를 만든다.
 constructor(tag){this.tag=tag;this.children=[];this.classList={add(){},toggle(){}};this.value='';this.onclick=null;this.disabled=false}
 // 속성 k를 값 v로 정한다(요소 객체에 그대로 넣음).
 setAttribute(k,v){this[k]=v}
 // 자식 요소를 뒤에 붙인다.
 append(...items){this.children.push(...items)}
 // 자식 요소를 앞에 붙인다.
 prepend(...items){this.children.unshift(...items)}
 // 자식 요소를 모두 items로 바꾼다.
 replaceChildren(...items){this.children=items}
 // 이벤트 등록 흉내(아무것도 안 함).
 addEventListener(){}
 // 하위 요소 찾기 흉내(늘 빈 목록).
 querySelectorAll(){return []}
}
// 가짜 document. querySelector는 선택자마다 요소 하나를 만들어 기억해 두고 같은 것을 돌려준다.
const elements=new Map(),document={
 body:new Node('body'),createElement:t=>new Node(t),createElementNS:(_,t)=>new Node(t),
 querySelector:key=>{if(!elements.has(key)) elements.set(key,new Node(key));return elements.get(key)},
 querySelectorAll:()=>[],addEventListener(){}
}
const roles=['TWIN','RECOVERY','RECONCILE','SECURITY','INCIDENT','RELEASE','PRIVACY','GOVERNANCE']
const calls=[]
const run={id:5,code:'RECOVERY',status:'DONE',twinRunId:1,approval:'ASKED',eventId:'ops-test',action:'LOOKUP_APPROVED',report:{facts:{trial:{peak:8}},evaluations:[],findings:[]}}
const data={'/auth/me':{full:true,name:'test'},'/agent/status':{enabled:false},'/agents':roles.map(code=>({code,name:code,enabled:true})), '/agent-runs':[run],'/incidents':[], '/agent-evaluations':[], '/agent-runs/5':run, '/agents/TWIN/runs':{id:5}}
// admin.js·operations.js를 돌릴 가짜 브라우저 환경. fetch는 호출을 calls에 적고 data의 미리 정한 응답을 돌려준다.
const ctx=vm.createContext({console,document,Node,HTMLTableCellElement:Node,location:{pathname:'/admin/operations.html'},MutationObserver:class{observe(){}},confirm:()=>true,
EventSource:class{close(){}addEventListener(k,f){this[k]=f}},fetch:async (url,settings)=>{calls.push({url,settings});return {ok:true,json:async()=>data[url.replace('/api/admin','')]||{}}}})
for (const file of ['admin.js','operations.js']) vm.runInContext(fs.readFileSync('src/main/resources/static/admin/'+file,'utf8'),ctx)
// 화면 시험: 에이전트 8개·현황 숫자 3개가 그려지는지, 모의 실행 완료 뒤 대상 선택, 승인 POST, 끝난 승인 상태에서 승인 버튼이 사라지는지 확인한다.
setImmediate(async()=>{
 assert.equal(elements.get('#agents').children.length,8)
 assert.equal(elements.get('#counts').children.length,3)
 await ctx.runOperation('TWIN','LOSS')
 await vm.runInContext("opState.watching.done({data:'DONE'})",ctx)
 assert.equal(elements.get('#target').value,5)
 const approve=elements.get('#detail').children.find(c=>c.children?.includes('승인하고 모의 실행'))
 await approve.onclick({currentTarget:approve})
 const decision=calls.find(c=>c.url==='/api/admin/agent/calls/ops-test')
 assert.equal(decision.settings.method,'POST')
 assert.equal(JSON.parse(decision.settings.body).allow,true)
 for(const status of ['INVALID','STALE','EXPIRED','REJECTED','DONE']){
   run.approval=status
   await ctx.inspectRun(5)
   assert(!elements.get('#detail').children.some(c=>c.children?.includes('승인하고 모의 실행')))
 }
 console.log('PASS 8 roles, dashboard counts, SSE completion, twin selection, approval POST')
})
