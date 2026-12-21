// 상품 목록(5-14, 상품 화면 PDF '상품 목록'): 정렬, 색상, 품절 빼기
const g = Number(param('g'));
let all = [];

function find(tree, id, path = []) {
  for (const n of tree) {
    if (n.displayGroupId === id) return [...path, n];
    const r = find(n.children || [], id, [...path, n]);
    if (r) return r;
  }
  return null;
}

async function load() {
  const q = new URLSearchParams({sort: $('#sort').value, excludeSoldOut: $('#excludeSoldOut').checked});
  document.querySelectorAll('#colors input:checked').forEach(c => q.append('color', c.value));
  const cards = await api('GET', `/display-groups/${g}/products?` + q);
  $('#rows').replaceChildren(...cards.map(card));
  if (!cards.length) $('#rows').append(el('p', {className: 'note'}, '상품이 없습니다'));
  $('#count').textContent = `${cards.length}개`;
}

(async () => {
  const {cats, exh} = await header();
  const path = find(cats, g) || (exh.find(x => x.displayGroupId === g) ? [{displayGroupName: '기획전'}, exh.find(x => x.displayGroupId === g)] : null);
  if (!path) { say('없는 메뉴입니다'); return; }
  const here = path[path.length - 1];
  document.title = here.displayGroupName + ' | ORAE';
  $('#title').textContent = here.displayGroupName;
  $('#crumb').replaceChildren('홈', ...path.slice(0, -1).map(p => ' › ' + p.displayGroupName));
  all = await api('GET', `/display-groups/${g}/products`);
  const colors = new Map();
  all.forEach(c => (c.colors || []).forEach(x => colors.set(x.code, x.name || x.code)));
  $('#colors').replaceChildren(...[...colors].map(([code, name]) => el('label', {}, el('input', {type: 'checkbox', value: code}), ' ' + name + ' ')));
  $('#find').addEventListener('change', () => load().catch(e => say(e.message)));
  await load();
})().catch(e => say(e.message));

// 필터·정렬은 단추를 눌렀을 때만 펼침(디자인 B 2026-12-21: 상품이 위쪽 메뉴 바로 아래부터 보이게) ◆
$('#filterBtn').addEventListener('click', e => { const f = $('#find'); f.hidden = !f.hidden; e.currentTarget.setAttribute('aria-expanded', String(!f.hidden)); });
