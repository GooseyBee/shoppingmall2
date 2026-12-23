let statuses = {};

async function load(page = 1) {
  const q = new URLSearchParams({page, keyword: $('#keyword').value.trim(), status: $('#status').value});
  const r = await api('GET', '/products?' + q);
  if (!Object.keys(statuses).length) { statuses = r.statuses; $('#status').replaceChildren(...options(statuses, '모두')); }
  $('#rows').replaceChildren(...r.rows.map(p => row([p.productId,
    p.imageUrl ? el('img', {src: p.imageUrl, alt: '', className: 'thumb48'}) : '',
    p.productCode, el('td', {}, el('a', {href: 'product.html?id=' + p.productId}, p.productName), ' ',
      p.saleStatusCode !== 'READY' && el('a', {href: '/shop/product.html?id=' + p.productId, target: '_blank', rel: 'noopener', className: 'note', title: '손님 화면에서 보기(새 창)'}, '손님 화면↗')), statuses[p.saleStatusCode] || p.saleStatusCode,
    [time(p.saleStartAt), p.saleEndAt ? ' ~ ' + time(p.saleEndAt) : ''].join(''), p.variantCount, p.sellableQuantity,
    p.normalPrice == null ? '없음' : Number(p.normalPrice).toLocaleString() + '원'])));
  if (!r.rows.length) $('#rows').append(el('tr', {}, el('td', {colSpan: 9, className: 'center'}, '상품이 없습니다')));
  pager($('#pages'), r, load);
}

$('#find').addEventListener('submit', e => { e.preventDefault(); act($('#find button'), () => load(1)); });
(async () => {
  const me = await header('상품', 'PRODUCT');
  downloadButton(me, 'PRODUCT', '/products');
  await load();
})().catch(e => say(e.message));
