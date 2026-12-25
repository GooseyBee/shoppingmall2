// 관리자 송장 상세 화면: 송장 정보·상품·받는 곳, 택배사에 넘김·송장 취소·배송완료·분실, 배송 문제 기록, 되돌아옴·다시 보내기
const id = Number(new URLSearchParams(location.search).get('id'));
// id: 주소의 송장 번호, won: 원 단위 표시, D: 불러온 송장, C: 배송 문제 코드 목록, editing: 고치는 중인 문제
const won = n => n == null ? '' : Number(n).toLocaleString() + '원';
let canEdit, D, C, editing = null;

// 송장 한 건과 배송 문제를 불러와(GET /deliveries/{id}, .../issues) 정보·처리 단추·문제 표·되돌아옴·다시 보내기 칸을 다시 채움
async function load() {
  const d = D = await api('GET', '/deliveries/' + id);
  const I = await api('GET', `/deliveries/${id}/issues`), lostRows = I.rows.filter(x => x.issue_type_code === 'LOST');
  const lastHandling = lostRows.filter(x => x.handling_method_code).sort((a, b) => a.delivery_issue_id - b.delivery_issue_id).at(-1)?.handling_method_code;   // 가장 나중에 정한 처리
  const boxBack = d.statusCode === 'DELIVERED' && lostRows.length > 0;   // 배송완료로 둔 분실(D309)
  const link = x => el('a', {href: 'delivery.html?id=' + x.deliveryId}, x.trackingNumber);
  $('#info').replaceChildren(facts([['송장번호', d.trackingNumber], ['택배사', d.carrierName], ['상태', d.statusName + (boxBack ? ' · 분실로 적은 문제가 있음(아래 배송 문제)' : '')], ['구분', d.reasonName], ['주문번호', d.orderNumber],
    ['원래 송장(다시 보냄)', d.origin ? link(d.origin) : null], ['다시 보낸 송장', d.resends.length ? el('span', {}, d.resends.map(link).flatMap((a, i) => i ? [', ', a] : [a])) : null],
    ['출력', time(d.printedAt)], ['택배사에 넘김', time(d.handedOverAt)], ['도착', time(d.completedAt)], ['수령장소', d.receivePlace], ['송장 취소', time(d.canceledAt)], ['취소 사유', d.cancelReason], ['처리한 관리자', d.workerLoginId],
    ['택배 조회', d.lookupUrl && /^https?:/.test(d.lookupUrl) ? el('a', {href: d.lookupUrl, target: '_blank', rel: 'noopener noreferrer'}, '새 창에서 보기') : null]]));
  $('#items').replaceChildren(...d.items.map(i => row([i.productName, `${i.colorName} / ${i.sizeName}`, i.variantCode, i.quantity])));
  $('#to').replaceChildren(d.recipientName ? facts(address(d)) : el('p', {className: 'note'}, '개인정보를 따로 보관했거나 지운 주문이라 받는 곳이 비어 있습니다.'));
  // button: 누르면 work를 하고, 성공하면 다시 불러오고 안내하는 단추 만들기
  const button = (text, good, work) => { const b = el('button', {onclick: () => act(b, async () => { if (await work()) { await load(); say(good, true); } })}, text); return b; };
  const send = canEdit && ['FIRST', 'RESEND'].includes(d.reasonCode);
  $('#todo').replaceChildren(...(send && d.statusCode === 'PRINTED' ? [
    button('택배사에 넘김', '택배사에 넘겼습니다', () => handOver([id])),
    button('송장 취소', '송장을 취소했습니다. 출고 대상에서 다시 뽑을 수 있습니다', async () => {
      const reason = await ask('송장 취소', `송장 ${d.trackingNumber}번을 취소하고 재고를 되돌립니다. 취소한 번호는 다시 쓸 수 없습니다.`, '취소 사유', true);
      if (reason === null) return false;
      await api('POST', `/deliveries/${id}/cancel`, {reasonContent: reason});
      return true;
    })] : send && d.statusCode === 'IN_TRANSIT' ? [button('배송완료', '배송완료로 바꿨습니다', () => complete([id])),
      lostRows.length > 0 && button('분실 확정', '분실로 바꿨습니다. 아래에서 다시 보낼 수 있습니다', async () => {
        if (await ask('분실 확정', '택배사가 못 찾는다고 확인했을 때 누릅니다. 창고 개수는 그대로입니다. 나중에 창고로 돌아오면 되돌아옴으로 바꿉니다.', null) === null) return false;
        await api('POST', `/deliveries/${id}/lost`);
        return true;
      })].filter(Boolean) : send && d.statusCode === 'LOST' ? [button('고객이 뒤늦게 받음(그냥 드림)', '배송완료로 바꿨습니다', async () => {
        const why = await ask('그냥 드림', '잃어버린 상자가 고객에게 갔고 회수하지 않을 때만 누릅니다(회수가 어렵거나 회수비가 더 들 때). 보통은 가게 부담으로 회수합니다. 지금을 도착 일시로 적고, 되돌릴 수 없습니다.', '드리는 이유', true);
        if (why === null) return false;
        await api('POST', `/deliveries/${id}/give-away`, {handlingContent: why});
        return true;
      })] : []));

  // 문제
  C = I.codes;
  $('#issues').replaceChildren(...I.rows.map(x => row([time(x.issue_found_at), x.issue_type_name, x.responsibility_name || '확인 전', [x.handling_method_name, x.handling_content, x.box_arrived_at && '상자 돌아옴 ' + time(x.box_arrived_at)].filter(Boolean).join(' · '),
    x.compensation_claimed_at ? `청구 ${won(x.compensation_claim_amount)}${x.compensation_completed_at ? ' → 받음 ' + won(x.compensation_received_amount) : ''}` : '',
    x.issue_resolved_at ? time(x.issue_resolved_at) : el('td', {className: 'late'}, '처리 중'),
    el('td', {}, canEdit && !x.issue_resolved_at && el('button', {className: 'small', onclick: () => openForm(x)}, '고치기'))])));
  if (!I.rows.length) $('#issues').append(el('tr', {}, el('td', {colSpan: 7, className: 'center'}, '문제가 없습니다')));
  $('#newIssue').hidden = !send || d.statusCode === 'CANCELED';

  // 되돌아옴·다시 보냄
  const canBox = boxBack && !lostRows.some(x => x.box_arrived_at);
  $('#returnArea').hidden = !(send && (['IN_TRANSIT', 'LOST'].includes(d.statusCode) || canBox));
  if (canBox) {
    $('#returnTitle').textContent = '분실한 상자가 창고로 돌아옴';
    $('#returnNote').textContent = '배송완료로 두고 분실로 적은 상자가 창고에 돌아왔을 때 누릅니다. 배송상태는 그대로 두고 모든 수량을 창고에 한 번 더하며, 상한 수량은 불량으로 묶습니다.';
  }
  $('#returned').textContent = canBox ? '창고에 더하기' : '되돌아옴으로 바꾸기';
  $('#returnItems').replaceChildren(...d.items.map(i => row([`${i.productName} ${i.colorName}/${i.sizeName}`, i.quantity,
    el('td', {}, el('input', {type: 'number', min: 0, max: i.quantity, value: 0, className: 'w6', 'data-item': i.orderItemId, 'aria-label': '상한 수량'}))])));
  const resent = d.resends.some(r => r.statusCode !== 'CANCELED');
  $('#resendArea').hidden = !(send && !resent && (d.statusCode === 'RETURNED' || d.statusCode === 'LOST' || boxBack && lastHandling === 'RESEND'));
  // 조건 182: 주소오류·부재·수취거부로 되돌아왔으면 손님이 왕복 배송비를 낸 뒤에만 다시 보냄
  $('#resendFee').replaceChildren();
  if (!$('#resendArea').hidden) {
    const f = await api('GET', `/deliveries/${id}/resend-fee`);
    if (f.required) {
      const charge = d.statusCode === 'RETURNED' && !f.paid && f.pendingAmount == null && el('button', {onclick: e => act(e.target, async () => {
        await api('POST', `/deliveries/${id}/resend-fee`); await load(); say('손님 주문 화면에 왕복 배송비 내기가 보입니다', true);
      })}, `왕복 배송비 ${won(f.amount)} 청구`);
      // 기한까지 안 냈으면 환불로 끝낼 수 있음(조건 182): 상품 취소 + 왕복 배송비를 뺀 환불
      const finish = f.expired && el('button', {onclick: e => act(e.target, async () => {
        if (await ask('환불로 끝내기', `이 송장의 상품을 취소하고, 돌려줄 돈에서 왕복 배송비 ${won(f.amount)}을 빼고 환불합니다. 되돌릴 수 없습니다.`, '') === null) return;
        const r = await api('POST', `/deliveries/${id}/finish-refund`); await load(); say(`환불 ${won(r.refundAmount)}을 시작했습니다`, true);
      })}, '환불로 끝내기');
      if (f.expired) $('#resendFee').append(el('p', {className: 'msg bad'}, `청구한 왕복 배송비를 기한까지 내지 않았습니다. 손님과 확인한 뒤 다시 청구하거나 환불로 끝냅니다.`), finish);
      $('#resendFee').append(el('p', {className: f.paid ? 'msg good' : 'msg bad'},
        f.paid ? '손님이 왕복 배송비를 냈습니다. 다시 보낼 수 있습니다.'
          : f.pendingAmount != null ? `손님 사유로 되돌아온 물건입니다. 왕복 배송비 ${won(f.pendingAmount)}을 ${time(f.pendingDueAt)}까지 내도록 청구했고 아직 내지 않았습니다. 낸 뒤에 다시 보낼 수 있습니다.`
          : `손님 사유(주소오류·부재·수취거부)로 되돌아온 물건입니다. 왕복 배송비(기준 배송비 × 2 = ${won(f.amount)})를 손님이 낸 뒤에 다시 보낼 수 있습니다.`), charge || '');
    }
  }
  // 고쳐 보낼 칸은 이 송장의 받는 곳으로 채워 둠(고칠 것만 고침)
  [['#rsName', d.recipientName], ['#rsMobile', d.recipientMobilePhone], ['#rsPhone', d.recipientPhone], ['#rsPostal', d.postalCode],
    ['#rsBase', d.baseAddress], ['#rsDetail', d.detailAddress], ['#rsMessage', d.deliveryMessage]].forEach(([s, x]) => { if (!$(s).value) $(s).value = x || ''; });
}

// 배송 문제 칸을 엶: x가 있으면 그 문제를 고치기로, 없으면 새로 남기기로 칸을 채움
function openForm(x) {
  editing = x;
  $('#issueTitle').textContent = x ? '문제 고치기' : '문제 남기기';
  $('#issueType').replaceChildren(...options(C.issueTypes));
  $('#responsibility').replaceChildren(...options(C.responsibilities, '확인 전'));
  $('#handling').replaceChildren(...options(C.handlings, '정하기 전'));
  const v = (k, f = '') => x && x[k] != null ? x[k] : f, dt = s => s ? String(s).slice(0, 16) : '';
  $('#issueType').value = v('issue_type_code', 'DELAY');
  $('#issueType').disabled = $('#foundAt').disabled = !!x;
  $('#foundAt').value = x ? dt(x.issue_found_at) : minute();
  $('#responsibility').value = v('responsibility_code');
  $('#handling').value = v('handling_method_code');
  $('#handlingContent').value = v('handling_content');
  $('#carrierCheck').value = v('carrier_check_content');
  $('#claimedAt').value = dt(v('compensation_claimed_at'));
  $('#claimAmount').value = v('compensation_claim_amount');
  $('#completedAt').value = dt(v('compensation_completed_at'));
  $('#receivedAmount').value = v('compensation_received_amount');
  $('#resolved').checked = false;
  document.querySelectorAll('[data-edit]').forEach(e => e.hidden = !x);
  $('#issueForm').hidden = false;
}

// 문제 남기기 칸 열기 / 닫기
$('#newIssue').addEventListener('click', () => openForm(null));
$('#closeIssue').addEventListener('click', () => { $('#issueForm').hidden = true; });
// 문제 저장: 고치는 중이면 PUT /delivery-issues/{번호}, 아니면 POST /deliveries/{id}/issues
$('#saveIssue').addEventListener('click', e => act(e.target, async () => {
  const n = s => s === '' ? null : Number(s), t = s => s || null;
  const body = {issueTypeCode: $('#issueType').value, issueFoundAt: t($('#foundAt').value), responsibilityCode: t($('#responsibility').value),
    handlingMethodCode: t($('#handling').value), handlingContent: $('#handlingContent').value, carrierCheckContent: $('#carrierCheck').value,
    compensationClaimedAt: t($('#claimedAt').value), compensationClaimAmount: n($('#claimAmount').value),
    compensationCompletedAt: t($('#completedAt').value), compensationReceivedAmount: n($('#receivedAmount').value), resolved: $('#resolved').checked};
  if (editing) await api('PUT', '/delivery-issues/' + editing.delivery_issue_id, body);
  else await api('POST', `/deliveries/${id}/issues`, body);
  $('#issueForm').hidden = true;
  await load();
  say('저장했습니다', true);
}));
// 되돌아옴(또는 분실 상자 돌아옴): 상한 수량을 모아 재고에 더하기를 서버에 보냄
$('#returned').addEventListener('click', e => act(e.target, async () => {
  const damaged = [...document.querySelectorAll('#returnItems input')].map(i => ({orderItemId: Number(i.dataset.item), quantity: Number(i.value || 0)})).filter(x => x.quantity > 0);
  const box = D.statusCode === 'DELIVERED';
  if (await ask(box ? '상자 돌아옴' : '되돌아옴', `송장 ${D.trackingNumber}번 물건이 창고에 도착했나요? 재고에 더합니다${damaged.length ? '(상한 것은 불량으로 묶음)' : ''}.`, null) === null) return;
  await api('POST', `/deliveries/${id}/${box ? 'box-arrived' : 'returned'}`, {damaged});
  await load();
  say(box ? '창고에 더했습니다' : '되돌아옴으로 바꾸고 재고에 더했습니다', true);
}));
// 다시 보내기: 택배사·새 송장번호(필요하면 고친 받는 곳)로 POST .../resend 뒤 새 송장 화면으로 감
$('#resend').addEventListener('click', e => act(e.target, async () => {
  // ★2: '받는 곳 고쳐서 보내기'를 펼쳤을 때만 새 주소를 보냄(접으면 주문배송지)
  const v = x => $(x).value.trim() || null;
  const recipient = $('#resendTo').open ? {name: v('#rsName'), mobilePhone: v('#rsMobile'), phone: v('#rsPhone'), postalCode: v('#rsPostal'),
    baseAddress: v('#rsBase'), detailAddress: v('#rsDetail'), deliveryMessage: v('#rsMessage')} : null;
  const r = await api('POST', `/deliveries/${id}/resend`, {carrierId: Number($('#resendCarrier').value), trackingNumber: $('#resendTracking').value, recipient});
  location.href = 'delivery.html?id=' + r.deliveryId;
}));

// 처음 열 때: 위쪽 메뉴를 그리고 권한을 확인, 쓰는 택배사 목록을 채운 뒤 송장을 불러옴
(async () => {
  const me = await header('송장 상세', 'DELIVERY');
  canEdit = me.full || me.permissions.includes('DELIVERY:EDIT');
  if (canEdit) $('#resendCarrier').replaceChildren(...(await api('GET', '/carriers')).filter(c => c.used).map(c => el('option', {value: c.carrierId}, c.name)));
  await load();
})().catch(e => say(e.message));
