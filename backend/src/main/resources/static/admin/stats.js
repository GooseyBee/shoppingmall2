// 통계(◆ 설계에 없는 화면, 2026-12-21 사용자 "통계도 있으면 좋을 것 같아 최대한 비주얼적으로 직관적이게").
// 새 표 없이 있는 자료를 세어 그림으로 보여 줌. 맡은 메뉴(보기 권한)의 그림만 부름. 그림은 SVG로 직접 그림(외부 라이브러리 없음, CSP 'self').
// 그림 규칙(dataviz): 한 그림에 축 하나, 막대 24px 이하·끝 4px 둥글게, 선 2px, 격자선은 흐리게, 마우스를 올리면 숫자, 표로 보기.
// 화면을 열면 실행: 위쪽 메뉴를 그리고 기간 단추·그림 함수를 준비한 뒤 처음 통계를 불러옴
(async () => {
  // 홈(dashboard)에서도 이 그림을 먼저 보여 줌(2026-12-28 사용자): 위쪽 메뉴는 한 번만 그림(HEADER_ONCE를 같이 씀)
  const me = await (window.HEADER_ONCE ||= header(document.body.dataset.title || '통계', 'HOME'));
  // can: 그 메뉴 보기 권한이 있나, svg: SVG 요소 만들기
  const can = m => me.full || me.permissions.includes(m + ':VIEW');
  const NS = 'http://www.w3.org/2000/svg';
  const svg = (tag, attrs = {}, ...kids) => { const e = document.createElementNS(NS, tag); for (const [k, v] of Object.entries(attrs)) e.setAttribute(k, v); e.append(...kids.flat().filter(Boolean)); return e; };
  // won: 원 표시, num: 천 단위 쉼표, short: 억·만 단위로 줄임, iso: 날짜를 '년-월-일'로, UNIT: 묶는 단위 이름
  const won = n => Number(n).toLocaleString('ko-KR') + '원';
  const num = n => Number(n).toLocaleString('ko-KR');
  const short = n => { const a = Math.abs(n); return a >= 1e8 ? (n / 1e8).toFixed(a >= 1e9 ? 0 : 1) + '억' : a >= 1e4 ? Math.round(n / 1e4).toLocaleString('ko-KR') + '만' : num(n); };
  const iso = d => [d.getFullYear(), String(d.getMonth() + 1).padStart(2, '0'), String(d.getDate()).padStart(2, '0')].join('-');
  const UNIT = {DAY: '일별', WEEK: '주별', MONTH: '월별'};

  // ── 기간 고르기 ──
  const today = new Date();
  // back: 오늘부터 days일 전 날짜, unitFor: 기간 길이로 일·주·월 단위 고르기, setRange: 기간 칸 채우기
  const back = days => { const d = new Date(today); d.setDate(d.getDate() - days + 1); return iso(d); };
  const unitFor = (from, to) => { const days = (new Date(to) - new Date(from)) / 864e5 + 1; return days <= 45 ? 'DAY' : days <= 200 ? 'WEEK' : 'MONTH'; };
  const setRange = (from, unit) => { $('#from').value = from; $('#to').value = iso(today); $('#unit').value = unit || unitFor(from, iso(today)); };
  // 빠른 기간 단추: 누르면 기간을 넣고 바로 불러옴
  document.querySelectorAll('.seg button').forEach(b => b.addEventListener('click', () => {
    if (b.dataset.days) setRange(back(+b.dataset.days));
    else if (b.dataset.months) { const d = new Date(today); d.setMonth(d.getMonth() - 11, 1); setRange(iso(d), 'MONTH'); }
    else setRange('2020-01-01', 'MONTH');
    document.querySelectorAll('.seg button').forEach(x => x.classList.toggle('on', x === b));
    load();
  }));
  // 날짜를 직접 바꾸면 빠른 단추 표시를 끄고 단위를 다시 고름
  ['#from', '#to'].forEach(s => $(s).addEventListener('change', () => { document.querySelectorAll('.seg button').forEach(x => x.classList.remove('on')); $('#unit').value = unitFor($('#from').value, $('#to').value); }));
  // 기간 폼을 보내면 다시 불러옴
  $('#range').addEventListener('submit', e => { e.preventDefault(); load(); });

  // ── 말풍선(마우스를 올리면 숫자) ──
  const tip = $('#tip');
  // showTip: 마우스 옆에 말풍선(이름·숫자) 띄우기, hideTip: 말풍선 숨기기
  const showTip = (ev, lines) => {
    tip.replaceChildren(...lines.map(([k, v], i) => el('div', {className: i ? '' : 'tt'}, k, v !== undefined && el('b', {}, v))));
    tip.hidden = false;
    const r = tip.getBoundingClientRect();
    tip.style.left = Math.min(ev.clientX + 14, innerWidth - r.width - 8) + 'px';
    tip.style.top = Math.max(8, ev.clientY - r.height - 12) + 'px';
  };
  const hideTip = () => { tip.hidden = true; };

  // ── 세로 막대(또는 선) 그림: rows=[{period,...}], key=값 칸, lines=[[이름, 값 함수]...] 말풍선 ──
  function columns(box, rows, key, {line = false, money = false, tipLines} = {}) {
    const W = Math.max(box.clientWidth, 300), H = 240, L = 54, R = 12, T = 14, B = 30;
    const vals = rows.map(r => r[key]);
    const max = Math.max(1, ...vals), min = Math.min(0, ...vals);
    // 눈금: 1·2·2.5·5 × 10ⁿ 간격으로 4칸 안팎, 0을 지나게. 건수는 1 이상 정수 간격
    const raw = Math.max(1e-9, (max - min) / 4), p10 = 10 ** Math.floor(Math.log10(raw));
    let step = [1, 2, 2.5, 5, 10].map(m => m * p10).find(v => v >= raw);
    if (!money) step = Math.max(1, Math.ceil(step));
    const top = Math.ceil(max / step) * step, bottom = Math.floor(min / step) * step;
    const y = v => T + (H - T - B) * (top - v) / (top - bottom);
    const band = (W - L - R) / Math.max(1, rows.length);
    const x = i => L + band * i + band / 2;
    const g = svg('svg', {viewBox: `0 0 ${W} ${H}`, width: W, height: H, role: 'img', 'aria-label': box.closest('section').querySelector('h2').firstChild.textContent});
    // 격자선 4줄 + y축 숫자
    for (let v = bottom; v <= top + step / 2; v += step) {
      g.append(svg('line', {x1: L, x2: W - R, y1: y(v), y2: y(v), class: v === 0 ? 'axis' : 'grid'}),
        svg('text', {x: L - 8, y: y(v) + 4, class: 'ylab', 'text-anchor': 'end'}, money ? short(v) : num(Math.round(v))));
    }
    // x축 이름(겹치지 않게 건너뜀)
    const every = Math.ceil(rows.length / Math.max(1, Math.floor((W - L - R) / 64)));
    rows.forEach((r, i) => { if (i % every === 0) g.append(svg('text', {x: x(i), y: H - 9, class: 'xlab', 'text-anchor': 'middle'}, label(r.period))); });
    const bw = Math.min(24, Math.max(2, band * 0.62));
    if (line) {
      const pts = rows.map((r, i) => `${x(i)},${y(r[key])}`).join(' ');
      g.append(svg('polygon', {points: `${x(0)},${y(0)} ${pts} ${x(rows.length - 1)},${y(0)}`, class: 'wash'}), svg('polyline', {points: pts, class: 'line'}));
    }
    rows.forEach((r, i) => {
      const v = r[key];
      if (line) { if (v || rows.length <= 40) g.append(svg('circle', {cx: x(i), cy: y(v), r: v ? 4 : 2.5, class: v ? 'dot' : 'dot zero'})); }
      else if (v !== 0) {
        const y0 = y(0), y1 = y(v), h = Math.max(1, Math.abs(y1 - y0)), up = v > 0, rr = Math.min(4, bw / 2, h);
        const x0 = x(i) - bw / 2, x1 = x0 + bw, t = up ? y1 : y0 + h, b = up ? y0 : y0;
        // 끝 4px 둥글게, 바닥은 각지게
        const d = up ? `M${x0},${b} V${t + rr} Q${x0},${t} ${x0 + rr},${t} H${x1 - rr} Q${x1},${t} ${x1},${t + rr} V${b} Z`
          : `M${x0},${y0} V${t - rr} Q${x0},${t} ${x0 + rr},${t} H${x1 - rr} Q${x1},${t} ${x1},${t - rr} V${y0} Z`;
        g.append(svg('path', {d, class: up ? 'bar' : 'bar neg'}));
      }
      // 마우스 받는 칸(막대보다 넓게)
      const hit = svg('rect', {x: L + band * i, y: T, width: band, height: H - T - B, class: 'hit'});
      hit.addEventListener('mousemove', ev => { showTip(ev, [[fullLabel(r.period)], ...tipLines(r)]); hit.classList.add('on'); });
      hit.addEventListener('mouseleave', () => { hideTip(); hit.classList.remove('on'); });
      g.append(hit);
    });
    box.replaceChildren(g);
  }
  // unitNow: 지금 묶는 단위, label: x축에 쓸 짧은 기간 이름, fullLabel: 말풍선·표에 쓸 긴 기간 이름
  let unitNow = 'DAY';
  const label = p => unitNow === 'MONTH' ? (p.endsWith('-01') ? p.slice(0, 4) + '.1' : String(+p.slice(5))) + '월' : `${+p.slice(5, 7)}/${+p.slice(8)}`;
  const fullLabel = p => unitNow === 'MONTH' ? `${p.slice(0, 4)}년 ${+p.slice(5)}월` : unitNow === 'WEEK' ? `${p} 주` : p;

  // ── 가로 막대(순위·비율): items=[{name, value, sub, img}] ──
  function hbars(box, items, {fmt = num, empty = '이 기간에는 자료가 없습니다', cls = ''} = {}) {
    if (!items.length) { box.replaceChildren(el('p', {className: 'empty'}, empty)); return; }
    const max = Math.max(...items.map(i => i.value));
    box.replaceChildren(el('ol', {className: 'hbars ' + cls}, items.map((it, i) => {
      const bar = el('span', {className: 'fill'});
      bar.style.width = Math.max(1.5, it.value / max * 100) + '%';
      const li = el('li', {},
        it.rank !== false && el('span', {className: 'rank'}, i + 1),
        it.img !== undefined && (it.img && it.img.startsWith('/') ? el('img', {src: it.img, alt: '', loading: 'lazy'}) : el('span', {className: 'noimg'})),
        el('span', {className: 'nm'}, it.href ? el('a', {href: it.href}, it.name) : it.name, it.sub && el('small', {}, it.sub)),
        el('span', {className: 'track'}, bar), el('b', {className: 'val'}, fmt(it.value)));
      li.addEventListener('mousemove', ev => showTip(ev, [[it.name], ...(it.tip || [[' ', fmt(it.value)]])]));
      li.addEventListener('mouseleave', hideTip);
      return li;
    })));
  }

  // ── 표로 보기 ──
  const table = (box, head, rows) => box.replaceChildren(el('table', {}, el('thead', {}, el('tr', {}, head.map(h => el('th', {}, h)))),
    el('tbody', {}, rows.map(r => el('tr', {}, r.map(c => el('td', {}, c)))))));

  // ── 요약 숫자 칸 ──
  // delta: 앞 기간보다 몇 % 늘거나 줄었는지 표시(좋은 쪽이면 good, 아니면 bad 색)
  const delta = (now, prev, goodUp = true) => {
    if (!prev) return el('span', {className: 'delta flat'}, now ? '앞 기간 자료 없음' : '');
    const p = (now - prev) / Math.abs(prev) * 100;
    const up = p > 0, good = up === goodUp;
    return el('span', {className: 'delta ' + (Math.abs(p) < .5 ? 'flat' : good ? 'good' : 'bad')}, `${Math.abs(p) < .5 ? '–' : up ? '▲' : '▼'} ${Math.abs(p).toFixed(Math.abs(p) < 10 ? 1 : 0)}%`, el('small', {}, ' 앞 기간보다'));
  };
  // kpi: 요약 숫자 칸 하나(이름·값·비교 글)
  const kpi = (name, value, extra, hint) => el('div', {className: 'kpi', title: hint || ''}, el('span', {className: 'k'}, name), el('b', {}, value), extra);

  // 고른 기간의 매출·주문·상품·반품·회원 통계를 권한 있는 것만 불러와(GET /stats/...) 요약 칸·그림·표를 다시 그림
  async function load() {
    const from = $('#from').value, to = $('#to').value, unit = $('#unit').value;
    if (!from || !to) return;
    unitNow = unit;
    const days = Math.round((new Date(to) - new Date(from)) / 864e5) + 1;
    const pf = new Date(from); pf.setDate(pf.getDate() - days);
    const pt = new Date(from); pt.setDate(pt.getDate() - 1);
    $('#compare').textContent = `${UNIT[unit]} · 앞 기간(${iso(pf)} ~ ${iso(pt)})과 비교`;
    const q = `from=${from}&to=${to}`;
    // 권한 있는 메뉴만 부르고, 실패하면 안내 후 null
    const get = (m, path) => can(m) ? api('GET', path).catch(e => { say(e.message); return null; }) : Promise.resolve(null);
    $('#msg').textContent = ''; hideTip();
    const [sales, orders, products, returns, members] = await Promise.all([
      get('PAYMENT', `/stats/sales?${q}&unit=${unit}`), get('ORDER', `/stats/orders?${q}&unit=${unit}`), get('ORDER', `/stats/products?${q}`),
      get('RETURN', `/stats/returns?${q}`), get('MEMBER', `/stats/members?${q}&unit=${unit}`)]);

    const tiles = [];
    if (sales) tiles.push(kpi('순매출', won(sales.net), delta(sales.net, sales.previousNet), '결제된 금액에서 돌려준 금액을 뺀 것'));
    if (orders) tiles.push(kpi('결제된 주문', num(orders.orders) + '건', delta(orders.orders, orders.previousOrders)),
      kpi('주문 1건 평균', won(orders.average), delta(orders.average, orders.previousAverage)));
    if (returns) { const rate = returns.paidOrders ? returns.requests / returns.paidOrders * 100 : 0;
      tiles.push(kpi('반품·교환 신청률', rate.toFixed(1) + '%', el('span', {className: 'delta flat'}, `결제된 주문 ${num(returns.paidOrders)}건 중 ${num(returns.requests)}건`), '이 기간에 들어온 신청 ÷ 이 기간에 결제된 주문')); }
    if (members) tiles.push(kpi('새 회원', num(members.joined) + '명', delta(members.joined, members.previousJoined)));
    $('#kpis').replaceChildren(...tiles);
    if (!tiles.length) say(`${me.name}님이 맡은 메뉴에는 통계가 없습니다. 결제·주문·반품·회원 보기 권한이 있어야 보입니다.`, true);

    const show = (id, on) => { $(id).hidden = !on; };
    show('#salesBox', !!sales); show('#methodsBox', !!sales); show('#ordersBox', !!orders); show('#productsBox', !!products); show('#returnsBox', !!returns); show('#membersBox', !!members);

    if (sales) {
      columns($('#salesPlot'), sales.series, 'net', {money: true, tipLines: r => [['결제', won(r.paid)], ['돌려줌', '− ' + won(r.refunded)], ['순매출', won(r.net)]]});
      table($('#salesTable'), ['기간', '결제', '돌려줌', '순매출'], sales.series.map(r => [fullLabel(r.period), won(r.paid), won(r.refunded), won(r.net)]));
      hbars($('#methodsPlot'), sales.methods.map(m => ({name: m.name, value: m.amount, sub: num(m.count) + '건', rank: false, tip: [['금액', won(m.amount)], ['건수', num(m.count) + '건']]})), {fmt: short});
    }
    if (orders) {
      columns($('#ordersPlot'), orders.series, 'orders', {line: true, tipLines: r => [['주문', num(r.orders) + '건'], ['1건 평균', won(r.average)]]});
      table($('#ordersTable'), ['기간', '결제된 주문', '1건 평균'], orders.series.map(r => [fullLabel(r.period), num(r.orders), won(r.average)]));
    }
    if (members) {
      columns($('#membersPlot'), members.series, 'joined', {tipLines: r => [['새 회원', num(r.joined) + '명']]});
      table($('#membersTable'), ['기간', '새 회원'], members.series.map(r => [fullLabel(r.period), num(r.joined)]));
      $('#membersBox h2').replaceChildren('새로 가입한 회원 ', el('small', {}, `지금 활동 중 ${num(members.active)}명 · 이 기간 탈퇴 ${num(members.withdrawn)}명`));
    }
    if (products) hbars($('#productsPlot'), products.top.map(p => ({name: p.productName, value: Number(p.quantity), img: p.imageUrl || '', href: `product.html?id=${p.productId}`,
      tip: [['팔린 수량', num(p.quantity) + '개'], ['결제 금액', won(p.amount)]]})), {fmt: v => num(v) + '개', cls: 'withimg'});
    if (returns) {
      const total = returns.types.reduce((s, t) => s + t.count, 0);
      const split = el('div', {className: 'split', role: 'img', 'aria-label': returns.types.map(t => `${t.name} ${t.count}건`).join(', ')}, returns.types.map((t, i) => {
        const s = el('span', {className: 'part s' + (t.code === 'EXCHANGE' ? 2 : 1)}, `${t.name} ${t.count}`); s.style.flexGrow = t.count; return s; }));
      const legend = el('p', {className: 'legend'}, returns.types.map(t => el('span', {}, el('i', {className: 's' + (t.code === 'EXCHANGE' ? 2 : 1)}), `${t.name} ${num(t.count)}건 (${Math.round(t.count / total * 100)}%)`)));
      const reasons = el('div');
      hbars(reasons, returns.reasons.map(r => ({name: r.name, value: r.count, rank: false, tip: [['신청', num(r.count) + '건'], ['비율', Math.round(r.count / Math.max(1, returns.requests) * 100) + '%']]})), {fmt: v => num(v) + '건'});
      const cancel = returns.items ? returns.canceledItems / returns.items * 100 : 0;
      $('#returnsPlot').replaceChildren(total ? split : el('p', {className: 'empty'}, '이 기간에는 반품·교환 신청이 없습니다'), total ? legend : '',
        el('h3', {}, '사유'), reasons,
        el('p', {className: 'note'}, `주문 뒤 취소된 상품: ${num(returns.items)}개 중 ${num(returns.canceledItems)}개 (${cancel.toFixed(1)}%)`));
    }
  }

  // 처음: 최근 12개월(자료가 적어 30일은 비어 보일 수 있음)
  $('.seg button[data-months]').click();
  // 창 크기가 바뀌면 잠깐 기다렸다 다시 그림
  let t; addEventListener('resize', () => { clearTimeout(t); t = setTimeout(load, 250); });
})();
