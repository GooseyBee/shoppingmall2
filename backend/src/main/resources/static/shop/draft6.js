// 시안 6(가~마) 공통 (2026-12-29): 위쪽 줄, 장바구니 수, 한 번 내리면 나오는 상품 줄, 바닥.
// 데이터는 지금 있는 API만 씀(GET /api/cart, GET /api/display-groups/{번호}/products, GET /api/products/{번호}). 자바·DB는 안 바꿈.
const D6 = (() => {
  const $ = (s, r = document) => r.querySelector(s);
  const api = p => fetch('/api' + p, {credentials: 'same-origin'}).then(r => r.ok ? r.json() : Promise.reject(r.status));
  const won = n => n.toLocaleString('ko-KR') + '원';
  const esc = s => String(s).replace(/[&<>"]/g, c => ({'&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;'}[c]));

  // 위쪽 줄. photo: 첫 화면 사진 위에 투명하게 겹칠지
  function header(photo) {
    const h = document.createElement('header');
    h.className = 'top' + (photo ? ' on-photo' : '');
    h.innerHTML = `
      <nav class="menu" aria-label="주 메뉴"><a href="list.html?g=2">옷</a><a href="list.html?g=49">새로 들어온 옷</a><a href="about.html">브랜드</a></nav>
      <a class="logo" href="#" translate="no">ORAE</a>
      <div class="icons">
        <a class="search" href="#" aria-label="검색"><svg viewBox="0 0 24 24"><circle cx="11" cy="11" r="6.5"/><path d="M16 16l4.5 4.5"/></svg></a>
        <a href="mypage.html" aria-label="내 정보"><svg viewBox="0 0 24 24"><circle cx="12" cy="8.5" r="3.8"/><path d="M4.5 20.5c1.2-4 4-5.8 7.5-5.8s6.3 1.8 7.5 5.8"/></svg></a>
        <a class="bag" href="cart.html" aria-label="장바구니"><svg viewBox="0 0 24 24"><path d="M5 8h14l-1.2 12.5H6.2z"/><path d="M9 8V6.5a3 3 0 0 1 6 0V8"/></svg><span class="count" hidden><b>0</b></span></a>
      </div>`;
    document.body.prepend(h);
    const skip = document.createElement('a');
    skip.className = 'skip'; skip.href = '#main'; skip.textContent = '본문 바로가기';
    document.body.prepend(skip);
    if (photo) {   // 첫 화면을 지나면 종이 바탕
      const hero = $('[data-hero]');
      const io = new IntersectionObserver(([e]) => h.classList.toggle('solid', !e.isIntersecting), {rootMargin: `-${h.offsetHeight}px 0px 0px 0px`});
      if (hero) io.observe(hero);
    }
    countBag();
    return h;
  }

  async function countBag() {
    const c = await api('/cart').catch(() => null);
    const n = c ? c.lines.reduce((a, l) => a + l.quantity, 0) : 0;
    const k = $('.bag .count');
    k.firstChild.textContent = n > 99 ? '99+' : String(n);
    k.hidden = n === 0;
    $('.bag').setAttribute('aria-label', n ? `장바구니 ${n}개` : '장바구니');
  }

  // 새로 들어온 옷(진열 49번) n개
  async function newin(box, n = 4, skipIds = []) {
    const cs = (await api('/display-groups/49/products').catch(() => [])).filter(c => c.imageUrl && !skipIds.includes(c.productId)).slice(0, n);
    box.innerHTML = cs.map(card).join('');
    return cs;
  }
  const card = c => `<a class="card" href="product.html?id=${c.productId}"><div class="pic"><img src="${esc(c.imageUrl)}" alt="${esc(c.productName)}" loading="lazy"></div><div class="nm">${esc(c.productName)}</div><div class="pr">${won(c.price.salePrice)}</div></a>`;

  function footer() {
    const f = document.createElement('footer');
    f.className = 'foot';
    f.innerHTML = '<div><b>ORAE</b>오래 입는 옷을 만듭니다.</div><div><b>고객센터</b>평일 10:00–17:00 (점심 12:30–13:30)<br>주말과 공휴일은 쉽니다.</div><div><b>배송</b>5만 원 이상 무료 배송<br>결제 후 3영업일 안에 출고</div>';
    document.body.append(f);
  }

  // 시안 이름표
  function tag(text) { const t = document.createElement('div'); t.className = 'tag6'; t.setAttribute('aria-hidden', 'true'); t.textContent = text; document.body.append(t); }

  const still = matchMedia('(prefers-reduced-motion: reduce)').matches;
  return {$, api, won, esc, header, newin, card, footer, tag, still};
})();
