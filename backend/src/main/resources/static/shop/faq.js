// FAQ(◆ 2026-12-24): 분류 탭 + 펼침 목록 + 찾기 + 자동완성. 찾기는 서버가 뜻이 비슷한 질문을 골라 줌(임베딩이 켜져 있으면 유사 검색, 아니면 낱말 검색)
// all: 받아 둔 모든 FAQ, cats: 분류 코드 → 이름
let all = [], cats = {};

// FAQ 하나를 펼침 칸(질문 누르면 답이 보임)으로 만듦
const item = (f, open = false) => el('details', {className: 'faq-item', open},
  el('summary', {}, el('span', {className: 'faq-cat'}, f.categoryName), f.question),
  el('p', {}, f.answer));

// 고른 분류 탭을 밝히고 그 분류의 FAQ만 목록에 보여 줌(빈 값이면 전체)
function show(cat) {
  [...$('#tabs').children].forEach(a => a.classList.toggle('on', a.dataset.cat === cat));
  const list = all.filter(f => !cat || f.categoryCode === cat);
  $('#list').replaceChildren(...list.map(f => item(f)));
}

// 찾기: 서버에 비슷한 질문을 물어(GET /faqs/search) 결과 칸에 보여 줌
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
// AC_MAX: 자동완성 최대 개수, AC_WAIT: 서버에 묻기 전 기다리는 시간, norm: 비교용으로 소문자·띄어쓰기·문장부호 뺀 글
const AC_MAX = 8, AC_WAIT = 300;
const norm = t => t.toLowerCase().replace(/[\s?？!.,~·]/g, '');
// acSeq: 최신 요청 번호, acTimer: 기다리는 타이머, acItems: 지금 보이는 후보, acOn: 키보드로 고른 줄
let acSeq = 0, acTimer = null, acItems = [], acOn = -1;

// 받아 둔 FAQ에서 친 글과 맞는 질문을 점수 순으로 골라 돌려줌(위 1번 규칙)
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

// 자동완성 후보 목록을 그림. 서버가 예측해 더한 것(guessed)에는 '뜻이 비슷함' 표시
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

// 위·아래 화살표로 후보 줄 옮기기
function acMove(d) {
  if (!acItems.length) return;
  acOn = (acOn + d + acItems.length) % acItems.length;
  [...$('#ac').children].forEach((li, i) => li.setAttribute('aria-selected', String(i === acOn)));
  $('#q').setAttribute('aria-activedescendant', 'ac' + acOn);
}

// 후보 하나를 고르면 칸에 질문을 넣고 결과 칸에 그 질문을 펼쳐 보여 줌
function acPick(i) {
  const f = acItems[i];
  acClose();
  $('#q').value = f.question;
  const box = $('#hits');
  box.hidden = false;
  box.replaceChildren(el('div', {className: 'faq-how'}, '고른 질문'), item(f, true));
}

// 자동완성 목록 닫기(기다리던 서버 요청도 버림)
function acClose() {
  clearTimeout(acTimer); acSeq++;
  acRender([], '', new Set());
}

// 글을 칠 때마다: 받아 둔 FAQ에서 먼저 찾고, 3개가 안 되면 잠시 뒤 서버 검색으로 채움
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

// 처음 열 때: 위쪽 메뉴, FAQ·분류를 불러와(GET /faqs) 탭과 목록을 그리고 찾기·자동완성 이벤트를 붙임. 주소에 ?q=가 있으면 바로 찾음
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
