// 장바구니(5-14): 수량·옵션 바꾸기, 빼기, 주문할 수 없는 줄 표시(주문 조건 8·32)
// V: 불러온 장바구니, reasons: 주문할 수 없는 까닭 코드 → 안내 글
let V;
const reasons = {SOLD_OUT: '품절되어 주문할 수 없습니다', VARIANT_SALE_STOPPED: '판매를 멈춘 옵션이라 주문할 수 없습니다', NOT_ON_SALE: '지금 판매하지 않는 상품입니다',
  NOT_ENOUGH_STOCK: '남은 수량보다 많습니다. 수량을 줄여 주세요', OVER_MAX_PURCHASE: '한 사람이 살 수 있는 수량을 넘었습니다'};

// 줄의 옵션(색·사이즈) 바꾸기 칸: 상품을 불러와(GET /products/{id}) 단품을 고르게 함(품절·판매중지는 못 고름)
async function optionSelect(l) {
  const p = await api('GET', '/products/' + l.productId);
  const s = el('select', {'aria-label': '옵션 바꾸기'}, p.variants.map(v => el('option', {value: v.productVariantId, selected: v.productVariantId === l.productVariantId,
    disabled: v.productVariantId !== l.productVariantId && (v.soldOut || v.saleStopped)},
    `${v.color.name || v.color.code} / ${v.size.name || v.size.code}${v.saleStopped ? ' 판매중지' : v.soldOut ? ' 품절' : ''}`)));
  s.onchange = () => change(l, {productVariantId: Number(s.value)});
  return s;
}

// atMax: 더 담을 수 없는 줄(재고·1인 최대 수량에 닿음). ＋를 끄고 오류 글은 띄우지 않음(2026-12-28 사용자 요청)
const atMax = new Set();
// 줄의 수량·옵션을 바꿈(PATCH /cart/items/{번호}) 뒤 다시 그림. 실패해도 다시 그림
async function change(l, body) {
  const more = body.quantity > l.quantity;
  try {
    V = await api('PATCH', '/cart/items/' + l.cartItemId, body);
    if (!more) atMax.delete(l.cartItemId);
    await show();
  } catch (e) {
    if (more && ['NOT_ENOUGH_STOCK', 'OVER_MAX_PURCHASE'].includes(e.code)) atMax.add(l.cartItemId);
    else say(e.message);
    await show();
  }
}

// 장바구니 표를 그림: 사진·이름·가격·옵션·수량(−/＋)·금액·빼기, 합계, 주문할 수 있는 줄이 있을 때만 '주문하기' 켬
async function show() {
  refreshCartCount();
  const rows = [];
  for (const l of V.lines) {
    const q = el('span', {className: 'qty'}, el('button', {type: 'button', 'aria-label': '하나 빼기', disabled: l.quantity <= 1, onclick: () => change(l, {quantity: l.quantity - 1})}, '−'),
      el('span', {}, l.quantity), el('button', {type: 'button', 'aria-label': atMax.has(l.cartItemId) ? '최대 수량' : '하나 더하기', title: atMax.has(l.cartItemId) ? '최대 수량입니다' : '', disabled: atMax.has(l.cartItemId), onclick: () => change(l, {quantity: l.quantity + 1})}, '＋'));
    rows.push(el('tr', {}, el('td', {}, el('a', {href: 'product.html?id=' + l.productId}, pic(l.imageUrl, l.productName, {color: l.colorName}))),
      el('td', {}, el('a', {href: 'product.html?id=' + l.productId}, l.productName), price(l.price), l.unavailableReason && el('div', {className: 'msg bad'}, reasons[l.unavailableReason] || '주문할 수 없습니다')),
      el('td', {}, (await optionSelect(l).catch(() => null)) || `${l.colorName || ''} / ${l.sizeName || ''}`),   // 고르는 칸이 있으면 글자는 한 번만(◆ 2026-12-21)
      el('td', {}, q), el('td', {}, l.unavailableReason ? '주문 불가' : won(l.lineAmount)),
      el('td', {}, el('button', {onclick: async () => { try { await api('DELETE', '/cart/items/' + l.cartItemId); V = await api('GET', '/cart'); await show(); } catch (e) { say(e.message); } }}, '빼기'))));
  }
  $('#rows').replaceChildren(...rows);
  if (!V.lines.length) $('#rows').append(el('tr', {}, el('td', {colSpan: 6}, '장바구니가 비었습니다')));
  $('#sum').textContent = won(V.orderableProductAmount);
  $('#order').disabled = !V.lines.some(l => !l.unavailableReason);
}

// 처음 열 때: 위쪽 메뉴, 장바구니 불러오기(GET /cart), 주문하기를 누르면 주문서로 감
(async () => {
  await header();
  V = await api('GET', '/cart');
  await show();
  $('#order').onclick = () => { location.href = 'order.html?from=cart'; };
})().catch(e => say(e.message));
