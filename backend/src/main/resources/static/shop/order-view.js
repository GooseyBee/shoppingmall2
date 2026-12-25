// 손님 주문 상세(5-16, 회원·비회원 함께): 상품·상태, 결제·가상계좌, 다시 결제, 취소(전체·일부, 가상계좌는 환불 계좌), 배송지 변경(추가배송비 결제),
// 재고 부족(기다리기·품절 취소, 조건 241), 환불 계좌 넣기(늦은 입금), 구매확정, 송장
// 이 결제 상태면 결제 대신 '입금 확인' 단추를 보임
const ACTIVE_PAY = ['WAITING_DEPOSIT'];

// 주문 한 건(o)을 box에 그림: 상품·결제·취소·반품교환·환불·배송·배송지 칸. 환불·재고 부족·반품·후기 정보를 함께 불러오고, 처리 뒤에는 reload로 다시 그림
async function renderOrder(o, box, reload) {
  const [refunds, shortages, returns, retOpt, reviews] = await Promise.all([api('GET', `/orders/${o.orderId}/refunds`).catch(() => []), api('GET', `/orders/${o.orderId}/shortages`).catch(() => []),
    api('GET', `/orders/${o.orderId}/returns`).catch(() => []), api('GET', `/orders/${o.orderId}/return-options`).catch(() => null),
    o.guestOrder ? null : api('GET', `/orders/${o.orderId}/reviews`).catch(() => null)]);
  const resendFee = await api('GET', `/orders/${o.orderId}/resend-fee`).catch(() => null);   // 되돌아온 물건 왕복 배송비(조건 182)   // 후기(5-23 ◆): 회원만. 비회원은 묻지 않음
  const live = o.items.filter(i => i.statusCode !== 'CANCELED');
  const beforePayment = live.length > 0 && live.every(i => i.statusCode === 'PENDING');
  const p = o.payment, va = p && p.paymentMethodCode === 'VIRTUAL_ACCOUNT';
  // run: 단추 작업 뒤 알림을 띄우고 다시 그림, short: 그 상품의 재고 부족 정보 찾기
  const run = (b, work, good) => act(b, async () => { await work(); if (good) say(good, true); await reload(); });
  const short = id => shortages.find(s => s.orderItemId === id);

  // 상품
  const picks = new Map();
  const itemRows = o.items.map(i => {
    const s = short(i.orderItemId);
    const cancelable = !beforePayment && ['PREPARING', 'BACKORDERED'].includes(i.statusCode) && o.cancelable;
    let pick = null;
    if (cancelable) {
      const c = el('input', {type: 'checkbox', 'aria-label': '취소할 상품'}), q = el('input', {type: 'number', min: 1, max: i.quantity, value: s ? s.shortQuantity : i.quantity, className: 'w6', 'aria-label': '취소 수량'});
      picks.set(i.orderItemId, {c, q}); pick = [c, ' ', q];
    }
    const waitBtn = s && s.canWait && el('button', {onclick: e => run(e.target, () => api('POST', `/orders/${o.orderId}/items/${i.orderItemId}/backorder`), '재고대기로 바꿨습니다. 다시 들어오면 먼저 보냅니다')}, '기다리기');
    const confirmBtn = i.statusCode === 'DELIVERED' && !i.returnInProgress && el('button', {onclick: e => run(e.target, () => api('POST', `/orders/${o.orderId}/items/${i.orderItemId}/confirm`), '구매를 확정했습니다')}, '구매확정');
    return el('tr', {}, el('td', {}, pick || ''), el('td', {}, i.productName), el('td', {}, `${i.colorName || ''} / ${i.sizeName || ''}`), el('td', {}, i.quantity), el('td', {}, won(i.paymentAmount)),
      el('td', {}, i.statusName || i.statusCode, s && i.statusCode !== 'BACKORDERED' && el('div', {className: 'msg bad'}, `재고가 ${s.shortQuantity}개 모자랍니다. 기다리거나 품절로 취소할 수 있습니다`),
        i.statusCode === 'BACKORDERED' && el('div', {className: 'note'}, '재고가 들어오면 먼저 보냅니다. 기다리지 않으려면 품절로 취소할 수 있습니다'), waitBtn, confirmBtn,
        reviews && i.statusCode === 'CONFIRMED' && reviewForm(o, i, reviews.find(r => r.orderItemId === i.orderItemId), run)));
  });

  // 결제
  const payRows = [['주문번호', o.orderNumber], ['주문일시', time(o.orderedAt)], ['상품 정상가', won(o.normalTotalAmount)], ['상품 할인', '−' + won(o.productDiscountTotalAmount)],
    ['배송비', won(o.deliveryFeeAmount)], ['추가배송비', won(o.extraDeliveryFeeAmount)],
    ...(o.couponDiscountTotalAmount ? [['쿠폰 할인', '−' + won(o.couponDiscountTotalAmount)]] : []), ['적립금 사용', '−' + won(o.usedPointAmount || 0)], ['총 결제액', won(o.totalPaymentAmount)]];
  if (p) payRows.push(['결제수단', `${PAY_NAMES[p.paymentMethodCode] || p.paymentMethodCode} · ${p.paymentStatusName || p.paymentStatusCode}` + (p.canceledTotalAmount ? ` · 취소 ${won(p.canceledTotalAmount)}` : '')]);
  if (p && p.virtualAccountNumber && p.paymentStatusCode === 'WAITING_DEPOSIT') payRows.push(['입금할 계좌', `${p.virtualAccountBankName || ''} ${p.virtualAccountNumber} (기한 ${time(p.depositExpiresAt)})`]);
  else if (beforePayment && o.paymentExpiresAt) payRows.push(['결제 기한', time(o.paymentExpiresAt)]);
  const payBox = el('section', {className: 'box'}, el('h2', {}, '결제'), el('table', {}, payRows.map(([a, b]) => el('tr', {}, el('th', {}, a), el('td', {}, b)))));
  if (beforePayment) {
    const waiting = p && ACTIVE_PAY.includes(p.paymentStatusCode) && va;
    if (waiting) payBox.append(el('div', {className: 'tools'}, el('button', {onclick: e => run(e.target, () => api('POST', `/orders/${o.orderId}/payments/refresh`), '입금 상태를 다시 확인했습니다')}, '입금 확인')));
    else {
      const m = el('select', {}, Object.entries(PAY_METHODS).map(([c, n]) => el('option', {value: c}, n)));
      const b = el('button', {className: 'main', onclick: () => act(b, async () => { const s = await api('POST', `/orders/${o.orderId}/payments`, {paymentMethod: m.value}); await openToss(s, m.value); })}, '결제하기');
      payBox.append(el('div', {className: 'tools'}, m, b));
    }
  }

  // 취소
  let cancelBox = null;
  if (o.cancelable) {
    const reason = el('select', {}, el('option', {value: 'CHANGE_OF_MIND'}, '단순 변심'), (shortages.length > 0 || o.items.some(i => i.statusCode === 'BACKORDERED')) && el('option', {value: 'OUT_OF_STOCK'}, '품절(재고 부족·재고대기 상품만)'), el('option', {value: 'ETC'}, '기타(적어 주세요)'));
    const content = el('input', {placeholder: '기타 사유', size: 30});
    const acc = !beforePayment && va ? await accountForm() : null;
    const b = el('button', {onclick: () => run(b, async () => {
      const items = [...picks].filter(([, x]) => x.c.checked).map(([id, x]) => ({orderItemId: id, quantity: Number(x.q.value)}));
      if (!beforePayment && !items.length) throw new Error('취소할 상품을 골라 주세요');
      const r = await api('POST', `/orders/${o.orderId}/cancel`, {reasonCode: reason.value, reasonContent: content.value.trim() || null, items: beforePayment ? null : items, refundAccount: acc ? acc.get() : null});
      if (r.refund) say(`취소했습니다. 환불 ${won(r.refund.refundAmount)}` + (r.refund.initialDeliveryFeeDeductionAmount ? ` (처음 배송비 ${won(r.refund.initialDeliveryFeeDeductionAmount)} 뺌)` : ''), true);
    }, beforePayment ? '주문을 취소했습니다' : null)}, beforePayment ? '주문 전체 취소' : '고른 상품 취소');
    cancelBox = el('section', {className: 'box'}, el('h2', {}, '취소'), el('p', {className: 'note'}, beforePayment ? '입금 전에는 주문 전체를 취소합니다.' : '위 표에서 취소할 상품과 수량을 고릅니다. 일부만 취소해 무료 배송 기준에 못 미치면 처음 배송비를 빼고 돌려드립니다(품절은 빼지 않음).'),
      el('div', {className: 'tools'}, reason, content), acc && [el('p', {className: 'note'}, '가상계좌로 내셨으면 돌려받을 계좌를 적어 주세요.'), acc.box], el('div', {className: 'tools'}, b));
  }

  // 배송지
  const a = o.address || {};
  const addrBox = el('section', {className: 'box'}, el('h2', {}, '배송지'), el('div', {}, `${a.recipientName || ''} · ${a.mobilePhone || ''}`), el('div', {}, `(${a.postalCode || ''}) ${a.baseAddress || ''} ${a.detailAddress || ''}`),
    a.deliveryMessage && el('div', {className: 'note'}, a.deliveryMessage));
  if (o.addressChangeable) {
    const rf = recipientForm(a);
    const acc = !beforePayment && va ? await accountForm() : null;
    const b = el('button', {onclick: () => act(b, async () => {
      const body = {...rf.get(), refundAccount: acc ? acc.get() : null};
      try { await api('PATCH', `/orders/${o.orderId}/address`, body); say('배송지를 바꿨습니다', true); await reload(); }
      catch (e) {
        if (e.code !== 'EXTRA_PAYMENT_REQUIRED') throw e;
        say(e.message + ' 결제창으로 갑니다');
        const s = await api('POST', `/orders/${o.orderId}/address/payment`, {...body, paymentMethod: 'CARD'});
        try { await openToss(s, 'CARD', '&kind=address'); }
        catch (x) { throw new Error((x.message || '결제를 마치지 못했습니다') + ' 배송지는 바뀌지 않았습니다.'); }
      }
    })}, '배송지 바꾸기');
    addrBox.append(el('details', {}, el('summary', {}, '배송지 바꾸기'), rf.box, acc && [el('p', {className: 'note'}, '추가배송비가 줄어 돌려받을 때 가상계좌 결제면 계좌가 필요합니다.'), acc.box], el('div', {className: 'tools'}, b)));
  }

  // 환불
  const refundBox = refunds.length ? el('section', {className: 'box'}, el('h2', {}, '환불'), await Promise.all(refunds.map(async r => {
    const line = el('div', {}, `${won(r.refundAmount)} · ${({REQUESTED: '요청', IN_PROGRESS: '처리중', DONE: '완료', FAILED: '처리 중(확인 중)'})[r.refundStatusCode] || r.refundStatusCode} · 기한 ${time(r.refundDueAt)}`);
    if (!r.accountNeeded) return line;
    const acc = await accountForm();
    const b = el('button', {onclick: () => run(b, () => api('POST', `/orders/${o.orderId}/refunds/${r.refundId}/account`, acc.get()), '환불 계좌를 받았습니다')}, '계좌 보내기');
    return el('div', {}, line, el('p', {className: 'note'}, '입금 기한이 지난 뒤 들어온 돈을 돌려드립니다. 받을 계좌를 적어 주세요.'), acc.box, b);
  }))) : null;

  // 반품·교환(5-20)
  const returnBox = (returns.length || (retOpt && retOpt.items.length)) ? returnSection(o, returns, retOpt, run) : null;

  // 송장
  const dl = o.deliveries || [];
  const feeBtn = resendFee && resendFee.amount != null && el('button', {className: 'main', onclick: () => act(feeBtn, async () => {
    const s = await api('POST', `/orders/${o.orderId}/resend-fee/payment`, {paymentMethod: 'CARD'});
    await openToss(s, 'CARD', '&kind=resend');
  })}, `왕복 배송비 ${won(resendFee.amount)} 내기`);
  const deliveryBox = dl.length ? el('section', {className: 'box'}, el('h2', {}, '배송'), el('table', {}, dl.map(d => el('tr', {}, el('td', {}, d.carrierName), el('td', {}, d.trackingNumber),
    el('td', {}, d.statusName || d.statusCode), el('td', {}, d.lookupUrl && /^https?:/.test(d.lookupUrl) ? el('a', {href: d.lookupUrl, target: '_blank', rel: 'noopener noreferrer'}, '배송 조회') : '')))),
    feeBtn ? el('div', {}, el('p', {className: 'note'}, `주소 오류·부재·수취 거부로 물건이 되돌아왔습니다. 다시 보내 드리려면 ${time(resendFee.dueAt)}까지 왕복 배송비를 내 주세요.`), feeBtn) : '') : null;

  box.replaceChildren(...[el('h1', {}, '주문 ' + o.orderNumber),
    el('section', {className: 'box'}, el('h2', {}, '주문 상품'), el('table', {}, el('tr', {}, ['', '상품', '옵션', '수량', '금액', '상태'].map(t => el('th', {}, t))), itemRows)),
    payBox, cancelBox, returnBox, refundBox, deliveryBox, addrBox].filter(Boolean));   // 없는 칸(null)은 빼고
}

/** 반품·교환: 신청한 것(상태·철회·교환 배송비 결제)과 새 신청 칸. 기한·배송비는 서버 기준(반품·교환 기준) */
function returnSection(o, returns, opt, run) {
  const list = returns.map(r => {
    const fee = r.typeCode === 'EXCHANGE' && r.exchangeFee > 0 && r.feeStatus === 'PENDING' && r.statusCode === 'REQUESTED';
    const payBtn = fee && el('button', {className: 'main', onclick: () => act(payBtn, async () => {
      const s = await api('POST', `/orders/${o.orderId}/returns/${r.returnRequestId}/fee-payment`, {paymentMethod: 'CARD'});
      await openToss(s, 'CARD', '&kind=exchange');
    })}, `교환 왕복 배송비 ${won(r.exchangeFee)} 내기`);
    const revokeBtn = r.revocable && el('button', {onclick: e => run(e.target, () => api('POST', `/orders/${o.orderId}/returns/${r.returnRequestId}/revoke`), '신청을 철회했습니다')}, '철회');
    return el('div', {className: 'ret'}, el('div', {}, el('b', {}, (r.typeCode === 'EXCHANGE' ? '교환' : '반품') + ' · ' + (r.statusName || r.statusCode)), ` · ${r.reasonName} · ${time(r.requestedAt)}`),
      el('div', {className: 'note'}, r.items.map(i => `${i.productName} ${i.optionName} ${i.quantity}개` + (i.exchangeOption ? ` → ${i.exchangeOption}` : '')).join(', ')),
      r.exchangeWaiting && el('div', {className: 'note'}, '바꿔 드릴 상품의 재고가 없어 다시 들어오기를 기다리고 있습니다. 기다리지 않고 환불을 원하시면 이 신청을 철회한 뒤 반품을 신청해 주세요.'),
      r.returnFee > 0 && el('div', {className: 'note'}, `반품 배송비 ${won(r.returnFee)}은 돌려받을 금액에서 뺍니다.`),
      fee && el('div', {className: 'note'}, `${time(r.feeDueAt)}까지 내야 회수를 시작합니다. 기한이 지나면 신청이 철회됩니다.`),
      el('div', {className: 'tools'}, payBtn, revokeBtn));
  });
  let form = null;
  if (opt && opt.items.length) {
    const onlyConfirmed = opt.items.every(i => i.confirmed);   // 구매확정 뒤에는 불량·오배송 등만(D315)
    const type = el('select', {}, el('option', {value: 'RETURN'}, '반품(환불)'), !onlyConfirmed && el('option', {value: 'EXCHANGE'}, '교환(같은 상품 다른 색상·사이즈)'));
    const reason = el('select', {});
    const fillReasons = () => reason.replaceChildren(...Object.entries(opt.reasons).filter(([c]) => onlyConfirmed ? !opt.customerReasons.includes(c) : type.value === 'RETURN' || c === 'SIZE_COLOR').map(([c, n]) => el('option', {value: c}, n)));
    const content = el('input', {placeholder: '자세한 사유(기타는 꼭)', size: 40, maxLength: 1000});
    const photos = el('div', {className: 'tools'}, [1, 2, 3].map(n => el('input', {placeholder: `사진 주소 ${n} (https://…)`, size: 30, className: 'photo'})));
    const fee = el('p', {className: 'note'});
    const rows = opt.items.map(i => {
      const c = el('input', {type: 'checkbox', 'aria-label': i.productName + ' 고르기'}), q = el('input', {type: 'number', min: 1, max: i.quantity, value: i.quantity, className: 'w6', 'aria-label': '수량'});
      const ex = el('select', {'aria-label': '바꿀 색상·사이즈'}, el('option', {value: ''}, '바꿀 색상·사이즈'), i.exchangeVariants.map(v => el('option', {value: v.productVariantId, disabled: v.sellable <= 0},
        `${v.colorName || ''} / ${v.sizeName || ''}${v.sellable <= 0 ? ' (품절)' : ''}`)));
      return {i, c, q, ex, tr: el('tr', {}, el('td', {}, c), el('td', {}, i.productName), el('td', {}, i.option), el('td', {}, q), el('td', {className: 'exCol'}, ex),
        el('td', {className: 'note'}, i.confirmed ? '구매확정: 불량·오배송 등만. 확정 때 받은 적립금은 반품한 만큼 다시 빠짐' : i.changeOfMindUntil ? `변심 ${time(i.changeOfMindUntil).slice(0, 10)}까지` : ''))};
    });
    // sync: 고른 종류(교환·반품)와 사유에 맞춰 교환 칸·고를 수 있는 상품·사진 칸·배송비 안내를 바꿈
    const sync = () => {
      const exchange = type.value === 'EXCHANGE';
      rows.forEach(r => r.ex.disabled = !exchange);
      if (form) form.querySelectorAll('.exCol').forEach(x => x.hidden = !exchange);   // 반품이면 바꿀 색상·사이즈 칸을 숨김
      const customer = opt.customerReasons.includes(reason.value);
      rows.forEach(r => { r.c.disabled = r.i.confirmed && customer; if (r.c.disabled) r.c.checked = false; });
      photos.hidden = !opt.photoReasons.includes(reason.value);
      fee.textContent = !customer ? '우리 탓(불량·오배송·파손·광고와 다름)이라 배송비는 받지 않습니다. 불량·오배송·파손은 사진을 한 장 이상 올려 주세요.'
        : exchange ? `교환 왕복 배송비 ${won(opt.exchangeFee)}을 따로 결제해 주세요(결제한 뒤 회수를 시작합니다).` : `반품 배송비 ${won(opt.returnFee)}을 돌려받을 금액에서 뺍니다. 무료 배송 기준에 못 미치게 되면 처음 배송비도 뺍니다.`;
    };
    type.onchange = () => { fillReasons(); sync(); };
    reason.onchange = sync;
    fillReasons(); sync();
    const rf = recipientForm({recipientName: opt.pickup.name, mobilePhone: opt.pickup.mobilePhone, phone: opt.pickup.phone, postalCode: opt.pickup.postalCode,
      baseAddress: opt.pickup.baseAddress, detailAddress: opt.pickup.detailAddress});
    rf.inputs.deliveryMessage.closest('.row').hidden = true;
    const b = el('button', {className: 'main', onclick: () => run(b, async () => {
      const items = rows.filter(r => r.c.checked).map(r => ({orderItemId: r.i.orderItemId, quantity: Number(r.q.value), exchangeProductVariantId: type.value === 'EXCHANGE' && r.ex.value ? Number(r.ex.value) : null}));
      if (!items.length) throw new Error('반품·교환할 상품을 골라 주세요');
      const a = rf.get();
      await api('POST', `/orders/${o.orderId}/returns`, {typeCode: type.value, reasonCode: reason.value, reasonContent: content.value.trim() || null, items,
        pickup: {name: a.name, mobilePhone: a.mobilePhone, phone: a.phone, postalCode: a.postalCode, baseAddress: a.baseAddress, detailAddress: a.detailAddress},
        imageUrls: photos.hidden ? [] : [...photos.querySelectorAll('input')].map(x => x.value.trim()).filter(Boolean)});
    }, type.value === 'EXCHANGE' && opt.customerReasons.includes(reason.value) ? '교환을 신청했습니다. 왕복 배송비를 내 주세요' : '신청했습니다. 회수 기사님이 연락드립니다')}, '신청하기');
    form = el('details', {}, el('summary', {}, '반품·교환 신청'),
      el('p', {className: 'note'}, `단순 변심은 받은 날부터 ${opt.changeOfMindDays}일, 불량·오배송·광고와 다름은 3개월 안에 신청할 수 있습니다. 회수 전까지는 철회할 수 있습니다.`),
      el('div', {className: 'tools'}, type, reason, content), el('table', {}, el('tr', {}, ['', '상품', '옵션', '수량', '교환', ''].map(t => el('th', {className: t === '교환' ? 'exCol' : ''}, t))), rows.map(r => r.tr)),
      fee, photos, el('h3', {}, '회수할 곳'), rf.box, el('div', {className: 'tools'}, b));
    sync();
  }
  return el('section', {className: 'box'}, el('h2', {}, '반품·교환'), list, form);
}

/** 후기 쓰기·고치기·지우기(5-23 ◆): 구매확정한 상품마다 하나, 별점 1~5, 10~2000자 */
function reviewForm(o, i, mine, run) {
  const rating = el('select', {'aria-label': '별점'}, [5, 4, 3, 2, 1].map(n => el('option', {value: n, selected: mine ? mine.rating === n : n === 5}, '★'.repeat(n) + ' ' + n)));
  const text = el('textarea', {maxLength: 2000, rows: 3, placeholder: '10자 이상 써 주세요', 'aria-label': '후기 내용'});
  text.value = mine ? mine.content : '';
  const body = () => ({rating: Number(rating.value), content: text.value.trim()});
  const save = el('button', {type: 'button', onclick: e => run(e.target, () => mine ? api('PUT', '/members/me/reviews/' + mine.reviewId, body())
    : api('POST', `/orders/${o.orderId}/items/${i.orderItemId}/review`, body()), mine ? '후기를 고쳤습니다' : '후기를 남겼습니다')}, mine ? '고치기' : '남기기');
  const del = mine && el('button', {type: 'button', onclick: e => run(e.target, () => api('DELETE', '/members/me/reviews/' + mine.reviewId), '후기를 지웠습니다')}, '지우기');
  return el('details', {className: 'review'}, el('summary', {}, mine ? `내 후기 ${'★'.repeat(mine.rating)}` + (mine.hidden ? ' (관리자가 숨김)' : '') : '후기 쓰기'),
    el('div', {}, rating), text, el('div', {}, save, ' ', del || ''));
}
