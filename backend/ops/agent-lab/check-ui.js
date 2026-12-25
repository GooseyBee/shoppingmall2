const assert = require('node:assert/strict'), vm=require('node:vm'),fs=require('node:fs')
class Node {
 constructor(tag){this.tag=tag;this.children=[];this.classList={add(){},toggle(){}};this.value='';this.onclick=null;this.disabled=false}
 setAttribute(k,v){this[k]=v}
 append(...items){this.children.push(...items)}
 prepend(...items){this.children.unshift(...items)}
 replaceChildren(...items){this.children=items}
 addEventListener(){}
 querySelectorAll(){return []}
}
const elements=new Map(),document={
 body:new Node('body'),createElement:t=>new Node(t),createElementNS:(_,t)=>new Node(t),
 querySelector:key=>{if(!elements.has(key)) elements.set(key,new Node(key));return elements.get(key)},
 querySelectorAll:()=>[],addEventListener(){}
}
const roles=['TWIN','RECOVERY','RECONCILE','SECURITY','INCIDENT','RELEASE','PRIVACY','GOVERNANCE']
const calls=[]
const run={id:5,code:'RECOVERY',status:'DONE',twinRunId:1,approval:'ASKED',eventId:'ops-test',action:'LOOKUP_APPROVED',report:{facts:{trial:{peak:8}},evaluations:[],findings:[]}}
const data={'/auth/me':{full:true,name:'test'},'/agent/status':{enabled:false},'/agents':roles.map(code=>({code,name:code,enabled:true})), '/agent-runs':[run],'/incidents':[], '/agent-evaluations':[], '/agent-runs/5':run, '/agents/TWIN/runs':{id:5}}
const ctx=vm.createContext({console,document,Node,HTMLTableCellElement:Node,location:{pathname:'/admin/operations.html'},MutationObserver:class{observe(){}},confirm:()=>true,
EventSource:class{close(){}addEventListener(k,f){this[k]=f}},fetch:async (url,settings)=>{calls.push({url,settings});return {ok:true,json:async()=>data[url.replace('/api/admin','')]||{}}}})
for (const file of ['admin.js','operations.js']) vm.runInContext(fs.readFileSync('src/main/resources/static/admin/'+file,'utf8'),ctx)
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
