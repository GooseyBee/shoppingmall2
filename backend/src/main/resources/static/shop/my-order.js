// 회원 주문 상세(5-16)
// id: 주소의 주문 번호
const id = param('id');
// 내 주문 한 건을 불러와(GET /members/me/orders/{id}) 주문 상세를 그림
async function reload() { await renderOrder(await api('GET', '/members/me/orders/' + id), $('#view'), reload); }
// 처음 열 때: 로그인 확인 뒤 주문을 보여 줌(번호가 없으면 안내)
(async () => { await needLogin(); await header(); if (!id) { say('주문번호가 없습니다. 주문 내역에서 골라 주세요'); return; } await reload(); })().catch(e => say(e.message));
