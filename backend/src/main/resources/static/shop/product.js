// 상품 상세(5-14, 상품 화면 PDF '상품 상세'): 색상·사이즈 고르기(품절·판매중지), 수량(최대 구매수량), 장바구니, 고시, 함께 스타일링
const id = param('id');
let P, color = null, size = null, qty = 1;

const variant = () => P.variants.find(v => v.color.code === color && v.size.code === size);
const pickable = v => v && !v.soldOut && !v.saleStopped;

function showImages() {
  const imgs = P.images.filter(i => !color || !i.colorCode || i.colorCode === color);
  const list = imgs.length ? imgs : P.images;
  const hint = {name: P.productEnglishName, color};
  $('#big').replaceChildren(pic(list[0] && list[0].imageUrl, P.productName, hint));
  $('#thumbs').replaceChildren(...list.map(i => { const t = pic(i.imageUrl, '', hint); t.onclick = () => $('#big').replaceChildren(pic(i.imageUrl, P.productName, hint)); return t; }));
}

function showOptions() {
  const colors = [...new Map(P.variants.map(v => [v.color.code, v.color])).values()];
  $('#colorOpts').replaceChildren(...colors.map(c => el('span', {className: 'opt' + (c.code === color ? ' on' : ''), role: 'button', tabIndex: 0,
    onclick: () => { color = c.code; if (!pickable(variant())) size = null; showOptions(); showImages(); }}, c.name || c.code)));
  const sizes = P.variants.filter(v => v.color.code === color);
  $('#sizeOpts').replaceChildren(...(color ? sizes.map(v => {
    const why = v.saleStopped ? ' 판매중지' : v.soldOut ? ' 품절' : '';
    return el('span', {className: 'opt' + (v.size.code === size ? ' on' : '') + (why ? ' out' : ''), role: 'button', tabIndex: 0, 'aria-disabled': String(!!why),
      onclick: () => { if (why) return; size = v.size.code; showOptions(); }}, (v.size.name || v.size.code) + why);
  }) : [el('span', {className: 'note'}, '색상을 먼저 고릅니다')]));
  const max = P.maxPurchaseQuantity;
  if (max && qty > max) qty = max;
  $('#qty').textContent = qty;
  $('#maxNote').textContent = max ? `한 번에 ${max}개까지` : '';
  $('#sum').textContent = P.price ? `${won(P.price.salePrice * qty)} (${qty}개)` : '';
  const ok = P.purchasable && pickable(variant());
  $('#toCart').disabled = $('#buyNow').disabled = !ok;
}

async function addToCart() {
  await api('POST', '/cart/items', {productVariantId: variant().productVariantId, quantity: qty});
}

(async () => {
  await header();
  P = await api('GET', '/products/' + id);
  document.title = P.productName;
  $('#crumb').replaceChildren(...['홈', ...P.path.map(p => [' › ', el('a', {href: 'list.html?g=' + p.displayGroupId}, p.displayGroupName)])].flat());
  $('#name').textContent = P.productName;
  $('#en').textContent = [P.productEnglishName, '품번 ' + P.productCode].filter(Boolean).join(' · ');
  $('#price').replaceChildren(price(P.price));
  $('#state').replaceChildren(P.saleStatusCode === 'END' ? el('p', {className: 'msg bad'}, '판매가 끝난 상품입니다') : P.soldOut ? el('p', {className: 'msg bad'}, '품절된 상품입니다') : '');
  const first = P.variants.find(pickable) || P.variants[0];
  color = first ? first.color.code : null;
  showImages();
  showOptions();
  $('#minus').onclick = () => { qty = Math.max(1, qty - 1); showOptions(); };
  $('#plus').onclick = () => { qty += 1; showOptions(); };
  $('#toCart').onclick = () => act($('#toCart'), async () => { await addToCart(); say('장바구니에 담았습니다', true, $('#msg2')); });
  // 바로구매(DIRECT): 장바구니에 담지 않고 주문서로(장바구니 조건 10, D260)
  $('#buyNow').onclick = () => { location.href = `order.html?p=${P.productId}&v=${variant().productVariantId}&q=${qty}`; };
  $('#desc').replaceChildren(el('p', {}, P.productDescription || ''));
  $('#materials').replaceChildren(...P.materials.map(m => el('div', {}, `${m.part.name || m.part.code} ${m.fiber.name || m.fiber.code} ${m.rate}%`)));
  const parts = [...new Map(P.measurements.map(m => [m.part.code, m.part])).values()];
  const sizes = [...new Map(P.measurements.map(m => [m.size.code, m.size])).values()];
  $('#measure').replaceChildren(sizes.length ? el('table', {}, el('tr', {}, el('th', {}, ''), parts.map(p => el('th', {}, p.name || p.code))),
    sizes.map(s => el('tr', {}, el('td', {}, s.name || s.code), parts.map(p => { const m = P.measurements.find(x => x.size.code === s.code && x.part.code === p.code); return el('td', {}, m ? m.lengthCm : ''); }))))
    : el('p', {className: 'note'}, '실측 정보가 없습니다'));
  $('#stylingTitle').hidden = !P.stylingWith.length;
  $('#styling').replaceChildren(...P.stylingWith.map(card));
  const n = P.notice;
  const ym = n.manufactureYearMonth && /^\d{6}$/.test(n.manufactureYearMonth) ? `${n.manufactureYearMonth.slice(0, 4)}년 ${Number(n.manufactureYearMonth.slice(4))}월` : n.manufactureYearMonth;
  const rows = [['제조사', n.manufactureCompanyName], ['수입자', n.importerName], ['제조국', n.manufactureCountry && (n.manufactureCountry.name || n.manufactureCountry.code)],
    ['제조연월', ym], ['세탁 방법', n.washingMethodContent], ...n.items.map(i => [i.item.name || i.item.code, i.content]),
    ['품질보증기준', n.qualityWarrantyStandardContent], ['A/S', [n.asManagerName, n.asPhoneNumber].filter(Boolean).join(' ')]].filter(r => r[1]);
  $('#notice').replaceChildren(el('table', {}, rows.map(([a, b]) => el('tr', {}, el('th', {}, a), el('td', {}, b)))));
})().catch(e => say(e.message));
