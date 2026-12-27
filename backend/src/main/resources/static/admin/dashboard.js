// 관리자 첫 화면 '오늘 할 일'(◆ 설계에 없는 화면, 2026-12-20 Claude 추가). 새 규칙 없이 이미 있는 목록 API의 건수만 모아 보여 줌.
// 맡은 메뉴(보기 권한)의 카드만 부름. 각 목록 API가 접속기록에 '찾아본 것'으로 남김
// 화면을 열면 실행: 인사말, 메뉴별 건수 카드, 지금 처리할 일 목록, 최근 주문 8건을 그림
(async () => {
  const me = await header('홈', 'HOME');
  const can = m => me.full || me.permissions.includes(m + ':VIEW');
  const today = day();
  const hour = new Date().getHours();
  $('#today').textContent = `${hour < 12 ? '좋은 아침입니다' : hour < 18 ? '안녕하세요' : '수고 많으셨습니다'}, ${me.name}님. ${today} 기준입니다.`;
  $('#today').className = 'hello';
  // 역할별 바로 가기(2026-12-27 사용자 "권한레벨마다 페이지에 차별되는 ui" ◆). 역할이 둘이면 합침, 보기 권한 있는 화면만
  const QUICK = {
    FULL: [['관리자 계정', '계정 발급·잠금 풀기', 'accounts.html', 'ADMIN'], ['AI 운영센터', '점검 실행과 근거 보기', 'operations.html', 'ADMIN'], ['접속기록', '누가 무엇을 봤는지', 'access-log.html', 'ADMIN']],
    PRODUCT: [['상품 등록', '새 상품 만들기', 'product.html', 'PRODUCT:EDIT'], ['재고 알림', '알림 수량 아래 단품', 'stock.html?view=ALERT', 'STOCK'], ['카테고리·기획전', '쇼핑몰 진열 바꾸기', 'display.html', 'DISPLAY']],
    CS: [['상담·1:1 문의', '답할 문의 보기', 'consultations.html', 'INQUIRY'], ['반품·교환 새 신청', '신청 확인하기', 'returns.html?status=REQUESTED', 'RETURN'], ['회원 찾기', '회원 정보·적립금', 'members.html', 'MEMBER']],
    SHIPPING: [['출고 대상', '보낼 주문 고르기', 'shipping.html', 'DELIVERY'], ['송장', '만든 송장·배송 상태', 'deliveries.html', 'DELIVERY'], ['검수할 반품', '도착한 반품 검수', 'returns.html?status=ARRIVED', 'RETURN']]
  };
  const may = n => me.full || me.permissions.includes(n.includes(':') ? n : n + ':VIEW');
  const seen = new Set();
  const quick = (me.roles || []).flatMap(r => QUICK[r] || []).filter(([, , href, n]) => may(n) && !seen.has(href) && seen.add(href));
  if (quick.length) $('#today').after(el('nav', {className: 'quick', 'aria-label': '내 역할 바로 가기'},
    el('p', {className: 'qhead'}, el('span', {}, me.roleName), ' 담당 바로 가기'),
    quick.map(([t, sub, href]) => el('a', {href}, el('b', {}, t), el('small', {}, sub)))));
  // 목록 API를 불러 전체 건수만 꺼냄
  const total = async path => (await api('GET', path)).total;
  // [메뉴, 카드 제목, [이름, API, 갈 화면, 0이 아니면 눈에 띄게]...]
  const groups = [
    ['ORDER', '주문', [['오늘 들어온 주문', `/orders?from=${today}&to=${today}`, `orders.html`],
      ['계좌 받을 환불(늦은 입금)', '/orders?refundAccountNeeded=true', 'orders.html', true]]],
    ['PAYMENT', '결제', [['처리할 환불', '/refunds', 'refunds.html', true], ['기한 넘긴 환불', '/refunds?view=OVERDUE', 'refunds.html', true],
      ['실패한 환불', '/refunds?view=FAILED', 'refunds.html', true]]],
    ['DELIVERY', '배송', [['출고 대상 주문', '/shippable-orders', 'shipping.html'], ['출고 기한 지난 주문', '/shippable-orders?late=true', 'shipping.html?late=true', true], ['처리 중인 배송 문제', '/delivery-issues?open=true', 'issues.html', true]]],
    ['RETURN', '반품·교환', [['새 신청', '/returns?status=REQUESTED', 'returns.html?status=REQUESTED', true], ['검수할 것(도착)', '/returns?status=ARRIVED', 'returns.html?status=ARRIVED', true],
      ['마칠 것(검수완료)', '/returns?status=INSPECTED', 'returns.html?status=INSPECTED', true]]],
    ['STOCK', '재고', [['주문보다 모자란 단품', '/stock?view=SHORT', 'stock.html', true], ['알림 수량 아래', '/stock?view=ALERT', 'stock.html', true],
      ['입고 기다리는 주문', '/stock?view=BACKORDERED', 'stock.html', true], ['합계가 안 맞는 단품', '/stock?view=MISMATCH', 'stock.html', true]]],
    ['MEMBER', '회원', [['회원 수', '/members', 'members.html']]]
  ].filter(([m]) => can(m));
  summary(me, can, today).catch(e => say(e.message));
  if (!groups.length) { say(`${me.name}(${me.roleName})님이 맡은 메뉴에는 아직 첫 화면에 보일 숫자가 없습니다. 위 메뉴에서 고르세요.`, true); return; }
  // 숫자를 한꺼번에 불러옴(빨라짐)
  const counts = await Promise.all(groups.map(([, , items]) => Promise.all(items.map(([, path]) => total(path).catch(() => null)))));
  // 맨 위: 지금 처리할 일(0이 아닌 빨간 숫자만, 한 줄에 무엇을 하면 되는지) ◆
  const WHAT = {'계좌 받을 환불(늦은 입금)': '손님께 환불 계좌를 받아 적어 주세요', '처리할 환불': '환불을 실행하세요', '기한 넘긴 환불': '가장 먼저 처리하세요',
    '실패한 환불': '실패 사유를 보고 다시 시도하세요', '처리 중인 배송 문제': '택배사·손님과 확인한 내용을 적으세요', '출고 기한 지난 주문': '가장 먼저 송장을 만들어 보내세요', '새 신청': '반품·교환 신청을 확인하세요',
    '검수할 것(도착)': '도착한 상품을 검수하세요', '마칠 것(검수완료)': '환불·교환 출고로 마무리하세요', '주문보다 모자란 단품': '입고하거나 주문을 조정하세요',
    '알림 수량 아래': '추가 입고가 필요한지 보세요', '입고 기다리는 주문': '입고되면 출고하세요', '합계가 안 맞는 단품': '재고 이력을 확인하세요'};
  const todo = [];
  groups.forEach(([, title, items], gi) => items.forEach(([name, , href, warn], i) => {
    const n = counts[gi][i];
    if (warn && n > 0) todo.push(el('a', {href}, el('span', {className: 'n'}, Number(n).toLocaleString()),
      el('span', {className: 't'}, `${title} · ${name}`, el('small', {}, WHAT[name] || '목록에서 확인하세요')), el('span', {className: 'go'}, '처리하러 가기 →')));
  }));
  $('#sales').before(el('section', {className: 'todo'}, el('h2', {}, `지금 처리할 일 ${todo.length ? todo.length + '가지' : ''}`),
    todo.length ? todo : el('div', {className: 'none'}, '✓ 지금 처리할 일이 없습니다.')));
  groups.forEach(([, title, items], gi) => {
    const list = el('div', {className: 'stats'});
    $('#cards').append(el('section', {className: 'card'}, el('h2', {}, title), list));
    items.forEach(([name, , href, warn], i) => {
      const n = counts[gi][i];
      list.append(el('a', {className: 'stat' + (warn && n > 0 ? ' warn' : ''), href}, el('b', {}, n == null ? '–' : Number(n).toLocaleString()), el('span', {}, name)));
    });
  });
  if (can('ORDER')) {
    const r = await api('GET', '/orders?page=1');
    $('#recentRows').replaceChildren(...r.rows.slice(0, 8).map(o => row([el('a', {href: 'order.html?id=' + o.order_id}, o.order_number), time(o.ordered_at),
      o.member_id ? o.member_login_id || '회원 ' + o.member_id : '비회원', o.first_product + (o.item_count > 1 ? ` 외 ${o.item_count - 1}건` : ''),
      Number(o.total_payment_amount).toLocaleString() + '원', o.item_status_names || ''])));
    $('#recentTitle').hidden = $('#recent').hidden = false;
  }
})().catch(e => say(e.message));

// ── 매출 요약·주문 처리 현황(카페24 「홈 대시보드 알아보기」의 일별 매출 현황 표(오늘·최근 7일·최근 30일)와 주문 처리 현황 참고, 2026-12-27 ◆).
// 새 API 없이 통계 API(/stats/sales·/stats/orders, 일별)와 주문 목록 건수만 부름. 7·30일 합계는 카페24처럼 어제까지로 셈
async function summary(me, can, today) {
  const won = n => Number(n).toLocaleString('ko-KR') + '원', num = n => Number(n).toLocaleString('ko-KR');
  const short = n => { const a = Math.abs(n); return a >= 1e8 ? (n / 1e8).toFixed(1) + '억' : a >= 1e4 ? Math.round(n / 1e4).toLocaleString('ko-KR') + '만' : num(n); };
  const back = d => { const t = new Date(today); t.setDate(t.getDate() - d); return `${t.getFullYear()}-${String(t.getMonth() + 1).padStart(2, '0')}-${String(t.getDate()).padStart(2, '0')}`; };
  const q = `from=${back(30)}&to=${today}&unit=DAY`;
  const [sales, orders] = await Promise.all([can('PAYMENT') ? api('GET', '/stats/sales?' + q) : null, can('ORDER') ? api('GET', '/stats/orders?' + q) : null]);
  if (sales) {
    const s = sales.series, o = orders ? orders.series : [];
    // d일 전부터 어제까지(today 제외) 합
    const sum = (rows, key, d) => rows.filter(r => r.period >= back(d) && r.period < today).reduce((t, r) => t + Number(r[key]), 0);
    const at = (rows, key) => Number((rows.find(r => r.period === today) || {})[key] || 0);
    const lines = [['결제', 'paid', s, won], ['돌려줌', 'refunded', s, n => (n ? '− ' : '') + won(n)], ['순매출', 'net', s, won]];
    if (orders) lines.push(['결제된 주문', 'orders', o, n => num(n) + '건']);
    const table = el('table', {className: 'sumtable'}, el('thead', {}, el('tr', {}, ['', '오늘', '최근 7일', '최근 30일'].map(t => el('th', {}, t)))),
      el('tbody', {}, lines.map(([name, key, rows, f]) => el('tr', {className: key === 'net' ? 'strong' : ''}, el('th', {}, name),
        el('td', {}, f(at(rows, key))), el('td', {}, f(sum(rows, key, 7))), el('td', {}, f(sum(rows, key, 30)))))));
    // 최근 14일(오늘 포함) 순매출 막대. 음수(돌려준 돈이 더 많은 날)는 0으로 그리고 숫자는 그대로 보여 줌
    const days = s.filter(r => r.period >= back(13));
    const max = Math.max(1, ...days.map(r => Number(r.net)));
    const tip = el('div', {className: 'bartip', hidden: true});
    const bars = el('div', {className: 'bars', role: 'img', 'aria-label': '최근 14일 순매출: ' + days.map(r => `${r.period.slice(5)} ${short(r.net)}`).join(', ')},
      [0.5, 1].map(f => el('span', {className: 'grid', style: `bottom:${f * 100}%`}, el('small', {}, short(max * f)))),
      days.map(r => {
        const b = el('div', {className: 'bar' + (r.period === today ? ' now' : '')}, el('i', {style: `height:${Math.max(0, Number(r.net)) / max * 100}%`}), el('small', {}, r.period.slice(8)));
        const show = () => { tip.hidden = false; tip.replaceChildren(el('b', {}, r.period + (r.period === today ? ' (오늘, 지금까지)' : '')),
          el('span', {}, '결제 ' + won(r.paid)), el('span', {}, '돌려줌 − ' + won(r.refunded)), el('span', {}, '순매출 ' + won(r.net)));
          tip.style.left = Math.min(b.offsetLeft, bars.clientWidth - 170) + 'px'; };
        b.tabIndex = 0;
        b.addEventListener('mouseenter', show); b.addEventListener('focus', show);
        b.addEventListener('mouseleave', () => { tip.hidden = true; }); b.addEventListener('blur', () => { tip.hidden = true; });
        return b;
      }), tip);
    $('#sales').replaceChildren(el('h2', {}, '매출 요약 ', el('a', {href: 'stats.html', className: 'more'}, '통계에서 자세히 →')),
      el('div', {className: 'two-col'}, el('div', {}, el('p', {className: 'note'}, '최근 14일 순매출(결제 − 돌려줌). 막대에 마우스를 올리면 숫자가 나옵니다.'), bars),
        el('div', {}, table, el('p', {className: 'note'}, `오늘은 0시부터 지금까지, 최근 7·30일은 어제까지의 합계입니다. 결제된 주문은 주문일 기준입니다.`))));
    $('#sales').hidden = false;
  }
  if (can('ORDER')) {
    const first = await api('GET', '/orders?page=1');
    const names = first.itemStatuses, FLOW = ['PENDING', 'PREPARING', 'BACKORDERED', 'SHIPPING', 'DELIVERED'], CLAIM = ['CANCELED', 'EXCHANGED', 'RETURNED'];
    const counts = await Promise.all([...FLOW, ...CLAIM].map(c => names[c] ? api('GET', '/orders?itemStatus=' + c).then(r => r.total).catch(() => null) : null));
    const step = (c, i, todo) => names[c] && el('a', {className: 'step' + (todo && counts[i] > 0 ? ' warn' : ''), href: 'orders.html?itemStatus=' + c},
      el('b', {}, counts[i] == null ? '–' : num(counts[i])), el('span', {}, names[c]));
    $('#flow').replaceChildren(el('h2', {}, '주문 처리 현황 ', el('a', {href: 'orders.html', className: 'more'}, '주문 목록 →')),
      el('div', {className: 'flow'}, FLOW.flatMap((c, i) => [i ? el('span', {className: 'arrow', 'aria-hidden': 'true'}, '→') : null, step(c, i, i < 3)]).filter(Boolean),
        el('span', {className: 'sep', 'aria-hidden': 'true'}), CLAIM.map((c, j) => step(c, FLOW.length + j, false)).filter(Boolean)),
      el('p', {className: 'note'}, '그 상태의 상품이 하나라도 있는 주문 수입니다. 누르면 주문 목록이 그 단계로 열립니다.'));
    $('#flow').hidden = false;
  }
}
