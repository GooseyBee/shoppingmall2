// 관리자 주문 목록(5-11). 목록에는 이름·연락처를 넣지 않음(상세에서만)
// 주문 상태 이름(처음 불러올 때 받아 둠)
let statuses = null;

// 조건(주문번호·기간·상태·회원 아이디·계좌 받을 환불)으로 주문을 쪽 단위로 불러와(GET /orders) 표를 그림
async function load(page = 1) {
  const q = new URLSearchParams({page, orderNumber: $('#orderNumber').value.trim(), from: $('#from').value, to: $('#to').value,
    itemStatus: $('#itemStatus').value, memberLoginId: $('#memberLoginId').value.trim(), refundAccountNeeded: $('#refundAccountNeeded').checked});
  for (const [k, v] of [...q]) if (v === '') q.delete(k);
  const r = await api('GET', '/orders?' + q);
  if (!statuses) { statuses = r.itemStatuses; $('#itemStatus').replaceChildren(...options(statuses, '모두')); stageTabs(); }
  setStage($('#itemStatus').value);
  $('#rows').replaceChildren(...r.rows.map(o => row([el('a', {href: 'order.html?id=' + o.order_id}, o.order_number), time(o.ordered_at),
    o.member_id ? o.member_login_id || '회원 ' + o.member_id : '비회원',
    o.first_product + (o.item_count > 1 ? ` 외 ${o.item_count - 1}건` : ''), Number(o.total_payment_amount).toLocaleString() + '원',
    o.payment_status_name || '', [o.item_status_names, o.refund_account_needed ? ' · 계좌 받을 환불' : ''].join('')])));
  if (!r.rows.length) $('#rows').append(el('tr', {}, el('td', {colSpan: 7, className: 'center'}, '주문이 없습니다')));
  pager($('#pages'), r, load);
  return r;
}

// 단계 탭(2026-12-27, 카페24 '주문·배송 단계별 메뉴'와 스마트스토어 '판매관리 단계 메뉴' 참고 ◆).
// 상품 상태 코드 순서 그대로 탭을 만들고, 취소·교환·반품은 칸막이 뒤로 모음. 건수는 다른 조건 없이 그 상태가 있는 주문 수
const CLAIM = ['CANCELED', 'EXCHANGED', 'RETURNED'], TODO = ['PENDING', 'PREPARING', 'BACKORDERED'];
let setStage = () => {};
function stageTabs() {
  const list = [['', '전체', 0], ...Object.entries(statuses).map(([v, name]) => [v, name, CLAIM.includes(v) ? 2 : 1, TODO.includes(v)])];
  setStage = tabs($('#stage'), list, $('#itemStatus').value,
    v => { $('#itemStatus').value = v; load(1).catch(e => say(e.message)); },
    v => api('GET', '/orders' + (v ? '?itemStatus=' + v : '')).then(r => r.total));
}
$('#itemStatus').addEventListener('change', () => load(1).catch(e => say(e.message)));
// 주문번호를 넣고 찾았는데 한 건뿐이면 바로 상세로(cafe24 주문 대시보드 검색 흐름 참고, 2026-12-23). 전화로 문의받을 때 한 번 덜 누름
$('#find').addEventListener('submit', e => { e.preventDefault(); act($('#find button'), async () => {
  const r = await load(1);
  if ($('#orderNumber').value.trim() && r.total === 1) location.href = 'order.html?id=' + r.rows[0].order_id;
}); });
// 처음 열 때: 위쪽 메뉴, 내려받기 단추를 붙이고 불러옴
(async () => {
  const me = await header('주문', 'ORDER');
  downloadButton(me, 'ORDER', '/orders');
  const s = new URLSearchParams(location.search).get('itemStatus');
  await load();
  if (s && statuses[s]) { $('#itemStatus').value = s; await load(); }
})().catch(e => say(e.message));
