// 반품·교환 상세(5-20): 신청 → 회수(받아 줌) → 도착 → 검수 → 마침, 신청일 때 거절. 상태 순서는 조건 189
// id: 주소의 반품·교환 번호, canEdit: 처리 권한, won: 원 단위 표시, STEPS: 진행 단계 순서
const id = new URLSearchParams(location.search).get('id');
let canEdit = false;
const won = n => n == null ? '' : Number(n).toLocaleString() + '원';
const STEPS = ['REQUESTED', 'PICKING_UP', 'ARRIVED', 'INSPECTED', 'COMPLETED'];

// 진행 단계 표시(지난 단계·지금 단계, 철회·거절이면 끝에 표시)
function steps(D) {
  const s = D.return_request_status_code, at = STEPS.indexOf(s);
  return el('ol', {className: 'steps'}, STEPS.map((x, i) => el('li', {className: i < at ? 'done' : i === at ? 'now' : ''}, D.codes.status[x])),
    ['REVOKED', 'REJECTED'].includes(s) && el('li', {className: 'now stop'}, D.codes.status[s]));
}

// 택배사 고르기 칸
function carrierSelect(D, sid) {
  return el('select', {id: sid}, D.carriers.map(c => el('option', {value: c.carrier_id}, c.carrier_name)));
}

// 지금 상태에 맞는 처리 칸을 만듦: 신청→받아 주기·거절, 회수 중→도착, 도착→검수, 검수→마치기. 권한이 없으면 null
function actions(D) {
  if (!canEdit) return null;
  const s = D.return_request_status_code, box = el('section', {className: 'box'}, el('h2', {}, '처리'));
  // go: POST /returns/{id}/{path}로 처리하고 받은 결과로 다시 그림
  const go = async (path, body, good) => { render(await api('POST', `/returns/${id}/${path}`, body)); say(good, true); };
  if (s === 'REQUESTED') {
    const unpaid = D.exchange_round_trip_delivery_fee_amount > 0 && !(D.fee || []).some(f => f.collection_status_code === 'PAID');
    const c = carrierSelect(D, 'acceptCarrier'), t = el('input', {id: 'acceptTracking', placeholder: '회수 송장번호', inputMode: 'numeric'});
    const b = el('button', {className: 'main', disabled: unpaid, onclick: () => act(b, () => go('accept', {carrierId: Number(c.value), trackingNumber: t.value}, '회수를 시작했습니다'))}, '받아 주기(회수 접수)');
    const why = el('input', {placeholder: '거절 사유(손님에게 안내한 내용)', size: 40});
    const rb = el('button', {onclick: () => act(rb, () => go('reject', {reason: why.value}, '거절했습니다'))}, '거절');
    box.append(el('p', {className: 'note'}, '택배사에 회수를 접수하고 받은 송장번호를 적습니다. 교환이면 바꿔 줄 단품을 이때 잡아 둡니다.'),
      unpaid ? el('p', {className: 'msg bad'}, '손님이 교환 왕복 배송비를 아직 내지 않아 받아 줄 수 없습니다. 기한이 지나면 자동으로 철회됩니다.') : '',
      el('div', {className: 'tools'}, el('label', {htmlFor: 'acceptCarrier'}, '택배사'), c, t, b), el('div', {className: 'tools'}, why, rb));
  } else if (s === 'PICKING_UP') {
    const at = el('input', {type: 'datetime-local', value: minute(), id: 'arrivedAt'});
    const b = el('button', {className: 'main', onclick: () => act(b, () => go('arrived', {arrivedAt: at.value || null}, '도착으로 바꿨습니다. 창고·묶인 개수가 늘었습니다'))}, '창고에 도착');
    box.append(el('p', {className: 'note'}, '물건이 창고에 도착한 일시입니다. 이때부터 3영업일 안에 돌려줘야 합니다(넘기면 지연배상금).'), el('div', {className: 'tools'}, el('label', {htmlFor: 'arrivedAt'}, '도착 일시'), at, b));
  } else if (s === 'ARRIVED') {
    const rows = D.items.map(i => {
      const r = el('select', {}, Object.entries(D.codes.inspection).map(([v, n]) => el('option', {value: v}, n)));
      const q = el('input', {type: 'number', min: 1, max: i.quantity - 1, className: 'w6', disabled: true, 'aria-label': '합격 수량'});
      const why = el('input', {placeholder: '불합격 사유', size: 30, disabled: true});
      r.onchange = () => { q.disabled = r.value !== 'PARTIAL'; why.disabled = r.value === 'PASS'; };
      return {i, r, q, why, tr: row([i.productName, i.optionName, i.quantity, r, q, why])};
    });
    const b = el('button', {className: 'main', onclick: () => act(b, () => go('inspect', {items: rows.map(x => ({orderItemId: x.i.orderItemId, resultCode: x.r.value,
      passQuantity: x.q.value === '' ? null : Number(x.q.value), rejectReason: x.why.value || null}))}, '검수를 남겼습니다'))}, '검수 저장');
    box.append(el('p', {className: 'note'}, '합격 수량은 다시 팔 수 있게 묶인 개수에서 풉니다(불량·파손 사유는 묶어 둠). 불합격은 사유를 적고, 마칠 때 손님에게 돌려보냅니다.'),
      el('table', {}, el('thead', {}, el('tr', {}, ['상품', '옵션', '수량', '결과', '합격 수량(일부)', '불합격 사유'].map(t => el('th', {}, t)))), el('tbody', {}, rows.map(x => x.tr))),
      el('div', {className: 'tools'}, b));
  } else if (s === 'INSPECTED') {
    const reject = D.items.some(i => i.passQuantity < i.quantity), exPass = D.return_request_type_code === 'EXCHANGE' && D.items.some(i => i.passQuantity > 0);
    const c = carrierSelect(D, 'doneCarrier');
    const ex = el('input', {placeholder: '교환품 송장번호', inputMode: 'numeric'}), back = el('input', {placeholder: '반송 송장번호', inputMode: 'numeric'});
    const b = el('button', {className: 'main', onclick: () => act(b, async () => {
      const r = await api('POST', `/returns/${id}/complete`, {carrierId: Number(c.value), exchangeTrackingNumber: ex.value || null, backTrackingNumber: back.value || null});
      render(r);
      const rf = r.result && r.result.refund;
      say(rf ? `마쳤습니다. 환불 ${won(rf.refundAmount)}(${rf.refundStatusCode === 'REQUESTED' ? '가상계좌: 손님이 계좌를 적으면 돌려줌' : ({DONE: '완료', FAILED: '실패 — 환불 처리 화면에서 다시 보내세요', PENDING: '처리중', PARTIAL_FAILED: '일부 실패 — 환불 처리 화면에서 확인하세요'}[rf.refundStatusCode] || rf.refundStatusCode)})` : '마쳤습니다', true);
    })}, D.return_request_type_code === 'EXCHANGE' ? '마치기(교환품 보내기)' : '마치기(환불)');
    box.append(el('p', {className: 'note'}, D.return_request_type_code === 'EXCHANGE' ? '합격한 수량만큼 잡아 둔 새 단품을 교환품 송장으로 보냅니다.' : '합격한 수량을 반품으로 바꾸고 돌려줄 금액을 계산해 환불합니다(카드는 바로 결제취소).'),
      el('div', {className: 'tools'}, el('label', {htmlFor: 'doneCarrier'}, '택배사'), c, exPass && ex, reject && back, b));
  } else return null;
  return box;
}

// 반품·교환 한 건(D)을 그림: 단계, 처리 칸, 신청·회수지, 상품·사진, 송장, 환불, 상태 이력
function render(D) {
  const p = D.pickup;
  const facts1 = facts([['주문', el('a', {href: 'order.html?id=' + D.order_id}, D.order_number)], ['종류', D.codes.type[D.return_request_type_code]], ['사유', D.codes.reason[D.return_reason_code]],
    ['사유 내용', D.return_reason_content], ['책임', D.codes.responsibility[D.responsibility_code]], ['신청', `${time(D.return_requested_at)} · ${D.request_actor_code === 'ADMIN' ? '관리자 접수' : '손님'}`],
    ['교환품 재고', D.exchange_waiting ? '모자람: 손님이 기다리면 그대로 두고 재입고 뒤 받아 주기, 반품을 원하면 손님이 철회하고 반품을 새로 신청' : null],
    ['반품 배송비', D.return_delivery_fee_amount ? won(D.return_delivery_fee_amount) + ' (환불에서 뺌)' : null],
    ['교환 왕복 배송비', D.exchange_round_trip_delivery_fee_amount ? won(D.exchange_round_trip_delivery_fee_amount) + ' · ' + ((D.fee || []).map(f => ({PENDING: '안 냄(기한 ' + time(f.collection_due_at) + ')', PAID: '냄', CANCELED: '취소', EXPIRED: '기한만료'})[f.collection_status_code]).join(', ') || '') : null],
    ['도착', time(D.return_arrived_at)], ['환불 기한', D.refundDueAt ? time(D.refundDueAt) : null], ['마침', time(D.return_completed_at)]]);
  const facts2 = facts([['받는 분', p.name], ['휴대전화', p.mobilePhone], ['전화', p.phone], ['주소', `(${p.postalCode}) ${p.baseAddress} ${p.detailAddress}`]]);
  const items = el('table', {}, el('thead', {}, el('tr', {}, ['상품', '옵션', '수량', '교환할 단품', '검수', '합격', '불합격 사유'].map(t => el('th', {}, t)))),
    el('tbody', {}, D.items.map(i => row([i.productName, i.optionName, i.quantity, i.exchangeProductVariantId ? i.exchangeOption : '', i.resultCode ? D.codes.inspection[i.resultCode] : '', i.passQuantity ?? '', i.rejectReason || '']))));
  const images = D.images.length ? el('div', {className: 'tools'}, D.images.map(x => /^https?:/.test(x.return_image_url) ? el('a', {href: x.return_image_url, target: '_blank', rel: 'noopener noreferrer'}, '사진 ' + x.return_image_sequence) : '')) : null;
  const dls = D.deliveries.length ? el('table', {}, el('thead', {}, el('tr', {}, ['송장', '구분', '상태', '접수', '완료'].map(t => el('th', {}, t)))),
    el('tbody', {}, D.deliveries.map(d => row([el('a', {href: 'delivery.html?id=' + d.delivery_id}, `${d.carrier_name} ${d.tracking_number}`), D.codes.deliveryReason[d.delivery_reason_code],
      D.codes.deliveryStatus[d.delivery_status_code] || d.delivery_status_code, time(d.tracking_printed_at), time(d.delivery_completed_at)])))) : null;
  const refunds = D.refunds.length ? el('table', {}, el('thead', {}, el('tr', {}, ['상품 몫', '배송비 환불', '반품 배송비', '처음 배송비', '지연배상금', '돌려줄 돈', '기한', '상태'].map(t => el('th', {}, t)))),
    el('tbody', {}, D.refunds.map(r => row([won(r.refund_item_total_amount), won(r.delivery_fee_refund_amount), '−' + won(r.return_delivery_fee_deduction_amount),
      '−' + won(r.initial_delivery_fee_deduction_amount), won(r.delay_compensation_amount), won(r.refund_amount), time(r.refund_due_at), D.codes.refundStatus[r.refund_status_code] || r.refund_status_code])))) : null;
  const hist = el('table', {}, el('thead', {}, el('tr', {}, ['일시', '바뀜', '누가', '사유'].map(t => el('th', {}, t)))),
    el('tbody', {}, D.history.map(h => row([time(h.status_changed_at), `${h.previous_status_code ? D.codes.status[h.previous_status_code] : '(처음)'} → ${D.codes.status[h.changed_status_code]}`,
      h.change_actor_code === 'ADMIN' ? (h.admin_login_identifier || '관리자') : ({CUSTOMER: '손님', SYSTEM: '시스템'})[h.change_actor_code] || h.change_actor_code,
      [h.change_reason_code ? D.codes.changeReason[h.change_reason_code] : '', h.change_reason_content || ''].filter(Boolean).join(' · ')]))));
  $('#view').replaceChildren(...[steps(D), actions(D),
    el('div', {className: 'two'}, el('div', {}, el('section', {className: 'box'}, el('h2', {}, '신청'), facts1)), el('div', {}, el('section', {className: 'box'}, el('h2', {}, '회수지'), facts2))),
    el('section', {className: 'box'}, el('h2', {}, '상품'), items, images && [el('h2', {}, '사진'), images]),
    dls && el('section', {className: 'box'}, el('h2', {}, '송장'), dls), refunds && el('section', {className: 'box'}, el('h2', {}, '환불'), refunds),
    el('section', {className: 'box'}, el('h2', {}, '상태 이력'), hist)].filter(Boolean));
}

// 처음 열 때: 위쪽 메뉴를 그리고 권한을 확인한 뒤 GET /returns/{id}로 불러와 그림
(async () => {
  const me = await header('반품·교환 상세', 'RETURN');
  canEdit = me.full || me.permissions.includes('RETURN:EDIT');
  render(await api('GET', '/returns/' + id));
})().catch(e => say(e.message));
