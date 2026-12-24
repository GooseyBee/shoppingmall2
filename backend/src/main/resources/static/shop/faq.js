// FAQ(◆ 2026-12-24): 분류 탭 + 펼침 목록 + 찾기 + 자동완성. 찾기는 서버가 뜻이 비슷한 질문을 골라 줌(임베딩이 켜져 있으면 유사 검색, 아니면 낱말 검색)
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

// ───────── 자동완성(◆ 2026-12-24 사용자 "자동완성기능 추가 예측해서") ─────────
// 1) 치는 동안 바로: 받아 둔 FAQ의 질문·같은 뜻 다른 말에 친 글이 들어 있으면(띄어쓰기 무시) 질문 앞부분 일치 > 질문 안 > 다른 말 순으로 8개까지
// 2) 그래서 3개가 안 되면 0.3초 쉰 뒤 서버 유사 검색(뜻으로 예측)으로 채움. 늦게 온 옛 답은 버림
const AC_MAX = 8, AC_WAIT = 300;
const norm = t => t.toLowerCase().replace(/[\s?？!.,~·]/g, '');
let acSeq = 0, acTimer = null, acItems = [], acOn = -1;

function localMatches(q) {
  const n = norm(q), words = q.trim().split(/\s+/).map(norm).filter(Boolean);
  if (!n) return [];
  return all.map(f => {
    const qn = norm(f.question), sims = (f.similarQuestions || []).map(norm);
    let score = 0;
    if (qn.startsWith(n)) score = 4;
    else if (qn.includes(n)) score = 3;
    else if (sims.some(s => s.includes(n))) score = 2;
    else if (words.length > 1 && words.every(w => qn.includes(w) || sims.some(s => s.includes(w)))) score = 1;
    return {f, score};
  }).filter(x => x.score).sort((a, b) => b.score - a.score || a.f.question.length - b.f.question.length).slice(0, AC_MAX).map(x => x.f);
}

/** 질문 글에서 친 글과 같은 부분을 굵게(띄어쓰기는 무시하고 맞춤) */
function marked(text, q) {
  const n = norm(q);
  if (!n) return [text];
  const idx = [], chars = [...text];
  let flat = '';
  chars.forEach((c, i) => { if (norm(c)) { idx.push(i); flat += c.toLowerCase(); } });
  const at = flat.indexOf(n);
  if (at < 0) return [text];
  const from = idx[at], to = idx[at + n.length - 1] + 1;
  return [chars.slice(0, from).join(''), el('mark', {}, chars.slice(from, to).join('')), chars.slice(to).join('')];
}

function acRender(list, q, guessed) {
  const box = $('#ac'), input = $('#q');
  acItems = list; acOn = -1;
  input.removeAttribute('aria-activedescendant');
  if (!list.length) { box.hidden = true; input.setAttribute('aria-expanded', 'false'); return; }
  box.replaceChildren(...list.map((f, i) => el('li', {id: 'ac' + i, role: 'option', 'aria-selected': 'false',
      onmousedown: e => { e.preventDefault(); acPick(i); }},
    el('span', {className: 'faq-cat'}, f.categoryName), el('span', {}, ...marked(f.question, q)),
    guessed.has(f.faqId) ? el('small', {}, '뜻이 비슷함') : '')));
  box.hidden = false; input.setAttribute('aria-expanded', 'true');
}

function acMove(d) {
  if (!acItems.length) return;
  acOn = (acOn + d + acItems.length) % acItems.length;
  [...$('#ac').children].forEach((li, i) => li.setAttribute('aria-selected', String(i === acOn)));
  $('#q').setAttribute('aria-activedescendant', 'ac' + acOn);
}

function acPick(i) {
  const f = acItems[i];
  acClose();
  $('#q').value = f.question;
  const box = $('#hits');
  box.hidden = false;
  box.replaceChildren(el('div', {className: 'faq-how'}, '고른 질문'), item(f, true));
}

function acClose() {
  clearTimeout(acTimer); acSeq++;
  acRender([], '', new Set());
}

function acInput() {
  const q = $('#q').value, seq = ++acSeq;
  clearTimeout(acTimer);
  const local = localMatches(q);
  acRender(local, q, new Set());
  if (local.length >= 3 || norm(q).length < 2) return;
  acTimer = setTimeout(async () => {
    const r = await api('GET', '/faqs/search?q=' + encodeURIComponent(q)).catch(() => null);
    if (!r || seq !== acSeq) return;
    const have = new Set(local.map(f => f.faqId));
    const more = r.hits.map(h => h.faq).filter(f => !have.has(f.faqId));
    acRender([...local, ...more].slice(0, AC_MAX), q, new Set(more.map(f => f.faqId)));
  }, AC_WAIT);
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
  $('#find').addEventListener('submit', e => {
    e.preventDefault();
    if (acOn >= 0) { acPick(acOn); return; }
    acClose(); find($('#q').value).catch(x => say(x.message));
  });
  $('#q').addEventListener('input', acInput);
  $('#q').addEventListener('keydown', e => {
    if (e.key === 'ArrowDown') { e.preventDefault(); acMove(1); }
    else if (e.key === 'ArrowUp') { e.preventDefault(); acMove(-1); }
    else if (e.key === 'Escape') acClose();
  });
  $('#q').addEventListener('blur', () => setTimeout(acClose, 100));
})().catch(e => say(e.message));
