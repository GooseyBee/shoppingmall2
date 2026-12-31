#!/usr/bin/env node
import { writeFileSync } from 'node:fs';

const WIDTH = 640;
const MAX_HEIGHT = 760;
const MIN_FONT = 11;
const MONO = 0.6;
const SERIF = 0.54;
const SERIF_FONT = 'Source Serif 4, Georgia, serif';
const ASCENT = 0.78;
const DESCENT = 0.22;

const TOKENS = {
  paper: '#fafaf5',
  panel: '#f3f1e8',
  'panel-edge': '#e4e1d4',
  ink: '#1a1a1a',
  'ink-soft': '#4a4a4a',
  'ink-mute': '#6f6f6a',
  'grey-ink': '#5e5e59', 'grey-fill': '#ecebe3',
  'blue-ink': '#2f5d9a', 'blue-fill': '#e6edf6',
  'teal-ink': '#18696a', 'teal-fill': '#e1efee',
  'violet-ink': '#5b4fa3', 'violet-fill': '#ebe8f5',
  'green-ink': '#336b40', 'green-fill': '#e5f0e4',
  'amber-ink': '#85590c', 'amber-fill': '#f5ecd9',
  'plum-ink': '#8a3d72', 'plum-fill': '#f4e6ef',
  'olive-ink': '#515f26', 'olive-fill': '#eef0dc',
  'indigo-ink': '#4b4f9e', 'indigo-fill': '#e9e9f6',
  'rose-ink': '#b0344d', 'rose-fill': '#f7e4e7',
};
const NEUTRALS = ['ink', 'ink-soft', 'ink-mute', 'paper', 'panel', 'panel-edge'];
const DASH = { solid: null, dashed: '5 4', dotted: '1.5 3.5' };
const STYLES = {
  call: ['ink', 'solid'],
  reply: ['ink', 'dashed'],
  write: ['teal', 'solid'],
  state: ['amber', 'dashed'],
  model: ['plum', 'solid'],
  effect: ['olive', 'dashed'],
  event: ['indigo', 'dotted'],
  fail: ['rose', 'dashed'],
};

const color = name => {
  if (!TOKENS[name]) throw new Error(`unknown token ${name}`);
  return `var(--m-${name}, ${TOKENS[name]})`;
};
const ink = hue => color(NEUTRALS.includes(hue) ? hue : `${hue}-ink`);
const fill = hue => color(NEUTRALS.includes(hue) ? hue : `${hue}-fill`);
const esc = s => String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
const attrs = map => Object.entries(map).filter(([, v]) => v !== undefined && v !== null).map(([k, v]) => ` ${k}="${esc(v)}"`).join('');
const measure = (text, size, serif, spacing = 0) => {
  const n = Array.from(String(text)).length;
  return Array.from(text).reduce((w,c)=>w + size * (/[가-힣]/.test(c) ? 1 : serif ? SERIF : MONO),0) + Math.max(0, n - 1) * spacing;
};

function figure(id, { height, title, desc }, draw) {
  if (!/^[a-z0-9]+(-[a-z0-9]+)*$/.test(id)) throw new Error(`bad id ${id}`);
  if (height > MAX_HEIGHT) throw new Error(`${id}: height ${height} is above ${MAX_HEIGHT}`);
  if (!title || !desc || desc.length < 40) throw new Error(`${id}: a title and a desc of at least 40 characters are required`);
  const out = [];
  const heads = new Set();

  const f = {
    rect(x,y,w,h,bg,stroke,rad=0,dash) {
      out.push(`<rect${attrs({x,y,width:w,height:h,rx:rad,fill:fill(bg),stroke:stroke?ink(stroke):'none','stroke-width':1,'stroke-dasharray':DASH[dash]})}/>`);
    },
    rule(x,y,x2,y2,c='panel-edge') {
      out.push(`<line${attrs({x1:x,y1:y,x2,y2,stroke:ink(c),'stroke-width':1})}/>`);
    },
    text(x, y, content, o = {}) {
      const size = o.size || 12;
      const anchor = o.anchor || 'start';
      const w = measure(content, size, o.serif, o.spacing);
      const left = anchor === 'middle' ? x - w / 2 : anchor === 'end' ? x - w : x;
      if (size < MIN_FONT) throw new Error(`${id}: "${content}" is ${size} units, minimum ${MIN_FONT}`);
      if (/…|\.\.\./.test(content)) throw new Error(`${id}: no ellipsis in "${content}"`);
      if (o.max && w > o.max) throw new Error(`${id}: "${content}" is ${Math.ceil(w)} wide, max ${o.max}`);
      if (left < 1 || left + w > WIDTH - 1 || y - ASCENT * size < 1 || y + DESCENT * size > height - 1) throw new Error(`${id}: "${content}" runs outside the figure`);
      if (o.knock) out.push(`<rect${attrs({ class: 'm-knock', x: left - 3, y: y - ASCENT * size - 2, width: w + 6, height: size + 4, fill: color('panel') })}/>`);
      out.push(`<text${attrs({
        x, y, 'font-size': size,
        'text-anchor': anchor === 'start' ? undefined : anchor,
        'font-weight': o.weight,
        'letter-spacing': o.spacing,
        class: o.serif ? 'm-serif' : undefined,
        'font-family': o.serif ? SERIF_FONT : undefined,
        fill: o.hue ? ink(o.hue) : undefined,
      })}>${esc(content)}</text>`);
    },
    kicker(x, y, content) {
      f.text(x, y, String(content).toUpperCase(), { size: 11, spacing: 1.2, hue: 'ink-mute' });
    },
    arrow([x1, y1], [x2, y2], { style = 'call', label, note } = {}) {
      const [hue, dash] = STYLES[style];
      heads.add(hue);
      out.push(`<line${attrs({
        x1, y1, x2, y2, stroke: ink(hue), 'stroke-width': 1.2,
        'stroke-dasharray': DASH[dash] || undefined,
        'stroke-linecap': dash === 'dotted' ? 'round' : undefined,
        'marker-end': `url(#${id}-head-${hue})`,
      })}/>`);
      const mx = (x1 + x2) / 2;
      const my = (y1 + y2) / 2;
      if (label) f.text(mx, my - 6, label, { size: 11.5, anchor: 'middle', hue: hue === 'ink' ? undefined : hue, knock: true });
      if (note) f.text(mx, my + 15, note, { size: 11, serif: true, hue: 'ink-soft', anchor: 'middle', knock: true });
    },
  };

  draw(f);
  const defs = [...heads].map(hue => `<marker id="${id}-head-${hue}" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="8" markerHeight="8" markerUnits="userSpaceOnUse" orient="auto-start-reverse"><path d="M0 1 L10 5 L0 9 z" fill="${ink(hue)}"/></marker>`);
  const svg = [
    `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${WIDTH} ${height}" role="img" aria-labelledby="${id}-title ${id}-desc" font-family="JetBrains Mono, ui-monospace, monospace" fill="${color('ink')}">`,
    `  <title id="${id}-title">${esc(title)}</title>`,
    `  <desc id="${id}-desc">${esc(desc)}</desc>`,
    defs.length ? `  <defs>${defs.join('')}</defs>` : null,
    ...out.map(line => `  ${line}`),
    '</svg>',
    '',
  ].filter(line => line !== null).join('\n');
  if (Buffer.byteLength(svg) > 40 * 1024) throw new Error(`${id}: SVG is larger than 40 KB`);
  return svg;
}

// 회색은 관리자, 황토색은 실행 단계, 파랑·보라·녹색은 분야, 청록색은 원장, 남색은 SSE.
const chart=figure('fig-ops-01',{
 height:744,
 title:'관리자 AI 운영센터의 실행 구조와 여덟 에이전트의 역할',
 desc:'관리자가 현황과 사건, 승인을 확인하고 OperationsRunner에 분석을 요청합니다. AdminGate가 권한을 확인하고 SSE로 상태를 돌려줍니다. 거래 정합성과 복구, 보안 관제와 행동 감사 및 개인정보 보호, 장애 분석과 배포 검증 및 디지털 트윈을 실행합니다. 주문 타임머신은 주문과 결제, 재고, 적립금, 환불 및 관측 기록을 연결합니다. MySQL, Micrometer와 시험용 FakeGateway를 구분하고 SQLite 격리 시험의 범위를 표시합니다.'
},f=>{
 const txt=(x,y,s,hue='ink',size=12.5,weight=700,max=590)=>f.text(x,y,s,{hue,size,weight,max});
 const mid=(x,y,s,hue='ink',size=12.5,weight=700,max=180)=>f.text(x,y,s,{hue,size,weight,anchor:'middle',max});
 const note=(x,y,s,max=180)=>f.text(x,y,s,{hue:'ink-soft',size:11,serif:true,anchor:'middle',max});
 const cols=[116,320,524];
 f.rect(0,0,640,744,'paper');
 f.kicker(20,24,'ORAE   /   AI OPERATIONS CENTER');
 f.text(620,24,'2026.12.25   /   04',{anchor:'end',size:11,hue:'ink-mute'});
 txt(20,57,'관리자 AI 운영센터', 'ink',25);
 f.text(620,55,'Spring Boot  ·  로컬 규칙 실행',{anchor:'end',size:12,hue:'ink-soft'});
 f.rect(20,75,600,45,'grey','grey',6);
 ['전체 현황','에이전트 실행','사건 기록','승인 대기'].forEach((s,i)=>{
   mid(95+150*i,102,s,'ink',13,700,137);
   if(i) f.rule(20+150*i,86,20+150*i,109,'grey');
 });
 f.arrow([250,120],[250,151]);
 f.arrow([390,152],[390,121],{style:'event'});
 f.kicker(20,143,'01   ORCHESTRATOR');
 f.rect(20,152,600,130,'amber','amber',6);
 mid(320,177,'OperationsRunner   /   공통 실행기','amber',15,700,400);
 f.rule(34,189,606,189,'amber');
 const ops=[['도구 등록 · 권한 확인','승인 · 중복 방지','실행 이력 · 감사 로그'],
 ['개인정보 보호','SSE 상태 전달','상담 한도 · 하루 30회'],
 ['Role  /  AdminGate','에이전트 평가','오류 처리 · 롤백']];
 ops.forEach((r,i)=>r.forEach((s,j)=>mid(cols[j],211+i*27,s,'ink',12,i===2&&j===0?400:600)));
 f.rule(320,282,320,306,'ink');
 f.rule(116,306,524,306,'ink');
 f.kicker(20,326,'02   AGENTS');
 const groups=[
  ['blue','거래 관리',[['01','거래 정합성 감사관','RECONCILE'],['04','주문 복구','RECOVERY']]],
  ['violet','보안 관리',[['02','AI 보안 관제관','SECURITY'],['03','AI 행동 감사관','GOVERNANCE'],['06','개인정보 보호 감독관','PRIVACY']]],
  ['green','운영 관리',[['05','장애 원인 분석관','INCIDENT'],['07','배포 안전 검증관','RELEASE'],['08','쇼핑몰 디지털 트윈','TWIN']]]];
 groups.forEach(([hue,title,roles],i)=>{
   const x=cols[i]-96;
   f.arrow([cols[i],306],[cols[i],337]);
   f.rect(x,338,192,188,hue,hue,6);
   mid(cols[i],362,title,hue,15);
   f.rule(x+12,373,x+180,373,hue);
   roles.forEach(([n,s,c],j)=>{
     const y=393+j*49;
     txt(x+13,y,n,hue,12);txt(x+41,y,s,'ink',12.5,700,146);
     txt(x+41,y+16,c,hue,11,500,146);
   });
   if(!i){f.rect(x+12,477,168,35,'paper','amber',4);
     mid(cols[i],499,'복구는 승인 후 모의 실행','amber',11.5,600,161);}
 });
 f.kicker(20,551,'03   ORDER TIME MACHINE');
 f.text(620,551,'주문 관련 분석에서 공통 조회',{anchor:'end',size:11,hue:'teal'});
 f.rect(20,561,600,70,'teal','teal',6);
 mid(320,585,'주문 타임머신   /   OrderEvidence.timeline','teal',14,700,555);
 mid(320,612,'주문  ·  결제  ·  재고  ·  적립금  ·  환불  ·  에이전트 관측','ink',12,500,569);
 f.kicker(20,654,'04   DATA & TESTS');
 [['MySQL','업무 원장 · 통합 검증 대기','teal'],['Micrometer','ShopMetrics 운영 지표','green'],['FakeGateway','모의 승인 · 응답 유실 시험','grey']].forEach(([name,sub,hue],i)=>{
   f.rect(cols[i]-96,664,192,49,'paper',hue,5);
   mid(cols[i],684,name,hue);note(cols[i],702,sub);
 });
 note(320,733,'제4차 격리 검증   /   Spring MockMvc + SQLite   ·   합성 자료 사용   ·   외부 AI 호출 없음',590);
});
writeFileSync(new URL('../AI_운영센터_전체구조.svg',import.meta.url),chart);
