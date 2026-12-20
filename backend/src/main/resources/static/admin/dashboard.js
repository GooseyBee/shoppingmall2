// 관리자 첫 화면 '오늘 할 일'(◆ 설계에 없는 화면, 2026-12-20 Claude 추가). 새 규칙 없이 이미 있는 목록 API의 건수만 모아 보여 줌.
// 맡은 메뉴(보기 권한)의 카드만 부름. 각 목록 API가 접속기록에 '찾아본 것'으로 남김
(async () => {
  const me = await header('오늘 할 일', 'HOME');
  const can = m => me.full || me.permissions.includes(m + ':VIEW');
  const today = day();
  $('#today').textContent = `${today} 기준. 숫자를 누르면 그 목록으로 갑니다.`;
  const total = async path => (await api('GET', path)).total;
  // [메뉴, 카드 제목, [이름, API, 갈 화면, 0이 아니면 눈에 띄게]...]
  const groups = [
    ['ORDER', '주문', [['오늘 들어온 주문', `/orders?from=${today}&to=${today}`, `orders.html`],
      ['계좌 받을 환불(늦은 입금)', '/orders?refundAccountNeeded=true', 'orders.html', true]]],
    ['PAYMENT', '결제', [['처리할 환불', '/refunds', 'refunds.html', true], ['기한 넘긴 환불', '/refunds?view=OVERDUE', 'refunds.html', true],
      ['실패한 환불', '/refunds?view=FAILED', 'refunds.html', true]]],
    ['DELIVERY', '배송', [['출고 대상 주문', '/shippable-orders', 'shipping.html'], ['처리 중인 배송 문제', '/delivery-issues?open=true', 'issues.html', true]]],
    ['RETURN', '반품·교환', [['새 신청', '/returns?status=REQUESTED', 'returns.html?status=REQUESTED', true], ['검수할 것(도착)', '/returns?status=ARRIVED', 'returns.html?status=ARRIVED', true],
      ['마칠 것(검수완료)', '/returns?status=INSPECTED', 'returns.html?status=INSPECTED', true]]],
    ['STOCK', '재고', [['주문보다 모자란 단품', '/stock?view=SHORT', 'stock.html', true], ['알림 수량 아래', '/stock?view=ALERT', 'stock.html', true],
      ['입고 기다리는 주문', '/stock?view=BACKORDERED', 'stock.html', true], ['합계가 안 맞는 단품', '/stock?view=MISMATCH', 'stock.html', true]]],
    ['MEMBER', '회원', [['회원 수', '/members', 'members.html']]]
  ].filter(([m]) => can(m));
  if (!groups.length) { say(`${me.name}(${me.roleName})님이 맡은 메뉴에는 아직 첫 화면에 보일 숫자가 없습니다. 위 메뉴에서 고르세요.`, true); return; }
  for (const [, title, items] of groups) {
    const list = el('div', {className: 'stats'});
    $('#cards').append(el('section', {className: 'card'}, el('h2', {}, title), list));
    for (const [name, path, href, warn] of items) {
      let n;
      try { n = await total(path); } catch (e) { n = null; }
      list.append(el('a', {className: 'stat' + (warn && n > 0 ? ' warn' : ''), href}, el('b', {}, n == null ? '–' : Number(n).toLocaleString()), el('span', {}, name)));
    }
  }
  if (can('ORDER')) {
    const r = await api('GET', '/orders?page=1');
    $('#recentRows').replaceChildren(...r.rows.slice(0, 8).map(o => row([el('a', {href: 'order.html?id=' + o.order_id}, o.order_number), time(o.ordered_at),
      o.member_id ? o.member_login_id || '회원 ' + o.member_id : '비회원', o.first_product + (o.item_count > 1 ? ` 외 ${o.item_count - 1}건` : ''),
      Number(o.total_payment_amount).toLocaleString() + '원', o.item_status_names || ''])));
    $('#recentTitle').hidden = $('#recent').hidden = false;
  }
})().catch(e => say(e.message));
