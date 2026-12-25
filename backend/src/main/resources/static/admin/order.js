// 관리자 주문 상세(5-11): 보기, 출고 전 취소, 주문메모
// id: 주소의 주문 번호, won: 원 단위 표시, D: 불러온 주문 자료, can...: 권한, R: 반품 신청 선택지
const id = new URLSearchParams(location.search).get('id');
const won = n => n == null ? '' : Number(n).toLocaleString() + '원';
let D, canEdit = false, canPay = false, canReturn = false, full = false, R = null;
// 처리한 사람·환불 사유·환불 상태 코드를 화면 이름으로 바꾸는 표
const actors = {CUSTOMER: '고객', ADMIN: '관리자', SYSTEM: '시스템'};
const refundReasons = {CUSTOMER: '고객취소', OUT_OF_STOCK: '품절', LATE_PAYMENT: '늦은 입금', RETURN: '반품', ETC: '기타'};
const refundStates = {REQUESTED: '요청', IN_PROGRESS: '처리중', DONE: '완료', FAILED: '실패'};

// 주문 한 건을 불러와(GET /orders/{id}) 요약·주문자·상품·결제·환불·송장·이력·결제보류·메모 칸을 다시 채움
async function load() {
  D = await api('GET', '/orders/' + id);
  const o = D.order;
  document.title = o.orderNumber + ' - 관리자';
  $('#summary').replaceChildren(facts([['주문번호', o.orderNumber], ['주문일시', time(o.orderedAt)], ['회원', D.memberLoginId || '비회원'],
    ['상품 합계', won(o.normalTotalAmount)], ['상품 할인', won(o.productDiscountTotalAmount)], ['배송비', won(o.deliveryFeeAmount)],
    ['추가배송비', won(o.extraDeliveryFeeAmount)], ['결제예정금액', won(o.expectedPaymentAmount)], ['총 결제액(추가 수납 포함)', won(o.totalPaymentAmount)], ['결제기한', time(o.paymentExpiresAt)]]));
  $('#people').replaceChildren(D.personalDataRemoved ? el('p', {className: 'note'}, '개인정보를 파기한 주문입니다') : '',
    o.orderer ? facts([['주문자', o.orderer.name], ['휴대전화', o.orderer.mobilePhone], ['이메일', o.orderer.email]]) : '',
    o.address ? facts(address(o.address)) : '');
  // 분리보관한 주문 열기(조건 80): 전체 관리만, 사유를 적으면 접속기록에 남음
  $('#archive').replaceChildren(D.personalDataRemoved && full ? el('button', {className: 'small', onclick: e => openArchive(e.target)}, '분리보관한 정보 열기') : '');
  $('#returnBox').hidden = !canReturn || !o.items.some(i => ['DELIVERED', 'CONFIRMED'].includes(i.statusCode));

  const live = o.items.filter(i => i.statusCode !== 'CANCELED');
  const beforePayment = live.length > 0 && live.every(i => i.statusCode === 'PENDING');
  $('#items').replaceChildren(...o.items.map(i => {
    const can = !beforePayment && ['PREPARING', 'BACKORDERED'].includes(i.statusCode);
    const qty = el('input', {type: 'number', min: 1, max: i.quantity, value: i.quantity, className: 'w6', disabled: !can || !canEdit, 'aria-label': '취소 수량', 'data-item': i.orderItemId});
    const pick = el('input', {type: 'checkbox', disabled: !can || !canEdit, 'aria-label': '취소할 상품', 'data-item': i.orderItemId});
    // 재고 부족(5-13): 모자란 수량, 손님 답을 받아 재고대기로(★3 A)
    const s = (D.shortages || []).find(x => x.orderItemId === i.orderItemId);
    const status = s ? [i.statusName, el('strong', {}, ` · 재고 부족 ${s.shortQuantity}개`), canEdit && s.canWait && el('button', {className: 'small', onclick: async () => {
      if (await ask('재고대기로', `손님이 기다리기를 골랐을 때 누릅니다. 모자란 ${s.shortQuantity}개를 재고대기로 바꾸고, 다시 들어오면 먼저 보냅니다.`, null) === null) return;
      try { await api('POST', `/orders/${id}/items/${i.orderItemId}/backorder`); say('재고대기로 바꿨습니다', true); await load(); } catch (e) { say(e.message); }
    }}, '재고대기로')] : i.statusName;
    return row([el('td', {}, can ? [pick, ' ', qty] : ''), `${i.productName} / ${i.colorName || ''} ${i.sizeName || ''}`, i.productVariantCode, i.quantity,
      won(i.paymentAmount), el('td', {}, status)]);
  }));
  $('#cancelArea').hidden = !canEdit || !o.cancelable;
  $('#cancelNote').textContent = beforePayment ? '입금 전 주문은 주문 전체를 취소합니다. 가상계좌는 대행사에서도 닫습니다.'
    : '취소할 상품과 수량을 고릅니다. 품절로 취소하면 무료 배송 기준이 깨져도 처음 배송비를 빼지 않습니다. 송장을 뽑은 상품은 취소할 수 없습니다.';
  const va = o.payment && o.payment.paymentMethodCode === 'VIRTUAL_ACCOUNT' && !beforePayment;
  $('#accountRow').hidden = !va;

  const p = o.payment;
  $('#payment').replaceChildren(p ? facts([['결제수단', D.paymentMethods[p.paymentMethodCode] || p.paymentMethodCode], ['결제 상태', p.paymentStatusName], ['승인금액', won(p.approvedAmount)], ['취소합계', won(p.canceledTotalAmount)],
    ['가상계좌', p.virtualAccountNumber ? `${p.virtualAccountBankName || ''} ${p.virtualAccountNumber} (입금기한 ${time(p.depositExpiresAt)})` : '']]) : el('p', {className: 'note'}, '결제가 없습니다'));
  $('#refunds').replaceChildren(...D.refunds.map(r => row([r.refund_id, refundReasons[r.refund_reason_code] || r.refund_reason_code, won(r.refund_item_total_amount),
    won(r.delivery_fee_refund_amount), won(r.initial_delivery_fee_deduction_amount), won(r.refund_amount),
    (refundStates[r.refund_status_code] || r.refund_status_code) + (r.account_needed ? ' · 손님 계좌 받아야 함(연락 필요)' : ''),
    el('td', {}, time(r.refund_due_at), !!r.account_needed && canEdit && el('button', {className: 'small', onclick: () => refundAccount(r)}, '계좌 적기'))])));
  if (!D.refunds.length) $('#refunds').append(el('tr', {}, el('td', {colSpan: 8, className: 'center'}, '환불이 없습니다')));

  $('#deliveries').replaceChildren(...(o.deliveries || []).map(d => row([d.trackingNumber || '', d.carrierName || '', d.statusName || d.statusCode || '', time(d.handedOverAt), time(d.completedAt)])));
  if (!(o.deliveries || []).length) $('#deliveries').append(el('tr', {}, el('td', {colSpan: 5, className: 'center'}, '송장이 없습니다')));

  const names = Object.fromEntries(o.items.map(i => [i.orderItemId, i.productName]));
  $('#history').replaceChildren(...D.statusHistory.map(h => row([time(h.status_changed_at), `${names[h.order_item_id] || ''} (${h.order_item_id})`,
    `${h.previous_status_name || '처음'} → ${h.changed_status_name}`, (actors[h.change_actor_code] || h.change_actor_code) + (h.worker_name ? ` ${h.worker_name}` : ''),
    [h.change_reason_name, h.change_reason_content].filter(Boolean).join(': ')])));

  // 결제보류(5-12)
  const open = D.holds.some(h => !h.hold_released_at);
  $('#holdRow').hidden = !canPay || open;
  $('#holds').replaceChildren(...D.holds.map(h => row([`${time(h.held_at)} ${h.hold_worker_name || ''}`, h.hold_reason_content,
    h.hold_released_at ? `${time(h.hold_released_at)} ${h.release_worker_name || '시스템'}` : '보류 중', h.release_reason_content || '',
    el('td', {}, !h.hold_released_at && canPay && el('button', {className: 'small', onclick: async () => {
      const why = await ask('보류 해제', '보류를 푸는 사유를 적습니다', '해제 사유', true);
      if (why === null) return;
      try { await api('POST', `/payment-holds/${h.payment_hold_id}/release`, {reasonContent: why}); say('보류를 풀었습니다', true); await load(); } catch (e) { say(e.message); }
    }}, '해제'))])));
  if (!D.holds.length) $('#holds').append(el('tr', {}, el('td', {colSpan: 5, className: 'center'}, '보류가 없습니다')));

  $('#memos').replaceChildren(...D.memos.map(m => row([time(m.created_at), m.writer_name, m.memo_content])));
  if (!D.memos.length) $('#memos').append(el('tr', {}, el('td', {colSpan: 3, className: 'center'}, '메모가 없습니다')));
}

// 취소 단추: 고른 상품·수량(입금 전이면 전체)과 사유로 POST /orders/{id}/cancel, 가상계좌면 환불 계좌도 함께 보냄
$('#cancel').onclick = () => act($('#cancel'), async () => {
  const items = [...document.querySelectorAll('#items input[type=checkbox]:checked')].map(c => ({orderItemId: Number(c.dataset.item),
    quantity: Number(document.querySelector(`#items input[type=number][data-item="${c.dataset.item}"]`).value)}));
  const live = D.order.items.filter(i => i.statusCode !== 'CANCELED');
  if (!live.every(i => i.statusCode === 'PENDING') && !items.length) { say('취소할 상품을 골라 주세요'); return; }
  if (!confirm('정말 취소할까요? 되돌릴 수 없습니다')) return;
  const body = {reasonCode: $('#reason').value, reasonContent: $('#reasonContent').value.trim() || null, items};
  if (!$('#accountRow').hidden) body.refundAccount = {bankCode: $('#bank').value, accountNumber: $('#accountNumber').value.trim(), holderName: $('#holderName').value.trim()};
  const r = await api('POST', `/orders/${id}/cancel`, body);
  say(r.refund ? `취소했습니다. 환불 ${won(r.refund.refundAmount)}` : '취소했습니다', true);
  $('#reasonContent').value = '';
  await load();
});
// 개인정보를 파기한 주문의 분리보관 정보를 사유를 받아 열고(POST /archived-orders/open) 화면에 보여 줌
async function openArchive(b) {
  const reason = await ask('분리보관한 정보 열기', '누가 언제 왜 열었는지 접속기록에 남습니다.', '열람 사유', true);
  if (reason === null) return;
  await act(b, async () => {
    const a = await api('POST', '/archived-orders/open', {orderNumber: D.order.orderNumber, reason});
    $('#archive').replaceChildren(facts([['주문자', a.ordererName], ['휴대전화', a.ordererMobilePhone], ['이메일', a.ordererEmail], ['받는 분', a.recipientName], ['받는 분 휴대전화', a.recipientMobilePhone],
      ['주소', `(${a.postalCode || ''}) ${a.baseAddress || ''} ${a.detailAddress || ''}`], ['보존기한', a.retentionUntilDate]]));
  });
}

/** 고객에게 물은 환불 계좌를 대신 적음(가상계좌로 낸 주문) */
function refundAccount(r) {
  const bank = el('select', {'aria-label': '은행'}, ...options(D.banks, '은행')), no = el('input', {placeholder: '계좌번호(숫자만)', inputMode: 'numeric', 'aria-label': '계좌번호'}), name = el('input', {placeholder: '예금주', 'aria-label': '예금주'}), warn = el('div', {className: 'msg bad'});
  const ok = el('button', {className: 'main', onclick: async () => {
    ok.disabled = true;
    try { await api('POST', `/orders/${id}/refunds/${r.refund_id}/account`, {bankCode: bank.value, accountNumber: no.value.trim(), holderName: name.value.trim()}); d.close(); say('계좌로 환불을 요청했습니다', true); await load(); }
    catch (e) { warn.textContent = e.message; ok.disabled = false; }
  }}, '환불 요청');
  const d = el('dialog', {}, el('h2', {}, '환불 계좌'), el('p', {}, `${won(r.refund_amount)}을 보낼 계좌를 고객에게 물어 적습니다.`), el('div', {className: 'row'}, bank, no, name), warn,
    el('div', {className: 'row'}, ok, el('button', {onclick: () => d.close()}, '취소')));
  d.addEventListener('close', () => d.remove());
  document.body.append(d);
  d.showModal();
}

// 고른 반품 사유가 손님 사유면 구매확정한 상품은 고를 수 없게 막음
function returnReasons() {
  const customer = R.customerReasons.includes($('#returnReason').value);
  document.querySelectorAll('#returnItems input[type=checkbox]').forEach(c => { c.disabled = customer && c.dataset.confirmed === 'true'; if (c.disabled) c.checked = false; });
}
// 반품 신청 칸 열기: 신청할 수 있는 상품·사유·회수지를 불러와(GET .../return-options) 채움
$('#openReturn').onclick = () => act($('#openReturn'), async () => {
  R = await api('GET', `/orders/${id}/return-options`);
  if (!R.items.length) { $('#returnForm').hidden = true; say('지금 반품을 신청할 수 있는 상품이 없습니다'); return; }
  $('#returnItems').replaceChildren(...R.items.map(i => row([el('input', {type: 'checkbox', 'data-item': i.orderItemId, 'data-confirmed': String(i.confirmed), 'aria-label': i.productName + ' 고르기'}),
    i.productName + (i.confirmed ? ' (구매확정)' : ''), i.option, el('input', {type: 'number', min: 1, max: i.quantity, value: i.quantity, className: 'w6', 'aria-label': '수량'}), time(i.deliveredAt)])));
  const only = R.items.every(i => i.confirmed);
  $('#returnReason').replaceChildren(...options(Object.fromEntries(Object.entries(R.reasons).filter(([c]) => !only || !R.customerReasons.includes(c)))));
  for (const [s, k] of [['#pName', 'name'], ['#pMobile', 'mobilePhone'], ['#pPostal', 'postalCode'], ['#pBase', 'baseAddress'], ['#pDetail', 'detailAddress']]) $(s).value = R.pickup[k] || '';
  $('#pickupNote').hidden = !D.personalDataRemoved;
  $('#returnForm').hidden = false;
  returnReasons();
});
// 사유를 바꾸면 고를 수 있는 상품을 다시 정함
$('#returnReason').onchange = returnReasons;
// 관리자가 대신 반품 신청(POST /orders/{id}/returns) 뒤 반품 상세 화면으로 감
$('#saveReturn').onclick = () => act($('#saveReturn'), async () => {
  const items = [...$('#returnItems').rows].filter(t => t.querySelector('input[type=checkbox]').checked)
    .map(t => ({orderItemId: Number(t.querySelector('input[type=checkbox]').dataset.item), quantity: Number(t.querySelector('input[type=number]').value)}));
  if (!items.length) throw new Error('반품할 상품을 골라 주세요');
  const v = s => $(s).value.trim() || null;
  const r = await api('POST', `/orders/${id}/returns`, {typeCode: 'RETURN', reasonCode: $('#returnReason').value, reasonContent: v('#returnContent'), items,
    imageUrls: v('#returnPhoto') ? [v('#returnPhoto')] : [], pickup: {name: v('#pName'), mobilePhone: v('#pMobile'), postalCode: v('#pPostal'), baseAddress: v('#pBase'), detailAddress: v('#pDetail')}});
  location.href = 'return.html?id=' + r.returnRequestId;
});
// 결제 보류 걸기(POST /orders/{id}/holds)
$('#hold').onclick = () => act($('#hold'), async () => {
  await api('POST', `/orders/${id}/holds`, {reasonContent: $('#holdReason').value});
  $('#holdReason').value = '';
  say('결제를 보류했습니다', true);
  await load();
});
// 주문 메모 남기기(POST /orders/{id}/memos)
$('#addMemo').onclick = () => act($('#addMemo'), async () => {
  await api('POST', `/orders/${id}/memos`, {memoContent: $('#memo').value});
  $('#memo').value = '';
  say('메모를 남겼습니다', true);
  await load();
});

// 처음 열 때: 위쪽 메뉴를 그리고 권한을 확인한 뒤 주문을 불러오고 취소 사유·은행 고르기 칸을 채움
(async () => {
  const me = await header('주문 상세', 'ORDER');
  canEdit = me.full || me.permissions.includes('ORDER:EDIT');
  canReturn = me.full || me.permissions.includes('RETURN:EDIT');
  full = me.full;
  canPay = me.full || me.permissions.includes('PAYMENT:EDIT');
  $('#addMemo').disabled = $('#memo').disabled = !canEdit;
  await load();
  $('#reason').replaceChildren(...options(D.cancelReasons));
  $('#bank').replaceChildren(...options(D.banks, '은행'));
})().catch(e => say(e.message));

// 주문 타임라인 보기: GET /orders/{id}/timeline 결과를 시간순 목록으로 보여 줌
$('#showTimeline').onclick = e => act(e.currentTarget, async () => {
  const result = await api('GET', '/orders/' + encodeURIComponent(id) + '/timeline');
  $('#timeline').replaceChildren(el('p', {className: 'note'}, result.limit),
    el('ol', {}, result.events.map(item => el('li', {},
      String(item.eventAt).replace('T', ' '), ' · ', item.source === 'OBSERVED' ? '관측' : '발생',
      ' · ', actors[item.actor] || item.actor || '미기록', ' · ', item.detail))));
});
