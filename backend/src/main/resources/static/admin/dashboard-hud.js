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
