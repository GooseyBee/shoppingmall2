// 주문 내역(5-16): 회원 주문 목록, 비회원 주문 잇기
const statusN = {PENDING: '입금전', PREPARING: '배송준비중', BACKORDERED: '재고대기', SHIPPING: '배송중', DELIVERED: '배송완료', CONFIRMED: '구매확정', CANCELED: '취소', EXCHANGED: '교환', RETURNED: '반품'};
async function load() {
  const list = await api('GET', '/members/me/orders');
  $('#rows').replaceChildren(...list.map(o => el('tr', {}, el('td', {}, time(o.orderedAt)), el('td', {}, el('a', {href: 'my-order.html?id=' + o.orderId}, o.orderNumber)),
    el('td', {}, o.firstProductName + (o.itemCount > 1 ? ` 외 ${o.itemCount - 1}개` : '')), el('td', {}, won(o.totalPaymentAmount)), el('td', {}, [...new Set(o.statusCodes)].map(s => statusN[s] || s).join(', ')))));
  if (!list.length) $('#rows').append(el('tr', {}, el('td', {colSpan: 5}, '주문이 없습니다')));
  const cands = await api('GET', '/members/me/guest-orders/candidates');
  $('#linkBox').hidden = !cands.length;
  $('#cands').replaceChildren(...cands.map(c => el('div', {}, `${time(c.orderedAt)} · ${c.orderNumber} · ${won(c.expectedPaymentAmount)}`)));
}
(async () => {
  await needLogin(); await header(); await load();
  $('#link').onclick = () => act($('#link'), async () => { await api('POST', '/members/me/guest-orders/link', {orderNumber: $('#lnum').value.trim(), password: $('#lpw').value}); say('회원 주문으로 옮겼습니다', true); await load(); });
})().catch(e => say(e.message));
