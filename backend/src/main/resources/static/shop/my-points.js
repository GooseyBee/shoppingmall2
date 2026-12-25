// 적립금(5-22 ◆): 지금 잔액과 바뀐 이력. 구매확정 때 적립, 주문에 쓰면 빠지고 취소·반품하면 돌려받음
// 적립금 잔액과 이력을 쪽 단위로 불러와(GET /members/me/points) 보여 줌
async function show(page = 1) {
  const r = await api('GET', '/members/me/points?page=' + page);
  $('#balance').replaceChildren(el('span', {}, '쓸 수 있는 적립금'), el('span', {}, won(r.balance)));
  $('#rows').replaceChildren(r.rows.length ? el('table', {}, el('tr', {}, ['일시', '내용', '바뀐 금액', '남은 적립금'].map(t => el('th', {}, t))),
    r.rows.map(h => el('tr', {}, el('td', {}, time(h.changedAt)),
      el('td', {}, [h.typeName, h.orderNumber && `주문 ${h.orderNumber}`, h.productName, h.reason].filter(Boolean).join(' · ')),
      el('td', {}, (h.amount > 0 ? '+' : '') + won(h.amount)), el('td', {}, won(h.balanceAfter))))) : el('p', {className: 'note'}, '적립금 내역이 없습니다. 구매확정하면 회원 등급에 따라 적립됩니다.'));
  const last = Math.max(1, Math.ceil(r.total / r.pageSize));
  $('#pages').replaceChildren(last > 1 ? el('div', {}, el('button', {disabled: page <= 1, onclick: () => show(page - 1)}, '이전'), ` ${page} / ${last} `,
    el('button', {disabled: page >= last, onclick: () => show(page + 1)}, '다음')) : '');
}

// 처음 열 때: 로그인을 확인하고 적립금을 보여 줌
(async () => {
  const {me} = await header();
  if (!me) { location.href = 'login.html?next=' + encodeURIComponent(location.pathname); return; }
  await show();
})().catch(e => say(e.message));
