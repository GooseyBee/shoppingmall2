// 에이전트 개별 화면(agent.html?code=코드[&run=실행번호]): 소개·상태, 작업 지시(대상·시나리오·실행), 작업 로그(진행 단계와 결과), 이 에이전트의 실행 기록
const params = new URLSearchParams(location.search);
const agState = {code: params.get('code'), agent: null, history: [], watching: null};
const info = () => AGENT_INFO[agState.code] || {steps: []};

// 작업 로그에 한 줄 더함(시각 · 글). kind: run(진행)·done(끝)·bad(실패)
function logLine(text, kind = 'run') {
  const now = new Date().toTimeString().slice(0, 8);
  $('#log').append(el('li', {className: kind}, el('time', {}, now), text));
}

// 위쪽 소개: 큰 그림·이름·상태·한 줄 소개·필요 권한·실행 방식
function drawProfile() {
  const a = agState.agent, i = info();
  const last = agState.history[0];
  $('#profile').replaceChildren(agentIcon(a.code, 'ag-icon big'),
    el('div', {className: 'ag-who'},
      el('div', {className: 'ag-line'}, el('h2', {}, a.name), agentStatus(a, last), a.experiment ? el('small', {className: 'ag-exp'}, '실험') : null),
      el('p', {className: 'ag-tag'}, i.tag || ''),
      el('div', {className: 'ag-chips'},
        el('span', {}, '필요 권한 · ' + (i.menus || '관리자 보기')),
        el('span', {}, '실행 방식 · 로컬 규칙(외부 AI 호출 없음)'),
        i.approval ? el('span', {className: 'ag-hitl'}, '바꾸는 일은 사람 승인 뒤 모의 실행') : null,
        el('span', {}, '실행 ' + agState.history.length + '회'))));
  document.title = a.name + ' - ORAE 관리자';
}

// 작업 지시 칸: 대상(주문·합성 실행 번호)이 필요한 에이전트는 번호 칸, 시나리오가 있으면 고르기, 그리고 실행 단추
function drawOrder() {
  const a = agState.agent, i = info();
  const box = $('#order');
  box.replaceChildren();
  let scope, target, scenario;
  if (i.target) {
    scope = el('select', {'aria-label': '분석 대상 종류'}, options({shop: '쇼핑몰 주문', twin: '합성 실행'}));
    target = el('input', {type: 'number', min: 1, placeholder: '주문 ID', 'aria-label': '주문 또는 합성 실행 번호'});
    const hint = el('p', {className: 'note'}, a.code === 'RECOVERY' ? '복구는 한 건씩 모의 실행합니다.' : '번호를 비우면 오늘 주문 전체를 봅니다.');
    scope.onchange = () => {
      const twin = scope.value === 'twin';
      target.value = '';
      target.placeholder = twin ? '합성 실행 번호' : '주문 ID';
      hint.textContent = twin ? '디지털 트윈이 만든 합성 주문을 대상으로 씁니다.' : a.code === 'RECOVERY' ? '복구는 한 건씩 모의 실행합니다.' : '번호를 비우면 오늘 주문 전체를 봅니다.';
    };
    box.append(el('div', {className: 'row'}, el('label', {}, '분석 대상'), scope, target), hint);
  }
  if (i.scenarios) {
    scenario = el('select', {'aria-label': a.name + ' 시나리오'}, options(i.scenarios));
    box.append(el('div', {className: 'row'}, el('label', {}, '시나리오'), scenario));
  }
  box.append(el('div', {className: 'row'}, opButton(a.enabled ? '▶ 작업 시작' : '권한 제한', () => runAgent(scope, target, scenario),
    {className: 'main ag-run', disabled: !a.enabled})));
  $('#steps').replaceChildren(...i.steps.map(s => el('li', {}, s)));
}

// 실행 하나를 맡기고 끝날 때까지 기다림(POST /agents/{code}/runs → EventSource done). 끝난 실행 번호와 결과(DONE 등)를 돌려줌
function startRun(code, body) {
  return api('POST', '/agents/' + code + '/runs', body).then(({id}) => new Promise(done => {
    logLine((code === agState.code ? '' : opNameOf(code) + ' ') + '실행 #' + id + ' 분석 중…');
    agState.watching?.close();
    const stream = new EventSource('/api/admin/agent-runs/' + id + '/events');
    agState.watching = stream;
    stream.addEventListener('done', e => { stream.close(); agState.watching = null; done({id, state: e.data}); });
    stream.onerror = () => { stream.close(); agState.watching = null; done({id, state: 'DISCONNECTED'}); };
  }));
}
const opNameOf = code => ({TWIN: '디지털 트윈'})[code] || code;

// 실행 뒤 결과를 그리고 로그에 끝 줄, 주소·기록을 새로 고침
async function finishRun({id, state}) {
  const run = await renderRun(id, $('#detail'), reload);
  const n = run.report ? run.report.findings.length : 0;
  if (state === 'DONE') logLine('완료 · 찾은 문제 ' + n + '건' + (run.approval === 'ASKED' ? ' · 사람 승인을 기다립니다' : ''), 'done');
  else logLine('끝나지 않았습니다(' + state + '). 권한과 대상 번호를 확인하세요.', 'bad');
  history.replaceState(null, '', 'agent.html?code=' + agState.code + '&run=' + id);
  await reload();
}

// 작업 지시 칸에서 실행: 대상 번호를 확인해 실행
async function runAgent(scope, target, scenario) {
  const code = agState.code, body = {scenario: scenario?.value};
  if (target) {
    const n = Number(target.value), twin = scope.value === 'twin';
    if (n > 0 && Number.isSafeInteger(n)) body[twin ? 'twinRunId' : 'orderId'] = n;
    else if (twin || code === 'RECOVERY' || target.value) throw Error('대상 번호를 입력하세요.');
  }
  if (code === 'TWIN') {
    if (!confirm('격리된 메모리에서 합성 요청 1,000건을 실행할까요?')) return;
    body.confirm = true;
  }
  $('#log').replaceChildren();
  $('#detail').replaceChildren();
  logLine('작업을 받았습니다' + (body.orderId ? ' · 주문 #' + body.orderId : body.twinRunId ? ' · 합성 실행 #' + body.twinRunId : ''));
  await finishRun(await startRun(code, body));
}

// Preset 실행: twin이면 디지털 트윈으로 합성 주문을 먼저 만들고 그 번호로 이 에이전트를 실행
async function runTrial(t) {
  $('#log').replaceChildren();
  $('#detail').replaceChildren();
  logLine('Preset: ' + (t.real ? '실제 · ' : '합성 · ') + t.label);
  let body = {...(t.body || {})};
  if (!t.real && !t.twin && agState.code !== 'TWIN') logLine('합성 입력을 같은 판정 규칙에 넣습니다(DB는 그대로)');
  if (t.twin) {
    logLine('디지털 트윈이 격리된 메모리에서 합성 주문 1,000건을 만듭니다(실제 주문·재고는 그대로)');
    const twin = await startRun('TWIN', {scenario: t.twin, confirm: true});
    if (twin.state !== 'DONE') { logLine('합성 주문을 만들지 못했습니다(' + twin.state + ')', 'bad'); return; }
    logLine('합성 실행 #' + twin.id + ' 준비 완료 → 이 번호로 분석', 'done');
    body = {twinRunId: twin.id};
  }
  await finishRun(await startRun(agState.code, body));
}

// Preset 단추 줄: 앞에 '실제'·'합성' 꼬리표
function drawTrials() {
  const list = AGENT_TRIALS[agState.code] || [];
  const enabled = agState.agent.enabled;
  $('#trials').replaceChildren(...list.map(t => el('button', {type: 'button', className: 'ag-trial' + (t.real ? ' real' : ''), disabled: !enabled, onclick: e => act(e.currentTarget, () => runTrial(t))}, el('small', {}, t.real ? '실제' : '합성'), t.label)),
    ...(TRIAL_NOTE[agState.code] ? [el('p', {className: 'note'}, TRIAL_NOTE[agState.code])] : []));   // replaceChildren은 null을 'null' 글자로 그려서 빼고 넣음
}

// 기록 표에서 실행을 고르면 로그 자리에 요약, 아래에 결과
async function showRun(id) {
  $('#log').replaceChildren();
  const run = await renderRun(id, $('#detail'), reload);
  logLine('실행 #' + id + ' · ' + opTime(run.started || '').slice(0, 16) + ' 기록을 엽니다', 'done');
  $('#inspect').scrollIntoView({block: 'nearest'});
}

// 이 에이전트의 실행 기록 표
function drawRecords() {
  const list = agState.history;
  $('#records').replaceChildren(list.length ? el('table', {},
    el('thead', {}, el('tr', {}, ['실행', '시작', '상태', '대상', '승인'].map(t => el('th', {}, t)))),
    el('tbody', {}, list.map(x => row([opButton('#' + x.id, () => showRun(x.id), {className: 'small'}), opTime(x.started), RUN_STATE[x.status] || x.status,
      orderLink(x.orderId) || (x.twinRunId && '합성 #' + x.twinRunId), x.approval ? approvalLabel(x.approval) : ''])))) : '아직 실행한 적이 없습니다.');
}

// 에이전트 목록·실행 이력을 다시 불러와 소개·기록을 다시 그림
async function reload() {
  const [agents, history] = await Promise.all([api('GET', '/agents'), api('GET', '/agent-runs')]);
  agState.agent = agents.find(a => a.code === agState.code);
  if (!agState.agent) throw Error('없는 에이전트입니다.');
  agState.history = history.filter(x => x.code === agState.code);
  drawProfile();
  drawRecords();
}

// 처음 열 때: 실행 번호만 왔으면 그 실행의 에이전트를 찾고, 소개·지시 칸·기록을 그린 뒤 실행 번호가 있으면 결과를 엶
// 제목은 그 에이전트 메뉴 이름(위쪽 경로에 'AI 에이전트'가 겹쳐 붙지 않게)
header((PAGES.find(x => x.p === 'agent?code=' + agState.code) || {t: 'AI 에이전트'}).t).then(async () => {
  const runId = params.get('run');
  if (!agState.code && runId) agState.code = (await api('GET', '/agent-runs/' + runId)).code;
  if (!agState.code) { location.href = 'operations.html'; return; }
  await reload();
  drawOrder();
  drawTrials();
  if (runId) await showRun(runId);
}).catch(e => say(e.message));
