// AI 운영센터 공용: 에이전트 소개(이름 옆 설명·하는 일·필요 권한·그림), 실행 결과 그리기. 운영센터(operations.js)와 에이전트 화면(agent.js)이 같이 씀
// 하는 일·필요 권한은 서버 코드(Operations.Role, OperationsRunner)에 있는 그대로 옮김. 분석은 로컬 규칙으로 돌고 외부 AI를 부르지 않음
const AGENT_ICON = {
  RECONCILE: '<path d="M6 3h12v18l-3-2-3 2-3-2-3 2z"/><path d="m9 11 2 2 4-4"/>',
  SECURITY: '<path d="M12 3 4 6v6c0 4.5 3.4 8.3 8 9 4.6-.7 8-4.5 8-9V6z"/><path d="M12 8v5"/><circle cx="12" cy="16" r=".6"/>',
  GOVERNANCE: '<path d="M2 12s3.6-7 10-7 10 7 10 7-3.6 7-10 7S2 12 2 12z"/><circle cx="12" cy="12" r="3"/>',
  RECOVERY: '<path d="M3 12a9 9 0 1 0 3-6.7"/><path d="M3 4v5h5"/>',
  INCIDENT: '<path d="M3 12h4l2-6 4 12 2-6h6"/>',
  PRIVACY: '<rect x="5" y="10" width="14" height="10" rx="2"/><path d="M8 10V7a4 4 0 0 1 8 0v3"/>',
  RELEASE: '<circle cx="6" cy="6" r="2"/><circle cx="6" cy="18" r="2"/><circle cx="18" cy="8" r="2"/><path d="M6 8v8M18 10c0 4-6 3-10 7"/>',
  TWIN: '<rect x="3" y="3" width="11" height="11" rx="2"/><rect x="10" y="10" width="11" height="11" rx="2"/>'
};
const AGENT_INFO = {
  RECONCILE: {tag: '주문·결제·재고·적립금이 서로 맞는지 감사', steps: ['주문 한 건 또는 오늘 주문 전체를 고름', '결제·재고·적립금·배송·반품 기록을 대조', '어긋난 곳을 위험도와 근거로 보고, 주문 타임머신으로 흐름 재생'], menus: '주문·결제·재고·회원·반품·배송 보기', target: true},
  SECURITY: {tag: '관리자 접속기록에서 이상 행동 탐지', steps: ['최근 몇 분의 관리자 접속기록을 읽음', '로그인 실패·개인정보 조회·내려받기·거절 횟수를 기준과 비교', '권한이 바뀐 직후의 작업까지 함께 봄'], menus: '관리자 보기'},
  GOVERNANCE: {tag: 'AI 도우미가 한 도구 호출을 감사', steps: ['최근 도구 호출 500개를 읽음', '승인·권한·중복·민감정보를 규칙별로 평가', '결과가 실제 업무 기록과 맞는지 대조, 하루 한도 초과 확인'], menus: '관리자 보기'},
  RECOVERY: {tag: '꼬인 주문의 복구 계획을 세우고 승인 뒤 모의 실행', steps: ['주문(또는 합성 주문)의 증거를 모음', '복구 동작과 복구 전 상태로 계획을 세움', '사람이 승인하면 모의로만 실행하고 전후를 비교'], menus: '주문·결제·재고·회원·반품·배송 보기 + 결제 수정', target: true, approval: true},
  INCIDENT: {tag: '서버 지표로 장애 원인 가설 세우기', steps: ['HTTP·결제 대기·로그인·주문·DB 연결 지표를 모음', '기준을 넘은 숫자로 가설을 남김', '주문 번호를 주면 그 주문의 타임머신도 붙임'], menus: '주문·결제·재고·회원·반품·배송 보기', target: true},
  PRIVACY: {tag: '개인정보 보관·파기 상태 점검', steps: ['탈퇴·분리 보관 회원의 보관 기한을 확인', '파기할 때가 지난 정보가 남았는지 찾음', '근거와 함께 처리할 일을 보고'], menus: '회원 보기'},
  RELEASE: {tag: 'Shadow 비교 · 새 버전이 같은 영수증을 내는지 확인', steps: ['고정 기준 영수증을 준비', '시나리오별 후보 영수증을 칸마다 비교', '다른 칸을 발견으로 보고(배포 판정 근거)', '실제 손님 요청 복사는 아직 안 함(축소판)'], menus: '관리자 보기', scenarios: {NORMAL: '일치', DRIFT: '100원 차이', ALLOCATION: '배분 차이', POLICY: '정책 변경', SHIPPING: '배송비 빠짐', STATUS: '상태 차이'}},
  TWIN: {tag: '합성 고객 1,000명 동시 주문을 서버 안에서 재현', steps: ['격리된 메모리에서 재고 10개에 1,000건 동시 주문', '초과 판매·중복 결제·응답 시간을 잼', '결제 응답 유실을 넣으면 찾는 데 걸린 시간도 잼'], menus: '관리자 보기', scenarios: {NORMAL: '정상', LOSS: '결제 응답 유실', DOUBLE: '중복 승인', AMOUNT: '금액 불일치', POINT: '적립금 복원 누락', STOCK: '재고 출고 불일치'}}
};
/** Preset: 누르면 그대로 실행. real=실제 기록을 봄, 나머지는 합성 입력(서버 AgentPresets·AgentLab, DB 안 바꿈).
 *  twin이 있으면 디지털 트윈으로 그 고장의 합성 주문을 먼저 만들고 그 번호로 실행 */
const TWIN_FAULT = {NORMAL: '정상', LOSS: '결제 응답 유실', DOUBLE: '중복 승인', AMOUNT: '금액 불일치', POINT: '적립금 복원 누락', STOCK: '재고 출고 불일치', STATE: '결제 상태 어긋남'};
const tw = (k, tail = '') => ({label: TWIN_FAULT[k] + tail, twin: k});
const sc = (scenario, label) => ({label, body: {scenario}});
const AGENT_TRIALS = {
  TWIN: ['NORMAL', 'LOSS', 'DOUBLE', 'AMOUNT', 'POINT', 'STOCK'].map(k => ({label: TWIN_FAULT[k], body: {scenario: k, confirm: true}})),
  RECONCILE: [{label: '오늘 주문 전체', body: {}, real: true}, tw('LOSS'), tw('DOUBLE'), tw('AMOUNT'), tw('POINT'), tw('STOCK')],
  RECOVERY: [tw('LOSS', ' → 조회 승인'), tw('STATE', ' → 상태 동기화'), tw('POINT', ' → 적립금 복원'), tw('DOUBLE', ' → 사람 판단'), tw('NORMAL', ' → 복구 불필요')],
  INCIDENT: [{label: '지금 서버 지표', body: {}, real: true}, sc('PG_SLOW', '결제 응답 2.5초'), sc('PG_LOSS', '결제 응답 유실'), sc('LOGIN', '로그인 실패 급증'), sc('ORDER_ERROR', '주문 오류'), sc('MIXED', '복합 장애')],
  RELEASE: Object.entries(AGENT_INFO.RELEASE.scenarios).map(([k, v]) => sc(k, v)),
  SECURITY: [{label: '최근 접속기록', body: {}, real: true}, sc('LOGIN_SPIKE', '로그인 실패 급증'), sc('DENIALS', '권한 거절 반복'), sc('DATA_VIEWS', '개인정보 대량 조회'), sc('BULK_DOWNLOAD', '대량 내려받기'), sc('ROLE_CHANGE', '권한 변경 직후 작업')],
  GOVERNANCE: [{label: '최근 도구 호출 500개', body: {}, real: true}, sc('UNREGISTERED', '등록 안 된 도구'), sc('DUPLICATE', '중복 호출'), sc('SENSITIVE', '민감정보 포함'), sc('NO_APPROVAL', '승인 없이 변경'), sc('OWNER', '다른 사람이 실행')],
  PRIVACY: [{label: '지금 보관·파기 상태', body: {}, real: true}, sc('ARCHIVE', '분리보관 기한 경과'), sc('ORDER', '주문 파기 지연'), sc('RAW', '결제 원문 파기 지연'), sc('SESSION', '상담 삭제 지연'), sc('CLEAN', '모두 정상')]
};
const TRIAL_NOTE = {};
const RUN_STATE = {RUNNING: '실행 중', DONE: '완료', FAILED: '실패', INTERRUPTED: '중단'};
const approvalLabel = status => ({
  ASKED: '승인 대기', DONE: '모의 실행 완료', REJECTED: '거절', EXPIRED: '만료',
  INVALID: '입력 변경 · 재계획 필요', STALE: '다른 계획으로 복구됨'
})[status] || status;
const opButton = (title, fn, props = {}) => el('button', {type: 'button', ...props, onclick: e => act(e.currentTarget, fn)}, title);
const orderLink = n => n ? el('a', {href: 'order.html?id=' + n}, '주문 #' + n) : null;
const opTime = t => String(t || '').replace('T', ' ').slice(0, 19);
/** 에이전트 그림(선 그림, 고정 글자만 넣음) */
function agentIcon(code, cls = 'ag-icon') {
  const box = el('span', {className: cls, 'aria-hidden': 'true'});
  box.innerHTML = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">' + (AGENT_ICON[code] || '<circle cx="12" cy="12" r="8"/>') + '</svg>';
  return box;
}
/** 상태 점 + 글: 쓸 수 있으면 대기 중, 실행 중이면 실행 중, 권한 없으면 제한 */
function agentStatus(agent, last) {
  const busy = last && last.status === 'RUNNING';
  const kind = !agent.enabled ? 'off' : busy ? 'busy' : 'on';
  return el('span', {className: 'ag-status ' + kind}, el('i'), !agent.enabled ? '권한 제한' : busy ? '실행 중' : '대기 중');
}
// 자료(객체)를 '이름 값' 줄로 펼쳐 보여 줌. 안에 묶음이 있으면 접었다 펴는 칸으로
function opFields(data) {
  return Object.entries(data).map(([key, value]) => value && typeof value === 'object'
    ? el('details', {open: ['trial', '관측', 'timeline', 'after', 'before'].includes(key)},
      el('summary', {}, key, Array.isArray(value) ? ' (' + value.length + ')' : ''), ...opFields(value))
    : el('p', {}, el('b', {}, key + '  '), String(value ?? '—')));
}
/** 실행 한 건(GET /agent-runs/{id})을 box에 그림: 요약 → 찾은 문제 → 근거. 승인 대기면 승인·거절 단추. changed는 승인 뒤 다시 그릴 때 부름 */
async function renderRun(id, box, changed) {
  const run = await api('GET', '/agent-runs/' + id);
  const report = run.report;
  box.replaceChildren();
  const findings = report ? report.findings : [];
  box.append(el('div', {className: 'run-head'},
    el('b', {}, '실행 #' + id), el('span', {className: 'run-state ' + String(run.status).toLowerCase()}, RUN_STATE[run.status] || run.status),
    el('span', {className: 'note'}, report ? '찾은 문제 ' + findings.length + '건' : ''), orderLink(run.orderId),
    run.twinRunId && el('span', {className: 'note'}, '합성 실행 #' + run.twinRunId)));
  if (typeof agentVisual === 'function') { const v = agentVisual(run); if (v) box.append(v); }   // 그림 판(agent-visual.js)
  if (run.approval) box.append(el('p', {className: 'run-approval'}, '사람 승인 · ', run.action, ' · ', el('b', {}, approvalLabel(run.approval)), ' · 만료 ', opTime(run.expires)));
  if (run.approval === 'ASKED') {
    box.append(el('div', {className: 'row'}, ...[true, false].map(allow => opButton(allow ? '승인하고 모의 실행' : '거절', async () => {
      if (!confirm('#' + id + ' ' + run.action + (allow ? ' 모의 실행을 승인할까요?' : ' 요청을 거절할까요?'))) return;
      await api('POST', '/agent/calls/' + encodeURIComponent(run.eventId), {allow});
      if (changed) await changed();
      await renderRun(id, box, changed);
    }, {className: allow ? 'main' : ''}))));
  }
  if (run.recovery) box.append(el('h3', {}, '모의 복구 전후'), ...opFields(run.recovery));
  if (report) {
    if (!findings.length) box.append(el('p', {className: 'run-ok'}, '문제를 찾지 못했습니다.'));
    box.append(...findings.map(f => el('article', {className: 'finding sev-' + String(f.severity).toLowerCase()},
      el('b', {}, f.severity + ' · ' + f.code), el('p', {}, f.evidence), f.advice, ' ', orderLink(f.orderId))));
    box.append(el('details', {}, el('summary', {}, '근거 자료'), ...opFields(report.facts)));
    if (report.evaluations.length) box.append(el('details', {}, el('summary', {}, '호출별 평가'), ...opFields(report.evaluations)));
  }
  return run;
}
