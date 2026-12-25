// 관리자 송장 목록 화면: 조건으로 찾기, 여러 장 골라 택배사에 넘김·배송완료로 한꺼번에 바꾸기, 내려받기
// canEdit: 배송 수정 권한, now: 지금 쪽 번호, picks: 표에서 고른 체크 칸들
let canEdit, now = 1;
const picks = () => [...document.querySelectorAll('#rows input:checked')];

// 조건(상태·기간·송장번호·주문번호)으로 송장을 쪽 단위로 불러와(GET /deliveries) 표를 그림. 처음 보내는 송장만 고를 수 있음
async function load(page = now) {
  now = page;
  const r = await api('GET', '/deliveries?' + new URLSearchParams({status: $('#status').value, from: $('#from').value, to: $('#to').value,
    trackingNumber: $('#tracking').value, orderNumber: $('#number').value, page}));
  if ($('#status').options.length === 1) $('#status').append(...options(r.statuses));
  $('#rows').replaceChildren(...r.rows.map(d => {
    const can = canEdit && d.reasonCode === 'FIRST' && ['PRINTED', 'IN_TRANSIT'].includes(d.statusCode);
    const box = el('input', {type: 'checkbox', disabled: !can, value: d.deliveryId, onchange: count, 'aria-label': d.trackingNumber + ' 고르기'});
    box.dataset.status = d.statusCode;
    return row([el('td', {className: 'center'}, box), el('td', {}, el('a', {href: 'delivery.html?id=' + d.deliveryId}, d.trackingNumber)), d.carrierName, d.orderNumber, d.recipientName,
      r.reasons[d.reasonCode], el('td', {className: d.statusCode === 'DELIVERED' && d.lostIssue ? 'late' : ''}, r.statuses[d.statusCode] + (d.statusCode === 'DELIVERED' && d.lostIssue ? ' · 분실로 적음' : '')), time(d.printedAt), time(d.handedOverAt), time(d.completedAt)]);
  }));
  $('#all').checked = false;
  count();
  pager($('#pages'), r, p => load(p).catch(e => say(e.message)));
}

/** 고른 송장이 모두 그 일을 할 수 있는 상태일 때만 단추를 켠다 */
function count() {
  const p = picks(), all = s => p.length > 0 && p.length <= 50 && p.every(b => b.dataset.status === s);
  $('#picked').textContent = `고른 송장 ${p.length}장`;
  $('#handOver').disabled = !all('PRINTED');
  $('#complete').disabled = !all('IN_TRANSIT');
}
// 전체 고르기 칸
$('#all').onchange = () => { document.querySelectorAll('#rows input:not(:disabled)').forEach(b => b.checked = $('#all').checked); count(); };
// 고른 송장을 택배사에 넘김(handOver) / 아래는 배송완료로 바꾸기(complete)
$('#handOver').onclick = () => act($('#handOver'), async () => {
  const ids = picks().map(b => Number(b.value));
  if (await handOver(ids)) { await load(); say(`${ids.length}장을 택배사에 넘겼습니다`, true); }
}).then(count);
$('#complete').onclick = () => act($('#complete'), async () => {
  const ids = picks().map(b => Number(b.value));
  if (await complete(ids)) { await load(); say(`${ids.length}장을 배송완료로 바꿨습니다`, true); }
}).then(count);
// 찾기: 첫 쪽부터 다시 불러옴
$('#find').addEventListener('submit', e => { e.preventDefault(); act($('#find button'), async () => { await load(1); say(''); }); });
// 처음 열 때: 위쪽 메뉴, 내려받기 단추, 권한 확인 뒤 불러옴
(async () => {
  const me = await header('송장', 'DELIVERY');
  downloadButton(me, 'DELIVERY', '/deliveries');   // 다른 목록처럼 쪽 단추 아래
  canEdit = me.full || me.permissions.includes('DELIVERY:EDIT');
  $('#bulk').hidden = !canEdit;
  await load();
})().catch(e => say(e.message));
