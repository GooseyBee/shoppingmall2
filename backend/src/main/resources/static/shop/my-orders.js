// 주문 내역(5-16): 회원 주문 목록, 비회원 주문 잇기
// 내 주문 목록과 회원 주문으로 옮길 수 있는 비회원 주문 후보를 불러와 보여 줌
async function load() {
  const list = await api('GET', '/members/me/orders');
  $('#rows').replaceChildren(...list.map(o => el('tr', {}, el('td', {}, time(o.orderedAt)), el('td', {}, el('a', {href: 'my-order.html?id=' + o.orderId}, o.orderNumber)),
    el('td', {}, o.firstProductName + (o.itemCount > 1 ? ` 외 ${o.itemCount - 1}개` : '')), el('td', {}, won(o.totalPaymentAmount)), el('td', {}, o.statusLabel))));
  if (!list.length) $('#rows').append(el('tr', {}, el('td', {colSpan: 5}, '주문이 없습니다. ', el('a', {href: 'index.html'}, '상품 둘러보기'))));
  const cands = await api('GET', '/members/me/guest-orders/candidates');
  $('#linkBox').hidden = !cands.length;
  $('#cands').replaceChildren(...cands.map(c => el('div', {}, `${time(c.orderedAt)} · ${c.orderNumber} · ${won(c.expectedPaymentAmount)}`)));
}
// 처음 열 때: 로그인 확인 뒤 목록을 보여 주고, 비회원 주문 잇기 단추(POST /members/me/guest-orders/link)를 붙임
(async () => {
  await needLogin(); await header(); await load();
  $('#link').onclick = () => act($('#link'), async () => { await api('POST', '/members/me/guest-orders/link', {orderNumber: $('#lnum').value.trim(), password: $('#lpw').value}); say('회원 주문으로 옮겼습니다', true); await load(); });
})().catch(e => say(e.message));
