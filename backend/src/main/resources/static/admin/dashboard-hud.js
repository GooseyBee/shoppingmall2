// 실시간 관제 화면(2027-01-01 ◆). 라이브러리 없이 SVG와 DOM만 씀.
// 자료: GET /api/admin/stats/live/stream(1초마다 한 장, text/event-stream). 안 되면 5초마다 /live를 물음.
// 지킬 것: 자료가 없으면 "자료 없음"이라고 씀(가짜 숫자 없음), 색만으로 뜻을 전하지 않음(모양·글 함께), 움직임 줄이기 설정이면 멈춤.
(() => {
  const $ = s => document.querySelector(s);
  const el = (tag, props = {}, ...kids) => {
    const e = Object.assign(document.createElement(tag), props);
    e.append(...kids.flat().filter(k => k !== null && k !== undefined && k !== false));
    return e;
  };
  const svg = (tag, attrs = {}) => {
    const e = document.createElementNS('http://www.w3.org/2000/svg', tag);
    for (const [k, v] of Object.entries(attrs)) e.setAttribute(k, v);
    return e;
  };
  const num = n => Number(n).toLocaleString('ko-KR');
  const short = n => { const a = Math.abs(n); return a >= 1e8 ? (n / 1e8).toFixed(1) + '억' : a >= 1e4 ? num(Math.round(n / 1e4)) + '만' : num(n); };
  const still = matchMedia('(prefers-reduced-motion: reduce)').matches;
  const KIND = {AI: 'AI 손님', RULE: '규칙 손님', HUMAN: '사람'};
  const METHOD = {CARD: '카드', KAKAOPAY: '카카오페이', NAVERPAY: '네이버페이', TOSSPAY: '토스페이', PAYCO: '페이코', TRANSFER: '계좌이체', VIRTUAL_ACCOUNT: '가상계좌'};

  // ── 연결: 흘려보내기 → 안 되면 5초 묻기
  let source, pollTimer, lastAt = 0, fails = 0;
  const conn = (state, text) => { $('#conn').dataset.state = state; $('#conn span').textContent = text; };
  function stream() {
    clearInterval(pollTimer);
    source = new EventSource('/api/admin/stats/live/stream');
    source.addEventListener('snapshot', e => { fails = 0; conn('live', '실시간 연결됨'); draw(JSON.parse(e.data)); });
    source.onerror = () => {
      // 5분마다 서버가 끊고 브라우저가 다시 잇는 것은 정상. 이어지지 않으면 묻기로 바꿈
      if (++fails >= 2) { source.close(); poll(); }
    };
  }
  async function ask() {
    try {
      const res = await fetch('/api/admin/stats/live', {headers: {Accept: 'application/json'}});
      const data = await res.json().catch(() => ({}));
      if (!res.ok) {
        if (data.code === 'ADMIN_LOGIN_REQUIRED' || data.code === 'PASSWORD_CHANGE_REQUIRED') { location.href = '/admin/login.html'; return false; }
        conn('down', '읽지 못함');
        $('#msg').hidden = false;
        $('#msg').textContent = data.message || `실시간 숫자를 읽지 못했습니다(${res.status})`;
        return res.status !== 403;      // 권한이 없으면 다시 묻지 않음
      }
      $('#msg').hidden = true;
      draw(data);
      return true;
    } catch (e) {
      conn('down', '서버에 닿지 않음 · 다시 시도하는 중');
      return true;
    }
  }
  function poll() {
    conn('poll', '5초마다 새로 읽는 중');
    clearInterval(pollTimer);
    pollTimer = setInterval(async () => { if (!(await ask())) clearInterval(pollTimer); }, 5000);
    setTimeout(() => { if ($('#conn').dataset.state === 'poll') { clearInterval(pollTimer); fails = 0; stream(); } }, 60000);   // 1분 뒤 실시간을 다시 시도
  }
  // 오래 소식이 없으면 끊긴 것으로 보임(숫자가 멈췄는데 살아 있는 척하지 않음)
  setInterval(() => { if (lastAt && Date.now() - lastAt > 12000) conn('down', '12초 넘게 새 숫자가 없음'); }, 3000);
  document.addEventListener('visibilitychange', () => {
    if (document.hidden) { source && source.close(); clearInterval(pollTimer); }
    else { fails = 0; stream(); }
  });

  // ── 숫자가 굴러 올라감
  const shown = new Map();
  function roll(node, to, fmt = num) {
    const from = shown.has(node) ? shown.get(node) : null;
    shown.set(node, to);
    if (to === null || to === undefined) { node.textContent = '–'; return false; }
    if (from === null || from === to || still) { node.textContent = fmt(to); return from !== null && from !== to; }
    const t0 = performance.now(), dur = 600;
    const step = now => {
      if (shown.get(node) !== to) return;
      const p = Math.min(1, (now - t0) / dur), e = 1 - Math.pow(1 - p, 4);
      node.textContent = fmt(Math.round(from + (to - from) * e));
      if (p < 1) requestAnimationFrame(step);
    };
    requestAnimationFrame(step);
    return true;
  }
  const bump = node => { const k = node.closest('.kpi'); k.classList.remove('bump'); void k.offsetWidth; k.classList.add('bump'); };

  // ── 1초마다 스스로 가는 것: 시계, 마지막 결제 뒤 흐른 시간
  function tick() {
    if (!lastAt) return;
    const now = new Date(Date.now() + serverSkew), p = n => String(n).padStart(2, '0');
    $('#clock').textContent = `${p(now.getHours())}:${p(now.getMinutes())}:${p(now.getSeconds())}`;
    ago();
  }
  setInterval(tick, 1000);
  function delta(node, diff) {
    if (!(diff > 0)) return;
    const k = node.closest('.kpi');
    let d = k.querySelector('.delta');
    if (!d) k.append(d = el('span', {className: 'delta', 'aria-hidden': 'true'}));
    d.textContent = `▲ ${num(diff)}`;
    d.classList.remove('show'); void d.offsetWidth; d.classList.add('show');
  }

  // ── 한 장을 받아 화면 전체를 고침
  let first = true;
  function draw(d) {
    lastAt = Date.now();
    serverSkew = new Date(d.now).getTime() - Date.now();
    tick();
    const t = d.today, before = shown.get($('#kAmount'));
    if (roll($('#kAmount'), t.paidAmount)) { bump($('#kAmount')); delta($('#kAmount'), t.paidAmount - before); }
    if (roll($('#kCount'), t.paidCount)) bump($('#kCount'));
    roll($('#kAvg'), t.averageAmount);
    roll($('#kCancel'), t.canceledAmount);
    $('#kCountSub').textContent = t.failedCount ? `실패 ${num(t.failedCount)}건` : '실패 없음';
    $('#kCancelSub').textContent = `취소 ${num(t.canceledCount)}건`;
    withChange(d.events);
    const lastPaid = d.events.find(e => e.result === 'PAID');
    lastPaidAt = lastPaid ? new Date(lastPaid.at).getTime() : null;
    lastMinutes = d.minutes;
    pipe(d);
    tubes(d.flow);
    minis(d.minutes);
    aging(d.aging);
    hours(d.hours, Number(d.now.slice(11, 13)));
    xview(d.points, d.minutes);
    ticker(d.events, d.collab);
    movers(d.movers);
    gauges(d);
    region(d.regions);
    who(d.shoppers, d.collab);
    collab(d.collab);
    first = false;
  }

  function niceMax(v) {
    if (v <= 0) return 0;
    const p = Math.pow(10, Math.floor(Math.log10(v))), f = v / p;
    return (f <= 1 ? 1 : f <= 2 ? 2 : f <= 5 ? 5 : 10) * p;
  }
  const pct = (v, of) => (v / of * 100) + '%';

  // ── 작은 실시간 선 그래프(지난 60분). 가장 높은 점에 값, 오른쪽 끝에 지금 점
  function line(id, list, pick, fmt, headId) {
    const c = $(id), box = c.parentElement, W = 300, H = 92, n = list.length, vals = list.map(pick);
    const max = Math.max(...vals), top = niceMax(max) || 1;
    const x = i => i / (n - 1) * W, y = v => H - 4 - v / top * (H - 22);
    const d = vals.map((v, i) => (i ? 'L' : 'M') + x(i).toFixed(1) + ' ' + y(v).toFixed(1)).join('');
    c.setAttribute('viewBox', `0 0 ${W} ${H}`);
    c.replaceChildren(svg('line', {class: 'gridline', x1: 0, x2: W, y1: y(top), y2: y(top)}), svg('line', {class: 'gridline', x1: 0, x2: W, y1: y(0), y2: y(0)}),
      svg('path', {class: 'ar', d: `${d}L${W} ${y(0)}L0 ${y(0)}Z`}), svg('path', {class: 'ln', d}));
    box.querySelectorAll('.pk,.pklab,.nowdot,.xl').forEach(e => e.remove());
    const pi = vals.indexOf(max);
    if (max > 0) {
      const left = Math.min(88, Math.max(12, x(pi) / W * 100));
      box.append(el('i', {className: 'pk', style: `left:${pct(x(pi), W)};top:${pct(y(max), H)}`}), el('span', {className: 'pklab', style: `left:${left}%;top:${pct(y(max), H)}`}, `${list[pi].t} ${fmt(max)}`));
    }
    box.append(el('i', {className: 'nowdot', style: `left:100%;top:${pct(y(vals[n - 1]), H)}`}), el('span', {className: 'xl'}, list[0].t), el('span', {className: 'xl end'}, list[n - 1].t));
    $(headId).textContent = fmt(vals[n - 1]);
  }
  function minis(list) {
    line('#m1', list, m => m.amount, v => short(v) + '원', '#m1v');
    line('#m2', list, m => m.count, v => num(v) + '건', '#m2v');
    line('#m3', list, m => m.count ? Math.round(m.amount / m.count) : 0, v => v ? short(v) + '원' : '–', '#m3v');
    if ($('details.table').open || first) $('#minuteRows').replaceChildren(...[...list].reverse().map(m => el('tr', {}, el('td', {}, m.t), el('td', {}, num(m.amount) + '원'), el('td', {}, num(m.count)), el('td', {}, m.count ? num(Math.round(m.amount / m.count)) + '원' : '–'))));
  }
  let lastMinutes = [];
  $('details.table').addEventListener('toggle', () => lastMinutes.length && minis(lastMinutes));

  // ── 상품준비 중인 주문상품을 주문 뒤 지난 날로 쌓음(칸 하나가 같은 수)
  const AGE_COLOR = ['var(--glow)', 'var(--good)', 'var(--warn)', 'var(--bad)'];
  function aging(list) {
    const max = Math.max(1, ...list.map(a => a.count)), total = list.reduce((a, b) => a + b.count, 0), unit = Math.max(1, Math.ceil(max / 11));
    $('#eqv').textContent = `${num(total)}개` + (unit > 1 ? ` · 칸 하나 ${num(unit)}개` : '');
    $('#eq').replaceChildren(...list.map((a, i) => {
      const n = a.count ? Math.max(1, Math.round(a.count / unit)) : 0;
      const bars = el('div', {className: 'bars'}, ...Array.from({length: n}, () => el('i')), el('b', {}, num(a.count)));
      bars.style.setProperty('--c', AGE_COLOR[i]); bars.style.setProperty('--n', n);
      return el('div', {className: 'col', role: 'listitem', title: `${a.label}: ${num(a.count)}개`}, bars, el('span', {}, (i === 3 && a.count ? '⚠ ' : '') + a.label));
    }));
  }

  // ── 시간별 결제 건수: 오늘(앞, 밝은 막대)과 어제(뒤, 흐린 막대)
  function hours(list, nowHour) {
    const c = $('#hours'), box = c.parentElement, W = 300, H = 92, bw = W / 24;
    const top = niceMax(Math.max(...list.map(h => Math.max(h.today, h.yesterday)))) || 1, y = v => H - 4 - v / top * (H - 22);
    c.setAttribute('viewBox', `0 0 ${W} ${H}`);
    const kids = [svg('line', {class: 'gridline', x1: 0, x2: W, y1: y(0), y2: y(0)})];
    list.forEach((h, i) => {
      if (h.yesterday) kids.push(svg('rect', {class: 'yest', x: (i * bw + 1).toFixed(1), y: y(h.yesterday).toFixed(1), width: (bw - 2).toFixed(1), height: (y(0) - y(h.yesterday)).toFixed(1)}));
      if (h.today) kids.push(svg('rect', {class: 'today', x: (i * bw + 3).toFixed(1), y: y(h.today).toFixed(1), width: (bw - 6).toFixed(1), height: (y(0) - y(h.today)).toFixed(1), rx: 1}));
    });
    c.replaceChildren(...kids);
    box.querySelectorAll('.pklab,.xl').forEach(e => e.remove());
    const h = list[nowHour];
    box.append(el('span', {className: 'pklab', style: `left:${Math.min(86, Math.max(14, (nowHour + .5) / 24 * 100))}%;top:${pct(y(Math.max(h.today, h.yesterday)), H)}`}, `${nowHour}시 ${num(h.today)}건 (어제 ${num(h.yesterday)})`),
      el('span', {className: 'xl'}, '0시'), el('span', {className: 'xl end'}, '23시'));
  }

  // ── 결제 흐름 띠: 왼쪽에서 들어와 가운데(상품준비)로, 결제가 끝나면 오른쪽으로. 점 하나가 실제 결제 하나
  const RINGS = 26;
  function pipeInit() {
    const p = $('#pipe'), kids = [];
    for (const off of [-22, -11, 0, 11, 22]) {
      kids.push(svg('path', {class: 'lane', d: `M0 ${42 + off} C140 ${42 + off} 200 ${42 + off * .35} 262 ${42 + off * .35}`}));
      kids.push(svg('path', {class: 'lane', d: `M538 ${42 + off * .35} C600 ${42 + off * .35} 660 ${42 + off} 800 ${42 + off}`}));
    }
    kids.push(svg('rect', {class: 'cap', x: 262, y: 8, width: 276, height: 68, rx: 34}));
    for (let i = 0; i < RINGS; i++) kids.push(svg('ellipse', {class: 'ring', cx: 284 + i * (232 / (RINGS - 1)), cy: 42, rx: 5, ry: 27}));
    p.replaceChildren(...kids);
  }
  pipeInit();
  function fly(from, to, cls, delay) {
    if (still || document.hidden) return;
    const box = $('.pipebox'), d = el('i', {className: 'dotp ' + cls}), w = box.clientWidth, jitter = (Math.random() - .5) * 30;
    box.append(d);
    d.animate([{transform: `translate(${from * w}px, ${jitter}px)`, opacity: 0}, {opacity: 1, offset: .15}, {transform: `translate(${to * w}px, ${jitter * .3}px)`, opacity: cls ? 0 : 1}],
      {duration: 1100, delay, easing: 'cubic-bezier(.3, 0, .2, 1)', fill: 'both'}).onfinish = () => d.remove();
  }
  const piped = new Set();
  function pipe(d) {
    roll($('#pIn'), d.pulse.requested); roll($('#pOut'), d.pulse.approved); roll($('#pMid'), d.flow.PREPARING);
    const rings = [...document.querySelectorAll('#pipe .ring')], max = Math.max(1, d.flow.PREPARING, d.flow.SHIPPING, d.flow.DELIVERED, d.flow.PENDING);
    const on = d.flow.PREPARING ? Math.max(1, Math.round(d.flow.PREPARING / max * RINGS)) : 0;
    rings.forEach((r, i) => r.classList.toggle('on', i < on));
    let k = 0;
    for (const e of [...d.events].reverse()) {       // 오래된 것부터
      const key = e.paymentId + e.result;
      if (piped.has(key)) continue;
      piped.add(key);
      if (first) continue;
      const delay = k++ * 180;
      fly(0, .34, '', delay);                                    // 들어옴
      if (e.result === 'PAID') { fly(.66, 1, '', delay + 1000); const r = rings[Math.max(0, on - 1)]; r && setTimeout(() => { r.classList.remove('pulse'); void r.getBBox(); r.classList.add('pulse'); }, delay + 900); }
      else fly(.34, .42, 'fail', delay + 1000);                   // 실패: 가운데 앞에서 사라짐
    }
  }

  // ── 단계별 원통: 지금 그 단계에 있는 주문상품 수. 수가 늘면 위에서 점이 떨어짐
  const FLOW = [['PENDING', '결제대기'], ['PREPARING', '상품준비'], ['SHIPPING', '배송중'], ['DELIVERED', '배송완료']];
  const flowBefore = {};
  function tubes(f) {
    const max = Math.max(1, ...FLOW.map(([k]) => f[k] || 0)), host = $('#tubes');
    if (!host.children.length) host.replaceChildren(...FLOW.map(([k, name]) => el('li', {className: 'tube', id: 'tube-' + k},
      el('div', {className: 'glass'}, el('div', {className: 'stack'}), el('b', {className: 'n'}, '–')), el('a', {href: '/admin/orders.html?itemStatus=' + k}, name))));
    FLOW.forEach(([k, name]) => {
      const t = $('#tube-' + k), n = f[k] || 0, glass = t.querySelector('.glass');
      t.querySelector('.stack').style.setProperty('--h', (n ? Math.max(4, n / max * 86) : 0) + '%');
      if (n) delete t.dataset.empty; else t.dataset.empty = '';
      t.querySelector('.n').textContent = num(n);
      t.title = `${name}: ${num(n)}개`;
      const more = Math.min(6, n - (flowBefore[k] ?? n));
      if (more > 0 && !still) for (let i = 0; i < more; i++) {
        const d = el('i', {className: 'drop'});
        glass.append(d);
        d.animate([{transform: 'translateY(0)', opacity: 0}, {opacity: 1, offset: .2}, {transform: `translateY(${glass.clientHeight * (1 - Math.max(4, n / max * 86) / 100)}px)`, opacity: 1}],
          {duration: 900, delay: i * 160, easing: 'cubic-bezier(.5, 0, .9, .6)', fill: 'both'}).onfinish = () => d.remove();
      }
      flowBefore[k] = n;
    });
  }

  // ── 결제 점 그림: 지난 60분, 점 하나가 결제 하나(가로 = 시각, 세로 = 금액). 모양·색 = 손님 종류, ✕ = 실패
  const plotted = new Set();
  function xview(points, minutes) {
    const box = $('#xBox'), c = $('#xview'), W = 300, H = 190;
    const top = niceMax(Math.max(0, ...points.map(p => p[2]))) || 1, y = v => H - 6 - v / top * (H - 16), x = ago => (1 - Math.min(3600, ago) / 3600) * 100;
    c.setAttribute('viewBox', `0 0 ${W} ${H}`);
    c.replaceChildren(...[0, .5, 1].map(f => svg('line', {class: 'gridline', x1: 0, x2: W, y1: y(top * f), y2: y(top * f)})));
    box.querySelectorAll('.pt,.ylab,.xlab').forEach(e => e.remove());
    [.5, 1].forEach(f => box.append(el('span', {className: 'ylab', style: `top:${pct(y(top * f), H)}`}, short(top * f) + '원')));
    box.append(el('span', {className: 'xlab'}, minutes[0].t), el('span', {className: 'xlab end'}, minutes[minutes.length - 1].t));
    for (const [id, ago, amount, kind, failed] of points) {
      const isNew = !plotted.has(id) && !first;
      plotted.add(id);
      box.append(el('i', {className: `pt ${kind}${failed ? ' fail' : ''}${isNew ? ' new' : ''}`, style: `left:${x(ago)}%;top:${pct(y(amount), H)}`,
        title: `${KIND[kind]} · ${num(amount)}원${failed ? ' · 결제 실패' : ''} · ${Math.round(ago / 60)}분 전`}, failed ? '✕' : ''));
    }
    const ok = points.filter(p => !p[4]).length;
    $('#xRate').textContent = points.length ? `${num(points.length)}건 가운데 성공 ${(ok / points.length * 100).toFixed(1)}%` : '결제 없음';
    $('#xDesc').textContent = points.length ? `지난 60분 결제 ${points.length}건, 성공 ${ok}건, 실패 ${points.length - ok}건.` : '지난 60분 동안 결제가 없습니다.';
    if (plotted.size > 2000) { const keep = new Set(points.map(p => p[0])); plotted.forEach(k => keep.has(k) || plotted.delete(k)); }
  }

  // ── 체결(방금 끝난 결제). ▲▼는 바로 앞에 승인된 결제 금액과 견준 것
  const seen = new Set();
  function reasons(c) {
    const map = new Map();
    for (const r of (c && c.shoppers && c.shoppers.recent) || []) if (r.orderNumber) map.set(r.orderNumber, r);
    return map;
  }
  /** 승인된 결제마다 바로 앞 승인 결제와의 차이를 붙임(events는 최신이 앞) */
  function withChange(events) {
    const paid = events.filter(e => e.result === 'PAID');
    paid.forEach((e, i) => { const prev = paid[i + 1]; e.change = prev ? e.amount - prev.amount : null; });
    return events;
  }
  const chg = d => d === null || d === undefined ? null : el('span', {className: 'chg ' + (d > 0 ? 'up' : d < 0 ? 'down' : '')}, d > 0 ? `▲${num(d)}` : d < 0 ? `▼${num(-d)}` : '–');
  function ticker(events, c) {
    const why = reasons(c), list = $('#ticker');
    $('#tickerEmpty').hidden = events.length > 0;
    const rows = events.map(e => {
      const key = e.paymentId + e.result, isNew = !seen.has(key) && !first;
      seen.add(key);
      const r = why.get(e.orderNumber), failed = e.result === 'FAILED';
      const more = e.itemCount > 1 ? ` 외 ${e.itemCount - 1}개` : '';
      return el('li', {className: (failed ? 'failed' : '') + (isNew ? ' new ' + (e.change < 0 ? 'tick-down' : 'tick-up') : '')},
        el('span', {className: 't'}, (e.at || '').slice(11, 19)),
        el('span', {className: 'name', title: (e.productName || '') + more}, (e.productName || '상품 이름 없음') + more),
        el('span', {className: 'amt ' + (failed ? '' : e.change > 0 ? 'up' : e.change < 0 ? 'down' : '')}, num(e.amount) + '원'),
        el('span', {className: 'meta'},
          el('span', {className: 'tag ' + e.shopper}, el('i', {'aria-hidden': 'true'}), KIND[e.shopper] + (r && r.nick ? ` · ${r.nick}` : '')),
          failed ? el('span', {className: 'tag FAILED'}, '✕ 결제 실패') : el('span', {}, `${METHOD[e.method] || e.method} · ${e.region}`),
          failed ? null : chg(e.change)),
        r && r.reason ? el('span', {className: 'why', title: r.reason}, `“${r.reason}”`) : null);
    });
    list.replaceChildren(...rows);
    if (seen.size > 400) { const keep = new Set(events.map(e => e.paymentId + e.result)); seen.forEach(k => keep.has(k) || seen.delete(k)); }
  }

  // ── 마지막 결제 뒤 흐른 시간(1초마다 스스로 감)
  let lastPaidAt = null, serverSkew = 0;       // serverSkew: 서버 시각 - 이 컴퓨터 시각(밀리초)
  function ago() {
    if (lastPaidAt === null) { $('#qAgo').textContent = '–'; return; }
    const sec = Math.max(0, Math.round((Date.now() + serverSkew - lastPaidAt) / 1000));
    $('#qAgo').textContent = sec < 60 ? `${sec}초` : sec < 3600 ? `${Math.floor(sec / 60)}분 ${sec % 60}초` : `${Math.floor(sec / 3600)}시간`;
  }

  // ── 많이 팔린 상품(지난 60분). 순위가 바뀌면 ▲▼, 수량이 늘면 깜빡임
  let rankBefore = new Map(), qtyBefore = new Map();
  function movers(list) {
    list = list || [];
    $('#moversEmpty').hidden = list.length > 0;
    const max = Math.max(1, ...list.map(m => m.quantity));
    const shown = list.slice(0, 10);
    $('#movers').replaceChildren(...shown.map((m, i) => {
      const was = rankBefore.get(m.productName), grew = !first && (qtyBefore.get(m.productName) || 0) < m.quantity;
      const mv = first || was === undefined ? (first ? '' : '새') : was > i ? `▲${was - i}` : was < i ? `▼${i - was}` : '';
      const li = el('li', {className: grew ? 'tick-up' : '', title: `${m.productName}: ${num(m.quantity)}개, ${num(m.amount)}원`},
        el('span', {className: 'rk'}, String(i + 1)), el('span', {className: 'nm'}, m.productName),
        el('span', {className: 'mv ' + (mv.startsWith('▲') || mv === '새' ? 'up' : mv.startsWith('▼') ? 'down' : '')}, mv), el('b', {}, num(m.quantity) + '개'));
      li.style.setProperty('--w', (m.quantity / max * 100) + '%');
      return li;
    }));
    rankBefore = new Map(shown.map((m, i) => [m.productName, i]));
    qtyBefore = new Map(list.map(m => [m.productName, m.quantity]));
  }

  // ── 원형 계기
  const RING = 2 * Math.PI * 50;
  function gauge(id, ratio, big, small, level) {
    const g = $(id);
    g.dataset.level = level || '';
    if (!ratio) g.dataset.empty = ''; else delete g.dataset.empty;      // 0이거나 자료가 없으면 빛나는 끝점도 그리지 않음
    g.querySelector('.val').style.strokeDashoffset = ratio === null ? RING : RING * (1 - Math.max(0, Math.min(1, ratio)));
    g.querySelector('b').textContent = big;
    g.querySelector('small').textContent = small;
  }
  function gauges(d) {
    const t = d.today, rate = t.successRate;
    gauge('#gSuccess', rate === null ? null : rate / 100, rate === null ? '자료 없음' : rate + '%',
      rate === null ? '오늘 결제 시도 없음' : `성공 ${num(t.paidCount)} · 실패 ${num(t.failedCount)}`, rate === null ? '' : rate < 80 ? 'bad' : rate < 95 ? 'warn' : '');
    const b = d.aiBudget;
    if (!b) gauge('#gBudget', null, '자료 없음', '장부를 읽지 못함', '');
    else {
      const used = b.usedUsd + b.heldUsd, r = b.limitUsd ? used / b.limitUsd : 0;
      gauge('#gBudget', r, '$' + used.toFixed(2), b.blocked ? `⚠ 한도 $${b.limitUsd.toFixed(0)}에 닿음` : `한도 $${b.limitUsd.toFixed(0)} · 오늘 $${b.todayUsd.toFixed(2)}`, b.blocked ? 'bad' : r > .7 ? 'warn' : '');
    }
  }

  // ── 오늘 배송지: 시도 17곳을 대략의 자리에 놓은 타일
  const MAP = [null, null, '강원', null, '인천', '서울', '경기', null, '충남', '세종', '충북', '경북', null, '대전', null, '대구', '전북', null, '경남', '울산', '광주', '전남', null, '부산', null, '제주', null, null];
  const before = {};
  function region(list) {
    const by = Object.fromEntries(list.map(r => [r.region, r])), max = Math.max(1, ...list.map(r => r.count));
    $('#mapEmpty').hidden = list.length > 0;
    const unknown = by['모름'];
    $('#map').replaceChildren(...MAP.map(name => {
      if (!name) return el('div', {className: 'tile gap', 'aria-hidden': 'true'});
      const r = by[name], n = r ? r.count : 0;
      const t = el('div', {className: 'tile' + (n ? ' on' : '') + (!first && n > (before[name] || 0) ? ' ping' : ''), role: 'listitem', tabIndex: 0,
        title: n ? `${name}: ${num(n)}건, ${num(r.amount)}원` : `${name}: 없음`, 'aria-label': n ? `${name} ${num(n)}건 ${num(r.amount)}원` : `${name} 없음`},
        el('span', {}, name), el('b', {}, n ? num(n) : '·'));
      t.style.setProperty('--d', (30 + 70 * Math.sqrt(n / max)) + '%');
      before[name] = n;
      return t;
    }));
    if (unknown) $('#map').append(el('div', {className: 'tile on', role: 'listitem', style: 'grid-column:3 / span 2;aspect-ratio:auto;padding:6px'}, el('span', {}, `우편번호 모름 ${num(unknown.count)}건`)));
  }

  // ── 누가 샀나
  function who(s, c) {
    const keys = ['AI', 'RULE', 'HUMAN'], total = keys.reduce((a, k) => a + s[k].count, 0);
    const color = {AI: 'var(--ai)', RULE: 'var(--rule)', HUMAN: 'var(--human)'};
    $('#split').setAttribute('aria-label', total ? keys.map(k => `${KIND[k]} ${s[k].count}건`).join(', ') : '오늘 결제된 주문 없음');
    $('#split').replaceChildren(...(total ? keys.filter(k => s[k].count).map(k => el('i', {style: `flex:${s[k].count} 0 0;background:${color[k]}`, title: `${KIND[k]} ${num(s[k].count)}건`})) : [el('i', {className: 'none'})]));
    $('#legend').replaceChildren(...keys.map(k => el('li', {}, el('span', {className: 'tag ' + k}, el('i', {'aria-hidden': 'true'}), KIND[k]),
      el('b', {}, num(s[k].count) + '건'), total ? `${Math.round(s[k].count / total * 100)}% · ${short(s[k].amount)}원` : '')));
    const recent = ((c && c.shoppers && c.shoppers.recent) || []).filter(r => r.reason).slice(-5).reverse();
    const sh = c && c.shoppers;
    $('#saidState').textContent = !sh ? '' : sh.active ? '▶ 지금 돌고 있음' : sh.lastAt ? `멈춤 · 마지막 ${sh.lastAt.slice(11)}` : '기록 없음';
    $('#saidEmpty').hidden = recent.length > 0;
    $('#said').replaceChildren(...recent.map(r => el('li', {className: r.kind}, `“${r.reason}”`,
      el('small', {}, `${(r.at || '').slice(11, 19)} · ${r.nick} · ${r.action === 'buy' ? (r.ok ? `${r.product} 삼` : `${r.product} 사려다 실패`) : '사지 않음'} · ${r.kind === 'AI' ? 'AI가 고름' : '규칙으로 고름'}`))));
  }

  // ── AI 협업(작업 줄)
  function collab(c) {
    const ok = c && Array.isArray(c.agents);
    $('#collabEmpty').hidden = ok;
    $('#collabAt').textContent = ok ? `${c.at.slice(11)} 기준` : '';
    if (!ok) { $('#agents').replaceChildren(); $('#tasks').replaceChildren(); return; }
    $('#agents').replaceChildren(...c.agents.map(a => {
      const human = a.runner === 'human';
      const state = a.running ? `▶ 일하는 중 ${a.running.seconds}초` : human ? (a.waitingHuman ? `● 확인 기다림 ${a.waitingHuman}건` : '기다리는 일 없음') : a.open ? `줄 ${a.open}건` : '쉬는 중';
      return el('li', {}, el('b', {}, `${a.name} · ${a.role}`), el('span', {className: 'state' + (a.running ? ' run' : '')}, state),
        el('small', {}, human ? '사람이 승인·거절' : `${({mock: '가짜 작업자', command: '정해진 명령', claude: '진짜 AI', codex: '진짜 AI'})[a.runner] || a.runner} · 지난 1시간 ${a.runsLastHour}건${a.maxPerHour ? ' / 한도 ' + a.maxPerHour : ''}${a.running && a.running.title ? ' · ' + a.running.title : ''}`));
    }));
    const STATE = {DONE: '끝', RUNNING: '도는 중', QUEUED: '줄', RECEIVED: '받음', WAITING_HUMAN: '사람 확인', REJECTED: '거절', FAILED: '실패', THROTTLED: '한도 대기', UNKNOWN: '결과 모름'};
    $('#tasks').replaceChildren(...c.recent.slice(0, 6).map(t => el('li', {}, el('span', {className: 't'}, t.at), el('span', {className: 'ti', title: t.title}, `${t.agent} · ${t.title || t.kind}`),
      el('span', {}, (STATE[t.state] || t.state) + (t.seconds ? ` ${t.seconds}초` : '')))));
  }

  // ── AI 연결: 채팅 두 개 → 모델 → 도구, 아래 줄은 규칙 점검. 3초마다 /agent-link를 읽음.
  // 빛(점)은 새 도구 호출이 실제로 생겼을 때만 지나감. 가운데 고리는 '켜져 있음' 표시라 진짜 AI로 켜져 있을 때만 돎.
  const TOOL = {my_orders: '내 주문 목록', order_status: '주문 상태', search_products: '상품 찾기', my_points: '내 적립금', shop_policies: '정책 안내',
    faq_search: '자주 묻는 질문', cancel_unpaid_order: '입금 전 주문 취소', ask_one_to_one: '1:1 문의 남기기', work_summary: '오늘 할 일', find_orders: '주문 찾기',
    stock_alerts: '재고 알림', adjust_points: '적립금 조정', aging_items: '오래 머문 상품준비', today_sales: '오늘 결제', screen_dwell: '오래 머문 화면',
    screen_flow: '화면 이동 흐름', ops_findings: '운영 점검 결과'};
  const CALL = {DONE: '끝', REJECTED: '사람이 거절', DENIED: '막음', FAILED: '실패', ASKED: '승인 기다림', RUNNING: '도는 중'};
  const CHECK = {RECONCILE: '정합성', SECURITY: '보안 관제', GOVERNANCE: '행동 감사', PRIVACY: '개인정보', INCIDENT: '장애 분석'};
  const CORE = {x: 470, y: 230}, CHAT_Y = {CUSTOMER: 130, ADMIN: 330}, ROW_Y = 512;
  const link = {sig: '', lastId: null, ranAt: null, pills: {}, wires: {}, chat: {}, gems: {}, busy: 0};
  const hhmmss = t => (t || '').slice(11, 19);
  const row = cells => el('tr', {}, cells.map(c => el('td', {}, c)));
  const usd = n => '$' + Number(n).toFixed(n < 1 ? 3 : 2);
  const text = (x, y, str, cls = '', anchor = 'start') => { const t = svg('text', {x, y, class: cls, 'text-anchor': anchor}); t.textContent = str; return t; };

  function buildLink(d) {
    const v = $('#linkView');
    v.replaceChildren();
    Object.assign(link, {pills: {}, wires: {}, chat: {}, gems: {}});
    const wires = svg('g'), nodes = svg('g'), sparks = svg('g', {id: 'linkSparks'}), defs = svg('defs');
    // 길은 모델 쪽이 밝고 멀어질수록 옅어짐. 가운데 원은 안쪽이 밝음
    const grad = (id, x1, x2, near, far) => { const g = svg('linearGradient', {id, gradientUnits: 'userSpaceOnUse', x1, y1: 0, x2, y2: 0});
      g.append(svg('stop', {offset: 0, 'stop-color': '#4fd6f2', 'stop-opacity': near}), svg('stop', {offset: 1, 'stop-color': '#4fd6f2', 'stop-opacity': far})); return g; };
    const glow = svg('radialGradient', {id: 'linkCoreFill'});
    glow.append(svg('stop', {offset: 0, 'stop-color': '#17476b'}), svg('stop', {offset: 1, 'stop-color': '#08182b'}));
    defs.append(grad('linkOut', CORE.x + 62, 740, .75, .18), grad('linkIn', 250, CORE.x - 62, .18, .75), glow);
    // 채팅 두 개 → 모델
    for (const a of d.assistants) {
      const y = CHAT_Y[a.kind], w = svg('path', {class: 'wire in', d: `M250,${y} C340,${y} 330,${CORE.y} ${CORE.x - 62},${CORE.y}`});
      wires.append(w);
      const g = svg('g');
      g.append(svg('rect', {class: 'node', x: 60, y: y - 38, width: 190, height: 76, rx: 4}), text(76, y - 12, a.name, 'big'));
      const sub = text(76, y + 12, '', 't2 n'), last = text(76, y + 30, '', 't3 n');
      g.append(sub, last);
      nodes.append(g);
      link.chat[a.kind] = {wire: w, sub, last};
    }
    // 모델(가운데): 숨 쉬는 빛, 도는 고리 두 겹, 오늘 쓴 돈 고리
    const core = svg('g', {id: 'linkCore'});
    core.append(svg('circle', {class: 'halo', cx: CORE.x, cy: CORE.y, r: 104}), svg('circle', {class: 'ring2', cx: CORE.x, cy: CORE.y, r: 96}),
      svg('circle', {class: 'track', cx: CORE.x, cy: CORE.y, r: 82}),
      svg('circle', {class: 'spent', id: 'linkSpent', cx: CORE.x, cy: CORE.y, r: 82, transform: `rotate(-90 ${CORE.x} ${CORE.y})`, 'stroke-dasharray': '0 999'}),
      svg('circle', {class: 'ring', cx: CORE.x, cy: CORE.y, r: 70}), svg('circle', {class: 'orbit', cx: CORE.x + 96, cy: CORE.y, r: 3.5}), svg('circle', {class: 'core', cx: CORE.x, cy: CORE.y, r: 60}),
      text(CORE.x, CORE.y - 8, 'Claude', 'big', 'middle'), text(CORE.x, CORE.y + 14, '', 't2 n', 'middle'));
    core.lastChild.id = 'linkModel';
    const state = text(CORE.x, CORE.y + 128, '', '', 'middle'), money = text(CORE.x, CORE.y + 150, '', 't2 n', 'middle');
    state.id = 'linkState'; money.id = 'linkMoney';
    nodes.append(core, state, money);
    // 도구: 위쪽은 손님 상담, 아래쪽은 관리자 도우미. 두 줄로 놓음
    const place = (kind, i) => ({x: 740 + (i % 2) * 222, y: (kind === 'CUSTOMER' ? 40 : 256) + Math.floor(i / 2) * 40});
    nodes.append(text(740, 28, '손님 상담이 쓰는 도구', 't3'), text(740, 244, '관리자 도우미가 쓰는 도구', 't3'));
    for (const a of d.assistants) a.tools.forEach((t, i) => {
      const p = place(a.kind, i), key = a.kind + '|' + t.name, cy = p.y + 15;
      const w = svg('path', {class: 'wire out', d: `M${CORE.x + 62},${CORE.y} C640,${CORE.y} 640,${cy} ${p.x},${cy}`});
      wires.append(w);
      const g = svg('g', {class: t.approval ? 'ask' : '', tabindex: 0});
      const tip = svg('title'), heat = svg('rect', {class: 'heat', x: p.x + 1, y: p.y + 27, width: 0, height: 2});
      const count = text(p.x + 198, p.y + 20, '', 't2 n', 'end');
      g.append(tip, svg('rect', {class: 'pill', x: p.x, y: p.y, width: 206, height: 30, rx: 3}), svg('circle', {class: 'dot', cx: p.x + 13, cy, r: 4}),
        text(p.x + 24, p.y + 20, (TOOL[t.name] || t.name) + (t.approval ? ' · 승인' : '')), count, heat);
      nodes.append(g);
      link.pills[key] = {g, wire: w, count, heat, tip, x: p.x, y: p.y};
    });
    // 규칙 점검 줄: 관리자 도우미의 '운영 점검 결과' 도구가 이 줄을 읽음(판정은 규칙, 설명은 AI)
    const ops = link.pills['ADMIN|ops_findings'], n = d.checks.length;
    if (n) {
      const x0 = 300, x1 = 1040, step = n > 1 ? (x1 - x0) / (n - 1) : 0;
      wires.append(svg('path', {class: 'wire rule', id: 'linkRuleRow', d: `M${x0 - 40},${ROW_Y} L${x1 + 120},${ROW_Y}`}));
      if (ops) { const leg = svg('path', {class: 'wire rule', d: `M${ops.x + 103},${ops.y + 30} L${ops.x + 103},${ROW_Y}`}); wires.append(leg); link.wires.leg = leg; }
      nodes.append(text(60, ROW_Y - 4, '규칙 점검', 'big'), text(60, ROW_Y + 18, '스스로 돎 · 요금 없음', 't3'));
      d.checks.forEach((c, i) => {
        const x = n > 1 ? x0 + step * i : (x0 + x1) / 2, g = svg('g');
        const st = text(x + 18, ROW_Y + 24, '', 't2');
        g.append(svg('rect', {class: 'gem', x: x - 9, y: ROW_Y - 9, width: 18, height: 18, transform: `rotate(45 ${x} ${ROW_Y})`}), text(x + 18, ROW_Y - 10, CHECK[c.code] || c.name), st);
        nodes.append(g);
        link.gems[c.code] = {g, st};
      });
    }
    v.append(defs, wires, nodes, sparks);
  }

  // 점 하나가 길을 따라 감. 움직임 줄이기 설정이면 건너뜀
  function ride(path, ms, back, cls = '') {
    if (still || !path) return Promise.resolve();
    return new Promise(done => {
      const dot = svg('circle', {class: 'spark ' + cls, r: 4.5}), len = path.getTotalLength(), t0 = performance.now();
      $('#linkSparks').append(dot);
      const step = now => {
        const k = Math.min(1, (now - t0) / ms), e = 1 - Math.pow(1 - k, 3), p = path.getPointAtLength(len * (back ? 1 - e : e));
        dot.setAttribute('cx', p.x); dot.setAttribute('cy', p.y);
        if (k < 1 && dot.isConnected) requestAnimationFrame(step); else { dot.remove(); done(); }
      };
      requestAnimationFrame(step);
    });
  }
  // 새 호출 한 건: 채팅 → 모델 → 도구(→ 규칙 줄) → 모델 → 채팅
  async function play(c) {
    const chat = link.chat[c.kind], pill = link.pills[c.kind + '|' + c.tool];
    if (!chat || !pill) return;
    link.busy++;
    await ride(chat.wire, 520, false);
    await ride(pill.wire, 520, false);
    pill.g.classList.add('flash');
    if (c.tool === 'ops_findings') await ride(link.wires.leg, 380, false, 'rule');
    await new Promise(r => setTimeout(r, still ? 900 : 260));
    pill.g.classList.remove('flash');
    await ride(pill.wire, 460, true);
    await ride(chat.wire, 460, true);
    link.busy--;
  }

  function drawLink(d) {
    const sig = d.assistants.map(a => a.kind + ':' + a.tools.map(t => t.name).join(',')).join('|') + '#' + d.checks.map(c => c.code).join(',');
    if (sig !== link.sig) { link.sig = sig; buildLink(d); }
    const live = d.enabled && d.mode === 'anthropic', b = d.budget, stopped = live && b && b.blocked;
    const mode = !d.enabled ? ['off', '꺼짐'] : stopped ? ['stop', '한도에 닿음'] : live ? ['on', '진짜 AI 켜짐'] : ['local', '연습용(서버 안 규칙)'];
    const all = d.assistants.flatMap(a => a.tools), calls = all.reduce((s, t) => s + t.calls24h, 0), talks = d.assistants.reduce((s, a) => s + a.sessionsToday, 0);
    $('#linkAt').textContent = `${hhmmss(d.now)} 기준 · 3초마다 읽음`;
    $('#linkChips').replaceChildren(
      el('li', {className: mode[0]}, el('span', {}, '연결'), el('b', {}, mode[1])),
      el('li', {}, el('span', {}, '모델'), el('b', {}, live ? d.model : '쓰지 않음')),
      el('li', {}, el('span', {}, '오늘 쓴 돈 / 하루 한도'), el('b', {}, b ? `${usd(b.todayUsd)} / ${usd(b.dailyLimitUsd)}` : '자료 없음')),
      el('li', {}, el('span', {}, '누적 / 전체 한도'), el('b', {}, b ? `${usd(b.usedUsd)} / ${usd(b.limitUsd)}` : '자료 없음')),
      el('li', {}, el('span', {}, '오늘 쓰인 대화'), el('b', {}, `${num(talks)}개`)),
      el('li', {}, el('span', {}, '지난 24시간 도구 호출'), el('b', {}, `${num(calls)}번`)));
    const v = $('#linkView');
    v.classList.toggle('live', live && !stopped); v.classList.toggle('localmode', d.enabled && !live); v.classList.toggle('offmode', !d.enabled);
    $('#linkModel').textContent = live ? d.model.replace('claude-', '') : d.enabled ? '연습용' : '꺼짐';
    $('#linkState').textContent = ({on: '● ', local: '◐ ', off: '○ ', stop: '! '})[mode[0]] + mode[1];
    $('#linkMoney').textContent = b ? `오늘 ${usd(b.todayUsd)} / ${usd(b.dailyLimitUsd)}` : '요금 자료 없음';
    const around = 2 * Math.PI * 82, part = b && b.dailyLimitUsd > 0 ? Math.min(1, b.todayUsd / b.dailyLimitUsd) : 0;
    $('#linkSpent').setAttribute('stroke-dasharray', `${(around * part).toFixed(1)} ${around.toFixed(1)}`);
    const now = new Date(d.now).getTime(), fresh = t => t && now - new Date(t).getTime() < 60000;
    const max = Math.max(1, ...all.map(t => t.calls24h)), newest = d.recent[0];
    for (const a of d.assistants) {
      const c = link.chat[a.kind];
      c.sub.textContent = `오늘 대화 ${num(a.sessionsToday)}개 · 받은 말 ${num(a.messagesToday)}개`;
      c.last.textContent = a.lastUsedAt ? `마지막 ${a.lastUsedAt.slice(5, 16).replace('T', ' ')}` : '아직 쓰인 적 없음';
      c.wire.setAttribute('class', 'wire in' + (!d.enabled ? ' dead' : fresh(a.lastUsedAt) ? ' hot' : ''));
      for (const t of a.tools) {
        const p = link.pills[a.kind + '|' + t.name];
        p.count.textContent = t.calls24h ? num(t.calls24h) : '·';
        p.heat.setAttribute('width', (204 * t.calls24h / max).toFixed(1));
        p.g.classList.toggle('used', t.calls24h > 0);
        p.g.classList.toggle('last', !!newest && newest.kind === a.kind && newest.tool === t.name);
        p.wire.setAttribute('class', 'wire out' + (!d.enabled ? ' dead' : fresh(t.lastAt) ? ' hot' : ''));
        p.tip.textContent = `${TOOL[t.name] || t.name} (${t.name}) · 지난 24시간 ${t.calls24h}번${t.lastAt ? ' · 마지막 ' + t.lastAt.slice(5, 19).replace('T', ' ') : ''}${t.approval ? ' · 사람이 승인해야 실행' : ' · 읽기만 함'}`;
      }
    }
    // 규칙 점검 줄
    let ran = null;
    for (const c of d.checks) {
      const g = link.gems[c.code];
      if (!g) continue;
      g.g.setAttribute('class', c.status);
      g.st.textContent = c.status === 'FOUND' ? `● 발견 ${c.count}건` : ({OK: '✓ 이상 없음', ERROR: '! 끝나지 못함', WAITING: '… 기다림'})[c.status] || c.status;
      if (c.ranAt && (!ran || c.ranAt > ran)) ran = c.ranAt;
    }
    if (ran && link.ranAt && ran !== link.ranAt) {      // 점검이 방금 한 번 더 돎 → 규칙 줄에 빛 한 번
      ride($('#linkRuleRow'), 1400, false, 'rule');
      Object.values(link.gems).forEach((g, i) => setTimeout(() => { g.g.classList.add('tick'); setTimeout(() => g.g.classList.remove('tick'), 500); }, still ? 0 : 200 + i * 240));
    }
    link.ranAt = ran || link.ranAt;
    // 방금 부른 도구
    const fresher = link.lastId === null ? [] : d.recent.filter(c => c.id > link.lastId).reverse();
    $('#linkFeedEmpty').hidden = d.recent.length > 0;
    $('#linkFeed').replaceChildren(...d.recent.slice(0, 8).map(c => el('li', {className: fresher.some(f => f.id === c.id) ? 'new' : ''},
      el('span', {className: 't'}, hhmmss(c.at)), el('span', {}, TOOL[c.tool] || c.tool),
      el('small', {}, `${c.kind === 'CUSTOMER' ? '손님 상담' : '관리자 도우미'} · ${CALL[c.status] || c.status} · ${(c.at || '').slice(5, 10)}`))));
    if (d.recent.length) link.lastId = Math.max(link.lastId ?? 0, d.recent[0].id); else link.lastId = link.lastId ?? 0;
    fresher.slice(-4).forEach((c, i) => setTimeout(() => play(c), i * 700));
    $('#linkRows').replaceChildren(...d.assistants.flatMap(a => a.tools.map(t => row([a.name, `${TOOL[t.name] || t.name} (${t.name})`, t.approval ? '필요' : '읽기만 함',
      num(t.calls24h), t.lastAt ? t.lastAt.slice(5, 19).replace('T', ' ') : '없음']))));
    $('#linkDesc').textContent = `AI 연결: ${mode[1]}. 손님 상담 도구 ${d.assistants[0].tools.length}개, 관리자 도우미 도구 ${d.assistants[1].tools.length}개, 지난 24시간 도구 호출 ${calls}번. `
      + (b ? `오늘 쓴 돈 ${usd(b.todayUsd)}, 하루 한도 ${usd(b.dailyLimitUsd)}. ` : '') + `규칙 점검 ${d.checks.length}가지 가운데 발견 있음 ${d.checks.filter(c => c.status === 'FOUND').length}가지.`;
  }
  async function askLink() {
    let data, status = 0;
    try {
      const res = await fetch('/api/admin/agent-link', {headers: {Accept: 'application/json'}});
      status = res.status;
      data = await res.json().catch(() => null);
    } catch (e) { /* 아래에서 '읽지 못함' */ }
    const ok = status === 200 && data && Array.isArray(data.assistants);
    const empty = $('#linkEmpty');
    empty.hidden = ok;
    if (!ok) { empty.textContent = status === 403 ? '볼 권한이 없습니다' : '자료 없음 (읽지 못함)'; return status !== 403 && status !== 401; }
    drawLink(data);
    return true;
  }
  (async function loopLink() { if (await askLink()) setTimeout(loopLink, document.hidden ? 10000 : 3000); })();

  // ── 운영 점검(서버가 스스로 돌린 규칙 점검). 15초마다 따로 물음: 보는 사람 권한에 따라 내용이 달라서 실시간 숫자와 섞지 않음
  const WATCH = {OK: '✓ 이상 없음', ERROR: '! 점검이 끝나지 못함', WAITING: '… 첫 점검을 기다림'};
  async function watch() {
    let data, status = 0;
    try {
      const res = await fetch('/api/admin/ops-watch', {headers: {Accept: 'application/json'}});
      status = res.status;
      data = await res.json().catch(() => null);
    } catch (e) { /* 서버에 닿지 않으면 아래에서 '읽지 못함' */ }
    const list = status === 200 && data && Array.isArray(data.checks) ? data.checks : null;
    const empty = $('#watchEmpty');
    empty.hidden = !!(list && list.length);
    if (!list) empty.textContent = status === 403 ? '볼 권한이 없습니다' : '자료 없음 (읽지 못함)';
    else if (!list.length) empty.textContent = '볼 권한이 있는 점검이 없습니다';
    const ran = list && list.map(c => c.ranAt).filter(Boolean).sort().pop();
    $('#watchAt').textContent = !list ? '' : !data.enabled ? '스스로 돌기가 꺼져 있음' : ran ? `${ran.slice(11, 19)}에 돎 · 규칙 점검` : '';
    $('#watch').replaceChildren(...(list || []).map(c => el('li', {className: c.status},
      el('b', {}, c.name),
      el('span', {className: 'st'}, c.status === 'FOUND' ? `● 발견 ${c.count}건` : WATCH[c.status] || c.status),
      ...(c.findings || []).slice(0, 2).map(f => el('p', {title: f.advice}, `${f.finding}${f.orderId ? ' · 주문 ' + f.orderId : ''} · ${f.evidence}`)),
      el('small', {}, c.ranAt ? `${c.scope ? c.scope + ' · ' : ''}${c.millis}ms 걸림` : ''))));
  }
  watch();
  setInterval(watch, 15000);

  ask().then(ok => { if (ok) stream(); });
})();
