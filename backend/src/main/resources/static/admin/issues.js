// 배송 문제 목록(5-18)
// 처리 중인 것만 볼지 조건으로 배송 문제를 쪽 단위로 불러와(GET /delivery-issues) 표를 그림
async function load(page = 1) {
  const r = await api('GET', `/delivery-issues?open=${$('#open').checked}&page=${page}`);
  $('#rows').replaceChildren(...r.rows.map(x => row([time(x.issue_found_at), el('a', {href: 'delivery.html?id=' + x.delivery_id}, `${x.carrier_name} ${x.tracking_number}`),
    el('a', {href: 'order.html?id=' + x.order_id}, x.order_number), x.delivery_status_name, x.issue_type_name, x.responsibility_name || '확인 전',
    [x.handling_method_name, x.box_arrived_at && '상자 돌아옴 ' + time(x.box_arrived_at)].filter(Boolean).join(' · '), x.issue_resolved_at ? time(x.issue_resolved_at) : el('td', {className: 'late'}, '처리 중')])));
  if (!r.rows.length) $('#rows').append(el('tr', {}, el('td', {colSpan: 8, className: 'center'}, '배송 문제가 없습니다')));
  pager($('#pages'), r, load);
}
// '처리 중만'을 바꾸면 다시 불러옴
$('#open').addEventListener('change', () => load(1).catch(e => say(e.message)));
// 처음 열 때: 위쪽 메뉴를 그리고 불러옴
(async () => {
  await header('배송', 'DELIVERY');
  await load();
})().catch(e => say(e.message));
