// 상품 목록(5-14, 상품 화면 PDF '상품 목록'): 정렬, 색상, 품절 빼기
// g: 주소의 메뉴(카테고리·기획전) 번호, all: 그 메뉴의 모든 상품
const g = Number(param('g'));
let all = [];

// 카테고리 나무(tree)에서 번호 id를 찾아 맨 위부터 그곳까지의 길을 돌려줌(없으면 null)
function find(tree, id, path = []) {
  for (const n of tree) {
    if (n.displayGroupId === id) return [...path, n];
    const r = find(n.children || [], id, [...path, n]);
    if (r) return r;
  }
  return null;
}

/**
 * 기본 순서일 때 영상 있는 상품을 사진 상품 사이에 섞음(2026-12-21 사용자 "랜덤으로 두개/세개에 한번씩 동영상" ◆):
 * 사진 1~2장 뒤에 영상 하나(둘째·셋째 칸마다). 가로로 넓은 칸(5칸마다 셋째)은 세로 영상이 잘려서 피함.
 * 같은 목록은 열 때마다 같은 자리(메뉴 번호로 정한 난수). 영상이 떨어지면 나머지는 원래 순서 그대로
 */
function spread(cards) {
  const vid = cards.filter(c => c.videoUrl), pho = cards.filter(c => !c.videoUrl);
  if (!vid.length || !pho.length) return cards;
  let seed = g * 2654435761 % 4294967296;
  const rnd = () => (seed = (seed * 1664525 + 1013904223) % 4294967296) / 4294967296;
  const out = [];
  while (vid.length && pho.length) {
    for (let k = rnd() < .5 ? 1 : 2; k > 0 && pho.length; k--) out.push(pho.shift());
    if ((out.length + 1) % 5 === 3 && pho.length) out.push(pho.shift());   // 넓은 칸 피하기
    out.push(vid.shift());
  }
  return [...out, ...vid, ...pho];
}

// 정렬·품절 빼기·색상 조건으로 상품을 불러와(GET /display-groups/{g}/products) 카드로 보여 주고 개수를 적음
async function load() {
  const q = new URLSearchParams({sort: $('#sort').value, excludeSoldOut: $('#excludeSoldOut').checked});
  document.querySelectorAll('#colors input:checked').forEach(c => q.append('color', c.value));
  const cards = await api('GET', `/display-groups/${g}/products?` + q);
  const shown = $('#sort').value === $('#sort').options[0].value ? spread(cards) : cards;
  $('#rows').replaceChildren(...shown.map(card));
  reveal($('#rows').children);
  if (!cards.length) $('#rows').append(el('p', {className: 'note'}, '상품이 없습니다'));
  $('#count').textContent = `상품 ${cards.length}개`;
}

// 처음 열 때: 위쪽 메뉴, 제목, 왼쪽 하위 메뉴, 색상 고르기 칸을 그리고 조건이 바뀌면 다시 불러오게 함
(async () => {
  const {cats, exh} = await header();
  const path = find(cats, g) || (exh.find(x => x.displayGroupId === g) ? [{displayGroupName: '기획전'}, exh.find(x => x.displayGroupId === g)] : null);
  if (!path) { say('없는 메뉴입니다'); return; }
  const here = path[path.length - 1];
  document.title = here.displayGroupName + ' | ORAE';
  $('#title').textContent = here.displayGroupName;
  // 왼쪽 하위 메뉴(디자인 C, Our Legacy 배치): 같은 맨 위 카테고리 아래 전부(맨 위는 'ALL'), 기획전이면 기획전들 ◆
  const top = path[0];
  const flat = n => [n, ...(n.children || []).flatMap(flat)];
  const items = top.displayGroupId ? flat(top).map((n, i) => [n, i === 0 ? 'ALL ' + n.displayGroupName : n.displayGroupName]) : exh.map(n => [n, n.displayGroupName]);
  $('#subnav').replaceChildren(...items.map(([n, label]) => el('a', {href: 'list.html?g=' + n.displayGroupId, className: n.displayGroupId === g ? 'on' : ''}, label)));
  all = await api('GET', `/display-groups/${g}/products`);
  const colors = new Map();
  all.forEach(c => (c.colors || []).forEach(x => colors.set(x.code, x.name || x.code)));
  $('#colors').replaceChildren(...[...colors].map(([code, name]) => el('label', {}, el('input', {type: 'checkbox', value: code}), ' ' + name + ' ')));
  $('#find').addEventListener('change', () => load().catch(e => say(e.message)));
  await load();
})().catch(e => say(e.message));

// 필터·정렬은 단추를 눌렀을 때만 펼침(왼쪽 칸 안에서) ◆
$('#filterBtn').addEventListener('click', e => { const f = $('#find'); f.hidden = !f.hidden; e.currentTarget.setAttribute('aria-expanded', String(!f.hidden)); });
