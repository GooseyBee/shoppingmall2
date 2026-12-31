(async () => {
  // 홈(dashboard)에서도 이 그림을 먼저 보여 줌(2026-12-28 사용자): 위쪽 메뉴는 한 번만 그림(HEADER_ONCE를 같이 씀)
  const me = await (window.HEADER_ONCE ||= header(document.body.dataset.title || '통계', 'HOME'));
  // can: 그 메뉴 보기 권한이 있나, svg: SVG 요소 만들기
  const can = m => me.full || me.permissions.includes(m + ':VIEW');
  const view = location.pathname.endsWith('/stats.html') && new URLSearchParams(location.search).get('view');
  const current = PAGES.find(item => item.p === 'stats?view=' + view);
  if (view && (!current || !can(current.need))) {
    $('#range').hidden = true;
    $('#statStatus').textContent = '조회 가능한 통계 메뉴를 선택해 주세요.';
    return;
  }
  const detail = view && !['sales','orders','members'].includes(view);
  if (current) document.title = current.t + ' - 관리자 통계';
  if (detail) $('#unit').hidden = true;
  const NS = 'http://www.w3.org/2000/svg';
  const svg = (tag, attrs = {}, ...kids) => { const e = document.createElementNS(NS, tag); for (const [k, v] of Object.entries(attrs)) e.setAttribute(k, v); e.append(...kids.flat().filter(Boolean)); return e; };
  // won: 원 표시, num: 천 단위 쉼표, short: 억·만 단위로 줄임, iso: 날짜를 '년-월-일'로, UNIT: 묶는 단위 이름
  const won = n => Number(n).toLocaleString('ko-KR') + '원';
  const num = n => Number(n).toLocaleString('ko-KR');
  const short = n => { const a = Math.abs(n); return a >= 1e8 ? (n / 1e8).toFixed(a >= 1e9 ? 0 : 1) + '억' : a >= 1e4 ? (n / 1e4).toLocaleString('ko-KR') + '만' : num(n); };
  const iso = d => [d.getFullYear(), String(d.getMonth() + 1).padStart(2, '0'), String(d.getDate()).padStart(2, '0')].join('-');
  const UNIT = {DAY: '일별', WEEK: '주별', MONTH: '월별'};

  // ── 기간 고르기 ──
  const koreanDate = () => new Date(new Date().toLocaleDateString('sv-SE', {timeZone: 'Asia/Seoul'}) + 'T12:00:00');
  // back: 오늘부터 days일 전 날짜, unitFor: 기간 길이로 일·주·월 단위 고르기, setRange: 기간 칸 채우기
  const back = days => { const d = koreanDate(); d.setDate(d.getDate() - days + 1); return iso(d); };
  const unitFor = (from, to) => { const days = (new Date(to) - new Date(from)) / 864e5 + 1; return days <= 45 ? 'DAY' : days <= 200 ? 'WEEK' : 'MONTH'; };
  const setRange = (from, unit) => { const today = koreanDate(); $('#from').value = from; $('#to').value = iso(today); $('#unit').value = unit || unitFor(from, iso(today)); };
  // 빠른 기간 단추: 누르면 기간을 넣고 바로 불러옴
  document.querySelectorAll('.seg button').forEach(b => b.addEventListener('click', () => {
    if (b.dataset.offset) { setRange(back(2)); $('#to').value = back(2); }
    else if (b.dataset.days) setRange(back(+b.dataset.days));
    else if (b.dataset.months) { const d = koreanDate(); d.setMonth(d.getMonth() - 11, 1); setRange(iso(d), 'MONTH'); }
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
    const W = Math.max(box.clientWidth, 300), H = 240, L = 65, R = 23, T = 14, B = 30;
    const vals = rows.map(r => r[key]);
    const max = Math.max(0, ...vals), min = Math.min(0, ...vals);
    // 눈금: 1·2·2.5·5 × 10ⁿ 간격으로 4칸 안팎, 0을 지나게. 건수는 1 이상 정수 간격
    const raw = Math.max(1e-9, (max - min) / 4), p10 = 10 ** Math.floor(Math.log10(raw));
    let step = [1, 2, 2.5, 5, 10].map(m => m * p10).find(v => v >= raw);
    step = Math.max(1, Math.ceil(step));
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
    rows.forEach((r, i) => { if ((rows.length - 1 - i) % every === 0) g.append(svg('text', {x: x(i), y: H - 9, class: 'xlab', 'text-anchor': 'middle'}, label(r.period))); });
    const bw = Math.min(24, band * 0.62);
    if (line) {
      const pts = rows.map((r, i) => `${x(i)},${y(r[key])}`).join(' ');
      g.append(svg('polygon', {points: `${x(0)},${y(0)} ${pts} ${x(rows.length - 1)},${y(0)}`, class: 'wash'}), svg('polyline', {points: pts, class: 'line'}));
    }
    rows.forEach((r, i) => {
      const v = r[key];
      if (line) { if (rows.length <= 40) g.append(svg('circle', {cx: x(i), cy: y(v), r: v ? 4 : 2.5, class: v ? 'dot' : 'dot zero'})); }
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

  const report = $('#report');
  const status = $('#statStatus');
  const div = (className, ...children) => el('div', {className}, children);
  const note = text => el('small', {}, text);
  const panel = (title, ...children) => el('section', {className: 'box chart'}, el('h2', {}, title), children);
  const ratio = (n, total) => total ? (100 * n / total).toFixed(1) + '%' : '—';
  const button = (text, onclick) => el('button', {type: 'button', onclick}, text);
  let sequence = 0, selected = 'net', line = true;
  let observer;

  async function load() {
    const from = $('#from').value, to = $('#to').value, unit = detail ? 'MONTH' : $('#unit').value;
    const days = (Date.parse(to) - Date.parse(from)) / 864e5 + 1;
    const id = ++sequence;
    observer?.disconnect();
    hideTip();
    report.replaceChildren();
    if (!(days > 0)) { status.textContent = '시작일과 종료일을 확인하세요.'; return; }
    if (days > 3700 || (unit === 'DAY' && days > 366)) {
      status.textContent = '일별은 366일, 주별과 월별은 3,700일까지 조회할 수 있습니다.';
      return;
    }
    unitNow = unit;
    // 통계 내부 링크는 마지막으로 조회한 조건을 유지한다. 대시보드에는 독립적인 기본 기간을 둔다.
    if (location.pathname.endsWith('/stats.html')) {
      document.querySelectorAll('nav.menu a[href*="/admin/stats.html"]').forEach(link => {
        const url = new URL(link.href);
        url.searchParams.set('from', from);
        url.searchParams.set('to', to);
        url.searchParams.set('unit', $('#unit').value);
        link.href = url.href;
      });
    }
    const prior = n => new Date(Date.parse(from) - n * 864e5).toISOString().slice(0,10);
    const compare = note('직전 ' + days + '일과 비교  ' + prior(days) + ' ~ ' + prior(1));
    if (detail) {
      status.textContent = '통계를 불러오는 중입니다…';
      try {
        const [now, before] = await Promise.all([statDetail.fetchRows(view,from,to),
          statDetail.fetchRows(view,prior(days),prior(1))]);
        if (id !== sequence) return;
        status.textContent = '';
        report.append(div('periodLine',el('strong',{},from + ' ~ ' + to),compare),
          statDetail.render(view,now,before));
      } catch (e) {
        if (id === sequence) status.textContent = current.t + ' 조회 실패 · ' + e.message;
      }
      return;
    }
    const sources = {sales:'PAYMENT', orders:'ORDER', products:'ORDER', returns:'RETURN', members:'MEMBER'};
    const names = {sales:'매출', orders:'주문', products:'상품', returns:'반품·교환', members:'회원'};
    const data = {}, errors = [];
    status.textContent = '통계를 불러오는 중입니다…';
    await Promise.all(Object.keys(sources).filter(k => (!view || k === view) && can(sources[k])).map(async k => {
      const query = new URLSearchParams({from, to});
      if (k !== 'products' && k !== 'returns') query.set('unit', unit);
      try { data[k] = await api('GET', '/stats/' + k + '?' + query); }
      catch (e) { errors.push(names[k] + ' 조회 실패 · ' + e.message); }
    }));
    if (id !== sequence) return;
    status.textContent = errors.join(' / ');
    if (!Object.keys(data).length) {
      if (!errors.length) status.textContent = '조회 가능한 통계가 없습니다. 메뉴별 보기 권한을 확인하세요.';
      return;
    }
    const {sales, orders, members, products, returns} = data;
    const metrics = [];
    // 각 지표의 합계와 평균은 서버가 전체 조회 기간에 대해 집계한 값을 사용한다.
    function metric(source, key, name, suffix, previous) {
      metrics.push({source, key, name, suffix, previous, format: n => num(n) + suffix});
    }
    if (sales) metric(sales, 'net', '순매출', '원', sales.previousNet);
    if (orders) {
      metric(orders, 'orders', '결제 주문', '건', orders.previousOrders);
      metric(orders, 'average', '주문당 평균 금액', '원', orders.previousAverage);
    }
    if (members) metric(members, 'joined', '신규 회원', '명', members.previousJoined);
    const mainCount = metrics.length;
    if (sales) {
      metric(sales, 'paid', '결제 승인', '원');
      metric(sales, 'refunded', '환불 완료', '원');
    }
    report.append(div('periodLine', el('strong', {}, from + ' ~ ' + to + ' · ' + UNIT[unit]),
      mainCount ? compare : null));
    const grid = div('stat-grid');
    if (mainCount) {
      const cards = div('kpis');
      report.append(cards);
      const trend = makeTrend(metrics, cards, mainCount);
      grid.append(trend);
      if (sales) grid.append(paymentPanel(sales));
      else trend.classList.add('wide');
    }
    if (products) {
      const productPanel = panel('판매 수량 TOP 10', note('주문일 기준 · 결제된 주문에서 취소 상품 제외'));
      const bars = div('productRanks');
      hbars(bars, products.top.map(p => ({name:p.productName, img:p.imageUrl || '', value:+p.quantity,
        href:'product.html?id=' + p.productId, sub:won(p.amount),
        tip:[['판매 수량', num(p.quantity) + '개'], ['상품 결제액', won(p.amount)]]})),
        {fmt:v => num(v) + '개', cls:'withimg'});
      productPanel.append(bars);
      if (!returns) productPanel.classList.add('wide');
      grid.append(productPanel);
    }
    if (returns) {
      const box = returnPanel(returns);
      if (!products) box.classList.add('wide');
      grid.append(box);
    }
    report.append(grid);
    if (view && grid.querySelector('details')) grid.querySelector('details').open = true;
  }

  function makeTrend(metrics, cards, mainCount) {
    const plot = div('plot');
    const title = el('h2');
    const toggle = button('', () => { line = !line; draw(); });
    const desc = div('metricInfo');
    const alternatives = div('otherMetrics');
    const controls = [];
    const rows = metrics[0].source.series.map((r, i) =>
      [r.period, ...metrics.map(m => m.source.series[i][m.key])]);
    const head = [unitNow === 'WEEK' ? '주 시작일(월)' : '기간', ...metrics.map(m => m.name + '(' + m.suffix + ')')];
    const table = el('table', {}, el('thead', {}, el('tr', {}, head.map(h => el('th', {}, h)))),
      el('tbody', {}, rows.map(([p, ...values]) => el('tr', {}, el('td', {}, p), values.map(v => el('td', {}, num(v)))))));
    const box = el('section', {className:'box chart trend'},
      div('plotHead', title, toggle), alternatives, plot, desc,
      el('details', {}, el('summary', {}, '기간별 상세 표'), div('statScroll', table)));
    if (!metrics.some(m => m.key === selected)) selected = metrics[0].key;
    metrics.forEach((m,i) => {
      const value = m.source[m.key], prev = m.previous;
      const control = button('', () => { selected = m.key; draw(); });
      if (i < mainCount) {
        const change = value - prev;
        const diff = !change ? '변동 없음' : (change > 0 ? '▲ ' : '▼ ') +
          (prev > 0 ? ratio(Math.abs(change), prev) : m.format(Math.abs(change)));
        control.className = 'kpi';
        control.append(el('span', {className:'k'}, m.name), el('b', {}, m.format(value)),
          div('comparison', el('span', {className: 'delta ' + (!change ? 'flat' : change > 0 ? 'good' : 'bad')}, diff),
            note('직전 ' + m.format(prev))));
        cards.append(control);
      } else {
        control.textContent = m.name + ' ' + m.format(value);
        alternatives.append(control);
      }
      controls.push(control);
    });
    function draw() {
      const m = metrics.find(item => item.key === selected);
      controls.forEach((c,i) => c.setAttribute('aria-pressed', String(metrics[i] === m)));
      title.textContent = m.name + ' 추이 (' + m.suffix + ')';
      toggle.hidden = m.source.series.length < 2;
      toggle.textContent = line ? '막대로 보기' : '선으로 보기';
      const s = m.source;
      desc.textContent = m.key === 'joined' ? '현재 활성 회원 ' + num(s.active) + '명 · 기간 내 탈퇴 ' + num(s.withdrawn) + '명'
        : m.key === 'orders' || m.key === 'average' ? '주문일 기준 · 전체 주문 ' + num(s.allOrders) + '건 · 결제 주문의 결제 예정 금액 평균'
        : '순매출 = 승인일 기준 결제액 − 환불 완료일 기준 환불액';
      if (unitNow === 'WEEK') desc.textContent += ' · 월요일 시작';
      if (s.series.every(r => r[m.key] === 0)) {
        plot.replaceChildren(div('noValues', '조회 기간의 ' + m.name + ' 값이 모두 0' + m.suffix + '입니다.'));
        return;
      }
      columns(plot, s.series, m.key, {line:line && !toggle.hidden, money:m.suffix === '원',
        tipLines:r => metrics.filter(x => x.source === s).map(x => [x.name, x.format(r[x.key])])});
    }
    observer = new ResizeObserver(draw);
    observer.observe(plot);
    return box;
  }

  function paymentPanel(sales) {
    const box = panel('결제 수단별 비중', note('승인 금액 기준 · 환불 차감 전'));
    if (!sales.paid) { box.append(div('empty', '승인 금액이 없습니다.')); return box; }
    const colors = ['#315de6','#13aa9d','#f0aa3f','#9467df','#ef7284','#8392aa'];
    const ring = div('statRing', div('ringLabel', note('총 승인 금액'), el('strong', {}, won(sales.paid))));
    let start = 0;
    const stops = [];
    box.append(ring);
    sales.methods.forEach((m,i) => {
      const color = colors[i % colors.length], end = start + m.amount / sales.paid * 100;
      stops.push(color + ' ' + start + '% ' + end + '%');
      start = end;
      const dot = el('i');
      dot.style.backgroundColor = color;
      box.append(div('methodRow', dot, el('span', {}, m.name, note(num(m.count) + '건')),
        el('strong', {}, won(m.amount)), el('b', {}, ratio(m.amount, sales.paid))));
    });
    ring.style.backgroundImage = 'conic-gradient(' + stops.join(',') + ')';
    return box;
  }

  function returnPanel(r) {
    const reasons = div('reasonRanks');
    hbars(reasons, r.reasons.map(x => ({name:x.name, value:x.count, rank:false,
      tip:[['신청',num(x.count) + '건'],['비율',ratio(x.count,r.requests)]]})), {fmt:v => num(v) + '건'});
    return panel('반품·교환', note('신청일 기준 · 철회 제외'),
      div('returnRate', el('b', {}, ratio(r.requests,r.paidOrders)), '신청 ' + num(r.requests) + '건 / 결제 주문 ' + num(r.paidOrders) + '건'),
      note('같은 기간의 두 건수를 비교합니다. 이전 주문의 신청도 포함됩니다.'),
      div('typeList', r.types.map(t => el('span', {}, t.name + ' ' + num(t.count) + '건'))),
      el('h3', {}, '신청 사유'), reasons,
      el('h3', {}, '주문 상품 취소율'), num(r.canceledItems) + '개 / ' + num(r.items) + '개 · ' + ratio(r.canceledItems,r.items));
  }

  const query = new URLSearchParams(location.search);
  if (query.has('from') && query.has('to')) {
    $('#from').value = query.get('from');
    $('#to').value = query.get('to');
    $('#unit').value = UNIT[query.get('unit')] ? query.get('unit') : 'MONTH';
    load();
  } else $('.seg button[data-months]').click();
})();
