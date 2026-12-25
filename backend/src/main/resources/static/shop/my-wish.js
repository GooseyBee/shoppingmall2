// 위시리스트(상품 단위, D5)·재입고 알림(D17)
// 위시리스트와 재입고 알림을 불러와 보여 줌. 위시리스트는 빼기, 아직 알림 안 간 재입고 신청은 취소 단추
async function show() {
  const [wish, alerts] = await Promise.all([api('GET', '/members/me/wishlist'), api('GET', '/members/me/restock-alerts')]);
  $('#wish').replaceChildren(...(wish.length ? wish.map(w => {
    const del = el('button', {className: 'small', onclick: () => act(del, async () => { await api('DELETE', '/members/me/wishlist/' + w.product_id); await show(); })}, '빼기');
    if (w.hidden) return el('div', {className: 'card'}, el('div', {}, w.product_name), el('p', {className: 'note'}, '지금은 볼 수 없는 상품입니다'), del);
    return el('div', {className: 'card'}, el('a', {href: 'product.html?id=' + w.product_id}, pic(w.imageUrl, w.product_name, {name: w.product_name}), el('div', {className: 'nm'}, w.product_name)),
      price(w.price), w.saleStatusCode === 'END' ? el('p', {className: 'note'}, '판매 끝') : w.soldOut ? el('p', {className: 'note'}, '품절') : '', del);
  }) : [el('p', {className: 'note', style: 'grid-column: 1 / -1'}, '담은 상품이 없습니다. 상품 화면에서 위시리스트를 누르면 여기에 모입니다.')]));
  $('#alerts').replaceChildren(alerts.length ? el('table', {}, el('tr', {}, ['상품', '옵션', '신청', '상태', ''].map(t => el('th', {}, t))), alerts.map(a => {
    const cancel = !a.notified_at && el('button', {className: 'small', onclick: () => act(cancel, async () => { await api('POST', `/members/me/restock-alerts/${a.restock_alert_id}/cancel`); await show(); })}, '취소');
    return el('tr', {}, el('td', {}, el('a', {href: 'product.html?id=' + a.product_id}, a.product_name)), el('td', {}, `${a.color_name || ''} / ${a.size_name || ''}`),
      el('td', {}, time(a.requested_at)), el('td', {}, a.notified_at ? `입고됨 ${time(a.notified_at)}` : '기다리는 중'), el('td', {}, cancel || ''));
  })) : el('p', {className: 'note'}, '신청한 재입고 알림이 없습니다. 품절 옵션을 고르면 신청할 수 있습니다.'));
}
// 처음 열 때: 로그인을 확인하고 목록을 보여 줌
(async () => {
  const {me} = await header();
  if (!me) { location.href = 'login.html?next=' + encodeURIComponent(location.pathname); return; }
  await show();
})().catch(e => say(e.message));
