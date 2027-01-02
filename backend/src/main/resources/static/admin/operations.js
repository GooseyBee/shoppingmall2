// AI 운영센터 화면: 운영 에이전트 카드(누르면 agent.html 개별 화면), 실행 가능·사건·승인 대기 숫자, 최근 사건·실행 이력·승인 기록·평가 결과 표
// opState: 고른 탭, 에이전트 목록, 탭별 기록
const opState = {tab: 0, agents: [], records: []};
const opLabels = ['최근 사건', '실행 이력', '승인 기록', '평가 결과'];
const opName = code => opState.agents.find(a => a.code === code)?.name || code;
const runLink = (x, code) => el('a', {href: 'agent.html?' + (code ? 'code=' + code + '&' : '') + 'run=' + x.id}, '#' + x.id);

// 고른 탭의 기록을 표로 그림. 줄 앞 '#번호'를 누르면 그 에이전트 화면에서 실행을 봄
function opTable() {
  const tab = opState.tab;
  $('#tabs').replaceChildren(...opLabels.map((label, i) => opButton(label, () => {
    opState.tab = i;
    opTable();
  }, {className: tab === i ? 'main' : ''})), opButton('새로고침', refreshOps));
  const headings = [['관측 시각', '위험도', '사건', '근거', '권고', '대상'], ['시작', '에이전트', '상태', '대상'],
    ['계획', '대상', '결정', '만료'], ['검사 항목', '결과', '건수']][tab];
  const render = [
    x => [opTime(x.observed), x.severity, x.finding + (x.times > 1 ? ` (${x.times}번)` : ''), x.evidence, x.advice, orderLink(x.orderId) || (x.twinRunId && '합성 #' + x.twinRunId)],
    x => [opTime(x.started), opName(x.code), RUN_STATE[x.status] || x.status, orderLink(x.orderId) || (x.twinRunId && '합성 #' + x.twinRunId)],
    x => [x.action, orderLink(x.orderId) || '합성 #' + x.twinRunId, approvalLabel(x.approval), opTime(x.expires)],
    x => [x.ruleCode, x.outcome, x.quantity]
  ][tab];
  const list = opState.records[tab];
  $('#records').replaceChildren(list.length ? el('table', {},
    el('thead', {}, el('tr', {}, ['실행', ...headings].map(t => el('th', {}, t)))),
    el('tbody', {}, list.map(x => row([runLink(x, x.code), ...render(x)])))) : '기록이 없습니다.');
}

// 에이전트 카드 하나: 그림·이름·상태·한 줄 소개·마지막 실행. 카드 전체가 개별 화면 링크
function agentCard(a, history) {
  const info = AGENT_INFO[a.code] || {};
  const mine = history.filter(x => x.code === a.code);
  const last = mine[0];
  return el('a', {className: 'ag-card' + (a.enabled ? '' : ' off'), href: 'agent.html?code=' + a.code},
    el('div', {className: 'ag-top'}, agentIcon(a.code), agentStatus(a, last)),
    el('b', {className: 'ag-name'}, a.name, a.experiment ? el('small', {className: 'ag-exp'}, '실험') : null),
    el('p', {className: 'ag-tag'}, info.tag || ''),
    el('div', {className: 'ag-foot'},
      el('span', {}, last ? '마지막 ' + opTime(last.started).slice(5, 16) + ' · ' + (RUN_STATE[last.status] || last.status) : '아직 실행 안 함'),
      el('span', {}, '실행 ' + mine.length + '회'),
      info.approval ? el('span', {className: 'ag-hitl'}, '사람 승인') : null));
}

// 에이전트·사건·실행 이력·평가 결과를 한꺼번에 다시 불러와 숫자 칸·카드·표를 다시 그림
async function refreshOps() {
  const [agents, incidents, history, evaluations] = await Promise.all(
    ['/agents', '/incidents', '/agent-runs', '/agent-evaluations'].map(path => api('GET', path)));
  opState.agents = agents;
  const approvals = history.filter(x => x.approval);
  opState.records = [incidents, history, approvals, evaluations];
  $('#counts').replaceChildren(...[['에이전트', agents.length], ['실행 가능', agents.filter(x => x.enabled).length],
    ['최근 사건', incidents.length], ['승인 대기', approvals.filter(x => x.approval === 'ASKED').length]]
    .map(([label, n]) => el('div', {}, label, el('strong', {}, n))));
  $('#agents').replaceChildren(...agents.map(a => agentCard(a, history)));
  opTable();
}
header('AI 에이전트').then(refreshOps).catch(e => say(e.message));
