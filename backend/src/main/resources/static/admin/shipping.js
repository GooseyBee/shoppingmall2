// 관리자 출고 대상 화면: 보낼 주문 목록(출고 기한), 주문을 열어 보낼 수량·택배사·송장번호로 송장 뽑기
// canEdit: 배송 수정 권한, carriers: 택배사 목록
let canEdit, carriers = [];

// 출고 대상 주문을 쪽 단위로 불러와(GET /shippable-orders) 표를 그림. 기한 지난 줄은 표시
async function load(page = 1) {
  const r = await api('GET', '/shippable-orders?' + new URLSearchParams({orderNumber: $('#number').value.trim(), page}));
  $('#count').textContent = `${r.total}건` + (r.heldCount ? ` · 결제보류로 빠진 주문 ${r.heldCount}건` : '');
  $('#warn').hidden = !r.yearWithoutHolidays;
  $('#warn').textContent = r.yearWithoutHolidays ? `휴일 표에 ${r.yearWithoutHolidays}년 휴일이 없어 출고 기한이 틀릴 수 있습니다.` : '';
  $('#rows').replaceChildren(...r.rows.map(o => {
    const b = el('button', {className: 'small', onclick: () => act(b, () => open(o.orderId))}, canEdit ? '송장 뽑기' : '보기');
    return row([el('td', {className: o.late ? 'late' : ''}, o.dueDate + (o.late ? ' 지남' : '')), o.orderNumber, time(o.paidAt),
      o.productName + (o.itemCount > 1 ? ` 외 ${o.itemCount - 1}` : ''), `${o.remaining}개` + (o.partlySent ? ' (일부 보냄)' : ''), el('td', {}, b)]);
  }));
  pager($('#pager'), r, p => load(p).catch(e => say(e.message)));
}

// 주문 하나를 열어(GET /shippable-orders/{번호}) 받는 곳·상품·보낼 수량 칸을 보여 주고, 저장하면 POST /deliveries로 송장을 만듦
async function open(orderId) {
  const o = await api('GET', '/shippable-orders/' + orderId), box = $('#print'), close = () => { box.hidden = true; box.replaceChildren(); };
  const counts = o.items.map(i => el('input', {type: 'number', min: 0, max: i.remaining, value: i.remaining, required: true, style: 'width:80px', 'aria-label': i.productName + ' 보낼 수량'}));
  const carrier = el('select', {id: 'carrier', required: true}, carriers.filter(c => c.used).map(c => el('option', {value: c.carrierId}, c.name)));
  const tracking = el('input', {id: 'tracking', inputMode: 'numeric', autocomplete: 'off', required: true, maxLength: 200});
  const done = el('button', {className: 'main'}, '송장 뽑기'), warn = el('div', {className: 'msg', role: 'alert'});
  const form = el('form', {}, el('h2', {}, `주문 ${o.orderNumber}`), o.held && el('p', {className: 'late'}, '결제보류 중이라 보낼 수 없습니다.'), facts(address(o)),
    el('table', {style: 'margin-top:12px'}, el('thead', {}, el('tr', {}, ['상품', '옵션', '단품 품번', '주문', '남음', '보낼 수량'].map(t => el('th', {}, t)))),
      el('tbody', {}, o.items.map((i, n) => row([i.productName, `${i.colorName} / ${i.sizeName}`, i.variantCode, i.quantity, i.remaining, canEdit ? el('td', {}, counts[n]) : i.remaining])))),
    canEdit && !o.held && [el('div', {className: 'row'}, el('label', {htmlFor: 'carrier'}, '택배사'), carrier), el('div', {className: 'row'}, el('label', {htmlFor: 'tracking'}, '송장번호'), tracking,
      el('span', {className: 'note'}, '숫자만. 하이픈은 지우고 저장합니다.'))], warn, el('div', {className: 'row'}, canEdit && !o.held && done, el('button', {type: 'button', onclick: close}, '닫기')));
  form.addEventListener('submit', e => {
    e.preventDefault();
    act(done, async () => {
      const items = o.items.map((i, n) => ({orderItemId: i.orderItemId, quantity: Number(counts[n].value)})).filter(i => i.quantity > 0);
      await api('POST', '/deliveries', {orderId, carrierId: Number(carrier.value), trackingNumber: tracking.value, items});
      close();
      say(`주문 ${o.orderNumber}의 송장을 뽑았습니다. 택배사에 넘긴 뒤 '송장' 화면에서 처리하세요.`, true);
      await load();
    }, warn);
  });
  box.replaceChildren(form);
  box.hidden = false;
  say('');
  box.scrollIntoView({block: 'start'});
  if (canEdit && !o.held) tracking.focus();
}

// 주문번호로 찾기
$('#find').addEventListener('submit', e => { e.preventDefault(); act($('#find button'), () => load()); });
// 처음 열 때: 위쪽 메뉴, 권한 확인, 택배사 목록을 불러온 뒤 목록을 그림
(async () => {
  const me = await header('출고 대상', 'DELIVERY');
  canEdit = me.full || me.permissions.includes('DELIVERY:EDIT');
  if (canEdit) carriers = await api('GET', '/carriers');
  await load();
})().catch(e => say(e.message));
