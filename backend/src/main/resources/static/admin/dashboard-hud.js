// 실시간 관제 화면(2027-01-01 ◆). 라이브러리 없이 SVG와 DOM만 씀.
// 자료: GET /api/admin/stats/live/stream(2초마다 한 장, text/event-stream). 안 되면 5초마다 /live를 물음.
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

  // ── 한 장을 받아 화면 전체를 고침
  let first = true;
  function draw(d) {
    lastAt = Date.now();
    $('#clock').textContent = d.now.slice(11);
    $('#clock').dateTime = d.now;
    const t = d.today;
    if (roll($('#kAmount'), t.paidAmount)) bump($('#kAmount'));
    if (roll($('#kCount'), t.paidCount)) bump($('#kCount'));
    roll($('#kAvg'), t.averageAmount);
    roll($('#kCancel'), t.canceledAmount);
    $('#kCountSub').textContent = t.failedCount ? `실패 ${num(t.failedCount)}건` : '실패 없음';
    $('#kCancelSub').textContent = `취소 ${num(t.canceledCount)}건`;
    chart(d.minutes);
    ticker(d.events, d.collab);
    gauges(d);
    flow(d.flow);
    region(d.regions);
    who(d.shoppers, d.collab);
    collab(d.collab);
    first = false;
  }

  // ── 분마다 결제 금액(면 그래프) + 건수(막대)
  let minutes = [], hover = null;
  function chart(list) {
    minutes = list;
    const box = $('#chartBox'), c = $('#chart'), W = 600, H = 300, n = list.length;
    const max = Math.max(...list.map(m => m.amount));
    const top = niceMax(max);
    const x = i => i / (n - 1) * W, y = v => H - (top ? v / top : 0) * (H - 12);
    const pts = list.map((m, i) => [x(i), y(m.amount)]);
    const line = pts.map((p, i) => (i ? 'L' : 'M') + p[0].toFixed(1) + ' ' + p[1].toFixed(1)).join('');
    c.setAttribute('viewBox', `0 0 ${W} ${H}`);
    const defs = svg('defs');
    const g = svg('linearGradient', {id: 'areaFill', x1: 0, y1: 0, x2: 0, y2: 1});
    g.append(svg('stop', {offset: '0', 'stop-color': '#4fd6f2', 'stop-opacity': '.42'}), svg('stop', {offset: '1', 'stop-color': '#4fd6f2', 'stop-opacity': '0'}));
    defs.append(g);
    const kids = [defs, ...[0, .5, 1].map(f => svg('line', {class: 'gridline', x1: 0, x2: W, y1: y(top * f), y2: y(top * f)}))];
    if (max > 0) kids.push(svg('path', {class: 'area', d: `${line}L${W} ${H}L0 ${H}Z`}), svg('path', {class: 'line', d: line}));
    if (hover !== null && hover < n) kids.push(svg('line', {class: 'cross', x1: x(hover), x2: x(hover), y1: 0, y2: H}));
    c.replaceChildren(...kids);
    // 눈금 글·꼭짓점 빛은 찌그러지지 않게 HTML로 얹음
    box.querySelectorAll('.ylab,.xlab,.dot,.now').forEach(e => e.remove());
    const pct = (v, of) => (v / of * 100) + '%';
    if (top) [.5, 1].forEach(f => box.append(el('span', {className: 'ylab', style: `top:${pct(y(top * f), H)}`}, short(top * f) + '원')));
    [0, Math.floor(n / 2), n - 1].forEach((i, k) => box.append(el('span', {className: 'xlab ' + ['start', '', 'end'][k], style: `left:${pct(x(i), W)}`}, list[i].t)));
    list.forEach((m, i) => { if (m.amount > 0 && i < n - 1) box.append(el('i', {className: 'dot', style: `left:${pct(pts[i][0], W)};top:${pct(pts[i][1], H)};opacity:.55;transform:scale(.6)`})); });
    if (max > 0) box.append(el('i', {className: 'now', style: `left:${pct(pts[n - 1][0], W)};top:${pct(pts[n - 1][1], H)}`}));
    const total = list.reduce((s, m) => s + m.amount, 0), peak = list.reduce((a, m) => m.amount > a.amount ? m : a, list[0]);
    $('#cPeak').textContent = max ? `가장 큰 분 ${peak.t} ${num(peak.amount)}원` : '아직 결제 없음';
    $('#cDesc').textContent = max ? `지난 60분 결제 금액 합계 ${num(total)}원, 가장 큰 분은 ${peak.t} ${num(peak.amount)}원.` : '지난 60분 동안 결제가 없습니다.';
    // 건수 막대
    const w = $('#wave'), maxC = Math.max(1, ...list.map(m => m.count)), bw = W / n;
    w.setAttribute('viewBox', `0 0 ${W} 44`);
    w.replaceChildren(svg('line', {class: 'base', x1: 0, x2: W, y1: 43.5, y2: 43.5}),
      ...list.filter(m => m.count).map(m => { const i = list.indexOf(m), h = m.count / maxC * 40; return svg('rect', {x: (i * bw + 1).toFixed(1), y: (43 - h).toFixed(1), width: Math.max(1, bw - 2).toFixed(1), height: h.toFixed(1), rx: 1.5}); }));
    if ($('details.table').open || first) $('#minuteRows').replaceChildren(...[...list].reverse().map(m => el('tr', {}, el('td', {}, m.t), el('td', {}, num(m.amount) + '원'), el('td', {}, num(m.count)))));
    if (hover !== null) tip(hover);
  }
  function niceMax(v) {
    if (v <= 0) return 0;
    const p = Math.pow(10, Math.floor(Math.log10(v))), f = v / p;
    return (f <= 1 ? 1 : f <= 2 ? 2 : f <= 5 ? 5 : 10) * p;
  }
  function tip(i) {
    const m = minutes[i], t = $('#tip'), box = $('#chartBox');
    if (!m) return;
    t.hidden = false;
    t.replaceChildren(el('b', {}, m.t), el('span', {}, num(m.amount) + '원'), el('span', {}, `결제 ${num(m.count)}건`));
    const px = i / (minutes.length - 1) * box.clientWidth;
    t.style.left = Math.max(0, Math.min(box.clientWidth - t.offsetWidth, px > box.clientWidth / 2 ? px - t.offsetWidth - 12 : px + 12)) + 'px';
  }
  const pick = e => {
    const r = $('#chartBox').getBoundingClientRect();
    hover = Math.max(0, Math.min(minutes.length - 1, Math.round((e.clientX - r.left) / r.width * (minutes.length - 1))));
    chart(minutes);
  };
  $('#chartBox').addEventListener('pointermove', pick);
  $('#chartBox').addEventListener('pointerdown', pick);
  $('#chartBox').addEventListener('pointerleave', () => { hover = null; $('#tip').hidden = true; chart(minutes); });
  $('details.table').addEventListener('toggle', () => chart(minutes));

  // ── 방금 끝난 결제
  const seen = new Set();
  function reasons(c) {
    const map = new Map();
    for (const r of (c && c.shoppers && c.shoppers.recent) || []) if (r.orderNumber) map.set(r.orderNumber, r);
    return map;
  }
  function ticker(events, c) {
    const why = reasons(c), list = $('#ticker');
    $('#tickerEmpty').hidden = events.length > 0;
    const rows = events.map(e => {
      const key = e.paymentId + e.result, isNew = !seen.has(key) && !first;
      seen.add(key);
      const r = why.get(e.orderNumber), failed = e.result === 'FAILED';
      const more = e.itemCount > 1 ? ` 외 ${e.itemCount - 1}개` : '';
      const li = el('li', {className: (failed ? 'failed' : '') + (isNew ? ' new' : '')},
        el('span', {className: 't'}, (e.at || '').slice(11, 19)),
        el('span', {className: 'name', title: (e.productName || '') + more}, (e.productName || '상품 이름 없음') + more),
        el('span', {className: 'amt'}, num(e.amount) + '원'),
        el('span', {className: 'meta'},
          el('span', {className: 'tag ' + e.shopper}, el('i', {'aria-hidden': 'true'}), KIND[e.shopper] + (r && r.nick ? ` · ${r.nick}` : '')),
          failed ? el('span', {className: 'tag FAILED'}, '✕ 결제 실패') : el('span', {}, `${METHOD[e.method] || e.method} · ${e.region}`)),
        r && r.reason ? el('span', {className: 'why', title: r.reason}, `“${r.reason}”`) : null);
      return li;
    });
    list.replaceChildren(...rows);
    if (seen.size > 400) { const keep = new Set(events.map(e => e.paymentId + e.result)); seen.forEach(k => keep.has(k) || seen.delete(k)); }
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

  // ── 처리 중인 주문상품
  const FLOW = [['PREPARING', '상품준비'], ['SHIPPING', '배송중'], ['DELIVERED', '배송완료']];
  function flow(f) {
    const max = Math.max(1, ...FLOW.map(([k]) => f[k] || 0));
    $('#flow').replaceChildren(...FLOW.map(([k, name]) => el('li', {},
      el('a', {href: '/admin/orders.html?itemStatus=' + k}, name),
      el('span', {className: 'bar', 'aria-hidden': 'true'}, el('i', {style: `width:${(f[k] || 0) / max * 100}%`})),
      el('b', {}, num(f[k] || 0)))));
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

  ask().then(ok => { if (ok) stream(); });
})();
