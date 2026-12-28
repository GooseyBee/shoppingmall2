// 주문서(5-15): 장바구니(CART) 또는 바로구매(DIRECT), 회원은 배송지 목록, 비회원은 이메일·비밀번호·약관, 금액 미리 보기, 주문 → 토스 결제창
// fromCart: 장바구니에서 왔나(아니면 바로구매)
const fromCart = param('from') === 'cart';
let requestKey = uuid();   // 한 번 누르는 동안 두 번 생기지 않게(주문요청키). 결제창을 닫아 취소하면 새 키
// items: 주문할 상품, me: 로그인한 회원, rf: 받는 분 칸, guest: 비회원 칸, terms: 비회원 약관, pointInput: 적립금 칸, last: 마지막 금액 미리 보기
let items = [], me = null, rf, guest = null, terms = [], pointInput = null, last = null;

// 주문할 상품을 읽음: 장바구니면 GET /cart(살 수 없는 줄은 뺌), 바로구매면 주소의 상품·단품·수량으로 GET /products/{id}
async function loadItems() {
  if (fromCart) {
    const c = await api('GET', '/cart');
    return c.lines.filter(l => !l.unavailableReason).map(l => ({productVariantId: l.productVariantId, quantity: l.quantity, name: l.productName, option: `${l.colorName || ''} / ${l.sizeName || ''}`, price: l.price, image: l.imageUrl, productId: l.productId}));
  }
  if (!param('p')) return [];   // 장바구니도 바로구매도 아니면 주문할 상품 없음 ◆
  const v = Number(param('v')), q = Number(param('q') || 1), p = await api('GET', '/products/' + param('p'));
  const x = p.variants.find(y => y.productVariantId === v);
  return x ? [{productVariantId: v, quantity: q, name: p.productName, option: `${x.color.name || x.color.code} / ${x.size.name || x.size.code}`, price: p.price, image: (p.images || [])[0]?.imageUrl, productId: p.productId}] : [];
}

// 금액 미리 보기: 상품·우편번호·적립금으로 POST /orders/quote를 불러 배송비·할인·최종 결제 금액·적립 예정을 보여 줌
async function quote() {
  try {
    const r = last = await api('POST', '/orders/quote', {items: items.map(i => ({productVariantId: i.productVariantId, quantity: i.quantity})), postalCode: rf.inputs.postalCode.value.trim() || null,
      usedPointAmount: pointInput ? Math.max(0, Math.floor(Number(pointInput.value) || 0)) : 0});
    if (pointInput) $('#pointBal').textContent = `보유 ${won(r.pointBalance)}`;
    if (pointInput) $('#pointHint').textContent = `이번 주문은 ${won(r.maxUsePointAmount ?? r.productAmount)}까지 쓸 수 있습니다(배송비 제외)` + (r.minUsePointAmount > 0 ? `. ${won(r.minUsePointAmount)} 이상부터 씁니다.` : '.');
    const fee = r.deliveryFeeAmount + r.extraDeliveryFeeAmount, off = r.productDiscountTotalAmount + (r.usedPointAmount || 0);
    $('#feeLine').textContent = fee ? won(fee) : '0원 (무료)';
    $('#discLine').textContent = won(r.productDiscountTotalAmount);
    $('#appliedLine').textContent = '−' + won(off);
    const line = (a, b, cls) => el('div', {className: 'line' + (cls ? ' ' + cls : '')}, el('span', {}, a), el('b', {}, b));
    $('#amounts').replaceChildren(line('주문상품', won(r.normalTotalAmount)), line('배송비', '+' + won(r.deliveryFeeAmount)),
      ...(r.extraDeliveryFeeAmount ? [line('추가배송비(도서·산간)', '+' + won(r.extraDeliveryFeeAmount))] : []), line('할인/부가결제', '−' + won(off), 'minus'),
      el('div', {className: 'sub'}, line('상품 할인', '−' + won(r.productDiscountTotalAmount)), ...(me ? [line('적립금 사용', '−' + won(r.usedPointAmount || 0))] : [])),
      el('div', {className: 'total'}, el('span', {}, '최종 결제 금액'), el('span', {}, won(r.expectedPaymentAmount))));
    $('#pay').textContent = `${won(r.expectedPaymentAmount)} 결제하기`;
    if (me) { $('#benefit').hidden = false; $('#benefitAmt').textContent = won(r.expectedPointAmount); }
    say('', true, $('#msg2'));
  } catch (e) { say(e.message, false, $('#msg2')); }
}

// 처음 열 때: 상품 목록, 회원이면 배송지 탭·적립금 칸, 비회원이면 이메일·비밀번호·약관 칸을 그리고 '결제하기'를 붙임(주문 → 토스 결제창)
(async () => {
  ({me} = await header());
  items = await loadItems();
  if (!items.length) { say('주문할 상품이 없습니다'); $('#pay').disabled = true; return; }
  $('#items').replaceChildren(...items.map(i => el('li', {}, el('a', {className: 'thumb', href: 'product.html?id=' + i.productId}, i.image ? el('img', {src: i.image, alt: '', onerror: e => e.target.remove()}) : ''),
    el('div', {}, el('p', {className: 'nm'}, i.name), el('p', {className: 'note'}, `[옵션: ${i.option}]`), el('p', {className: 'note'}, `수량: ${i.quantity}개`), el('p', {className: 'pr'}, i.price ? won(i.price.salePrice * i.quantity) : '')))));
  let start = {};
  if (me) {
    const addrs = await api('GET', '/members/me/addresses');
    const fill = a => { for (const [k, v] of Object.entries({name: a.recipientName, mobilePhone: a.recipientMobilePhone, phone: a.recipientPhone, postalCode: a.postalCode, baseAddress: a.baseAddress, detailAddress: a.detailAddress})) rf.inputs[k].value = v || ''; quote(); };
    start = addrs.find(a => a.isDefault) || addrs[0] || {name: me.name, mobilePhone: me.mobilePhone};
    // 탭: 저장한 배송지마다 하나 + 직접 입력(칸을 비움) ◆
    const tabs = [...addrs.map(a => [(a.addressName || a.recipientName) + (a.isDefault ? ' (기본)' : ''), () => fill(a)]),
      ['직접 입력', () => { for (const k of ['name', 'mobilePhone', 'phone', 'postalCode', 'baseAddress', 'detailAddress', 'deliveryMessage']) rf.inputs[k].value = ''; quote(); }]];
    const btns = tabs.map(([t, go], k) => el('button', {type: 'button', className: k === 0 ? 'on' : '', onclick: () => { btns.forEach(b => b.classList.remove('on')); btns[k].classList.add('on'); go(); }}, t));
    $('#addrPick').replaceChildren(...btns);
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
    // 적립금 줄: [적립금 | 입력 | 모두 쓰기] 한 줄, 아래 오른쪽 보유 금액, 회색 안내 ◆
    pointInput.id = 'pointInput';
    $('#pointBox').replaceChildren(el('div', {className: 'point-use'},
      el('div', {className: 'row'}, el('label', {htmlFor: 'pointInput'}, '적립금'), el('span', {className: 'amt'}, pointInput, el('span', {}, '원')),
        el('button', {type: 'button', onclick: () => { if (last) { pointInput.value = Math.min(last.pointBalance || 0, last.maxUsePointAmount ?? last.productAmount); quote(); } }}, '모두 쓰기')),
      el('p', {id: 'pointBal', className: 'bal'}), el('p', {id: 'pointHint', className: 'hint'}, '상품 금액까지 쓸 수 있습니다(배송비 제외).')));
  }
  rf = recipientForm(start);
  $('#recipient').replaceChildren(rf.box);
  rf.inputs.postalCode.addEventListener('change', quote);
  $('#methods').replaceChildren(el('p', {className: 'note'}, '결제수단 선택'), ...Object.entries(PAY_METHODS).map(([c, n], k) => el('label', {}, el('input', {type: 'radio', name: 'method', value: c, checked: k === 0}), el('span', {}, n))));
  // 시연용 주소(사용자 지시 2026-12-28): order.html?p=상품&v=단품&demo=1 → 비회원 칸을 시험 값으로 채워 '결제하기'만 누르면 됨.
  // 로컬·임시 터널 주소에서만 켬(운영 주소에서는 꺼짐 — 운영 정책은 설계 필요). 조회 비밀번호는 열 때마다 새로 만들어 화면에 보여 줌
  const demoHost = ['localhost', '127.0.0.1'].includes(location.hostname) || location.hostname.endsWith('.trycloudflare.com');
  if (param('demo') === '1' && demoHost && !me) {
    const demoPw = 'demo' + String(Math.floor(100000 + Math.random() * 900000)) + '!';
    Object.entries({name: '김오래', mobilePhone: '01012345678', postalCode: '04524', baseAddress: '서울특별시 중구 세종대로 110', detailAddress: '1층', deliveryMessage: '문 앞에 놓아 주세요'})
      .forEach(([k, v]) => { rf.inputs[k].value = v; });
    guest.email.value = 'guest@example.com'; guest.password.value = guest.password2.value = demoPw; guest.checks.forEach(c => { c.checked = true; });
    const va = document.querySelector('input[name=method][value=VIRTUAL_ACCOUNT]'); if (va) va.checked = true;
    $('#guest').prepend(el('p', {className: 'note'}, `시연 값으로 채웠습니다. 주문 조회 비밀번호: ${demoPw}`));
  }
  await quote();
  // 결제 오류는 결제하기 단추 바로 밑 칸에 보여 줌(사용자 지시 2026-12-28)
  const payFail = e => { say(e.message, false, $('#payMsg')); $('#payMsg').scrollIntoView({block: 'nearest'}); };
  $('#pay').onclick = () => act($('#pay'), () => (async () => {
    say('', true, $('#payMsg'));
    const method = document.querySelector('input[name=method]:checked').value;
    const body = {orderRequestKey: requestKey, orderChannel: matchMedia('(max-width: 760px)').matches ? 'MOBILE' : 'PC', orderSource: fromCart ? 'CART' : 'DIRECT', paymentMethod: method,
      items: items.map(i => ({productVariantId: i.productVariantId, quantity: i.quantity})), recipient: rf.get(),
      usedPointAmount: pointInput ? Math.max(0, Math.floor(Number(pointInput.value) || 0)) : 0};
    if (!me) {
      if (guest.password.value !== guest.password2.value) throw new Error('비밀번호 확인이 맞지 않습니다');
      body.guest = {email: guest.email.value.trim(), password: guest.password.value, agreedTermsIds: guest.checks.filter(c => c.checked).map(c => Number(c.value))};
    }
    const placed = await api('POST', '/orders', body);
    try { sessionStorage.setItem('orderNo:' + placed.orderId, placed.orderNumber); } catch (e) { /* 저장 못 해도 주문은 그대로 */ }   // 결제 결과 화면에 주문번호를 보여 줌(비회원 조회용)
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
  })().catch(payFail));
})().catch(e => say(e.message));
