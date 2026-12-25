// 결제 결과(5-15): successUrl이면 승인 요청, failUrl이면 이유. 가상계좌면 입금할 계좌
// 화면을 열면 실행: 주소의 결과(무료·실패·성공)에 따라 안내를 보여 주고, 성공이면 POST /payments/confirm으로 승인을 요청
(async () => {
  const {me} = await header();
  const q = new URLSearchParams(location.search), order = q.get('order');
  let no = null;
  try { no = sessionStorage.getItem('orderNo:' + order); } catch (e) { /* 없으면 주문번호 줄을 빼고 보여 줌 */ }
  const detail = me ? `my-order.html?id=${order}` : 'guest-order.html' + (no ? '?num=' + encodeURIComponent(no) : '');
  // 비회원은 주문번호와 주문 비밀번호로만 조회하므로 주문번호를 꼭 보여 줌
  const numberBox = () => no ? [el('table', {}, el('tr', {}, el('th', {}, '주문번호'), el('td', {}, el('b', {}, no)))),
    !me && el('p', {className: 'note'}, '비회원 주문은 이 주문번호와 주문할 때 정한 비밀번호로 조회합니다. 꼭 적어 두세요.')] : [];
  $('#links').replaceChildren(el('a', {href: detail}, el('button', {className: 'main'}, '주문 보기')), el('a', {href: 'index.html'}, el('button', {}, '계속 쇼핑')));
  if (q.get('free')) { $('#result').replaceChildren(el('p', {}, '결제할 금액이 없어 주문을 마쳤습니다.'), ...numberBox()); return; }
  if (q.get('fail')) {
    // 휴대폰 결제창은 실패 주소로 돌아옴. 주문서에서 한 것과 같이 바로 취소(알릴 것 67). 배송지 추가결제(kind=address)는 주문을 취소하지 않음
    const canceled = !['address', 'exchange', 'resend'].includes(q.get('kind')) && await abandonOrder(order);
    $('#result').replaceChildren(el('p', {className: 'msg bad'}, q.get('message') || '결제를 마치지 못했습니다'),
      el('p', {className: 'note'}, `(${q.get('code') || ''}) ` + (canceled ? '주문은 취소했습니다. 다시 주문해 주세요.' : q.get('kind') === 'exchange' ? '교환 배송비는 내지 않았습니다. 주문 화면에서 다시 낼 수 있습니다.' : q.get('kind') === 'resend' ? '왕복 배송비는 내지 않았습니다. 주문 화면에서 다시 낼 수 있습니다.' : '배송지는 바뀌지 않았습니다.')));
    $('#links').replaceChildren(el('a', {href: canceled ? 'cart.html' : detail}, el('button', {className: 'main'}, canceled ? '장바구니로' : '주문 보기')), el('a', {href: 'index.html'}, el('button', {}, '계속 쇼핑')));
    return;
  }
  if (!q.get('paymentKey')) { say('결제 정보가 없습니다'); return; }
  try {
    const p = await api('POST', '/payments/confirm', {paymentKey: q.get('paymentKey'), orderId: q.get('orderId'), amount: Number(q.get('amount'))});
    const rows = [['결제수단', PAY_NAMES[p.paymentMethodCode] || p.paymentMethodCode], ['상태', p.paymentStatusName || p.paymentStatusCode], ['금액', won(p.approvedAmount ?? p.requestedAmount)]];
    if (p.virtualAccount) rows.push(['입금할 계좌', `${p.virtualAccount.bankName || p.virtualAccount.bankCode} ${p.virtualAccount.accountNumber}`], ['입금 기한', time(p.virtualAccount.depositExpiresAt)]);
    if (p.salesSlipUrl && /^https:/.test(p.salesSlipUrl)) rows.push(['영수증', el('a', {href: p.salesSlipUrl, target: '_blank', rel: 'noopener noreferrer'}, '보기')]);
    $('#result').replaceChildren(el('p', {}, p.virtualAccount ? '가상계좌를 받았습니다. 기한 안에 입금하면 주문이 확정됩니다.' : q.get('kind') === 'address' ? '추가배송비를 결제했고 배송지를 바꿨습니다.' : q.get('kind') === 'exchange' ? '교환 왕복 배송비를 냈습니다. 곧 회수를 시작합니다.' : q.get('kind') === 'resend' ? '왕복 배송비를 냈습니다. 곧 다시 보내 드립니다.' : '주문과 결제를 마쳤습니다.'),
      el('table', {}, rows.map(([a, b]) => el('tr', {}, el('th', {}, a), el('td', {}, b)))), ...(q.get('kind') ? [] : numberBox()));
    history.replaceState(null, '', location.pathname + '?order=' + order + '&done=1');   // 새로고침해도 승인을 다시 보내지 않게 ◆
  } catch (e) { say(e.message); }
})().catch(e => say(e.message));
