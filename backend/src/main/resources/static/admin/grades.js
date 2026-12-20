// 관리자 등급 기준(5-25 ◆, CUS-06): 등급 보기·고치기·추가, 지금 산정
let canEdit = false;

function line(g) {
  const inp = (v, attrs) => { const i = el('input', Object.assign({disabled: !canEdit}, attrs)); i.value = v ?? ''; return i; };
  const name = inp(g && g.member_grade_name, {maxLength: 100, 'aria-label': '등급 이름', style: 'width:8em'});
  const min = inp(g ? g.minimum_purchase_amount : '', {type: 'number', min: 0, step: 1000, 'aria-label': '최소 구매 금액', style: 'width:9em'});
  const months = inp(g && g.calculation_month_count, {type: 'number', min: 1, max: 60, 'aria-label': '산정 개월', style: 'width:5em'});
  const rate = inp(g ? g.extra_point_rate : '', {type: 'number', min: 0, max: 20, step: 0.1, 'aria-label': '추가 적립률', style: 'width:5em'});
  const sort = inp(g ? g.sort_sequence : '', {type: 'number', min: 0, max: 999, 'aria-label': '순번', style: 'width:4em'});
  const used = el('input', {type: 'checkbox', checked: g ? !!g.is_used : true, disabled: !canEdit, 'aria-label': '사용'});
  const save = canEdit && el('button', {className: 'small', onclick: () => act(save, async () => {
    const body = {name: name.value.trim(), minimumPurchaseAmount: min.value === '' ? null : Number(min.value), calculationMonthCount: months.value === '' ? null : Number(months.value),
      extraPointRate: rate.value === '' ? null : Number(rate.value), sortSequence: sort.value === '' ? null : Number(sort.value), used: used.checked};
    if (g) await api('PUT', '/member-grades/' + g.member_grade_id, body); else await api('POST', '/member-grades', body);
    say('저장했습니다. 회원 등급은 다음 산정 때 바뀝니다', true);
    await load();
  })}, g ? '저장' : '추가');
  return row([name, min, months, rate, sort, used, g ? g.member_count + '명' : '(새 등급)', save || '']);
}

async function load() {
  const list = await api('GET', '/member-grades');
  $('#rows').replaceChildren(...list.map(line), ...(canEdit ? [line(null)] : []));
}

$('#calc').onclick = () => act($('#calc'), async () => {
  const r = await api('POST', '/member-grades/calculate');
  say(`산정했습니다: 회원 ${r.checked}명 중 오름 ${r.up}명, 내림 ${r.down}명`, true);
  await load();
});
(async () => {
  const me = await header('등급 기준', 'MEMBER');
  canEdit = me.full || me.permissions.includes('MEMBER:EDIT');
  $('#calcBox').hidden = !canEdit;
  await load();
})().catch(e => say(e.message));
