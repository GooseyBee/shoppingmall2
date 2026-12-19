const id = Number(new URLSearchParams(location.search).get('id'));
let canEdit;

async function load() {
  const d = await api('GET', '/deliveries/' + id);
  $('#info').replaceChildren(facts([['송장번호', d.trackingNumber], ['택배사', d.carrierName], ['상태', d.statusName], ['구분', d.reasonName], ['주문번호', d.orderNumber],
    ['출력', time(d.printedAt)], ['택배사에 넘김', time(d.handedOverAt)], ['도착', time(d.completedAt)], ['수령장소', d.receivePlace], ['송장 취소', time(d.canceledAt)], ['취소 사유', d.cancelReason], ['처리한 관리자', d.workerLoginId],
    ['택배 조회', d.lookupUrl && /^https?:/.test(d.lookupUrl) ? el('a', {href: d.lookupUrl, target: '_blank', rel: 'noopener noreferrer'}, '새 창에서 보기') : null]]));
  $('#items').replaceChildren(...d.items.map(i => row([i.productName, `${i.colorName} / ${i.sizeName}`, i.variantCode, i.quantity])));
  $('#to').replaceChildren(d.recipientName ? facts(address(d)) : el('p', {className: 'note'}, '개인정보를 따로 보관했거나 지운 주문이라 받는 곳이 비어 있습니다.'));
  const button = (text, good, work) => { const b = el('button', {onclick: () => act(b, async () => { if (await work()) { await load(); say(good, true); } })}, text); return b; };
  const first = canEdit && d.reasonCode === 'FIRST';
  $('#todo').replaceChildren(...(first && d.statusCode === 'PRINTED' ? [
    button('택배사에 넘김', '택배사에 넘겼습니다', () => handOver([id])),
    button('송장 취소', '송장을 취소했습니다. 출고 대상에서 다시 뽑을 수 있습니다', async () => {
      const reason = await ask('송장 취소', `송장 ${d.trackingNumber}번을 취소하고 재고를 되돌립니다. 취소한 번호는 다시 쓸 수 없습니다.`, '취소 사유', true);
      if (reason === null) return false;
      await api('POST', `/deliveries/${id}/cancel`, {reasonContent: reason});
      return true;
    })] : first && d.statusCode === 'IN_TRANSIT' ? [button('배송완료', '배송완료로 바꿨습니다', () => complete([id]))] : []));
}
(async () => {
  const me = await header('송장 상세', 'DELIVERY');
  canEdit = me.full || me.permissions.includes('DELIVERY:EDIT');
  await load();
})().catch(e => say(e.message));
