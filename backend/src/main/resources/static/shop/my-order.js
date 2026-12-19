// 회원 주문 상세(5-16)
const id = param('id');
async function reload() { await renderOrder(await api('GET', '/members/me/orders/' + id), $('#view'), reload); }
(async () => { await needLogin(); await header(); await reload(); })().catch(e => say(e.message));
