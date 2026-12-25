// 관리자 환불 처리(5-12): 완료 안 된 환불 보기, 실패한 결제취소 다시 시도
// canEdit: 결제 수정 권한, page: 지금 쪽, won: 원 단위 표시, cancelStates·vaStates: 결제취소·계좌 환불 상태 이름
let canEdit = false, page = 1;
const won = n => n == null ? '' : Number(n).toLocaleString() + '원';
const cancelStates = {REQUESTED: '요청', DONE: '완료', FAILED: '실패'};
const vaStates = {PENDING: '계좌 환불 처리중', COMPLETED: '계좌 환불 완료', FAILED: '계좌 환불 실패', PARTIAL_FAILED: '계좌 환불 일부 실패'};

// 결제취소 한 줄(수단·금액·상태·보낸 횟수·실패 사유). 실패한 것은 확인 내용을 받아 다시 보내는 단추(POST .../retry)
function cancelLine(r, c) {
  const text = `${c.payment_method_name || c.payment_method_code} ${won(c.cancel_amount)} · ${cancelStates[c.cancel_status_code] || c.cancel_status_code}`
    + (c.virtual_account_refund_status_code ? ` · ${vaStates[c.virtual_account_refund_status_code]}` : '')
    + ` · ${c.cancel_attempt_count}번 보냄` + (c.cancel_failure_code ? ` · 마지막 실패 ${c.cancel_failure_code}${c.cancel_failure_content ? ' ' + c.cancel_failure_content : ''}` : '');
  const can = canEdit && r.refund_status_code === 'FAILED' && c.cancel_status_code === 'FAILED' && !r.va_refund_failed;
  return el('div', {}, text, can && el('button', {className: 'small', onclick: async () => {
    const check = await ask('다시 보내기', `결제취소 ${c.payment_cancel_id} (${won(c.cancel_amount)})를 새 요청으로 다시 보냅니다. 같은 실패가 되풀이되지 않게 원인을 확인한 내용을 적습니다`, '확인한 내용', true);
    if (check === null) return;
    try {
      const x = await api('POST', `/refunds/${r.refund_id}/cancels/${c.payment_cancel_id}/retry`, {checkContent: check});
      say(x.refundStatusCode === 'DONE' ? '다시 보냈고 환불이 끝났습니다' : x.refundStatusCode === 'FAILED' ? '다시 보냈지만 또 실패했습니다' : '다시 보냈습니다(처리중)', x.refundStatusCode !== 'FAILED');
      await load(page);
    } catch (e) { say(e.message); }
  }}, '다시 보내기'));
}

// 보기 조건으로 환불을 쪽 단위로 불러와(GET /refunds) 표를 그림
async function load(p = 1) {
  page = p;
  const q = new URLSearchParams({page: p});
  if ($('#view').value) q.set('view', $('#view').value);
  const r = await api('GET', '/refunds?' + q);
  $('#rows').replaceChildren(...r.rows.map(x => row([x.refund_id, el('a', {href: 'order.html?id=' + x.order_id}, x.order_number),
    x.refund_reason_name || x.refund_reason_code, won(x.refund_amount),
    [x.refund_status_name || x.refund_status_code, x.account_needed ? ' · 손님 계좌 필요(연락)' : '', x.va_refund_failed ? ' · 관리자 확인 필요' : ''].join(''),
    (x.overdue ? '지남 ' : '') + time(x.refund_due_at),
    el('td', {}, x.cancels.length ? x.cancels.map(c => cancelLine(x, c)) : '보낸 결제취소 없음')])));
  if (!r.rows.length) $('#rows').append(el('tr', {}, el('td', {colSpan: 7, className: 'center'}, '환불이 없습니다')));
  pager($('#pages'), r, load);
}

// 찾기: 첫 쪽부터 다시 불러옴
$('#find').addEventListener('submit', e => { e.preventDefault(); act($('#find button'), () => load(1)); });
// 처음 열 때: 위쪽 메뉴, 내려받기 단추, 권한 확인 뒤 불러옴
(async () => {
  const me = await header('결제', 'PAYMENT');
  downloadButton(me, 'PAYMENT', '/refunds');
  canEdit = me.full || me.permissions.includes('PAYMENT:EDIT');
  await load();
})().catch(e => say(e.message));
