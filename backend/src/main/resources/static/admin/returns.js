// 반품·교환 목록(5-20)
// 반품 관련 코드 이름(처음 불러올 때 받아 둠)
let codes = null;
// 상태 조건으로 반품·교환 신청을 쪽 단위로 불러와(GET /returns) 표를 그림. 도착·검수완료는 눈에 띄게
async function load(page = 1) {
  const r = await api('GET', `/returns?status=${encodeURIComponent($('#status').value)}&page=${page}`);
  if (!codes) { codes = r.codes; $('#status').replaceChildren(...options({...codes.status, EXCHANGE_WAITING: '교환품 재고 기다림'}, '모두')); }
  $('#rows').replaceChildren(...r.rows.map(x => row([el('a', {href: 'return.html?id=' + x.return_request_id}, time(x.return_requested_at)),
    el('a', {href: 'order.html?id=' + x.order_id}, x.order_number), codes.type[x.return_request_type_code], codes.reason[x.return_reason_code],
    codes.responsibility[x.responsibility_code], x.item_summary || '', el('td', {className: ['ARRIVED', 'INSPECTED'].includes(x.return_request_status_code) ? 'late' : ''}, codes.status[x.return_request_status_code] + (x.exchange_waiting ? ' · 교환품 재고 기다림' : '')),
    time(x.return_arrived_at)])));
  if (!r.rows.length) $('#rows').append(el('tr', {}, el('td', {colSpan: 8, className: 'center'}, '반품·교환 신청이 없습니다')));
  pager($('#pages'), r, load);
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
