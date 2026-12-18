let editing = null;

function fill(c) {
  editing = c ? c.carrierId : null;
  $('#formTitle').textContent = c ? '택배사 고치기' : '택배사 등록';
  $('#name').value = c ? c.name : '';
  $('#code').value = c ? c.providerCode : '';
  $('#url').value = c ? c.lookupUrl || '' : '';
  $('#used').checked = c ? c.used : true;
  $('#reset').hidden = !c;
}

async function load(canEdit) {
  const list = await api('GET', '/carriers');
  $('#rows').replaceChildren(...list.map(c => row([c.name, c.providerCode, el('td', {style: 'word-break:break-all'}, c.lookupUrl || ''), c.used ? '사용' : '사용 안 함',
    ...(canEdit ? [el('td', {}, el('button', {className: 'small', onclick: () => { fill(c); $('#edit').scrollIntoView({block: 'center'}); $('#name').focus(); }}, '고치기'))] : [])])));
}

$('#reset').onclick = () => fill(null);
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
(async () => {
  const me = await header('택배사', 'DELIVERY'), canEdit = me.full || me.permissions.includes('DELIVERY:EDIT');
  $('#edit').hidden = $('#todo').hidden = !canEdit;
  await load(canEdit);
})().catch(e => say(e.message));
