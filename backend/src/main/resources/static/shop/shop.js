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
  const side = el('div', {className: 'side'}, me ? [el('a', {href: 'mypage.html'}, (me.name || me.loginId || '회원') + '님'),
    el('a', {href: '#', onclick: async e => { e.preventDefault(); await api('POST', '/auth/logout'); location.reload(); }}, '로그아웃')]
    : [el('a', {href: '/shop/login.html?next=' + encodeURIComponent(location.pathname + location.search)}, '로그인'), el('a', {href: 'guest-order.html'}, '비회원 주문 조회')],
    el('a', {href: 'cart.html'}, '장바구니'));
  document.body.prepend(el('header', {className: 'top'}, el('a', {className: 'logo', href: 'index.html'}, 'SHOP'), el('nav', {}, menus), side));
  return {cats, exh, me};
}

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

const PAY_METHODS = {CARD: '카드·간편결제', TRANSFER: '계좌이체', VIRTUAL_ACCOUNT: '가상계좌(무통장)'};

/** 칸 하나(라벨 + 입력) */
function field(label, input, note) {
  const id = 'f' + Math.random().toString(36).slice(2, 8);
  input.id = input.id || id;
  return el('div', {className: 'row'}, el('label', {htmlFor: input.id}, label), input, note && el('span', {className: 'note'}, note));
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

/** 휴대전화 인증 칸(가입 JOIN·아이디 찾기 FIND_ID·비밀번호 재설정 RESET_PASSWORD·번호 변경 CHANGE_CONTACT). 개발 중 문자는 서버 기록에만 남음 */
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
  return {box: el('div', {}, field('휴대전화', phone), el('div', {className: 'row'}, el('span', {className: 'lbl'}), send, code, ok), el('div', {className: 'row'}, el('span', {className: 'lbl'}), state)),
    phone: () => phone.value.trim(), id: () => { if (!verified) throw new Error('휴대전화 인증을 먼저 해 주세요'); return id; }};
}
