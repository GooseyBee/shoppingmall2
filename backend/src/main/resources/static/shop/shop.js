// 손님 화면 공통(5-14). 서버에서 온 글은 모두 글자로만 넣는다(innerHTML을 쓰지 않음)
// $: 화면에서 고른 것 하나 찾기(document.querySelector 줄임)
const $ = s => document.querySelector(s);

// 화면 요소 만들기: 태그 이름, 속성, 안에 넣을 것(글자는 글자로만 넣음)을 받아 요소를 돌려줌
function el(tag, props = {}, ...kids) {
  const e = document.createElement(tag);
  for (const [k, v] of Object.entries(props)) k in e ? e[k] = v : e.setAttribute(k, v);
  e.append(...kids.flat(Infinity).filter(k => k !== null && k !== undefined && k !== false).map(k => k instanceof Node ? k : String(k)));
  return e;
}

// 서버 부르기: /api 아래 주소로 보내고 답(JSON)을 돌려줌. 실패하면 서버가 준 문구로 오류를 던짐
async function api(method, path, body) {
  const res = await fetch('/api' + path, {method, headers: body ? {'Content-Type': 'application/json'} : {}, body: body && JSON.stringify(body)});
  const data = await res.json().catch(() => ({}));
  if (res.ok) return data;
  throw Object.assign(new Error(data.message || '처리하지 못했습니다(' + res.status + ')'), {code: data.code, status: res.status});
}

// 안내 글을 #msg 칸(또는 box)에 보여 줌. good이면 초록, 아니면 빨강
function say(text, good = false, box = $('#msg')) {
  box.className = 'msg ' + (good ? 'good' : 'bad');
  box.textContent = text;
}

// 단추를 누르는 동안 두 번 눌리지 않게 막고 work를 실행. 오류는 안내 칸에 보여 줌
async function act(button, work) {
  button.disabled = true;
  try { await work(); } catch (e) { say(e.message); } finally { button.disabled = false; }
}

// won: 원 단위 표시(천 단위 쉼표), param: 주소의 ?이름=값 읽기
const won = n => n == null ? '' : Number(n).toLocaleString() + '원';
const param = k => new URLSearchParams(location.search).get(k);

/** 색 코드·이름 → 그림 색(◆ 예시 사진 주소가 가짜라 사진 대신 그림. 실제 사진이 열리면 사진을 씀) */
const SWATCH = {BK: '#1d1d1f', WH: '#f7f6f2', NV: '#25304a', GR: '#8d9096', PK: '#e6b7bf', IV: '#ece3d1', BE: '#cdb99a', KH: '#6b6a45', BR: '#6e4b33'};
const SWATCH_NAME = {블랙: 'BK', 화이트: 'WH', 네이비: 'NV', 그레이: 'GR', 핑크: 'PK', 아이보리: 'IV', 베이지: 'BE', 카키: 'KH', 브라운: 'BR'};
const swatch = c => SWATCH[c] || SWATCH[SWATCH_NAME[c]] || '#b9b4aa';

/** 영어 상품명으로 옷 모양을 고름 */
function garmentKind(name = '') {
  const n = name.toUpperCase();
  if (/PANTS|DENIM|TROUSER|SKIRT|SHORTS|팬츠|바지|데님|스커트/.test(n)) return 'pants';
  if (/CAP|HAT|BEANIE|캡|모자|비니/.test(n)) return 'cap';
  if (/BAG|TOTE|가방|백/.test(n)) return 'bag';
  if (/HOOD|후드/.test(n)) return 'hoodie';
  if (/COAT|JACKET|ANORAK|PARKA|BLOUSON|OUTER|코트|자켓|재킷|아노락|점퍼|패딩/.test(n)) return 'outer';
  return 'top';
}

/** 옷 그림(SVG). 바탕은 연한 색, 옷은 상품 색 */
function garment(kind, color) {
  const NS = 'http://www.w3.org/2000/svg', fill = swatch(color);
  const light = ['#f7f6f2', '#ece3d1', '#e6b7bf', '#cdb99a'].includes(fill);
  const line = light ? '#cfc8bb' : 'rgba(255,255,255,.18)';
  const svg = document.createElementNS(NS, 'svg');
  svg.setAttribute('viewBox', '0 0 300 400');
  svg.setAttribute('aria-hidden', 'true');
  const add = (tag, attrs) => { const e = document.createElementNS(NS, tag); for (const [k, v] of Object.entries(attrs)) e.setAttribute(k, v); svg.append(e); return e; };
  add('rect', {x: -1500, y: -1500, width: 3300, height: 3400, fill: light ? '#e9e6e0' : '#efede9'});   // 칸 모양이 달라도 바탕이 꽉 차게
  add('ellipse', {cx: 150, cy: 352, rx: 92, ry: 9, fill: 'rgba(0,0,0,.06)'});
  const body = {fill, stroke: light ? '#cfc8bb' : 'none', 'stroke-width': 1.5, 'stroke-linejoin': 'round'};
  const seam = {fill: 'none', stroke: line, 'stroke-width': 2, 'stroke-linecap': 'round'};
  if (kind === 'pants') {
    add('path', {...body, d: 'M96 70 H204 L222 340 H166 L150 150 L134 340 H78 Z'});
    add('path', {...seam, d: 'M96 92 H204 M150 92 V150'});
  } else if (kind === 'cap') {
    add('path', {...body, d: 'M80 230 C80 150 220 150 220 230 Z'});
    add('path', {...body, d: 'M150 230 H250 C250 250 200 256 150 246 Z'});
    add('path', {...seam, d: 'M150 158 V230 M115 168 C125 190 128 210 128 230 M185 168 C175 190 172 210 172 230'});
  } else if (kind === 'bag') {
    add('path', {...seam, 'stroke-width': 6, stroke: fill, d: 'M112 150 C112 90 188 90 188 150'});
    add('rect', {...body, x: 80, y: 150, width: 140, height: 170, rx: 4});
  } else {
    const long = kind === 'outer';
    const bottom = long ? 345 : 300;
    add('path', {...body, d: `M112 70 L72 86 L40 ${long ? 250 : 210} L70 ${long ? 260 : 220} L92 150 L92 ${bottom} H208 L208 150 L230 ${long ? 260 : 220} L260 ${long ? 250 : 210} L228 86 L188 70 C180 92 120 92 112 70 Z`});
    if (kind === 'hoodie') add('path', {...body, d: 'M112 70 C108 30 192 30 188 70 C176 96 124 96 112 70 Z'});
    if (long) add('path', {...seam, d: `M150 88 V${bottom - 4} M106 200 H128 M172 200 H194`});
    else add('path', {...seam, d: `M96 ${bottom - 16} H204`});
    if (kind === 'top') add('path', {...seam, d: 'M126 76 C136 92 164 92 174 76'});
  }
  return svg;
}

/** 사진. 주소가 없거나 열리지 않으면 상품 색깔의 옷 그림. hint = {name: 영어 상품명, color: 색 코드나 이름} */
function pic(url, alt, hint = {}) {
  const box = el('div', {className: 'pic drawn'}, garment(garmentKind(hint.name || alt), hint.color));
  // 그림을 먼저 보이고, 사진이 실제로 열리면 그때 바꿈. 우리 서버 주소('/'로 시작)만 열어 봄 — 설계 예시 주소(img.example.com)는 없는 곳이라 부르지 않음
  if (url && url.startsWith('/')) {
    const img = el('img', {alt: alt || ''});
    img.onload = () => { box.classList.remove('drawn'); [...box.children].filter(x => x.tagName !== 'VIDEO').forEach(x => x.remove()); box.prepend(img); };
    // 화면 가까이 왔을 때만 사진을 부름(목록에 수백 장이라 한꺼번에 부르지 않게 ◆ 2026-12-21)
    if ('IntersectionObserver' in window) {
      const io = new IntersectionObserver(es => { if (es.some(e => e.isIntersecting)) { io.disconnect(); img.src = url; } }, {rootMargin: '800px'});
      io.observe(box);
    } else img.src = url;
  }
  return box;
}

/** 화면에 들어올 때 살짝 올라오며 나타남(첫 화면 칸·목록 카드 ◆). 움직임 줄이기 설정이면 CSS가 끔 */
function reveal(nodes) {
  if (!('IntersectionObserver' in window)) return;
  const io = new IntersectionObserver(es => es.forEach(e => { if (e.isIntersecting) { e.target.classList.add('in'); io.unobserve(e.target); } }), {rootMargin: '0px 0px -8% 0px'});
  [...nodes].forEach(n => { n.classList.add('rise'); io.observe(n); });
}

/** 상세 화면의 동영상 칸(D311) */
const videoPic = url => el('div', {className: 'pic'}, clip(url));

/**
 * 소리 없이 되풀이되는 영상. 화면에 보이면 바로 틀고, 벗어나면 멈춤(2026-12-21 사용자 "호버안하고 바로재생으로").
 * 목록 카드(over)는 사진 위에 겹쳐 두었다가 틀어지면 나타남. 움직임 줄이기 설정이면 틀지 않고 조작 단추를 보임
 */
function clip(url, over) {
  const v = el('video', {className: 'clip', muted: true, loop: true, playsInline: true, preload: over ? 'none' : 'metadata'});
  v.setAttribute('muted', ''); v.setAttribute('playsinline', '');
  if (matchMedia('(prefers-reduced-motion: reduce)').matches || !('IntersectionObserver' in window)) { v.controls = true; v.preload = 'metadata'; v.src = url; v.classList.add('on'); return v; }
  if (!over) v.src = url;
  v.addEventListener('playing', () => v.classList.add('on'), {once: true});
  new IntersectionObserver(es => es.forEach(e => {
    if (e.isIntersecting) { if (!v.getAttribute('src')) v.src = url; v.play().catch(() => {}); } else v.pause();
  }), {threshold: 0.35}).observe(v);
  return v;
}

/** 정상가에 줄, 판매가, 할인율(상품 화면 PDF) */
function price(p) {
  if (!p) return el('div', {className: 'price'}, '가격 준비 중');
  return el('div', {className: 'price'}, p.salePrice < p.normalPrice && el('s', {}, won(p.normalPrice)), el('b', {}, won(p.salePrice)),
    p.discountRate > 0 && el('span', {className: 'rate'}, p.discountRate + '%'));
}

/** 상품 카드(목록·함께 스타일링). 디자인 B(2026-12-21): 사진 아래 가운데 정렬로 이름(색), 정상가 줄·판매가·할인율, 품절 */
function card(c) {
  const colors = (c.colors || []).map(x => x.name || x.code);
  const state = c.saleStatusCode === 'END' ? '판매종료' : c.soldOut ? '품절' : '';
  const p = c.price;
  const box = pic(c.imageUrl, c.productName, {name: c.productEnglishName, color: (c.colors || [])[0] && c.colors[0].code});
  const a = el('a', {className: 'card', href: 'product.html?id=' + c.productId}, box,
    el('div', {className: 'info'},
      el('div', {className: 'nm'}, c.productName + (colors.length === 1 ? ` (${colors[0]})` : '')),
      state ? el('div', {className: 'state'}, state)
        : p ? el('div', {className: 'price'}, p.salePrice < p.normalPrice && el('s', {}, won(p.normalPrice)), el('span', {}, won(p.salePrice)), p.discountRate > 0 && el('em', {}, p.discountRate + '%'))
        : el('div', {className: 'price'}, '가격 준비 중'),
      colors.length > 1 && el('div', {className: 'sub'}, colors.join(' · ')),
      el('div', {className: 'rv'}, `후기 (${c.reviewCount || 0})`)));
  if (c.videoUrl) box.append(clip(c.videoUrl, a));   // 사진 위에 겹침
  return a;
}

/** 선 아이콘(SVG). 메뉴·검색·계정·가방·상담 */
function icon(name) {
  const d = {
    menu: '<path d="M3 6h18M3 12h18M3 18h18"/>',
    user: '<circle cx="12" cy="8" r="4.2"/><path d="M4 21c1-4.6 4.2-6.8 8-6.8s7 2.2 8 6.8"/>',
    bag: '<path d="M5 8h14l-1.1 13H6.1z"/><path d="M8.6 8V6.6a3.4 3.4 0 016.8 0V8"/>',
    chat: '<path d="M4 5h16v11H10l-5 4v-4H4z"/><path d="M8.5 10.5h.01M12 10.5h.01M15.5 10.5h.01"/>',
    close: '<path d="M5 5l14 14M19 5L5 19"/>'
  }[name];
  const box = el('span', {className: 'ico'});
  box.innerHTML = `<svg viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">${d}</svg>`;
  return box;
}

/** 위쪽(디자인 C 2026-12-21, Our Legacy 배치): ☰ 왼쪽, 로고 가운데(모든 화면, 따라옴), 계정·장바구니 오른쪽.
 *  ☰를 누르면 화면 전체 메뉴: 큰 글자 ORAE·카테고리 1단·기획전, 작은 계정·안내 링크, 오른쪽 사진(첫 기획전 첫 상품) ◆ */
async function header() {
  const [cats, exh, me] = await Promise.all([api('GET', '/categories'), api('GET', '/exhibitions'), api('GET', '/members/me').catch(() => null)]);
  const here = location.pathname + location.search;
  const loginUrl = next => '/shop/login.html?next=' + encodeURIComponent(next || here);
  const close = () => document.body.classList.remove('drawer-open');
  const shot = el('div', {className: 'shot'});
  const drawer = el('aside', {className: 'drawer', 'aria-label': '메뉴'},
    el('button', {type: 'button', className: 'x', 'aria-label': '메뉴 닫기', onclick: close}, icon('close')),
    el('div', {className: 'left'},
      el('nav', {}, el('a', {href: 'index.html', className: 'home'}, 'ORAE'),
        cats.map(g => el('a', {href: 'list.html?g=' + g.displayGroupId}, g.displayGroupName)),
        exh.map(g => el('a', {href: 'list.html?g=' + g.displayGroupId}, g.displayGroupName))),
      el('div', {className: 'links'},
        el('div', {}, me ? [el('a', {href: 'mypage.html'}, '마이페이지'), el('a', {href: 'my-orders.html'}, '주문 내역'), el('a', {href: 'my-wish.html'}, '위시리스트'),
          el('a', {href: '#', onclick: async e => { e.preventDefault(); await api('POST', '/auth/logout'); location.reload(); }}, '로그아웃')]
          : [el('a', {href: loginUrl()}, '로그인'), el('a', {href: 'join.html'}, '회원가입'), el('a', {href: 'guest-order.html'}, '비회원 주문 조회')]),
        el('div', {}, el('a', {href: 'cart.html'}, '장바구니'), el('a', {href: 'faq.html'}, 'FAQ'), el('a', {href: me ? 'my-inquiries.html' : loginUrl('/shop/my-inquiries.html')}, '1:1 문의'), el('a', {href: 'about.html'}, 'ABOUT')))),
    shot);
  let shotLoaded = false;
  // open: 옆 메뉴(서랍)를 열고, 처음 열 때 한 번만 기획전 상품의 다른 사진을 불러와 넣음
  const open = async () => {
    document.body.classList.add('drawer-open');
    if (shotLoaded || !exh[0]) return;
    shotLoaded = true;
    // 첫 화면과 다른 사진(사용자 요청 2026-12-21 ◆): 첫 화면은 상품마다 첫 사진만 쓰므로, 사진 있는 상품 하나를 골라 그 상품의 다른 컷(2번째 이후)을 씀.
    // 열 때마다 같은 날엔 같은 상품(날짜로 고름) — 매번 바뀌어 산만하지 않게
    const cs = (await api('GET', `/display-groups/${exh[0].displayGroupId}/products`).catch(() => [])).filter(x => x.imageUrl && x.imageUrl.startsWith('/'));
    if (!cs.length) return;
    const pick = cs[(new Date().getDate() + 3) % cs.length];
    const P = await api('GET', '/products/' + pick.productId).catch(() => null);
    const alt = (P && P.images || []).map(i => i.imageUrl).filter(u => u && u.startsWith('/') && u !== pick.imageUrl);
    const src = alt.length ? alt[Math.min(alt.length - 1, 2)] : pick.imageUrl;
    shot.replaceChildren(el('a', {href: 'product.html?id=' + pick.productId}, el('img', {src, alt: pick.productName, onerror: () => shot.replaceChildren()})));
  };
  const bar = el('header', {className: 'top'},
    el('button', {type: 'button', className: 'burger', 'aria-label': '메뉴 열기', onclick: open}, icon('menu')),
    // 모든 화면 위쪽 가운데 로고(사용자 "add sticky logo for every page" ◆). 위쪽 줄이 sticky라 내려도 따라옴
    el('a', {href: 'index.html', className: 'brand', 'aria-label': 'ORAE 첫 화면'}, 'ORAE'),
    el('div', {className: 'side'},
      el('a', {href: me ? 'mypage.html' : loginUrl(), 'aria-label': me ? '마이페이지' : '로그인', title: me ? '마이페이지' : '로그인'}, icon('user')),
      el('a', {href: 'cart.html', className: 'bag', 'aria-label': '장바구니', title: '장바구니'}, icon('bag'), el('span', {className: 'count', hidden: true}))));
  document.addEventListener('keydown', e => { if (e.key === 'Escape') close(); });
  document.body.prepend(bar, drawer);
  refreshCartCount();
  // 오른쪽 아래 상담 단추: 1:1 문의(회원) ◆
  const talk = el('a', {className: 'talk', href: me ? 'my-inquiries.html' : loginUrl('/shop/my-inquiries.html'), 'aria-label': '1:1 문의', title: '1:1 문의'}, icon('chat'));
  document.body.append(footer(), talk);
  if (me) attachAgent(talk);
  return {cats, exh, me};
}

/** AI 상담(에이전트 구현 플랜 ◆): 켜져 있고 로그인한 회원이면 상담 단추가 1:1 문의 대신 AI 상담 창을 엶(창 안에 1:1 문의 길도 있음). 꺼져 있으면 그대로 1:1 문의 */
async function attachAgent(talk) {
  const st = await api('GET', '/agent/status').catch(() => null);
  if (!st || !st.enabled) return;
  await new Promise((ok, no) => document.head.append(el('script', {src: '/shop/agent.js', onload: ok, onerror: no}))).catch(() => null);
  if (!window.oraeAgent) return;
  const open = window.oraeAgent({base: '/api/agent', title: 'AI 상담', local: st.local, fallback: 'my-inquiries.html',
    intro: '주문과 배송, 적립금, 상품 재고, 배송비와 반품 기준을 물어보세요. 입금 전 주문 취소와 1:1 문의 남기기는 승인 뒤에 해 드립니다.'});
  talk.setAttribute('aria-label', 'AI 상담'); talk.title = 'AI 상담';
  talk.addEventListener('click', e => { e.preventDefault(); open(); });
}

/** 위쪽 가방 아이콘의 담긴 수량(2026-12-22 ◆). 담기·빼기·수량 바꾼 뒤에도 부름. 못 불러오면 숫자를 숨김 */
async function refreshCartCount() {
  const badge = document.querySelector('header.top .bag .count');
  if (!badge) return;
  const c = await api('GET', '/cart').catch(() => null);
  const n = c ? c.lines.reduce((a, l) => a + l.quantity, 0) : 0;
  badge.textContent = n > 99 ? '99+' : String(n);
  badge.hidden = n === 0;
  badge.closest('a').setAttribute('aria-label', n ? `장바구니 ${n}개` : '장바구니');
}

/** 바닥(디자인 C): 안내 세 칸 + 화면 너비의 브랜드 이름. 사업자 정보는 지어내지 않고 넣지 않음 */
function footer() {
  return el('footer', {className: 'foot'}, el('div', {className: 'cols'},
    el('div', {}, el('a', {href: 'guest-order.html'}, '비회원 주문 조회'), el('br'), el('a', {href: 'mypage.html'}, '마이페이지'), el('br'), el('a', {href: 'cart.html'}, '장바구니')),
    el('div', {}, '고객센터', el('div', {className: 'n'}, '평일 10:00 – 17:00 (점심 12:30 – 13:30)'), el('div', {className: 'n'}, '주말·공휴일 휴무'),
      el('div', {className: 'n'}, el('a', {href: 'faq.html'}, 'FAQ'), ' · ', el('a', {href: 'about.html'}, 'ABOUT'))),
    el('div', {}, '배송', el('div', {className: 'n'}, '5만원 이상 무료 배송 · 도서·산간 추가 배송비'), el('div', {className: 'n'}, '결제 후 3영업일 안 출고'))),
    band());
}
/** 천천히 흐르는 브랜드 띠. 첫 화면에서는 OUTERWEAR 위에도 한 번 더 씀(2026-12-28 사용자 요청, index.js) */
function band() {
  return el('div', {className: 'band', 'aria-label': 'ORAE'},
    el('div', {className: 'track', 'aria-hidden': 'true'}, ...[0, 1].map(() => el('span', {}, 'ORAE — SEOUL — 2026 — ORAE — SEOUL — 2026 — '))));
}

// time: 서버 날짜를 '년-월-일 시:분'으로, uuid: 겹치지 않는 임의 번호 만들기
const time = s => s ? String(s).replace('T', ' ').slice(0, 16) : '';
const uuid = () => crypto.randomUUID ? crypto.randomUUID() : 'k' + Date.now() + Math.random().toString(16).slice(2);

/** 로그인이 필요한 화면: 안 됐으면 로그인 화면으로 */
async function needLogin() {
  try { return await api('GET', '/members/me'); } catch (e) {
    location.href = 'login.html?next=' + encodeURIComponent(location.pathname + location.search);
    return new Promise(() => {});
  }
}

/** 토스 결제창(5-15 ★3 A, 예전 시험 페이지 pay-test.html과 같은 방식). started = POST .../payments 응답. 돌아올 곳은 pay-result.html */
async function openToss(started, method, extra = '') {
  const config = await api('GET', '/payments/config');
  if (!config.configured) throw new Error('결제 키가 설정되지 않았습니다(관리자에게 알려 주세요)');
  const back = location.origin + '/shop/pay-result.html?order=' + started.orderId + extra;
  const req = {method, amount: {currency: 'KRW', value: started.amount}, orderId: started.paymentRequestKey, orderName: started.orderName,
    customerName: started.customerName || undefined, successUrl: back, failUrl: back + '&fail=1'};
  if (method === 'VIRTUAL_ACCOUNT') req.virtualAccount = {validHours: started.virtualAccountValidHours, useEscrow: false};
  await TossPayments(config.clientKey).payment({customerKey: TossPayments.ANONYMOUS}).requestPayment(req);
}

/** 결제창을 닫거나 결제가 안 된 주문은 바로 취소(알릴 것 67, 사용자 정함 2026-12-19): 재고를 풀고, 다시 누르면 새 주문. 손님 취소 사유 '기타' */
const abandonOrder = orderId => api('POST', `/orders/${orderId}/cancel`, {reasonCode: 'ETC', reasonContent: '결제창을 닫음(결제 전 자동 취소)'}).catch(() => null);

// 결제창에서 고를 수 있는 결제수단(코드 → 이름)
const PAY_METHODS = {CARD: '카드·간편결제', TRANSFER: '계좌이체', VIRTUAL_ACCOUNT: '가상계좌(무통장)'};
/** 결제수단 이름(보여 주기만. 간편결제는 결제창에서 고름) */
const PAY_NAMES = {...PAY_METHODS, CARD: '카드', KAKAOPAY: '카카오페이', TOSSPAY: '토스페이', NAVERPAY: '네이버페이', PAYCO: '페이코'};

/** 칸 하나(라벨 + 입력) */
function field(label, input, note) {
  const id = 'f' + Math.random().toString(36).slice(2, 8);
  input.id = input.id || id;
  return el('div', {className: 'row'}, el('label', {htmlFor: input.id}, label), input, note && el('span', {className: 'note'}, note));
}

/** 칸 줄 끝에 버튼(과 안내)을 붙임: 아이디 '중복 확인', 휴대전화 '인증번호 받기'처럼 입력칸 바로 옆에 둠 */
function withButton(row, button, note) {
  row.append(button);
  if (note) row.append(note);
  return row;
}

/**
 * 주소 찾기(알릴 것 66, 사용자 정함 2026-12-19): 카카오(다음) 우편번호 서비스. 고른 주소의 우편번호·도로명주소(없으면 지번)를 넣고
 * 나머지 주소 칸으로 감. 우편번호 칸에 change를 보내 주문서 금액(추가배송비)을 다시 셈. 서비스를 못 불러오면 직접 적을 수 있게 칸은 그대로 둠
 */
function findAddressButton(f) {
  return el('button', {type: 'button', onclick: () => {
    if (!window.daum || !daum.Postcode) { say('주소 찾기를 불러오지 못했습니다. 우편번호와 주소를 직접 적어 주세요'); return; }
    new daum.Postcode({oncomplete: d => {
      f.postalCode.value = d.zonecode;
      f.baseAddress.value = d.roadAddress || d.jibunAddress || d.address;
      f.postalCode.dispatchEvent(new Event('change'));
      f.detailAddress.focus();
    }}).open();
  }}, '주소 찾기');
}

/** 받는 분 칸 묶음. get()은 서버로 보낼 모양 */
function recipientForm(v = {}) {
  const f = {name: el('input', {value: v.recipientName || v.name || '', autocomplete: 'name'}), mobilePhone: el('input', {value: v.mobilePhone || v.recipientMobilePhone || '', placeholder: '숫자만', inputMode: 'numeric'}),
    phone: el('input', {value: v.phone || v.recipientPhone || '', placeholder: '없으면 비움', inputMode: 'numeric'}), postalCode: el('input', {value: v.postalCode || '', placeholder: '다섯 자리', inputMode: 'numeric', className: 'w6'}),
    baseAddress: el('input', {value: v.baseAddress || '', size: 40}), detailAddress: el('input', {value: v.detailAddress || '', size: 30}),
    deliveryMessage: el('input', {value: v.deliveryMessage || '', maxLength: 100, size: 40, placeholder: '100자까지'})};
  const box = el('div', {}, field('받는 분', f.name), field('휴대전화', f.mobilePhone), field('일반전화', f.phone),
    el('div', {className: 'row'}, el('label', {htmlFor: f.postalCode.id = 'f' + Math.random().toString(36).slice(2, 8)}, '우편번호'), f.postalCode, findAddressButton(f)), field('주소', f.baseAddress), field('나머지 주소', f.detailAddress), field('배송 메시지', f.deliveryMessage));
  const get = () => Object.fromEntries(Object.entries(f).map(([k, i]) => [k, i.value.trim() || null]));
  return {box, get, inputs: f};
}

/** 환불 계좌 칸(가상계좌로 낸 주문의 취소·늦은 입금) */
let banksCache;
async function accountForm() {
  banksCache = banksCache || await api('GET', '/banks');
  const bank = el('select', {}, el('option', {value: ''}, '은행'), banksCache.map(b => el('option', {value: b.code}, b.name)));
  const number = el('input', {placeholder: '계좌번호(숫자만)', inputMode: 'numeric'}), holder = el('input', {placeholder: '예금주'});
  return {box: el('div', {className: 'tools'}, bank, number, holder), get: () => ({bankCode: bank.value || null, accountNumber: number.value.trim() || null, holderName: holder.value.trim() || null})};
}

/** 휴대전화 인증 칸(가입 JOIN·아이디 찾기 FIND_ID·비밀번호 재설정 RESET_PASSWORD·비회원 주문 비밀번호 GUEST_PASSWORD·번호 변경 CHANGE_CONTACT). 개발 중 문자는 서버 기록에만 남음 */
function phoneVerify(purpose) {
  const phone = el('input', {placeholder: '휴대전화(숫자만)', inputMode: 'numeric', autocomplete: 'tel'}), code = el('input', {placeholder: '인증번호 6자리', inputMode: 'numeric', className: 'w6'});
  const state = el('span', {className: 'note'});
  let id = null, verified = false;
  const send = el('button', {type: 'button', onclick: () => act(send, async () => {
    const r = await api('POST', '/verifications', {purpose, mobilePhone: phone.value.trim()});
    id = r.verificationId; verified = false; state.textContent = `보냈습니다. ${time(r.expiresAt).slice(11)}까지 입력`;
  })}, '인증번호 받기');
  const ok = el('button', {type: 'button', onclick: () => act(ok, async () => {
    if (!id) throw new Error('인증번호를 먼저 받아 주세요');
    await api('POST', `/verifications/${id}/confirm`, {code: code.value.trim()});
    verified = true; state.textContent = '인증했습니다';
  })}, '확인');
  return {box: el('div', {}, withButton(field(purpose === 'JOIN' ? '휴대전화 (필수)' : '휴대전화', phone), send), el('div', {className: 'row'}, el('span', {className: 'lbl'}), code, ok), el('div', {className: 'row'}, el('span', {className: 'lbl'}), state)),
    phone: () => phone.value.trim(), id: () => { if (!verified) throw new Error('휴대전화 인증을 먼저 해 주세요'); return id; }};
}
