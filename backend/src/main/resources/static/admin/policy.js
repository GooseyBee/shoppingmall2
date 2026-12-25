// 기준(정책) 관리(5-19): 배송비·추가배송비 지역 / 결제 기한 / 주문 기준. 새 줄로만 더함
// kind: 이 화면이 다루는 기준(배송·결제·주문·반품·적립금, body의 data-policy), menu: 그 기준의 권한 메뉴, won: 원 단위 표시
const kind = document.body.dataset.policy;
const menu = {delivery: 'DELIVERY', payment: 'PAYMENT', order: 'ORDER', return: 'RETURN', point: 'MEMBER'}[kind];
const won = n => n == null ? '' : Number(n).toLocaleString() + '원';
let canEdit = false;

// input: id 붙은 입력칸, field: 이름표+칸, tomorrow: 내일 0시(시작 일시 기본값), state: 시작 전인지 표시, delBtn: 시작 전 기준 지우기 단추
const input = (id, props = {}) => el('input', {id, ...props});
const field = (label, node) => [el('label', {htmlFor: node.id}, label), node];
const tomorrow = () => { const d = new Date(Date.now() + 86400000); const two = n => String(n).padStart(2, '0'); return `${d.getFullYear()}-${two(d.getMonth() + 1)}-${two(d.getDate())}T00:00`; };
const state = r => r.future ? el('td', {}, '시작 전') : '적용 중·지남';
const delBtn = (path) => canEdit && el('button', {className: 'small', onclick: e => act(e.target, async () => { render(await api('DELETE', path)); say('지웠습니다', true); })}, '지우기');
// form: 더하기 칸(권한 있을 때만). 단추를 누르면 send로 저장하고 받은 결과로 다시 그림
const form = (rows, button, send) => {
  if (!canEdit) return '';
  const b = el('button', {className: 'main'}, button);
  b.onclick = () => act(b, async () => { render(await send()); say('더했습니다', true); });
  return el('div', {className: 'box'}, rows.map(r => el('div', {className: 'row'}, r)), el('div', {className: 'row'}, b));
};
// table: 머리글·줄로 표 만들기(줄이 없으면 안내 글), num: 칸 값을 숫자로(비면 null)
const table = (heads, rows, empty) => el('div', {className: 'scroll'}, el('table', {}, el('thead', {}, el('tr', {}, heads.map(h => el('th', {}, h)))),
  el('tbody', {}, rows.length ? rows : el('tr', {}, el('td', {colSpan: heads.length, className: 'center'}, empty)))));
const num = id => $('#' + id).value === '' ? null : Number($('#' + id).value);

// 기준 목록 표와 새 기준 더하기 칸을 그림. kind에 따라 배송비·추가배송비 지역 / 결제 기한 / 반품·교환 / 적립금 / 주문 기준
function render(D) {
  const box = $('#area');
  if (kind === 'delivery') {
    box.replaceChildren(el('h2', {}, '배송비 정책'),
      table(['시작', '무료 배송 기준', '기본 배송비', '상태', ''], D.feePolicies.map(p => row([time(p.policy_start_at), won(p.free_delivery_standard_amount) + ' 이상', won(p.base_delivery_fee_amount), state(p),
        el('td', {}, !!p.future && delBtn('/policies/delivery-fee/' + p.delivery_fee_policy_id))])), '정책이 없습니다'),
      form([[...field('시작', input('feeStart', {type: 'datetime-local', value: tomorrow()})), ...field('무료 기준(원)', input('freeStd', {type: 'number', min: 0, className: 'w8'})),
        ...field('기본 배송비(원)', input('baseFee', {type: 'number', min: 0, className: 'w8'}))]], '새 배송비 정책 더하기',
        () => api('POST', '/policies/delivery-fee', {policyStartAt: $('#feeStart').value, freeDeliveryStandardAmount: num('freeStd'), baseDeliveryFeeAmount: num('baseFee')})),
      el('h2', {}, '추가배송비 지역(산간·도서)'), el('p', {className: 'note'}, '무료 배송이어도 받습니다. 같은 때에 우편번호 범위가 겹칠 수 없습니다. 금액을 바꾸려면 그 지역을 끝내고 새로 더합니다.'),
      table(['지역', '우편번호', '추가 배송비', '시작', '끝', ''], D.areas.map(a => row([a.area_name, `${a.start_postal_code} ~ ${a.end_postal_code}`, won(a.extra_delivery_fee_amount),
        time(a.area_start_at), a.area_end_at ? time(a.area_end_at) : '계속', el('td', {}, canEdit && !!a.live && el('button', {className: 'small', onclick: e => act(e.target, async () => {
          if (await ask('지역 끝내기', `${a.area_name}(${a.start_postal_code}~${a.end_postal_code})의 추가 배송비를 지금 끝냅니다. 이미 받은 주문은 그대로입니다.`, null) === null) return;
          render(await api('POST', `/policies/areas/${a.extra_delivery_fee_area_id}/end`, {})); say('끝냈습니다', true);
        })}, '끝내기'))])), '지역이 없습니다'),
      form([[...field('지역 이름', input('areaName', {maxLength: 100, className: 'w8', placeholder: '예: 제주'})), ...field('우편번호', input('fromPostal', {className: 'w6', inputMode: 'numeric', maxLength: 5})), '~',
        input('toPostal', {className: 'w6', inputMode: 'numeric', maxLength: 5, 'aria-label': '끝 우편번호'}), ...field('추가 배송비(원)', input('areaFee', {type: 'number', min: 1, className: 'w8'}))],
        [...field('시작', input('areaStart', {type: 'datetime-local', value: minute()})), ...field('끝(없으면 비움)', input('areaEnd', {type: 'datetime-local'}))]], '지역 더하기',
        () => api('POST', '/policies/areas', {areaName: $('#areaName').value, startPostalCode: $('#fromPostal').value.trim(), endPostalCode: $('#toPostal').value.trim(),
          extraDeliveryFeeAmount: num('areaFee'), areaStartAt: $('#areaStart').value || null, areaEndAt: $('#areaEnd').value || null})));
  } else if (kind === 'payment') {
    box.replaceChildren(el('h2', {}, '결제수단별 기한'), el('p', {className: 'note'}, '결제 기한은 주문한 일시, 입금 기한은 가상계좌를 발급한 일시의 기준으로 찾습니다.'),
      table(['결제수단', '시작', '결제 기한', '입금 기한', '상태', ''], D.policies.map(p => row([D.methods[p.payment_method_code] || p.payment_method_code, time(p.policy_start_at),
        p.payment_limit_minute_count + '분', p.deposit_limit_minute_count == null ? '' : p.deposit_limit_minute_count + '분', state(p),
        el('td', {}, !!p.future && delBtn('/policies/payment/' + p.payment_policy_id))])), '정책이 없습니다'),
      form([[...field('결제수단', el('select', {id: 'method', onchange: () => { $('#deposit').disabled = $('#method').value !== 'VIRTUAL_ACCOUNT'; }}, options(D.methods))),
        ...field('시작', input('payStart', {type: 'datetime-local', value: tomorrow()}))],
        [...field('결제 기한(분)', input('limit', {type: 'number', min: 1, className: 'w6', value: 30})), ...field('입금 기한(분, 가상계좌만)', input('deposit', {type: 'number', min: 1, className: 'w6', value: 1440, disabled: true}))]],
        '새 결제 기한 더하기', () => api('POST', '/policies/payment', {paymentMethodCode: $('#method').value, policyStartAt: $('#payStart').value,
          paymentLimitMinuteCount: num('limit'), depositLimitMinuteCount: $('#method').value === 'VIRTUAL_ACCOUNT' ? num('deposit') : null})));
    if (canEdit) $('#deposit').disabled = $('#method').value !== 'VIRTUAL_ACCOUNT';
  } else if (kind === 'return') {
    box.replaceChildren(el('h2', {}, '반품·교환 기준'), el('p', {className: 'note'}, '신청한 때의 기준을 씁니다. 반품 배송비는 손님 탓(단순 변심·사이즈·색상 바꿈·기타) 반품의 환불에서 빼고, 교환 왕복 배송비는 손님이 따로 냅니다. 우리 탓(불량·오배송·파손·광고와 다름)이면 0원입니다.'),
      table(['시작', '변심 반품 기한', '반품 배송비', '교환 왕복 배송비', '상태', ''], D.policies.map(p => row([time(p.policy_start_at), `배송완료 뒤 ${p.change_of_mind_return_day_count}일`,
        won(p.return_delivery_fee_amount), won(p.exchange_round_trip_delivery_fee_amount), state(p), el('td', {}, !!p.future && delBtn('/policies/return/' + p.return_policy_id))])), '정책이 없습니다'),
      form([[...field('시작', input('retStart', {type: 'datetime-local', value: tomorrow()})), ...field('변심 기한(일, 7 이상)', input('retDays', {type: 'number', min: 7, className: 'w6'})),
        ...field('반품 배송비(원)', input('retFee', {type: 'number', min: 0, className: 'w8'})), ...field('교환 왕복(원)', input('exFee', {type: 'number', min: 0, className: 'w8'}))]],
        '새 반품·교환 기준 더하기', () => api('POST', '/policies/return', {policyStartAt: $('#retStart').value, changeOfMindReturnDayCount: num('retDays'),
          returnDeliveryFeeAmount: num('retFee'), exchangeRoundTripDeliveryFeeAmount: num('exFee')})));
  } else if (kind === 'point') {
    box.replaceChildren(el('h2', {}, '적립금 기준'), el('p', {className: 'note'}, '적립률과 사용 한도는 주문한 때의 기준을 씁니다. 기본 적립은 모든 상품에 같고, 회원 등급의 추가 적립은 따로 더합니다. 소멸은 마지막 적립 뒤 그 개월 수 동안 새 적립이 없으면 남은 적립금이 모두 사라집니다(지금 기준으로 하루 한 번 확인).'),
      table(['시작', '기본 적립률', '최소 사용', '최대 사용', '소멸', '상태', ''], D.policies.map(p => row([time(p.policy_start_at), Number(p.base_point_rate) + '%',
        won(p.min_use_point_amount), `상품 금액의 ${p.max_use_point_rate}%`, `마지막 적립 뒤 ${p.point_expire_month_count}개월`, state(p),
        el('td', {}, !!p.future && delBtn('/policies/point/' + p.point_policy_id))])), '정책이 없습니다'),
      form([[...field('시작', input('ptStart', {type: 'datetime-local', value: tomorrow()})), ...field('기본 적립률(%)', input('ptRate', {type: 'number', min: 0, max: 100, step: 0.1, className: 'w6'}))],
        [...field('최소 사용(원)', input('ptMin', {type: 'number', min: 0, className: 'w8', value: 0})), ...field('최대 사용(%)', input('ptMax', {type: 'number', min: 0, max: 100, className: 'w6', value: 100})),
        ...field('소멸(개월)', input('ptMonths', {type: 'number', min: 1, className: 'w6', value: 36}))]],
        '새 적립금 기준 더하기', () => api('POST', '/policies/point', {policyStartAt: $('#ptStart').value, basePointRate: num('ptRate'),
          minUsePointAmount: num('ptMin'), maxUsePointRate: num('ptMax'), pointExpireMonthCount: num('ptMonths')})));
  } else {
    box.replaceChildren(el('h2', {}, '주문 기준'), el('p', {className: 'note'}, '자동 구매확정·미결제 보관은 주문일시, 비회원 장바구니는 마지막으로 담거나 바꾼 때의 기준을 씁니다.'),
      table(['시작', '자동 구매확정', '비회원 장바구니 보관', '미결제 주문 보관', '상태', ''], D.policies.map(p => row([time(p.policy_start_at), `배송완료 뒤 ${p.auto_confirm_day_count}일`,
        p.guest_cart_keep_day_count + '일', p.unpaid_order_keep_day_count + '일', state(p), el('td', {}, !!p.future && delBtn('/policies/order/' + p.order_policy_id))])), '정책이 없습니다'),
      form([[...field('시작', input('orderStart', {type: 'datetime-local', value: tomorrow()})), ...field('자동 구매확정(일)', input('confirmDays', {type: 'number', min: 1, className: 'w6'})),
        ...field('비회원 장바구니(일)', input('cartDays', {type: 'number', min: 1, className: 'w6'})), ...field('미결제 보관(일)', input('unpaidDays', {type: 'number', min: 1, className: 'w6'}))]],
        '새 주문 기준 더하기', () => api('POST', '/policies/order', {policyStartAt: $('#orderStart').value, autoConfirmDayCount: num('confirmDays'),
          guestCartKeepDayCount: num('cartDays'), unpaidOrderKeepDayCount: num('unpaidDays')})));
  }
}

// 처음 열 때: 위쪽 메뉴를 그리고 권한을 확인한 뒤 GET /policies/{kind}로 불러와 그림
(async () => {
  const me = await header({delivery: '배송', payment: '결제', order: '주문', return: '반품', point: '고객'}[kind], menu);
  canEdit = me.full || me.permissions.includes(menu + ':EDIT');
  render(await api('GET', '/policies/' + kind));
})().catch(e => say(e.message));
