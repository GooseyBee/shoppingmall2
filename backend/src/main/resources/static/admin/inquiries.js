// 관리자 상품 문의(5-24 ◆, 상담 메뉴): 답변대기 먼저, 답변 쓰기·고쳐 쓰기
let canEdit = false;

// 보기 조건으로 상품 문의를 쪽 단위로 불러와(GET /inquiries) 표를 그림. 줄마다 답변하기(고치기) 단추
async function load(page = 1) {
  const q = new URLSearchParams({page});
  if ($('#view').value) q.set('view', $('#view').value);
  const r = await api('GET', '/inquiries?' + q);
  $('#rows').replaceChildren(...r.rows.map(x => {
    const b = canEdit && el('button', {className: 'small', onclick: () => act(b, async () => {
      const answer = await ask('상품 문의 답변', x.inquiry_content, '답변', true);
      if (answer === null) return;
      await api('POST', `/inquiries/${x.product_inquiry_id}/answer`, {answer});
      say('답변을 남겼습니다', true);
      await load(page);
    })}, x.inquiry_answered_at ? '답변 고치기' : '답변하기');
    return row([time(x.inquiry_written_at), x.product_name, el('a', {href: 'member.html?id=' + x.member_id}, '회원 ' + x.member_id),
      (x.is_inquiry_secret ? '🔒 ' : '') + x.inquiry_content,
      x.inquiry_answered_at ? `${x.inquiry_answer_content} (${x.answer_admin_name || ''} · ${time(x.inquiry_answered_at)})` : '답변대기', b || '']);
  }));
  if (!r.rows.length) $('#rows').append(el('tr', {}, el('td', {colSpan: 6, className: 'center'}, '문의가 없습니다')));
  pager($('#pages'), r, load);
}

// 보기 조건을 바꾸면 다시 불러옴
$('#view').addEventListener('change', () => load(1).catch(e => say(e.message)));
// 처음 열 때: 위쪽 메뉴, 권한 확인 뒤 불러옴
(async () => {
  const me = await header('상품 문의', 'INQUIRY');
  canEdit = me.full || me.permissions.includes('INQUIRY:EDIT');
  await load();
})().catch(e => say(e.message));
