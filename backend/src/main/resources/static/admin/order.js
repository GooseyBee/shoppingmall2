// 관리자 주문 상세(5-11): 보기, 출고 전 취소, 주문메모
const id = new URLSearchParams(location.search).get('id');
const won = n => n == null ? '' : Number(n).toLocaleString() + '원';
let D, canEdit = false, canPay = false;
const actors = {CUSTOMER: '고객', ADMIN: '관리자', SYSTEM: '시스템'};
const refundReasons = {CUSTOMER: '고객취소', OUT_OF_STOCK: '품절', LATE_PAYMENT: '늦은 입금', RETURN: '반품', ETC: '기타'};
const refundStates = {REQUESTED: '요청', IN_PROGRESS: '처리중', DONE: '완료', FAILED: '실패'};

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

  const before = new Set(['PENDING', 'PREPARING', 'BACKORDERED']);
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
    (refundStates[r.refund_status_code] || r.refund_status_code) + (r.account_needed ? ' · 손님 계좌 받아야 함(연락 필요)' : ''), time(r.refund_due_at)])));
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
$('#hold').onclick = () => act($('#hold'), async () => {
  await api('POST', `/orders/${id}/holds`, {reasonContent: $('#holdReason').value});
  $('#holdReason').value = '';
  say('결제를 보류했습니다', true);
  await load();
});
$('#addMemo').onclick = () => act($('#addMemo'), async () => {
  await api('POST', `/orders/${id}/memos`, {memoContent: $('#memo').value});
  $('#memo').value = '';
  say('메모를 남겼습니다', true);
  await load();
});

(async () => {
  const me = await header('주문 상세', 'ORDER');
  canEdit = me.full || me.permissions.includes('ORDER:EDIT');
  canPay = me.full || me.permissions.includes('PAYMENT:EDIT');
  $('#addMemo').disabled = $('#memo').disabled = !canEdit;
  await load();
  $('#reason').replaceChildren(...options(D.cancelReasons));
  $('#bank').replaceChildren(...options(D.banks, '은행'));
})().catch(e => say(e.message));
