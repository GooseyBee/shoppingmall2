// 관리자 택배사 화면: 택배사 목록, 등록·고치기(이름·코드·조회 주소·사용)
// editing: 고치는 중인 택배사 번호(없으면 새 등록)
let editing = null;

// 입력 칸을 채움: c가 있으면 그 택배사 고치기로, 없으면 새 등록으로 비움
function fill(c) {
  editing = c ? c.carrierId : null;
  $('#formTitle').textContent = c ? '택배사 고치기' : '택배사 등록';
  $('#name').value = c ? c.name : '';
  $('#code').value = c ? c.providerCode : '';
  $('#url').value = c ? c.lookupUrl || '' : '';
  $('#used').checked = c ? c.used : true;
  $('#reset').hidden = !c;
}

// 택배사 목록을 불러와(GET /carriers) 표를 그림. 수정 권한이 있으면 '고치기' 단추
async function load(canEdit) {
  const list = await api('GET', '/carriers');
  $('#rows').replaceChildren(...list.map(c => row([c.name, c.providerCode, el('td', {style: 'word-break:break-all'}, c.lookupUrl || ''), c.used ? '사용' : '사용 안 함',
    ...(canEdit ? [el('td', {}, el('button', {className: 'small', onclick: () => { fill(c); $('#edit').scrollIntoView({block: 'center'}); $('#name').focus(); }}, '고치기'))] : [])])));
}

// 새로 등록으로 되돌리기
$('#reset').onclick = () => fill(null);
// 저장: 고치는 중이면 PUT /carriers/{번호}, 아니면 POST /carriers
$('#edit').addEventListener('submit', e => {
  e.preventDefault();
  act($('#edit button'), async () => {
    const c = {name: $('#name').value, providerCode: $('#code').value, lookupUrl: $('#url').value, used: $('#used').checked};
    await api(editing ? 'PUT' : 'POST', '/carriers' + (editing ? '/' + editing : ''), c);
    say(`${c.name.trim()}: ${editing ? '고쳤습니다' : '등록했습니다'}`, true);
    fill(null);
    await load(true);
  }).then(() => $('#msg').scrollIntoView({block: 'center'}));
});
// 처음 열 때: 위쪽 메뉴, 권한 확인 뒤 불러옴
(async () => {
  const me = await header('택배사', 'DELIVERY'), canEdit = me.full || me.permissions.includes('DELIVERY:EDIT');
  $('#edit').hidden = $('#todo').hidden = !canEdit;
  await load(canEdit);
})().catch(e => say(e.message));
