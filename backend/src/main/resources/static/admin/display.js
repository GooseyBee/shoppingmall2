// 관리자 전시(5-10): 카테고리·기획전 만들기·고치기·순서·지우기, 진열 상품 넣기·빼기·순서
// groups: 모든 카테고리·기획전, types: 종류 이름, picked: 고른 묶음 번호, order: 고른 묶음의 진열 상품(화면 순서), statuses: 판매상태 이름
let groups = [], types = {}, picked = null, order = [], statuses = {}, canEdit = false, canDelete = false;
// byId: 번호로 묶음 찾기, depth: 몇 단계 카테고리인지, path: '위 > 아래' 이름
const byId = id => groups.find(g => g.display_group_id === id);
const depth = g => g.parent_display_group_id ? 1 + depth(byId(g.parent_display_group_id)) : 1;
const path = g => (g.parent_display_group_id ? path(byId(g.parent_display_group_id)) + ' > ' : '') + g.display_group_name;
/** 메뉴 순서대로 정렬할 열쇠: 위 단계부터 순번을 이어 붙임 */
const treeKey = g => (g.parent_display_group_id ? treeKey(byId(g.parent_display_group_id)) + '/' : '') + String(g.sort_sequence).padStart(5, '0') + '-' + String(g.display_group_id).padStart(9, '0');
// local: datetime-local 칸에 넣을 모양, val: 칸 글자(비면 null)
const local = s => s ? String(s).slice(0, 16) : '';
const val = s => { const v = $(s).value.trim(); return v === '' ? null : v; };

// 표의 순서 바꾸기 칸(↑↓): 누르면 POST /display-groups/{번호}/move 뒤 목록을 다시 불러옴
function moveBtns(g) {
  const b = (t, d) => el('button', {type: 'button', className: 'small', disabled: !canEdit, onclick: e => act(e.target, async () => {
    await api('POST', `/display-groups/${g.display_group_id}/move`, {direction: d}); await loadGroups();
  })}, t);
  return el('td', {}, b('↑', -1), b('↓', 1));
}

// 표의 이름 칸: 단계만큼 들여 쓰고, 누르면 그 묶음을 고름
function nameCell(g, indent) {
  return el('td', {}, '　'.repeat(indent), el('a', {href: '#', className: picked === g.display_group_id ? 'on' : '', onclick: e => { e.preventDefault(); pick(g.display_group_id); }}, g.display_group_name));
}

// 카테고리·기획전 목록을 불러와(GET /display-groups) 카테고리는 나무 모양으로, 기획전은 기간과 함께 표에 그림
async function loadGroups() {
  const r = await api('GET', '/display-groups');
  groups = r.rows; types = r.types; statuses = {...r.statuses, ...statuses};
  if (!$('#type').options.length) $('#type').replaceChildren(...options(types));
  const cats = [];
  // walk: 위 카테고리부터 아래로 내려가며 표 줄을 만듦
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

// 새로 만들기 상태로 칸을 비움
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

// 묶음 하나를 골라 고치기 칸에 채우고 진열 상품을 불러옴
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

// 고른 묶음의 진열 상품을 불러와(GET /display-groups/{번호}/products) 표를 그림
async function loadProducts() {
  const g = byId(picked);
  $('#groupTitle').textContent = `진열 상품: ${path(g)} (${types[g.display_type_code]})`;
  $('#groupArea').hidden = false;
  const list = await api('GET', `/display-groups/${picked}/products`);
  order = list;
  draw();
}

// 진열 상품 표를 그림: 순서 바꾸기(↑↓, '순서 저장'을 눌러야 저장)·빼기 단추
function draw() {
  $('#products').replaceChildren(...order.map((p, i) => row([i + 1,
    p.image_url ? thumb(p.image_url, 'thumb48') : '',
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

// 상품 하나를 고른 묶음에 진열(맨 뒤에 붙음)
async function addProduct(productId) {
  await api('POST', `/display-groups/${picked}/products`, {productId});
  say('진열했습니다(맨 뒤)', true);
  await loadProducts(); await loadGroups();
}

// 종류를 바꾸면 상위·기간 칸을 다시 정함 / 새로 만들기 단추
$('#type').onchange = fillParents;
$('#new').onclick = blank;
// 저장: 고른 묶음이 있으면 고치고(PUT), 없으면 새로 만듦(POST)
$('#form').addEventListener('submit', e => { e.preventDefault(); act($('#save'), async () => {
  const exh = $('#type').value === 'EXH';
  const body = {displayGroupName: val('#name'), displayTypeCode: $('#type').value, parentDisplayGroupId: exh ? null : (val('#parent') && Number(val('#parent'))),
    displayStartAt: exh ? val('#start') : null, displayEndAt: exh ? val('#end') : null};
  if (picked) { await api('PUT', `/display-groups/${picked}`, body); say('저장했습니다', true); await pick(picked); return; }
  const r = await api('POST', '/display-groups', body);
  say('만들었습니다', true);
  await loadGroups(); await pick(r.displayGroupId);
}); });
// 고른 묶음 지우기(확인 뒤 DELETE)
$('#remove').onclick = () => act($('#remove'), async () => {
  if (!confirmText()) return;
  await api('DELETE', `/display-groups/${picked}`); say('지웠습니다', true); blank();
});
// 지우기 전에 묻는 확인 창
const confirmText = () => window.confirm(path(byId(picked)) + '을(를) 지울까요?');
// 진열 상품 순서 저장(PUT .../products/order)
$('#saveOrder').onclick = () => act($('#saveOrder'), async () => {
  await api('PUT', `/display-groups/${picked}/products/order`, {productIds: order.map(p => p.product_id)}); say('순서를 저장했습니다', true); await loadProducts();
});
// 상품 번호로 바로 진열
$('#addNo').onclick = () => act($('#addNo'), async () => { if (val('#productNo')) await addProduct(Number(val('#productNo'))); });
// 상품 찾기: 이름 등으로 찾아(GET /products) 20개까지 보여 주고 '넣기' 단추를 붙임
$('#find').addEventListener('submit', e => { e.preventDefault(); act($('#find button'), async () => {
  const r = await api('GET', '/products?' + new URLSearchParams({keyword: $('#keyword').value.trim(), page: 1}));
  statuses = {...statuses, ...r.statuses};
  $('#found').replaceChildren(...r.rows.slice(0, 20).map(p => row([p.productId, p.productCode, p.productName, statuses[p.saleStatusCode] || p.saleStatusCode,
    el('td', {}, el('button', {type: 'button', className: 'small', disabled: !canEdit, onclick: ev => act(ev.target, () => addProduct(p.productId))}, '넣기'))])));
  if (!r.rows.length) $('#found').append(el('tr', {}, el('td', {className: 'center'}, '찾은 상품이 없습니다')));
}); });

// 처음 열 때: 위쪽 메뉴를 그리고 권한을 확인한 뒤 목록을 불러오고 새로 만들기 상태로 둠
(async () => {
  const me = await header('전시', 'DISPLAY');
  canEdit = me.full || me.permissions.includes('DISPLAY:EDIT');
  canDelete = me.full || me.permissions.includes('DISPLAY:DELETE');
  for (const s of ['#save', '#saveOrder', '#addNo', '#name', '#type', '#parent', '#start', '#end']) $(s).disabled = !canEdit;
  await loadGroups();
  blank();
})().catch(e => say(e.message));
