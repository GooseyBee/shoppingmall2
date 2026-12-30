// 시안 8 공통 (2026-12-30): 마우스 포인터, 글자 또렷해지는 등장, 장바구니 숫자. draft6.js(D6) 위에 얹음.
const D8 = (() => {
  // 마우스 포인터(마우스가 있는 화면만). data-cur="view"인 곳에선 글자가 든 원, 누를 수 있는 곳에선 고리
  // 포인터 모양(시안에서 고름). 주소의 ?cur= 또는 지난번 고른 것, 없으면 재단 십자
  const KINDS = [['plus', '재단 십자'], ['frame', '모서리 틀'], ['button', '단추'], ['stitch', '박음질'], ['dot', '점']];
  function cursor() {
    if (!matchMedia('(hover: hover) and (pointer: fine)').matches) return;
    const root = document.documentElement, ask = new URLSearchParams(location.search).get('cur');
    let kind = KINDS.some(k => k[0] === ask) ? ask : (localStorage.getItem('d8cur') || 'plus');
    if (!KINDS.some(k => k[0] === kind)) kind = 'plus';
    const c = document.createElement('div'); c.className = 'cur'; c.setAttribute('aria-hidden', 'true');
    const label = document.createElement('span'); c.append(label); document.body.append(c);
    root.classList.add('cur-on'); root.dataset.cur = kind;
    // 시안에서만 보이는 고르기 줄
    const pick = document.createElement('div'); pick.className = 'curpick'; pick.setAttribute('role', 'group'); pick.setAttribute('aria-label', '마우스 포인터 모양 고르기(시안)');
    pick.innerHTML = KINDS.map(([k, n]) => `<button data-k="${k}" aria-pressed="${k === kind}">${n}</button>`).join('');
    pick.addEventListener('click', e => { const b = e.target.closest('button'); if (!b) return; root.dataset.cur = b.dataset.k; localStorage.setItem('d8cur', b.dataset.k); pick.querySelectorAll('button').forEach(x => x.setAttribute('aria-pressed', String(x === b))); });
    document.body.append(pick);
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
  return {cursor, sharp, bag};
})();
