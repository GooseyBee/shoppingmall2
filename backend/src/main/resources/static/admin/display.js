// 관리자 전시(5-10): 카테고리·기획전 만들기·고치기·순서·지우기, 진열 상품 넣기·빼기·순서
let groups = [], types = {}, picked = null, order = [], statuses = {}, canEdit = false, canDelete = false;
const byId = id => groups.find(g => g.display_group_id === id);
const depth = g => g.parent_display_group_id ? 1 + depth(byId(g.parent_display_group_id)) : 1;
const path = g => (g.parent_display_group_id ? path(byId(g.parent_display_group_id)) + ' > ' : '') + g.display_group_name;
/** 메뉴 순서대로 정렬할 열쇠: 위 단계부터 순번을 이어 붙임 */
const treeKey = g => (g.parent_display_group_id ? treeKey(byId(g.parent_display_group_id)) + '/' : '') + String(g.sort_sequence).padStart(5, '0') + '-' + String(g.display_group_id).padStart(9, '0');
const local = s => s ? String(s).slice(0, 16) : '';
const val = s => { const v = $(s).value.trim(); return v === '' ? null : v; };

function moveBtns(g) {
  const b = (t, d) => el('button', {type: 'button', className: 'small', disabled: !canEdit, onclick: e => act(e.target, async () => {
    await api('POST', `/display-groups/${g.display_group_id}/move`, {direction: d}); await loadGroups();
  })}, t);
  return el('td', {}, b('↑', -1), b('↓', 1));
}

function nameCell(g, indent) {
  return el('td', {}, '　'.repeat(indent), el('a', {href: '#', className: picked === g.display_group_id ? 'on' : '', onclick: e => { e.preventDefault(); pick(g.display_group_id); }}, g.display_group_name));
}

async function loadGroups() {
  const r = await api('GET', '/display-groups');
  groups = r.rows; types = r.types; statuses = {...r.statuses, ...statuses};
  if (!$('#type').options.length) $('#type').replaceChildren(...options(types));
  const cats = [];
  const walk = (parent, level) => groups.filter(g => g.display_type_code === 'CAT' && (g.parent_display_group_id ?? null) === parent)
    .forEach(g => { cats.push(row([nameCell(g, level), g.product_count, moveBtns(g)])); walk(g.display_group_id, level + 1); });
  walk(null, 0);
  $('#cats').replaceChildren(...cats);
  $('#exhs').replaceChildren(...groups.filter(g => g.display_type_code === 'EXH').map(g => row([nameCell(g, 0),
    [time(g.display_start_at), (g.display_start_at || g.display_end_at) ? ' ~ ' : '', time(g.display_end_at)].join(''), g.product_count, moveBtns(g)])));
  fillParents();
}

/** 상위로 고를 수 있는 카테고리: 2단계까지(그 아래에 하나 더 둘 수 있는 곳) */
function fillParents() {
  const self = picked && byId(picked);
  $('#parent').replaceChildren(el('option', {value: ''}, '없음(맨 위)'), ...groups
    .filter(g => g.display_type_code === 'CAT' && depth(g) < 3 && (!self || g.display_group_id !== self.display_group_id))
    .sort((a, b) => treeKey(a).localeCompare(treeKey(b))).map(g => el('option', {value: g.display_group_id}, path(g))));
  if (self) $('#parent').value = self.parent_display_group_id ?? '';
  const exh = $('#type').value === 'EXH';
  $('#parentRow').hidden = exh;
  $('#periodRow').hidden = !exh;
}

function blank() {
  picked = null;
  $('#formTitle').textContent = '새로 만들기';
  $('#type').disabled = !canEdit;
  for (const s of ['#name', '#start', '#end']) $(s).value = '';
  $('#remove').hidden = true;
  $('#groupArea').hidden = true;
  $('#groupTitle').textContent = '진열 상품';
  fillParents();
  loadGroups();
}

async function pick(id) {
  picked = id;
  const g = byId(id);
  $('#formTitle').textContent = '고치기: ' + path(g);
  $('#type').value = g.display_type_code; $('#type').disabled = true;
  $('#name').value = g.display_group_name;
  $('#start').value = local(g.display_start_at); $('#end').value = local(g.display_end_at);
  $('#remove').hidden = !canDelete;
  fillParents();
  await loadGroups();
  await loadProducts();
}

async function loadProducts() {
  const g = byId(picked);
  $('#groupTitle').textContent = `진열 상품: ${path(g)} (${types[g.display_type_code]})`;
  $('#groupArea').hidden = false;
  const list = await api('GET', `/display-groups/${picked}/products`);
  order = list;
  draw();
}

function draw() {
  $('#products').replaceChildren(...order.map((p, i) => row([i + 1,
    p.image_url ? el('img', {src: p.image_url, alt: '', className: 'thumb48'}) : '',
    p.product_code, el('a', {href: 'product.html?id=' + p.product_id}, p.product_name), statuses[p.sale_status_code] || p.sale_status_code,
    el('td', {},
      el('button', {type: 'button', className: 'small', disabled: !canEdit || i === 0, onclick: () => { [order[i - 1], order[i]] = [order[i], order[i - 1]]; draw(); }}, '↑'),
      el('button', {type: 'button', className: 'small', disabled: !canEdit || i === order.length - 1, onclick: () => { [order[i + 1], order[i]] = [order[i], order[i + 1]]; draw(); }}, '↓'),
      p.is_representative ? el('span', {className: 'note'}, ' 대표 카테고리 ') : '',
      el('button', {type: 'button', className: 'small', disabled: !canDelete, onclick: e => act(e.target, async () => {
        await api('DELETE', `/display-groups/${picked}/products/${p.product_id}`); say('진열에서 뺐습니다', true); await loadProducts(); await loadGroups();
      })}, '빼기'))])));
  if (!order.length) $('#products').append(el('tr', {}, el('td', {colSpan: 6, className: 'center'}, '진열한 상품이 없습니다')));
}

async function addProduct(productId) {
  await api('POST', `/display-groups/${picked}/products`, {productId});
  say('진열했습니다(맨 뒤)', true);
  await loadProducts(); await loadGroups();
}

$('#type').onchange = fillParents;
$('#new').onclick = blank;
$('#form').addEventListener('submit', e => { e.preventDefault(); act($('#save'), async () => {
  const exh = $('#type').value === 'EXH';
  const body = {displayGroupName: val('#name'), displayTypeCode: $('#type').value, parentDisplayGroupId: exh ? null : (val('#parent') && Number(val('#parent'))),
    displayStartAt: exh ? val('#start') : null, displayEndAt: exh ? val('#end') : null};
  if (picked) { await api('PUT', `/display-groups/${picked}`, body); say('저장했습니다', true); await pick(picked); return; }
  const r = await api('POST', '/display-groups', body);
  say('만들었습니다', true);
  await loadGroups(); await pick(r.displayGroupId);
}); });
$('#remove').onclick = () => act($('#remove'), async () => {
  if (!confirmText()) return;
  await api('DELETE', `/display-groups/${picked}`); say('지웠습니다', true); blank();
});
const confirmText = () => window.confirm(path(byId(picked)) + '을(를) 지울까요?');
$('#saveOrder').onclick = () => act($('#saveOrder'), async () => {
  await api('PUT', `/display-groups/${picked}/products/order`, {productIds: order.map(p => p.product_id)}); say('순서를 저장했습니다', true); await loadProducts();
});
$('#addNo').onclick = () => act($('#addNo'), async () => { if (val('#productNo')) await addProduct(Number(val('#productNo'))); });
$('#find').addEventListener('submit', e => { e.preventDefault(); act($('#find button'), async () => {
  const r = await api('GET', '/products?' + new URLSearchParams({keyword: $('#keyword').value.trim(), page: 1}));
  statuses = {...statuses, ...r.statuses};
  $('#found').replaceChildren(...r.rows.slice(0, 20).map(p => row([p.productId, p.productCode, p.productName, statuses[p.saleStatusCode] || p.saleStatusCode,
    el('td', {}, el('button', {type: 'button', className: 'small', disabled: !canEdit, onclick: ev => act(ev.target, () => addProduct(p.productId))}, '넣기'))])));
  if (!r.rows.length) $('#found').append(el('tr', {}, el('td', {className: 'center'}, '찾은 상품이 없습니다')));
}); });

(async () => {
  const me = await header('전시', 'DISPLAY');
  canEdit = me.full || me.permissions.includes('DISPLAY:EDIT');
  canDelete = me.full || me.permissions.includes('DISPLAY:DELETE');
  for (const s of ['#save', '#saveOrder', '#addNo', '#name', '#type', '#parent', '#start', '#end']) $(s).disabled = !canEdit;
  await loadGroups();
  blank();
})().catch(e => say(e.message));
