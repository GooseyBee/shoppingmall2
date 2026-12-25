// 배송지 관리(5-16, 고객 화면 PDF '배송지 관리'): 목록, 추가·고치기, 기본으로, 지우기
// 고치는 중인 배송지 번호(없으면 새 배송지)
let editing = null;

// 배송지 쓰기 칸을 그림(a가 있으면 그 값으로). 저장하면 고치기(PUT) 또는 새로 더하기(POST)
function form(a = {}) {
  const name = el('input', {value: a.addressName || '', placeholder: '예: 집'}), rf = recipientForm(a);
  rf.inputs.deliveryMessage.closest('.row').remove();
  const def = el('input', {type: 'checkbox', checked: !!a.isDefault});
  const save = el('button', {className: 'main', onclick: () => act(save, async () => {
    const r = rf.get();
    const body = {addressName: name.value.trim() || null, recipientName: r.name, recipientMobilePhone: r.mobilePhone, recipientPhone: r.phone, postalCode: r.postalCode, baseAddress: r.baseAddress, detailAddress: r.detailAddress, makeDefault: def.checked};
    if (editing) await api('PUT', '/members/me/addresses/' + editing, body); else await api('POST', '/members/me/addresses', body);
    editing = null; say('저장했습니다', true); await load();
  })}, '저장');
  $('#formTitle').textContent = editing ? '배송지 고치기' : '새 배송지';
  $('#form').replaceChildren(field('배송지 이름', name), rf.box, el('label', {}, def, ' 기본 배송지로'), el('div', {className: 'tools'}, save, editing && el('button', {onclick: () => { editing = null; form(); }}, '새로 쓰기')));
}

// 내 배송지 목록을 불러와(GET /members/me/addresses) 고치기·기본으로·지우기 단추와 함께 보여 줌
async function load() {
  const list = await api('GET', '/members/me/addresses');
  $('#list').replaceChildren(...list.map(a => el('div', {className: 'box'}, el('b', {}, (a.addressName || '배송지') + (a.isDefault ? ' (기본)' : '')), el('div', {}, `${a.recipientName} · ${a.recipientMobilePhone}`),
    el('div', {}, `(${a.postalCode}) ${a.baseAddress} ${a.detailAddress || ''}`), el('div', {className: 'tools'},
      el('button', {onclick: () => { editing = a.addressId; form(a); }}, '고치기'),
      !a.isDefault && el('button', {onclick: async () => { try { await api('POST', `/members/me/addresses/${a.addressId}/default`); await load(); } catch (e) { say(e.message); } }}, '기본으로'),
      el('button', {onclick: async () => { try { await api('DELETE', '/members/me/addresses/' + a.addressId); await load(); } catch (e) { say(e.message); } }}, '지우기')))));
  if (!list.length) $('#list').append(el('p', {className: 'note'}, '저장한 배송지가 없습니다'));
  if (!editing) form();
}
// 처음 열 때: 로그인을 확인하고 위쪽 메뉴를 그린 뒤 목록을 보여 줌
(async () => { await needLogin(); await header(); await load(); })().catch(e => say(e.message));
