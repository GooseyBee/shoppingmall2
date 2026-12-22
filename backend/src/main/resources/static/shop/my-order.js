// 회원 주문 상세(5-16)
const id = param('id');
async function reload() { await renderOrder(await api('GET', '/members/me/orders/' + id), $('#view'), reload); }
(async () => { await needLogin(); await header(); if (!id) { say('주문번호가 없습니다. 주문 내역에서 골라 주세요'); return; } await reload(); })().catch(e => say(e.message));
