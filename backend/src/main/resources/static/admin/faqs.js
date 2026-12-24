// 관리자 FAQ(◆ 2026-12-24, 상담 메뉴): 쓰기·고치기·숨기기. 지우지 않고 숨김(손님 화면·검색·AI 상담에서 빠짐)
let canEdit = false, data = null, editing = null;

function fillForm(f) {
  editing = f ? f.faqId : null;
  $('#formTitle').textContent = f ? 'FAQ 고치기' : '새 FAQ';
  $('#cat').value = f ? f.categoryCode : 'ORDER';
  $('#order').value = f ? f.displayOrder : 0;
  $('#shown').checked = f ? f.displayed : true;
  $('#q').value = f ? f.question : '';
  $('#a').value = f ? f.answer : '';
  $('#sim').value = f ? f.similarQuestions.join('\n') : '';
  if (f) $('#form').scrollIntoView({behavior: 'smooth'});
}

async function load() {
  data = await api('GET', '/faqs');
  if (!$('#cat').options.length) {
    $('#cat').replaceChildren(...options(data.categories));
    $('#view').replaceChildren(...options(data.categories, '모두'));
    $('#slots').textContent = '답에 쓸 수 있는 정책 자리(지금 값): ' + Object.entries(data.slots).map(([k, v]) => `{${k}} = ${v}`).join(', ');
  }
  const v = $('#view').value;
  const list = data.faqs.filter(f => !v || f.categoryCode === v);
  $('#rows').replaceChildren(...list.map(f => {
    const edit = canEdit && el('button', {className: 'small', onclick: () => fillForm(f)}, '고치기');
    const hide = canEdit && el('button', {className: 'small', onclick: () => act(hide, async () => {
      await api('PUT', '/faqs/' + f.faqId, {...pick(f), displayed: !f.displayed});
      say(f.displayed ? '숨겼습니다' : '다시 보이게 했습니다', true);
      await load();
    })}, f.displayed ? '숨기기' : '보이기');
    return row([f.categoryName, f.displayOrder, f.question, f.similarQuestions.join(', '), f.answer.length > 60 ? f.answer.slice(0, 60) + '…' : f.answer, f.displayed ? '보임' : '숨김',
      el('span', {}, edit || '', ' ', hide || '')]);
  }));
  if (!list.length) $('#rows').append(el('tr', {}, el('td', {colSpan: 7, className: 'center'}, 'FAQ가 없습니다')));
}

const pick = f => ({categoryCode: f.categoryCode, question: f.question, answer: f.answer, displayOrder: f.displayOrder, displayed: f.displayed});   // 같은 뜻 다른 말은 안 보내면 그대로

$('#form').addEventListener('submit', e => {
  e.preventDefault();
  act($('#save'), async () => {
    const body = {categoryCode: $('#cat').value, question: $('#q').value, answer: $('#a').value, displayOrder: Number($('#order').value), displayed: $('#shown').checked,
      similarQuestions: $('#sim').value.split('\n').map(x => x.trim()).filter(Boolean)};
    if (editing) await api('PUT', '/faqs/' + editing, body); else await api('POST', '/faqs', body);
    say(editing ? '고쳤습니다' : '새 FAQ를 올렸습니다', true);
    fillForm(null);
    await load();
  });
});
$('#cancel').addEventListener('click', () => fillForm(null));
$('#view').addEventListener('change', () => load().catch(e => say(e.message)));
(async () => {
  const me = await header('FAQ', 'INQUIRY');
  canEdit = me.full || me.permissions.includes('INQUIRY:EDIT');
  $('#form').hidden = !canEdit;
  await load();
})().catch(e => say(e.message));
