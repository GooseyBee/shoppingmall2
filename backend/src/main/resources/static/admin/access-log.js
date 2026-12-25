// 관리자 접속기록 화면: 누가 언제 무엇을 보고 바꿨는지 찾기, (전체 관리자만) 분리보관한 주문 열기
// 조건(기간·작업·관리자·정보주체·거부만)으로 접속기록을 쪽 단위로 불러와(GET /access-logs) 표를 그림
async function load(page = 1) {
  const q = {from: $('#from').value, to: $('#to').value, task: $('#task').value, adminLoginId: $('#admin').value, subjectType: $('#type').value, deniedOnly: $('#denied').checked, page};
  if ($('#subject').value.trim()) {
    if (!/^\d+$/.test($('#subject').value.trim())) throw new Error('정보주체 번호는 숫자로 넣어 주세요');
    q.subjectId = $('#subject').value.trim();
  }
  const r = await api('GET', '/access-logs?' + new URLSearchParams(q));
  say('');
  if (!$('#task').options.length) { $('#task').append(...options(r.tasks, '전체')); $('#type').append(...options(r.subjectTypes, '전체')); }
  $('#rows').replaceChildren(...r.rows.map(l => row([time(l.accessedAt), l.adminLoginId, l.enteredLoginId, l.ip, r.tasks[l.taskCode], r.menus[l.menuCode],
    l.subjectTypeCode ? `${r.subjectTypes[l.subjectTypeCode]} ${l.subjectId}` : '', [l.lookupCondition, l.quantity === null ? null : l.quantity + '건'].filter(Boolean).join(' · '), l.denied ? '거부' : '', l.viewReason])));
  pager($('#pager'), r, p => load(p).catch(e => say(e.message)));
}
// 기간 칸 기본값은 오늘, 찾기를 누르면 불러옴
$('#from').value = $('#to').value = day();
$('#find').addEventListener('submit', e => { e.preventDefault(); act($('#find button'), load); });

// fields: 분리보관 정보의 칸 이름, lines: 정보 묶음 하나를 '이름 | 값' 표 줄로(값 없는 칸은 뺌)
const fields = {orderNumber: '주문번호', orderedAt: '주문일시', paymentAmount: '결제예정금액', archivedAt: '보관일시', retentionUntilDate: '보존기한', ordererName: '주문자', ordererMobilePhone: '주문자 휴대전화',
  ordererEmail: '주문자 이메일', recipientName: '받는 분', recipientMobilePhone: '받는 분 휴대전화', recipientPhone: '받는 분 전화', postalCode: '우편번호', baseAddress: '주소', detailAddress: '상세주소',
  virtualAccountNumber: '가상계좌번호', depositorName: '입금자명', trackingNumber: '송장번호'};
const lines = (o, title) => [title && el('tr', {}, el('th', {colSpan: 2}, title)), ...Object.entries(fields).filter(([k]) => o[k] !== undefined && o[k] !== null).map(([k, t]) => el('tr', {}, el('th', {}, t), el('td', {}, k.endsWith('At') ? time(o[k]) : k === 'paymentAmount' ? Number(o[k]).toLocaleString('ko-KR') + '원' : o[k])))];
// 분리보관한 주문 열기: 주문번호·사유로 POST /archived-orders/open 뒤 주문·결제·송장 정보를 표로 보여 줌
$('#open').addEventListener('submit', e => {
  e.preventDefault();
  $('#opened').replaceChildren();
  act($('#open button'), async () => {
    const o = await api('POST', '/archived-orders/open', {orderNumber: $('#number').value, reason: $('#reason').value});
    say('', true, $('#openMsg'));
    $('#reason').value = '';
    $('#opened').append(el('table', {}, el('tbody', {}, lines(o), o.payments.map(p => lines(p, '결제 ' + p.paymentId)), o.deliveries.map(d => lines(d, '송장 ' + d.deliveryId)))));
  }, $('#openMsg'));
});
// 처음 열 때: 위쪽 메뉴, 전체 관리자만 분리보관 칸을 보이고 기록을 불러옴
(async () => { const me = await header('접속기록'); $('#archive').hidden = !me.full; await load(); })().catch(e => say(e.message));
