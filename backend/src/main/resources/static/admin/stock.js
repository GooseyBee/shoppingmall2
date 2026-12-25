// 관리자 재고 목록(5-13 ★4 A)
// 지금 쪽 번호
let page = 1;

// 보기 조건·찾는 말로 단품 재고를 쪽 단위로 불러와(GET /stock) 표를 그림(모자람·재고대기·알림 기준 이하 등 표시)
async function load(p = 1) {
  page = p;
  const q = new URLSearchParams({page: p});
  if ($('#view').value) q.set('view', $('#view').value);
  if ($('#keyword').value.trim()) q.set('keyword', $('#keyword').value.trim());
  const r = await api('GET', '/stock?' + q);
  $('#rows').replaceChildren(...r.rows.map(v => row([el('a', {href: 'stock-item.html?id=' + v.product_variant_id}, `${v.product_name} / ${v.color_name || v.color_code} ${v.size_name || v.size_code}`),
    v.product_variant_code, v.stock_quantity, v.reserved_quantity, v.held_quantity, v.available_quantity, v.stock_alert_quantity ?? '',
    [v.short_quantity > 0 ? `모자람 ${v.short_quantity}개` : '', v.backordered_quantity > 0 ? `재고대기 ${v.backordered_quantity}개` : '',
      v.stock_alert_quantity != null && v.available_quantity <= v.stock_alert_quantity ? '알림 기준 이하' : '', v.mismatch ? '이력 합계와 다름' : '',
      v.is_variant_sale_stopped ? '판매중지' : ''].filter(Boolean).join(' · ')])));
  if (!r.rows.length) $('#rows').append(el('tr', {}, el('td', {colSpan: 8, className: 'center'}, '단품이 없습니다')));
  pager($('#pages'), r, load);
}

// 찾기: 첫 쪽부터 다시 불러옴
$('#find').addEventListener('submit', e => { e.preventDefault(); act($('#find button'), () => load(1)); });
// 처음 열 때: 위쪽 메뉴, 내려받기 단추, 주소에 ?view=가 있으면 그 조건으로 불러옴
(async () => {
  const me = await header('재고', 'STOCK');
  downloadButton(me, 'STOCK', '/stock');
  const v = new URLSearchParams(location.search).get('view');
  if (v) $('#view').value = v;
  await load();
})().catch(e => say(e.message));
