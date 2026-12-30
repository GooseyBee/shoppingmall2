// 시안 8 공통 (2026-12-30): 마우스 포인터, 글자 또렷해지는 등장, 장바구니 숫자. draft6.js(D6) 위에 얹음.
const D8 = (() => {
  // 마우스 포인터(마우스가 있는 화면만). data-cur="view"인 곳에선 글자가 든 원, 누를 수 있는 곳에선 고리
  // 포인터 모양(시안에서 고름). 주소의 ?cur= 또는 지난번 고른 것, 없으면 재단 십자
  const KINDS = [['arrow', '화살표'], ['plus', '재단 십자'], ['frame', '모서리 틀'], ['button', '단추'], ['stitch', '박음질'], ['dot', '점']];
  function cursor(force) {   // force: 모양을 정해 주면 고르기 줄 없이 그 모양만(실제 화면용)
    if (!matchMedia('(hover: hover) and (pointer: fine)').matches) return;
    const root = document.documentElement, ask = new URLSearchParams(location.search).get('cur');
    let kind = force ? force : KINDS.some(k => k[0] === ask) ? ask : (localStorage.getItem('d8cur2') || 'arrow');
    if (!KINDS.some(k => k[0] === kind)) kind = 'arrow';
    const c = document.createElement('div'); c.className = 'cur'; c.setAttribute('aria-hidden', 'true');
    const label = document.createElement('span'); c.append(label); document.body.append(c);
    root.classList.add('cur-on'); root.dataset.cur = kind;
    // 시안에서만 보이는 고르기 줄
    const pick = document.createElement('div'); pick.className = 'curpick'; pick.setAttribute('role', 'group'); pick.setAttribute('aria-label', '마우스 포인터 모양 고르기(시안)');
    pick.innerHTML = KINDS.map(([k, n]) => `<button data-k="${k}" aria-pressed="${k === kind}">${n}</button>`).join('');
    pick.addEventListener('click', e => { const b = e.target.closest('button'); if (!b) return; root.dataset.cur = b.dataset.k; localStorage.setItem('d8cur2', b.dataset.k); pick.querySelectorAll('button').forEach(x => x.setAttribute('aria-pressed', String(x === b))); });
    if (!force) document.body.append(pick);
    let x = 0, y = 0, tx = 0, ty = 0, on = false;
    addEventListener('mousemove', e => {
      tx = e.clientX; ty = e.clientY; if (!on) { x = tx; y = ty; on = true; }
      const v = e.target.closest('[data-cur-label]'), l = e.target.closest('a, button, label, summary');
      const typing = e.target.closest('input, textarea, select');
      c.classList.toggle('view', !!v); c.classList.toggle('hit', !v && !!l);
      label.textContent = v ? v.dataset.curLabel : '';
      c.classList.toggle('show', !typing); root.classList.toggle('cur-on', !typing);
    }, {passive: true});
    addEventListener('mousedown', () => c.classList.add('down')); addEventListener('mouseup', () => c.classList.remove('down'));
    document.addEventListener('mouseleave', () => { c.classList.remove('show'); on = false; });
    (function tick() { x += (tx - x) * (D6.still ? 1 : .28); y += (ty - y) * (D6.still ? 1 : .28); c.style.translate = `calc(${x}px - 50%) calc(${y}px - 50%)`; requestAnimationFrame(tick); })();
  }
  // .sharp가 화면에 들어오면 한 번 또렷해짐
  function sharp() {
    const io = new IntersectionObserver(es => es.forEach(e => { if (e.isIntersecting) { e.target.classList.add('in'); io.unobserve(e.target); } }), {threshold: .3});
    document.querySelectorAll('.sharp').forEach(n => io.observe(n));
  }
  // 위쪽 장바구니 숫자 다시 세기(GET /api/cart)
  async function bag() {
    const c = await D6.api('/cart').catch(() => null), n = c ? c.lines.reduce((a, l) => a + l.quantity, 0) : 0;
    const k = D6.$('.bag .count'); if (!k) return n;
    k.firstChild.textContent = n > 99 ? '99+' : String(n); k.hidden = n === 0;
    D6.$('.bag').setAttribute('aria-label', n ? `장바구니 ${n}개` : '장바구니');
    return n;
  }
  // ── 움직임(구조 참고: sondertattoolondon.com의 data-marquee·data-reveal(scrub)·data-parallax. 라이브러리 없이 한 개의 rAF로 돌림) ──
  const jobs = []; let lastY = scrollY, vel = 0, dir = 1, last = performance.now();
  function loop(now) {
    const dt = Math.min(50, now - last) / 1000; last = now;
    const dy = scrollY - lastY; lastY = scrollY;
    vel += (dy / Math.max(dt, .001) - vel) * .12;            // 부드럽게 따라가는 스크롤 속도(px/s)
    if (Math.abs(dy) > .5) dir = dy > 0 ? 1 : -1;            // 위로 스크롤하면 거꾸로 흐름
    for (const f of jobs) f(dt);
    requestAnimationFrame(loop);
  }
  let started = false; const add = f => { jobs.push(f); if (!started) { started = true; requestAnimationFrame(loop); } };
  // 옆으로 흐르는 줄. track 안에는 같은 내용이 두 번 들어 있어야 함. speed: 초당 px, drag: 손으로 끌기, hold(): true면 멈춤
  function marquee(track, {speed = 40, boost = .12, drag = false, hold = () => false} = {}) {
    let x = 0, dragging = false, px = 0, moved = 0;
    add(dt => {
      const half = track.scrollWidth / 2; if (!half) return;
      if (!dragging && !hold()) x -= (D6.still ? 0 : (speed + Math.min(900, Math.abs(vel)) * boost) * dir) * dt;
      x = ((x % half) - half) % half;                        // 늘 -half~0 사이
      track.style.transform = `translate3d(${x}px,0,0)`;
    });
    if (!drag) return;
    track.dataset.drag = '';
    track.addEventListener('pointerdown', e => { if (e.pointerType === 'mouse' && e.button) return; dragging = true; moved = 0; px = e.clientX; });
    addEventListener('pointermove', e => { if (!dragging) return; const d = e.clientX - px; px = e.clientX; x += d; moved += Math.abs(d); if (moved > 6) track.classList.add('dragging'); });
    const end = () => { if (!dragging) return; dragging = false; setTimeout(() => track.classList.remove('dragging'), 0); };
    addEventListener('pointerup', end); addEventListener('pointercancel', end);
    track.addEventListener('click', e => { if (moved > 6) { e.preventDefault(); e.stopPropagation(); } }, true);   // 끈 뒤에는 상품으로 넘어가지 않음
    track.addEventListener('dragstart', e => e.preventDefault());
  }
  // 스크롤 위치에 묶인 등장: [data-words]는 낱말이 하나씩 또렷, [data-rise]의 자식은 차례로 올라옴. 움직임 줄이기면 그냥 보임
  function scrub() {
    document.querySelectorAll('[data-words]').forEach(h => { h.innerHTML = h.textContent.trim().split(/\s+/).map(w => `<span class="w">${D6.esc(w)}</span>`).join(' '); });
    if (D6.still) return;
    const prog = (el, span) => Math.max(0, Math.min(1, (innerHeight * .95 - el.getBoundingClientRect().top) / (innerHeight * span)));
    add(() => {
      document.querySelectorAll('[data-words]').forEach(h => { const p = prog(h, Number(h.dataset.span) || .45), ws = h.children, n = ws.length;
        for (let i = 0; i < n; i++) { const q = Math.max(0, Math.min(1, p * (n + 1) - i)); ws[i].style.filter = q >= 1 ? '' : `blur(${(1 - q) * 12}px)`; ws[i].style.opacity = .15 + .85 * q; } });
      document.querySelectorAll('[data-rise]').forEach(box => { const p = prog(box, .55), cs = box.children, n = cs.length;
        for (let i = 0; i < n; i++) { const q = Math.max(0, Math.min(1, p * (1 + n * .18) - i * .18)), e = 1 - Math.pow(1 - q, 3);
          cs[i].style.transform = q >= 1 ? '' : `translateY(${(1 - e) * 54}px) scale(${.86 + .14 * e})`; cs[i].style.opacity = q >= 1 ? '' : String(.2 + .8 * e); } });
      document.querySelectorAll('[data-par]').forEach(el => { const r = el.parentElement.getBoundingClientRect(); if (r.bottom < 0 || r.top > innerHeight) return;
        el.style.transform = `translate3d(0,${-r.top * Number(el.dataset.par)}px,0)`; });
    });
  }
  return {cursor, sharp, bag, marquee, scrub};
})();
