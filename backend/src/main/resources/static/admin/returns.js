// 반품·교환 목록(5-20)
// 반품 관련 코드 이름(처음 불러올 때 받아 둠)
let codes = null;
// 상태 조건으로 반품·교환 신청을 쪽 단위로 불러와(GET /returns) 표를 그림. 도착·검수완료는 눈에 띄게
async function load(page = 1) {
  const r = await api('GET', `/returns?status=${encodeURIComponent($('#status').value)}&page=${page}`);
  if (!codes) { codes = r.codes; $('#status').replaceChildren(...options({...codes.status, EXCHANGE_WAITING: '교환품 재고 기다림'}, '모두')); stageTabs(); }
  setStage($('#status').value);
  $('#rows').replaceChildren(...r.rows.map(x => row([el('a', {href: 'return.html?id=' + x.return_request_id}, time(x.return_requested_at)),
    el('a', {href: 'order.html?id=' + x.order_id}, x.order_number), codes.type[x.return_request_type_code], codes.reason[x.return_reason_code],
    codes.responsibility[x.responsibility_code], x.item_summary || '', el('td', {className: ['ARRIVED', 'INSPECTED'].includes(x.return_request_status_code) ? 'late' : ''}, codes.status[x.return_request_status_code] + (x.exchange_waiting ? ' · 교환품 재고 기다림' : '')),
    time(x.return_arrived_at)])));
  if (!r.rows.length) $('#rows').append(el('tr', {}, el('td', {colSpan: 8, className: 'center'}, '반품·교환 신청이 없습니다')));
  pager($('#pages'), r, load);
}
// 상태 탭(2026-12-27, 카페24 '취소·교환·반품·환불' 메뉴의 신청·처리 상태별 화면 참고 ◆). 처리할 것(신청~검수완료)과 끝난 것(완료·철회·거절)을 칸막이로 나눔
const DONE = ['COMPLETED', 'REVOKED', 'REJECTED'], TODO = ['REQUESTED', 'ARRIVED', 'INSPECTED'];
let setStage = () => {};
function stageTabs() {
  const list = [['', '전체', 0], ...Object.entries(codes.status).map(([v, name]) => [v, name, DONE.includes(v) ? 2 : 1, TODO.includes(v)]), ['EXCHANGE_WAITING', '교환품 재고 기다림', 3, true]];
  setStage = tabs($('#stage'), list, $('#status').value,
    v => { $('#status').value = v; load(1).catch(e => say(e.message)); },
    v => api('GET', '/returns?status=' + encodeURIComponent(v)).then(r => r.total));
}
// 상태를 바꾸면 다시 불러옴
$('#status').addEventListener('change', () => load(1).catch(e => say(e.message)));
// 처음 열 때: 위쪽 메뉴, 내려받기 단추, 주소에 ?status=가 있으면 그 상태로 다시 불러옴
(async () => {
  const me = await header('반품', 'RETURN');
  downloadButton(me, 'RETURN', '/returns');
  const s = new URLSearchParams(location.search).get('status');
  await load();
  if (s) { $('#status').value = s; await load(); }
})().catch(e => say(e.message));
