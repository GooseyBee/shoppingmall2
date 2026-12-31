// 관리자 대시보드(2026-12-28 사용자 "첫화면을 통계, 분석 그래프들이 먼저 보이게"): 위는 통계 그림(stats.js 그대로), 아래는 매출 요약·주문 처리 현황·최근 주문.
// 처리할 일과 메뉴별 건수는 '오늘 할 일'(todo.html)로 옮김. 새 API 없음
(async () => {
  const me = await (window.HEADER_ONCE ||= header('대시보드', 'HOME'));
  const can = m => me.full || me.permissions.includes(m + ':VIEW');
  const today = day();
  summary(me, can, today).catch(e => say(e.message));
  if (can('ORDER')) {
    const r = await api('GET', '/orders?page=1');
    $('#recentRows').replaceChildren(...r.rows.slice(0, 8).map(o => row([el('a', {href: 'order.html?id=' + o.order_id}, o.order_number), time(o.ordered_at),
      o.member_id ? o.member_login_id || '회원 ' + o.member_id : '비회원', o.first_product + (o.item_count > 1 ? ` 외 ${o.item_count - 1}건` : ''),
      Number(o.total_payment_amount).toLocaleString() + '원', o.item_status_names || ''])));
    $('#recentTitle').hidden = $('#recent').hidden = false;
  }
})().catch(e => say(e.message));

// ── 매출 요약·주문 처리 현황(카페24 「대시보드 대시보드 알아보기」의 일별 매출 현황 표(오늘·최근 7일·최근 30일)와 주문 처리 현황 참고, 2026-12-27 ◆).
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
