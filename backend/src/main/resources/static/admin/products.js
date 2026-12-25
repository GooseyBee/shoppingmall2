// 관리자 상품 목록 화면: 찾는 말·판매상태로 찾기, 상품 이름을 누르면 수정 화면, 내려받기
// 판매상태 코드 → 이름(처음 불러올 때 받아 둠)
let statuses = {};

// 조건으로 상품을 쪽 단위로 불러와(GET /products) 표를 그림(사진·이름·상태·판매 기간·단품 수·팔 수 있는 개수·정상가)
async function load(page = 1) {
  const q = new URLSearchParams({page, keyword: $('#keyword').value.trim(), status: $('#status').value});
  const r = await api('GET', '/products?' + q);
  if (!Object.keys(statuses).length) { statuses = r.statuses; $('#status').replaceChildren(...options(statuses, '모두')); }
  $('#rows').replaceChildren(...r.rows.map(p => row([p.productId,
    p.imageUrl ? thumb(p.imageUrl, 'thumb48') : '',
    p.productCode, el('td', {}, el('a', {href: 'product.html?id=' + p.productId}, p.productName), ' ',
      p.saleStatusCode !== 'READY' && el('a', {href: '/shop/product.html?id=' + p.productId, target: '_blank', rel: 'noopener', className: 'note', title: '손님 화면에서 보기(새 창)'}, '손님 화면↗')), statuses[p.saleStatusCode] || p.saleStatusCode,
    [time(p.saleStartAt), p.saleEndAt ? ' ~ ' + time(p.saleEndAt) : ''].join(''), p.variantCount, p.sellableQuantity,
    p.normalPrice == null ? '없음' : Number(p.normalPrice).toLocaleString() + '원'])));
  if (!r.rows.length) $('#rows').append(el('tr', {}, el('td', {colSpan: 9, className: 'center'}, '상품이 없습니다')));
  pager($('#pages'), r, load);
}

// 찾기: 첫 쪽부터 다시 불러옴
$('#find').addEventListener('submit', e => { e.preventDefault(); act($('#find button'), () => load(1)); });
// 처음 열 때: 위쪽 메뉴, 내려받기 단추를 붙이고 불러옴
(async () => {
  const me = await header('상품', 'PRODUCT');
  downloadButton(me, 'PRODUCT', '/products');
  await load();
})().catch(e => say(e.message));
