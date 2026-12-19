// 손님 화면 공통(5-14). 서버에서 온 글은 모두 글자로만 넣는다(innerHTML을 쓰지 않음)
const $ = s => document.querySelector(s);

function el(tag, props = {}, ...kids) {
  const e = document.createElement(tag);
  for (const [k, v] of Object.entries(props)) k in e ? e[k] = v : e.setAttribute(k, v);
  e.append(...kids.flat(Infinity).filter(k => k !== null && k !== undefined && k !== false).map(k => k instanceof Node ? k : String(k)));
  return e;
}

async function api(method, path, body) {
  const res = await fetch('/api' + path, {method, headers: body ? {'Content-Type': 'application/json'} : {}, body: body && JSON.stringify(body)});
  const data = await res.json().catch(() => ({}));
  if (res.ok) return data;
  throw Object.assign(new Error(data.message || '처리하지 못했습니다(' + res.status + ')'), {code: data.code, status: res.status});
}

function say(text, good = false, box = $('#msg')) {
  box.className = 'msg ' + (good ? 'good' : 'bad');
  box.textContent = text;
}

async function act(button, work) {
  button.disabled = true;
  try { await work(); } catch (e) { say(e.message); } finally { button.disabled = false; }
}

const won = n => n == null ? '' : Number(n).toLocaleString() + '원';
const param = k => new URLSearchParams(location.search).get(k);

/** 사진. 주소가 없거나 열리지 않으면 회색 칸(◆ 예시 데이터의 사진 주소는 가짜) */
function pic(url, alt) {
  const box = el('div', {className: 'pic'}, '사진 없음');
  if (url) {
    const img = el('img', {src: url, alt: alt || '', loading: 'lazy'});
    img.onerror = () => img.replaceWith('사진 없음');
    box.replaceChildren(img);
  }
  return box;
}

/** 정상가에 줄, 판매가, 할인율(상품 화면 PDF) */
function price(p) {
  if (!p) return el('div', {className: 'price'}, '가격 준비 중');
  return el('div', {className: 'price'}, p.salePrice < p.normalPrice && el('s', {}, won(p.normalPrice)), el('b', {}, won(p.salePrice)),
    p.discountRate > 0 && el('span', {className: 'rate'}, p.discountRate + '%'));
}

/** 상품 카드(목록·함께 스타일링) */
function card(c) {
  return el('a', {className: 'card', href: 'product.html?id=' + c.productId}, pic(c.imageUrl, c.productName),
    el('div', {className: 'nm'}, c.productName), c.productEnglishName && el('div', {className: 'en'}, c.productEnglishName), price(c.price),
    el('div', {className: 'chips'}, c.saleStatusCode === 'END' ? el('span', {className: 'tag'}, '판매종료') : c.soldOut && el('span', {className: 'tag'}, '품절'),
      (c.colors || []).map(x => el('span', {className: 'tag'}, x.name || x.code))));
}

/** 위쪽 메뉴: 카테고리 3단(D258)과 기획전, 로그인·장바구니 */
async function header() {
  const [cats, exh, me] = await Promise.all([api('GET', '/categories'), api('GET', '/exhibitions'), api('GET', '/members/me').catch(() => null)]);
  const link = g => el('a', {href: 'list.html?g=' + g.displayGroupId}, g.displayGroupName);
  const menus = cats.map(top => el('div', {className: 'menu'}, link(top), (top.children || []).length > 0 && el('div', {className: 'drop'},
    top.children.map(c => [link(c), (c.children || []).map(g => el('div', {className: 'sub'}, link(g)))]))));
  if (exh.length) menus.push(el('div', {className: 'menu'}, el('a', {href: 'list.html?g=' + exh[0].displayGroupId}, '기획전'),
    el('div', {className: 'drop'}, exh.map(link))));
  const side = el('div', {className: 'side'}, me ? [el('span', {}, (me.name || me.loginId || '회원') + '님'),
    el('a', {href: '#', onclick: async e => { e.preventDefault(); await api('POST', '/auth/logout'); location.reload(); }}, '로그아웃')]
    : el('a', {href: '/shop/login.html?next=' + encodeURIComponent(location.pathname + location.search)}, '로그인'),
    el('a', {href: 'cart.html'}, '장바구니'));
  document.body.prepend(el('header', {className: 'top'}, el('a', {className: 'logo', href: 'index.html'}, 'SHOP'), el('nav', {}, menus), side));
  return {cats, exh, me};
}
