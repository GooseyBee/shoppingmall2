// 손님 주문 상세(5-16, 회원·비회원 함께): 상품·상태, 결제·가상계좌, 다시 결제, 취소(전체·일부, 가상계좌는 환불 계좌), 배송지 변경(추가배송비 결제),
// 재고 부족(기다리기·품절 취소, 조건 241), 환불 계좌 넣기(늦은 입금), 구매확정, 송장
const ACTIVE_PAY = ['WAITING_DEPOSIT'];

async function renderOrder(o, box, reload) {
  const [refunds, shortages] = await Promise.all([api('GET', `/orders/${o.orderId}/refunds`).catch(() => []), api('GET', `/orders/${o.orderId}/shortages`).catch(() => [])]);
  const live = o.items.filter(i => i.statusCode !== 'CANCELED');
  const beforePayment = live.length > 0 && live.every(i => i.statusCode === 'PENDING');
  const p = o.payment, va = p && p.paymentMethodCode === 'VIRTUAL_ACCOUNT';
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
        i.statusCode === 'BACKORDERED' && el('div', {className: 'note'}, '재고가 들어오면 먼저 보냅니다. 기다리지 않으려면 품절로 취소할 수 있습니다'), waitBtn, confirmBtn));
  });

  // 결제
  const payRows = [['주문번호', o.orderNumber], ['주문일시', time(o.orderedAt)], ['상품 정상가', won(o.normalTotalAmount)], ['상품 할인', '−' + won(o.productDiscountTotalAmount)],
    ['배송비', won(o.deliveryFeeAmount)], ['추가배송비', won(o.extraDeliveryFeeAmount)], ['총 결제액', won(o.totalPaymentAmount)]];
  if (p) payRows.push(['결제', `${PAY_METHODS[p.paymentMethodCode] || p.paymentMethodCode} · ${p.paymentStatusName || p.paymentStatusCode}` + (p.canceledTotalAmount ? ` · 취소 ${won(p.canceledTotalAmount)}` : '')]);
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

  // 송장
  const dl = o.deliveries || [];
  const deliveryBox = dl.length ? el('section', {className: 'box'}, el('h2', {}, '배송'), el('table', {}, dl.map(d => el('tr', {}, el('td', {}, d.carrierName), el('td', {}, d.trackingNumber),
    el('td', {}, d.statusName || d.statusCode), el('td', {}, d.lookupUrl && /^https?:/.test(d.lookupUrl) ? el('a', {href: d.lookupUrl, target: '_blank', rel: 'noopener noreferrer'}, '배송 조회') : ''))))) : null;

  box.replaceChildren(...[el('h1', {}, '주문 ' + o.orderNumber),
    el('section', {className: 'box'}, el('h2', {}, '주문 상품'), el('table', {}, el('tr', {}, ['', '상품', '옵션', '수량', '금액', '상태'].map(t => el('th', {}, t))), itemRows)),
    payBox, cancelBox, refundBox, deliveryBox, addrBox].filter(Boolean));   // 없는 칸(null)은 빼고
}
