// 1:1 문의(5-24 ◆, 상담 CSQ-01·02의 게시판): 쓰기, 내 문의와 답변 보기. 보낸 뒤에는 고치지 않음
// 문의 상태 코드 → 이름
const STATUS = {RECEIVED: '접수', IN_PROGRESS: '처리중', DONE: '답변완료'};

// 제목을 쓰는 동안 비슷한 FAQ 3개를 먼저 보여 줌(◆ FAQ 유사 검색 계획 ②: 답이 FAQ에 있으면 문의를 안 써도 되게). 멈춘 뒤 0.4초, 4자 이상일 때만
let suggestTimer, suggestSeq = 0;
// 제목을 칠 때마다 부름: 잠깐 멈추면 GET /faqs/search로 비슷한 FAQ를 찾아 제목 아래에 보여 줌
function suggest() {
  clearTimeout(suggestTimer);
  const q = $('#title').value.trim();
  const box = $('#suggest');
  if (q.length < 4) { box.hidden = true; return; }
  suggestTimer = setTimeout(async () => {
    const seq = ++suggestSeq;
    const r = await api('GET', '/faqs/search?q=' + encodeURIComponent(q)).catch(() => null);
    if (seq !== suggestSeq || !r) return;   // 더 늦게 친 글자의 결과만 보여 줌
    box.hidden = !r.hits.length;
    box.replaceChildren(el('div', {className: 'faq-how'}, '혹시 이 답을 찾으시나요? (FAQ)'),
      ...r.hits.map(h => el('details', {className: 'faq-item'},
        el('summary', {}, el('span', {className: 'faq-cat'}, h.faq.categoryName), h.faq.question),
        el('p', {}, h.faq.answer))));
  }, 400);
}

// 내가 보낸 문의와 답변을 불러와(GET /members/me/consultations) 목록으로 보여 줌
async function show() {
  const list = await api('GET', '/members/me/consultations');
  $('#rows').replaceChildren(...(list.length ? list.map(c => el('div', {className: 'review-item'},
    el('div', {}, el('b', {}, STATUS[c.status] || c.status), ` ${c.title} · ${time(c.receivedAt)}${c.orderNumber ? ' · 주문 ' + c.orderNumber : ''}`),
    el('p', {}, c.content), c.answer ? el('p', {className: 'note'}, `↳ 답변(${time(c.answeredAt)}): ${c.answer}`) : '')) : [el('p', {className: 'note'}, '보낸 문의가 없습니다.')]));
}

// 처음 열 때: 로그인을 확인하고 내 주문 고르기 칸을 채운 뒤, '보내기'를 붙이고(POST /members/me/consultations) 목록을 보여 줌
(async () => {
  const {me} = await header();
  if (!me) { location.href = 'login.html?next=' + encodeURIComponent(location.pathname); return; }
  const orders = await api('GET', '/members/me/orders');
  $('#order').append(...orders.map(o => el('option', {value: o.orderId}, `${o.orderNumber} · ${time(o.orderedAt).slice(0, 10)}`)));
  const pick = new URLSearchParams(location.search).get('order');
  if (pick) $('#order').value = pick;
  $('#title').addEventListener('input', suggest);
  $('#send').onclick = () => act($('#send'), async () => {
    await api('POST', '/members/me/consultations', {orderId: $('#order').value ? Number($('#order').value) : null, title: $('#title').value.trim(), content: $('#content').value.trim()});
    $('#title').value = ''; $('#content').value = ''; $('#suggest').hidden = true;
    say('문의를 보냈습니다. 답변이 달리면 여기에서 볼 수 있습니다.', true);
    await show();
  });
  await show();
})().catch(e => say(e.message));
