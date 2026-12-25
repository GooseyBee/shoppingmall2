// AI 운영센터 화면: 운영 점검 에이전트 실행, 최근 사건·실행 이력·승인 기록·평가 결과 표, 실행 한 건의 근거·승인 보기
// opState: 고른 탭, 에이전트 목록, 탭별 기록, 지금 지켜보는 실행 연결
const opState = {tab: 0, agents: [], records: [], watching: null};
// 승인 상태 코드를 화면 이름으로 바꿈
const approvalLabel = status => ({
  ASKED:'승인 대기', DONE:'모의 실행 완료', REJECTED:'거절', EXPIRED:'만료',
  INVALID:'입력 변경 · 재계획 필요', STALE:'다른 계획으로 복구됨'
})[status] || status;
// 위쪽 탭 이름들
const opLabels = ['최근 사건', '실행 이력', '승인 기록', '평가 결과'];
// opButton: 누르는 동안 막히는 단추, orderLink: 주문 상세 링크, opName: 에이전트 코드 → 이름, opTime: 시각을 '년-월-일 시:분:초'로
const opButton = (title, fn, props = {}) => el('button', {type: 'button', ...props,
  onclick: e => act(e.currentTarget, fn)}, title);
const orderLink = n => n ? el('a', {href: 'order.html?id=' + n}, '주문 #' + n) : null;
const opName = code => opState.agents.find(a => a.code === code)?.name || code;
const opTime = t => String(t || '').replace('T', ' ').slice(0,19);

// 자료(객체)를 '이름 값' 줄로 펼쳐 보여 줌. 안에 묶음이 있으면 접었다 펴는 칸으로
function opFields(data) {
  return Object.entries(data).map(([key, value]) => value && typeof value === 'object'
    ? el('details', {open: ['trial','관측','timeline','after','before'].includes(key)},
      el('summary', {}, key, Array.isArray(value) ? ' (' + value.length + ')' : ''), ...opFields(value))
    : el('p', {}, el('b', {}, key + '  '), String(value ?? '—')));
}

// 합성 실행 번호 n을 대상으로 고르기(대상 종류를 '합성'으로 바꾸고 번호를 넣음)
function useTrial(n) {
  $('#scope').value = 'twin';
  $('#scope').onchange();
  $('#target').value = n;
}

// 실행 한 건을 불러와(GET /agent-runs/{id}) 오른쪽에 주문·승인·모의 복구·찾은 문제·근거를 보여 줌. 승인 대기면 승인·거절 단추
async function inspectRun(id) {
  const run = await api('GET', '/agent-runs/' + id);
  const report = run.report;
  $('#progress').textContent = '#' + id + ' · ' + opName(run.code) + ' · ' + run.status;
  const detail = $('#detail');
  detail.replaceChildren();
  if (run.orderId) detail.append(orderLink(run.orderId));
  if (run.code === 'TWIN' && report) detail.append(opButton('이 합성 실행으로 분석', () => useTrial(id)));
  if (run.twinRunId) detail.append(el('p', {}, '합성 실행 #' + run.twinRunId));
  if (run.approval) detail.append(el('p', {}, run.action, ' · ', approvalLabel(run.approval), ' · 만료 ', opTime(run.expires)));
  if (run.recovery) detail.append(el('h3', {}, '모의 복구 전후'), ...opFields(run.recovery));
  if (report) {
    detail.append(...report.findings.map(f => el('article', {}, el('b', {}, f.severity + ' · ' + f.code),
      el('p', {}, f.evidence), f.advice, ' ', orderLink(f.orderId))), ...opFields(report.facts));
    if (report.evaluations.length) detail.append(el('details', {}, el('summary', {}, '호출별 평가'), ...opFields(report.evaluations)));
  }
  if (run.approval === 'ASKED') {
    for (const allow of [true, false]) detail.append(opButton(allow ? '승인하고 모의 실행' : '거절', async () => {
      if (!confirm('#' + id + ' ' + run.action + (allow ? ' 모의 실행을 승인할까요?' : ' 요청을 거절할까요?'))) return;
      await api('POST', '/agent/calls/' + encodeURIComponent(run.eventId), {allow});
      await refreshOps();
      await inspectRun(id);
    }));
  }
  $('#inspect').scrollTop = 0;
}

// 고른 탭의 기록을 표로 그림. 줄 앞 '#번호'를 누르면 그 실행을 자세히 봄
function opTable() {
  const tab = opState.tab;
  $('#tabs').replaceChildren(...opLabels.map((label,i) => opButton(label, () => {
    opState.tab = i;
    opTable();
  }, {className: tab === i ? 'main' : ''})), opButton('새로고침', refreshOps));
  const headings = [['관측 시각','위험도','사건','근거','권고','대상'],['시작','에이전트','상태','대상'],
    ['계획','대상','결정','만료'],['검사 항목','결과','건수']][tab];
  const render = [
    x => [opTime(x.observed),x.severity,x.finding,x.evidence,x.advice,orderLink(x.orderId) || (x.twinRunId && '합성 #' + x.twinRunId)],
    x => [opTime(x.started),opName(x.code),x.status,orderLink(x.orderId) || (x.twinRunId && '합성 #' + x.twinRunId)],
    x => [x.action,orderLink(x.orderId) || '합성 #' + x.twinRunId,approvalLabel(x.approval),opTime(x.expires)],
    x => [x.ruleCode,x.outcome,x.quantity]
  ][tab];
  const list = opState.records[tab];
  $('#records').replaceChildren(list.length ? el('table', {},
    el('thead', {}, el('tr', {}, ['실행',...headings].map(t => el('th',{},t)))),
    el('tbody', {}, list.map(x => row([opButton('#' + x.id, () => inspectRun(x.id)), ...render(x)])))) : '기록이 없습니다.');
}

// 에이전트·사건·실행 이력·평가 결과를 한꺼번에 다시 불러와 숫자 칸·에이전트 목록·표를 다시 그림
async function refreshOps() {
  const [agents, incidents, history, evaluations] = await Promise.all(
    ['/agents','/incidents','/agent-runs','/agent-evaluations'].map(path => api('GET',path)));
  opState.agents = agents;
  const approvals = history.filter(x => x.approval);
  opState.records = [incidents,history,approvals,evaluations];
  $('#counts').replaceChildren(...[['실행 가능',agents.filter(x => x.enabled).length],
    ['최근 사건',incidents.length],['승인 대기',approvals.filter(x => x.approval === 'ASKED').length]]
    .map(([label,n]) => el('div', {}, label, el('strong',{},n))));
  $('#agents').replaceChildren(...agents.map(a => {
    const scenarios = {TWIN:{LOSS:'결제 응답 유실',NORMAL:'정상 주문'},RELEASE:{NORMAL:'일치',DRIFT:'100원 차이',ALLOCATION:'배분 차이',POLICY:'정책 변경'}}[a.code];
    const select = scenarios && el('select', {'aria-label':a.name + ' 시나리오'}, options(scenarios));
    return el('div',{className:'row'}, el('b',{},a.name), a.experiment && el('small',{},'실험'),select,
      opButton(a.enabled ? '실행' : '제한', () => runOperation(a.code,select?.value),{disabled:!a.enabled}));
  }));
  opTable();
}

// 에이전트 실행: 대상 번호를 확인해 POST /agents/{code}/runs, 진행은 EventSource로 듣고 끝나면 결과를 보여 줌
async function runOperation(code,scenario) {
  const body = {scenario};
  if (['RECONCILE','RECOVERY','INCIDENT'].includes(code)) {
    const n = Number($('#target').value);
    const twin = $('#scope').value === 'twin';
    if (n > 0 && Number.isSafeInteger(n)) body[twin ? 'twinRunId' : 'orderId'] = n;
    else if (twin || code === 'RECOVERY' || $('#target').value) throw Error('대상 번호를 입력하세요.');
  }
  if (code === 'TWIN') {
    if (!confirm('격리된 메모리에서 합성 요청 1,000건을 실행할까요?')) return;
    body.confirm = true;
  }
  const {id} = await api('POST', '/agents/' + code + '/runs',body);
  opState.watching?.close();
  $('#detail').replaceChildren();
  $('#progress').textContent = '#' + id + ' · 분석 중';
  const stream = new EventSource('/api/admin/agent-runs/' + id + '/events');
  opState.watching = stream;
  stream.addEventListener('done', async event => {
    stream.close();
    try {
      if (code === 'TWIN' && event.data === 'DONE') useTrial(id);
      await refreshOps();
      await inspectRun(id);
      if (event.data !== 'DONE') say('실행이 끝나지 않았습니다. 권한과 대상 번호를 확인하세요.');
    } catch (error) { say(error.message); }
  });
  stream.onerror = () => { stream.close(); say('연결이 끊겼습니다. 실행 이력을 새로고침하세요.'); };
}
// 대상 종류(주문·합성)를 바꾸면 번호 칸 안내를 바꿈
$('#scope').onchange = () => {
  const twin = $('#scope').value === 'twin';
  $('#target').value = '';
  $('#target').placeholder = twin ? '합성 실행 번호' : '주문 ID';
  $('#hint').textContent = twin ? '정합성 · 장애 분석 · 복구에 선택한 합성 주문을 사용합니다.' : '정합성 검사는 번호를 비우면 오늘 주문 전체를 봅니다.';
};
// 처음 열 때: 위쪽 메뉴를 그리고 기록을 불러옴
header('AI 운영센터').then(refreshOps).catch(e => say(e.message));
