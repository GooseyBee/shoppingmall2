// 1:1 문의(5-24 ◆, 상담 CSQ-01·02의 게시판): 쓰기, 내 문의와 답변 보기. 보낸 뒤에는 고치지 않음
const STATUS = {RECEIVED: '접수', IN_PROGRESS: '처리중', DONE: '답변완료'};

async function show() {
  const list = await api('GET', '/members/me/consultations');
  $('#rows').replaceChildren(...(list.length ? list.map(c => el('div', {className: 'review-item'},
    el('div', {}, el('b', {}, STATUS[c.status] || c.status), ` ${c.title} · ${time(c.receivedAt)}${c.orderNumber ? ' · 주문 ' + c.orderNumber : ''}`),
    el('p', {}, c.content), c.answer ? el('p', {className: 'note'}, `↳ 답변(${time(c.answeredAt)}): ${c.answer}`) : '')) : [el('p', {className: 'note'}, '보낸 문의가 없습니다.')]));
}

(async () => {
  const {me} = await header();
  if (!me) { location.href = 'login.html?next=' + encodeURIComponent(location.pathname); return; }
  const orders = await api('GET', '/members/me/orders');
  $('#order').append(...orders.map(o => el('option', {value: o.orderId}, `${o.orderNumber} · ${time(o.orderedAt).slice(0, 10)}`)));
  const pick = new URLSearchParams(location.search).get('order');
  if (pick) $('#order').value = pick;
  $('#send').onclick = () => act($('#send'), async () => {
    await api('POST', '/members/me/consultations', {orderId: $('#order').value ? Number($('#order').value) : null, title: $('#title').value.trim(), content: $('#content').value.trim()});
    $('#title').value = ''; $('#content').value = '';
    say('문의를 보냈습니다. 답변이 달리면 여기에서 볼 수 있습니다.', true);
    await show();
  });
  await show();
})().catch(e => say(e.message));
