// 주문서(5-15): 장바구니(CART) 또는 바로구매(DIRECT), 회원은 배송지 목록, 비회원은 이메일·비밀번호·약관, 금액 미리 보기, 주문 → 토스 결제창
const fromCart = param('from') === 'cart';
let requestKey = uuid();   // 한 번 누르는 동안 두 번 생기지 않게(주문요청키). 결제창을 닫아 취소하면 새 키
let items = [], me = null, rf, guest = null, terms = [], pointInput = null, last = null;

async function loadItems() {
  if (fromCart) {
    const c = await api('GET', '/cart');
    return c.lines.filter(l => !l.unavailableReason).map(l => ({productVariantId: l.productVariantId, quantity: l.quantity, name: l.productName, option: `${l.colorName || ''} / ${l.sizeName || ''}`, price: l.price}));
  }
  const v = Number(param('v')), q = Number(param('q') || 1), p = await api('GET', '/products/' + param('p'));
  const x = p.variants.find(y => y.productVariantId === v);
  return x ? [{productVariantId: v, quantity: q, name: p.productName, option: `${x.color.name || x.color.code} / ${x.size.name || x.size.code}`, price: p.price}] : [];
}

async function quote() {
  try {
    const r = last = await api('POST', '/orders/quote', {items: items.map(i => ({productVariantId: i.productVariantId, quantity: i.quantity})), postalCode: rf.inputs.postalCode.value.trim() || null,
      usedPointAmount: pointInput ? Math.max(0, Math.floor(Number(pointInput.value) || 0)) : 0});
    if (pointInput) $('#pointInfo').textContent = ` 보유 ${won(r.pointBalance)} · 상품 금액까지 쓸 수 있음(배송비 제외) · 구매확정 때 ${won(r.expectedPointAmount)} 적립 예정`;
    $('#amounts').replaceChildren(el('table', {}, [['상품 정상가 합계', won(r.normalTotalAmount)], ['상품 할인', '−' + won(r.productDiscountTotalAmount)], ...(me ? [['적립금 사용', '−' + won(r.usedPointAmount)]] : []), ['배송비', won(r.deliveryFeeAmount)],
      ['추가배송비(도서·산간)', won(r.extraDeliveryFeeAmount)]].map(([a, b]) => el('tr', {}, el('th', {}, a), el('td', {}, b)))), el('div', {className: 'total'}, el('span', {}, '결제할 금액'), el('span', {}, won(r.expectedPaymentAmount))));
    say('', true, $('#msg2'));
  } catch (e) { say(e.message, false, $('#msg2')); }
}

(async () => {
  ({me} = await header());
  items = await loadItems();
  if (!items.length) { say('주문할 상품이 없습니다'); $('#pay').disabled = true; return; }
  $('#items').replaceChildren(...items.map(i => el('tr', {}, el('td', {}, i.name), el('td', {}, i.option), el('td', {}, i.quantity), el('td', {}, i.price ? won(i.price.salePrice * i.quantity) : ''))));
  let start = {};
  if (me) {
    const addrs = await api('GET', '/members/me/addresses');
    const fill = a => { for (const [k, v] of Object.entries({name: a.recipientName, mobilePhone: a.recipientMobilePhone, phone: a.recipientPhone, postalCode: a.postalCode, baseAddress: a.baseAddress, detailAddress: a.detailAddress})) rf.inputs[k].value = v || ''; quote(); };
    start = addrs.find(a => a.isDefault) || addrs[0] || {name: me.name, mobilePhone: me.mobilePhone};
    $('#addrPick').replaceChildren(...addrs.map(a => el('button', {type: 'button', onclick: () => fill(a)}, (a.addressName || a.recipientName) + (a.isDefault ? ' (기본)' : ''))));
  } else {
    $('#guestBox').hidden = false;
    terms = await api('GET', '/terms/guest-order');
    guest = {email: el('input', {type: 'email', autocomplete: 'email'}), password: el('input', {type: 'password', autocomplete: 'new-password'}), password2: el('input', {type: 'password', autocomplete: 'new-password'}),
      checks: terms.map(t => el('input', {type: 'checkbox', value: t.termsId}))};
    $('#guest').replaceChildren(field('이메일', guest.email), field('조회 비밀번호', guest.password, '10~16자, 영문 대소문자·숫자·특수문자 중 2가지 이상'), field('비밀번호 확인', guest.password2),
      ...terms.map((t, k) => el('div', {}, el('label', {}, guest.checks[k], ` ${t.title} (필수)`), el('div', {className: 'terms'}, t.content))));
  }
  if (me) {   // 적립금(5-22 ◆): 회원만, 상품 금액까지
    pointInput = el('input', {type: 'number', min: 0, step: 1, value: 0, inputMode: 'numeric', 'aria-label': '쓸 적립금', onchange: quote});
    // 줄 맞춤(사용자 "적립금 모두쓰기 버튼 align이 이상해" ◆): 제목 / [입력 원][모두 쓰기] 한 줄 같은 높이 / 안내
    pointInput.id = 'pointInput';
    $('#amounts').before(el('div', {className: 'point-use'}, el('label', {htmlFor: 'pointInput'}, '적립금 사용'),
      el('div', {className: 'row'}, el('span', {className: 'amt'}, pointInput, el('span', {}, '원')),
        el('button', {type: 'button', onclick: () => { if (last) { pointInput.value = Math.min(last.pointBalance || 0, last.productAmount); quote(); } }}, '모두 쓰기')),
      el('p', {id: 'pointInfo', className: 'note'})));
  }
  rf = recipientForm(start);
  $('#recipient').replaceChildren(rf.box);
  rf.inputs.postalCode.addEventListener('change', quote);
  $('#methods').replaceChildren(...Object.entries(PAY_METHODS).map(([c, n], k) => el('label', {}, el('input', {type: 'radio', name: 'method', value: c, checked: k === 0}), ' ' + n)));
  await quote();
  $('#pay').onclick = () => act($('#pay'), async () => {
    const method = document.querySelector('input[name=method]:checked').value;
    const body = {orderRequestKey: requestKey, orderChannel: matchMedia('(max-width: 760px)').matches ? 'MOBILE' : 'PC', orderSource: fromCart ? 'CART' : 'DIRECT', paymentMethod: method,
      items: items.map(i => ({productVariantId: i.productVariantId, quantity: i.quantity})), recipient: rf.get(),
      usedPointAmount: pointInput ? Math.max(0, Math.floor(Number(pointInput.value) || 0)) : 0};
    if (!me) {
      if (guest.password.value !== guest.password2.value) throw new Error('비밀번호 확인이 맞지 않습니다');
      body.guest = {email: guest.email.value.trim(), password: guest.password.value, agreedTermsIds: guest.checks.filter(c => c.checked).map(c => Number(c.value))};
    }
    const placed = await api('POST', '/orders', body);
    if (placed.expectedPaymentAmount === 0) { location.href = 'pay-result.html?order=' + placed.orderId + '&free=1'; return; }
    try {
      const started = await api('POST', `/orders/${placed.orderId}/payments`, {paymentMethod: method});
      await openToss(started, method);
    } catch (e) {
      // 결제창을 닫음·결제 실패: 주문을 바로 취소하고 다음엔 새 주문(알릴 것 67)
      await abandonOrder(placed.orderId);
      requestKey = uuid();
      throw new Error((e.message || '결제를 마치지 못했습니다') + ' 주문은 취소했습니다. 고칠 것을 고친 뒤 다시 결제하기를 누르면 새로 주문합니다.');
    }
  });
})().catch(e => say(e.message));
