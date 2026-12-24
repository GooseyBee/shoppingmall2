// FAQ(◆ 2026-12-24): 분류 탭 + 펼침 목록 + 찾기. 찾기는 서버가 뜻이 비슷한 질문을 골라 줌(임베딩이 켜져 있으면 유사 검색, 아니면 낱말 검색)
let all = [], cats = {};

const item = (f, open = false) => el('details', {className: 'faq-item', open},
  el('summary', {}, el('span', {className: 'faq-cat'}, f.categoryName), f.question),
  el('p', {}, f.answer));

function show(cat) {
  [...$('#tabs').children].forEach(a => a.classList.toggle('on', a.dataset.cat === cat));
  const list = all.filter(f => !cat || f.categoryCode === cat);
  $('#list').replaceChildren(...list.map(f => item(f)));
}

async function find(q) {
  const box = $('#hits');
  if (!q.trim()) { box.hidden = true; return; }
  const r = await api('GET', '/faqs/search?q=' + encodeURIComponent(q));
  box.hidden = false;
  box.replaceChildren(
    el('div', {className: 'faq-how'}, r.mode === 'VECTOR' ? '뜻이 비슷한 질문' : '낱말이 들어간 질문'),
    ...(r.hits.length ? r.hits.map((h, i) => item(h.faq, i === 0)) : [el('p', {className: 'note'}, '비슷한 질문을 찾지 못했습니다. 아래 목록을 보거나 1:1 문의를 남겨 주세요.')]));
}

(async () => {
  const {me} = await header();
  if (!me) $('#ask').href = 'login.html?next=' + encodeURIComponent('/shop/my-inquiries.html');
  const r = await api('GET', '/faqs');
  all = r.faqs; cats = r.categories;
  $('#tabs').replaceChildren(el('a', {href: '#', 'data-cat': ''}, '전체'),
    ...Object.entries(cats).map(([c, n]) => el('a', {href: '#', 'data-cat': c}, n)));
  $('#tabs').addEventListener('click', e => { const a = e.target.closest('a'); if (!a) return; e.preventDefault(); show(a.dataset.cat); });
  const q0 = new URLSearchParams(location.search).get('q');
  show('');
  if (q0) { $('#q').value = q0; await find(q0); }
  $('#find').addEventListener('submit', e => { e.preventDefault(); find($('#q').value).catch(x => say(x.message)); });
})().catch(e => say(e.message));
