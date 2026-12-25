// 단품 재고(5-13): 개수, 바꾸기, 알림 기준, 모자란 주문상품, 재고대기, 이력
// id: 주소의 단품 번호, canEdit: 재고 수정 권한, sign: 늘면 +를 붙인 숫자, orderLink: 주문 상세 링크
const id = new URLSearchParams(location.search).get('id');
let canEdit = false;
const sign = n => n > 0 ? '+' + n : String(n);
const orderLink = r => el('a', {href: 'order.html?id=' + r.order_id}, r.order_number);

// 단품 재고를 불러와(GET /product-variants/{id}/stock) 개수·모자란 주문상품·재고대기·이력(쪽 단위)을 그림
async function load(p = 1) {
  const v = await api('GET', `/product-variants/${id}/stock?page=${p}`);
  $('#name').textContent = `${v.product_name} / ${v.color_name || v.color_code} ${v.size_name || v.size_code} (${v.product_variant_code})`;
  $('#info').replaceChildren(facts([['창고', v.stock_quantity], ['잡아 둔', v.reserved_quantity], ['묶인(검수 중 반품·불량)', v.held_quantity], ['팔 수 있는', v.available_quantity],
    ['아직 보내지 않은 주문', v.demand_quantity], ['모자람', v.short_quantity || ''], ['재고대기', v.backordered_quantity || ''], ['알림 기준', v.stock_alert_quantity ?? '없음'],
    ['이력 합계', `창고 ${v.stock_sum} · 묶인 ${v.held_sum}` + (v.mismatch ? ' (지금 개수와 다름, 확인 필요)' : '')], ['판매중지', v.is_variant_sale_stopped ? '예' : '']]));
  $('#alert').value = v.stock_alert_quantity ?? '';
  $('#short').replaceChildren(...v.shortItems.map(i => row([orderLink(i), time(i.ordered_at), i.order_item_status_name, i.remaining_quantity, i.short_quantity])));
  if (!v.shortItems.length) $('#short').append(el('tr', {}, el('td', {colSpan: 5, className: 'center'}, '모자란 주문상품이 없습니다')));
  $('#back').replaceChildren(...v.backorderedItems.map(i => row([orderLink(i), time(i.backordered_at), i.remaining_quantity])));
  if (!v.backorderedItems.length) $('#back').append(el('tr', {}, el('td', {colSpan: 3, className: 'center'}, '재고대기가 없습니다')));
  $('#release').hidden = !canEdit || !v.backorderedItems.length;
  $('#hist').replaceChildren(...v.history.rows.map(h => row([time(h.stock_changed_at), h.stock_change_reason_name || h.stock_change_reason_code, sign(h.stock_change_quantity),
    sign(h.held_change_quantity), h.order_id ? orderLink(h) : '', h.worker_login_id || (h.order_id ? '' : '시스템')])));
  if (!v.history.rows.length) $('#hist').append(el('tr', {}, el('td', {colSpan: 6, className: 'center'}, '이력이 없습니다')));
  pager($('#pages'), v.history, load);
}

// 바꾸기 종류가 '조정'이면 수량 이름표를 '센 개수'로
$('#type').addEventListener('change', () => { $('#qtyLabel').textContent = $('#type').value === 'ADJ' ? '센 개수' : '수량'; });
// 재고 바꾸기(POST .../stock-changes)
$('#change').addEventListener('submit', e => {
  e.preventDefault();
  act($('#change button'), async () => {
    const before = $('#type').value;
    await api('POST', `/product-variants/${id}/stock-changes`, {type: before, quantity: Number($('#qty').value)});
    $('#qty').value = '';
    await load();
    say('저장했습니다', true);
  });
});
// 알림 기준 저장(PUT .../stock-alert, 비우면 알리지 않음)
$('#alertForm').addEventListener('submit', e => {
  e.preventDefault();
  act($('#alertForm button'), async () => {
    const t = $('#alert').value.trim();
    await api('PUT', `/product-variants/${id}/stock-alert`, {quantity: t === '' ? null : Number(t)});
    await load();
    say('알림 기준을 저장했습니다', true);
  });
});
// 재고대기 주문을 남는 개수만큼 배송준비중으로 되돌림(POST .../release-backorders)
$('#release').onclick = () => act($('#release'), async () => {
  const r = await api('POST', `/product-variants/${id}/release-backorders`);
  await load();
  say(r.released ? `${r.released}줄을 배송준비중으로 되돌렸습니다` : '아직 되돌릴 만큼 남는 개수가 없습니다', true);
});
// 처음 열 때: 위쪽 메뉴, 권한 확인 뒤 불러옴
(async () => {
  const me = await header('재고', 'STOCK');
  canEdit = me.full || me.permissions.includes('STOCK:EDIT');
  $('#editBox').hidden = !canEdit;
  await load();
})().catch(e => say(e.message));
