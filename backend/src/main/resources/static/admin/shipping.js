let canEdit, carriers = [];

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

$('#find').addEventListener('submit', e => { e.preventDefault(); act($('#find button'), () => load()); });
(async () => {
  const me = await header('출고 대상', 'DELIVERY');
  canEdit = me.full || me.permissions.includes('DELIVERY:EDIT');
  if (canEdit) carriers = await api('GET', '/carriers');
  await load();
})().catch(e => say(e.message));
