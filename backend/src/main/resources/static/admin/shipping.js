// 관리자 출고 대상 화면: 보낼 주문 목록(출고 기한), 주문을 열어 보낼 수량·택배사·송장번호로 송장 뽑기
// canEdit: 배송 수정 권한, carriers: 택배사 목록
let canEdit, carriers = [];

// 출고 대상 주문을 쪽 단위로 불러와(GET /shippable-orders) 표를 그림. 기한 지난 줄은 표시.
// 수정 권한이 있으면 줄마다 [고르기 · 택배사 · 송장번호] 칸을 붙임(카페24 '배송 준비 중 관리'의 줄마다 운송장 입력 → 골라서 한 번에 처리 흐름 참고, 2026-12-27 ◆)
let picks = [];
async function load(page = 1) {
  const r = await api('GET', '/shippable-orders?' + new URLSearchParams({orderNumber: $('#number').value.trim(), late: $('#late').checked, page}));
  $('#count').textContent = `${r.total}건` + ($('#late').checked ? ' (기한 지난 것만)' : '') + (r.heldCount ? ` · 결제보류로 빠진 주문 ${r.heldCount}건` : '');
  $('#warn').hidden = !r.yearWithoutHolidays;
  $('#warn').textContent = r.yearWithoutHolidays ? `휴일 표에 ${r.yearWithoutHolidays}년 휴일이 없어 출고 기한이 틀릴 수 있습니다.` : '';
  picks = [];
  $('#rows').replaceChildren(...r.rows.map(o => {
    // 9칸 → 7칸(2026-12-27 ◆): 결제일시는 주문번호에 마우스를 올리면, 상품과 남은 수량은 한 칸. 줄마다 단추 대신 '⋯' 안에 '일부만 송장 뽑기'
    const cells = [el('td', {className: o.late ? 'late' : ''}, o.dueDate + (o.late ? ' 지남' : '')), el('td', {title: '결제 ' + time(o.paidAt)}, o.orderNumber),
      el('td', {}, o.productName + (o.itemCount > 1 ? ` 외 ${o.itemCount - 1}` : ''), el('span', {className: 'note'}, ` · ${o.remaining}개` + (o.partlySent ? ' (일부 보냄)' : '')))];
    if (!canEdit) { const v = el('button', {className: 'small', onclick: () => act(v, () => open(o.orderId))}, '보기'); return row([...cells, el('td', {}, v)]); }
    const b = el('button', {type: 'button', onclick: () => { more.open = false; act(b, () => open(o.orderId)); }}, '일부만 송장 뽑기');
    const more = el('details', {className: 'rowmore'}, el('summary', {'aria-label': `주문 ${o.orderNumber} 더보기`, title: '더보기'}, '⋯'), el('div', {className: 'pop'}, b));
    const pick = el('input', {type: 'checkbox', 'aria-label': `주문 ${o.orderNumber} 고르기`});
    const carrier = el('select', {className: 'car', 'aria-label': `주문 ${o.orderNumber} 택배사`}, carriers.filter(c => c.used).map(c => el('option', {value: c.carrierId}, c.name)));
    const tracking = el('input', {className: 'trk', inputMode: 'numeric', autocomplete: 'off', maxLength: 200, placeholder: '송장번호', 'aria-label': `주문 ${o.orderNumber} 송장번호`});
    const tr = row([el('td', {}, pick), ...cells, el('td', {}, carrier), el('td', {}, tracking), el('td', {}, more)]);
    tracking.addEventListener('input', () => { if (tracking.value.trim() && !pick.checked) { pick.checked = true; mark(); } });
    pick.addEventListener('change', mark);
    function mark() { tr.classList.toggle('picked', pick.checked); bulkInfo(); }
    picks.push({o, pick, carrier, tracking, tr});
    return tr;
  }));
  if (!r.rows.length) $('#rows').append(el('tr', {}, el('td', {colSpan: canEdit ? 7 : 4, className: 'center'}, $('#late').checked ? '기한 지난 주문이 없습니다' : '보낼 주문이 없습니다')));
  bulkInfo();
  pager($('#pager'), r, p => load(p).catch(e => say(e.message)));
}

// 고른 줄 수를 보여 주고 저장 단추를 켜고 끔
function bulkInfo() {
  if (!canEdit) return;
  const n = picks.filter(p => p.pick.checked).length;
  $('#bulkCount').textContent = n ? `${n}건 고름` : '줄마다 송장번호를 넣으면 저절로 골라집니다';
  $('#bulkSave').disabled = !n;
}

// 고른 주문마다 남은 수량 모두로 송장을 만듦(POST /deliveries를 한 건씩). 결과를 성공·실패로 모아 보여 줌
async function saveBulk() {
  const chosen = picks.filter(p => p.pick.checked);
  const empty = chosen.filter(p => !p.tracking.value.trim());
  if (empty.length) { empty[0].tracking.focus(); throw new Error(`송장번호가 빈 주문이 ${empty.length}건 있습니다: ${empty.map(p => p.o.orderNumber).join(', ')}`); }
  let ok = 0;
  const fail = [];
  for (const p of chosen) {
    try {
      const d = await api('GET', '/shippable-orders/' + p.o.orderId);
      if (d.held) throw new Error('결제보류 중');
      const items = d.items.filter(i => i.remaining > 0).map(i => ({orderItemId: i.orderItemId, quantity: i.remaining}));
      await api('POST', '/deliveries', {orderId: p.o.orderId, carrierId: Number(p.carrier.value), trackingNumber: p.tracking.value, items});
      ok++;
    } catch (e) { fail.push(`${p.o.orderNumber}: ${e.message}`); }
  }
  await load();
  say(`송장 ${ok}건을 만들었습니다.` + (fail.length ? ` 실패 ${fail.length}건 — ${fail.join(' / ')}` : ' 택배사에 넘긴 뒤 \u2018송장\u2019 화면에서 처리하세요.'), !fail.length);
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
$('#late').addEventListener('change', () => load().catch(e => say(e.message)));
// 처음 열 때: 위쪽 메뉴, 권한 확인, 택배사 목록을 불러온 뒤 목록을 그림
(async () => {
  const me = await header('출고 대상', 'DELIVERY');
  canEdit = me.full || me.permissions.includes('DELIVERY:EDIT');
  if (canEdit) {
    carriers = await api('GET', '/carriers');
    $('#head').prepend(el('th', {}, el('input', {type: 'checkbox', 'aria-label': '이 쪽 모두 고르기', onchange: e => { picks.forEach(p => { p.pick.checked = e.target.checked; p.tr.classList.toggle('picked', e.target.checked); }); bulkInfo(); }})));
    $('#head').lastElementChild.before(el('th', {}, '택배사'), el('th', {}, '송장번호'));
    $('#head').lastElementChild.replaceChildren(el('span', {className: 'sr'}, '더보기'));
    const save = el('button', {id: 'bulkSave', className: 'main', type: 'button', disabled: true, onclick: () => act(save, saveBulk)}, '고른 주문 송장 저장');
    $('#bulk').replaceChildren(save, el('span', {id: 'bulkCount', className: 'note'}));
    $('#bulk').hidden = false;
  }
  if (new URLSearchParams(location.search).get('late') === 'true') $('#late').checked = true;
  await load();
})().catch(e => say(e.message));
