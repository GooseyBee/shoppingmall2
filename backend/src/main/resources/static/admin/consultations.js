// 관리자 상담·1:1 문의(5-24 ◆, CSQ-01·02): 끝나지 않은 것 먼저, 답변·상태 바꾸기, 전화·채팅·이메일 적기
// METHOD: 상담 방법 이름, STATUS: 상담 상태 이름
const METHOD = {PHONE: '전화', CHAT: '채팅', EMAIL: '이메일', BOARD: '게시판'}, STATUS = {RECEIVED: '접수', IN_PROGRESS: '처리중', DONE: '완료'};
let canEdit = false;
// 칸 값을 숫자로(비면 null)
const num = id => $(id).value ? Number($(id).value) : null;

/** 답변·상태 창: 상태를 고르고 답변을 적음(비우면 앞 답변 그대로) */
function answerDialog(x) {
  return new Promise(done => {
    const st = el('select', {id: 'aStatus'}, Object.entries(STATUS).map(([v, t]) => el('option', {value: v, selected: v === (x.consultation_status_code === 'RECEIVED' ? 'DONE' : x.consultation_status_code)}, t)));
    const text = el('textarea', {id: 'aText', maxLength: 2000, rows: 5});
    text.value = x.consultation_answer_content || '';
    const d = el('dialog', {}, el('h2', {}, x.consultation_title), el('p', {}, x.consultation_content),
      el('label', {htmlFor: 'aStatus'}, '상태 '), st, el('br'), el('label', {htmlFor: 'aText'}, '답변' + (x.consultation_method_code === 'BOARD' ? '(손님에게 보임)' : '')), text,
      el('div', {className: 'row'}, el('button', {className: 'main', onclick: () => d.close('ok')}, '저장'), el('button', {onclick: () => d.close('')}, '취소')));
    d.addEventListener('close', () => { d.remove(); done(d.returnValue === 'ok' ? {status: st.value, answer: text.value.trim() || null} : null); });
    document.body.append(d);
    d.showModal();
  });
}

// 조건(상태·방법·회원·주문)으로 상담을 쪽 단위로 불러와(GET /consultations) 표를 그림. 줄마다 '답변·상태' 단추
async function load(page = 1) {
  const q = new URLSearchParams({page});
  for (const [k, id] of [['status', '#status'], ['method', '#method'], ['memberId', '#fMember'], ['orderId', '#fOrder']]) if ($(id).value) q.set(k, $(id).value);
  const r = await api('GET', '/consultations?' + q);
  $('#rows').replaceChildren(...r.rows.map(x => {
    const b = canEdit && el('button', {className: 'small', onclick: () => act(b, async () => {
      const a = await answerDialog(x);
      if (!a) return;
      await api('POST', `/consultations/${x.consultation_id}/answer`, a);
      say('저장했습니다', true);
      await load(page);
    })}, '답변·상태');
    return row([time(x.consultation_received_at), METHOD[x.consultation_method_code],
      x.member_id ? el('a', {href: 'member.html?id=' + x.member_id}, '회원 ' + x.member_id   /* 목록에는 이름을 보이지 않음(이름은 암호문, 5-17과 같게) ◆ */) : '모름',
      x.order_id ? el('a', {href: 'order.html?id=' + x.order_id}, x.order_number) : '',
      el('div', {}, el('b', {}, x.consultation_title), el('div', {}, x.consultation_content)),
      x.consultation_answer_content ? `${x.consultation_answer_content} (${x.handler_admin_name || ''} · ${time(x.consultation_answered_at)})` : '',
      STATUS[x.consultation_status_code] + (x.consultation_answer_content || !x.handler_admin_name ? '' : ` · ${x.handler_admin_name}`), b || '']);
  }));
  if (!r.rows.length) $('#rows').append(el('tr', {}, el('td', {colSpan: 8, className: 'center'}, '상담이 없습니다')));
  pager($('#pages'), r, load);
}

// 찾기 단추·상태/방법을 바꾸면 첫 쪽부터 다시 불러옴
$('#find').onclick = () => load(1).catch(e => say(e.message));
for (const id of ['#status', '#method']) $(id).addEventListener('change', () => load(1).catch(e => say(e.message)));
// 새 상담 적기(POST /consultations) 뒤 칸을 비우고 다시 불러옴
$('#nSave').onclick = () => act($('#nSave'), async () => {
  await api('POST', '/consultations', {method: $('#nMethod').value, memberId: num('#nMember'), orderId: num('#nOrder'), title: $('#nTitle').value.trim(), content: $('#nContent').value.trim()});
  for (const id of ['#nMember', '#nOrder', '#nTitle', '#nContent']) $(id).value = '';
  say('상담을 적었습니다', true);
  await load(1);
});
// 처음 열 때: 위쪽 메뉴, 권한 확인, 주소에 회원·주문 번호가 있으면 그 조건으로 불러옴
(async () => {
  const me = await header('상담·1:1 문의', 'INQUIRY');
  canEdit = me.full || me.permissions.includes('INQUIRY:EDIT');
  $('#newBox').hidden = !canEdit;
  const p = new URLSearchParams(location.search);
  if (p.get('member')) { $('#fMember').value = p.get('member'); $('#status').value = ''; }
  if (p.get('order')) { $('#fOrder').value = p.get('order'); $('#status').value = ''; }
  await load();
})().catch(e => say(e.message));
