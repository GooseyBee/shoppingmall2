// 관리자 후기(5-23 ◆, 상담 메뉴): 보기·숨기기(사유 필수)·다시 보이기
let canEdit = false;

// 보기 조건으로 후기를 쪽 단위로 불러와(GET /reviews) 표를 그림. 줄마다 숨기기(사유 받음)·다시 보이기 단추
async function load(page = 1) {
  const q = new URLSearchParams({page});
  if ($('#view').value) q.set('view', $('#view').value);
  const r = await api('GET', '/reviews?' + q);
  $('#rows').replaceChildren(...r.rows.map(x => {
    const b = canEdit && el('button', {className: 'small', onclick: () => act(b, async () => {
      if (x.is_review_hidden) await api('POST', `/reviews/${x.product_review_id}/hidden`, {hidden: false});
      else {
        const reason = await ask('후기 숨기기', '상품 화면에서 빠집니다. 손님 글은 고치지 않습니다.', '숨기는 사유', true);
        if (reason === null) return;
        await api('POST', `/reviews/${x.product_review_id}/hidden`, {hidden: true, reason});
      }
      await load(page);
    })}, x.is_review_hidden ? '다시 보이기' : '숨기기');
    return row([time(x.review_written_at) + (x.review_edited_at ? ' (고침)' : ''), `${x.product_name} · ${x.color_name || ''} / ${x.size_name || ''}`,
      el('a', {href: 'order.html?id=' + x.order_id}, x.order_number), '★'.repeat(x.review_rating), x.review_content,
      x.is_review_hidden ? '숨김: ' + (x.review_hidden_reason_content || '') : '보임', b || '']);
  }));
  if (!r.rows.length) $('#rows').append(el('tr', {}, el('td', {colSpan: 7, className: 'center'}, '후기가 없습니다')));
  pager($('#pages'), r, load);
}

// 보기 조건을 바꾸면 다시 불러옴
$('#view').addEventListener('change', () => load(1).catch(e => say(e.message)));
// 처음 열 때: 위쪽 메뉴, 권한 확인 뒤 불러옴
(async () => {
  const me = await header('후기', 'INQUIRY');
  canEdit = me.full || me.permissions.includes('INQUIRY:EDIT');
  await load();
})().catch(e => say(e.message));
