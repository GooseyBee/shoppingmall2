// 관리자 회원 상세(5-17): 보기, 정지·해제, 등급 조정, 로그인 기록
// id: 주소의 회원 번호, won: 원 단위 표시, genders: 성별 코드 이름, canEdit: 수정 권한
const id = new URLSearchParams(location.search).get('id');
const won = n => n == null ? '' : Number(n).toLocaleString() + '원';
const genders = {F: '여자', M: '남자'};
let canEdit = false;

// 표가 비어 있으면 안내 줄 하나를 넣음
const empty = (body, cols, text) => { if (!body.children.length) body.append(el('tr', {}, el('td', {colSpan: cols, className: 'center'}, text))); };

// 회원 한 명을 불러와(GET /members/{id}) 요약·개인정보·적립금·등급·로그인 수단·이력·주문·로그인 기록 칸을 다시 채움
async function load() {
  const D = await api('GET', '/members/' + id);
  document.title = '회원 ' + id + ' - 관리자';
  $('#summary').replaceChildren(facts([['회원번호', D.memberId], ['상태', D.statusName], ['등급', D.gradeName], ['가입일시', time(D.joinedAt)],
    ['마지막 로그인', time(D.lastLoginAt) || '없음'], ['탈퇴일시', time(D.withdrawnAt)], ['주문', D.orderCount + '건']]));
  $('#person').replaceChildren(D.personalDataRemovedAt ? el('p', {className: 'note'}, '탈퇴해서 개인정보를 비운 회원입니다(' + time(D.personalDataRemovedAt) + ')') : '',
    facts([['이름', D.name], ['휴대전화', D.mobilePhone], ['이메일', D.email], ['생년월일', D.birthDate], ['성별', genders[D.genderCode]]]));

  const withdrawn = D.statusCode === 'WITHDRAWN';
  // 적립금(5-22 ◆): 최근 50줄, 조정은 회원 등록수정 권한
  const P = await api('GET', `/members/${id}/points`);
  $('#pointBalance').replaceChildren(facts([['지금 잔액', won(P.balance)], ['이력', P.total + '줄' + (P.total > P.rows.length ? ' (최근 ' + P.rows.length + '줄만 보임)' : '')]]));
  $('#pointEdit').hidden = !canEdit || withdrawn;
  $('#pointRows').replaceChildren(...P.rows.map(h => row([time(h.changedAt), [h.typeName, h.orderNumber && '주문 ' + h.orderNumber, h.productName, h.reason].filter(Boolean).join(' · '),
    (h.amount > 0 ? '+' : '') + won(h.amount), won(h.balanceAfter)])));
  empty($('#pointRows'), 4, '적립금 이력이 없습니다');
  $('#editArea').hidden = !canEdit || withdrawn;
  $('#suspendRow').hidden = D.statusCode !== 'ACTIVE';
  $('#reactivateRow').hidden = D.statusCode !== 'SUSPENDED';
  $('#gradeRow').hidden = false;
  $('#grade').replaceChildren(...D.grades.filter(g => g.is_used).map(g => el('option', {value: g.member_grade_id, selected: g.member_grade_id === D.gradeId},
    `${g.member_grade_name} (최소 ${won(g.minimum_purchase_amount)}${g.calculation_month_count ? ', 최근 ' + g.calculation_month_count + '개월' : ''})`)));

  $('#logins').replaceChildren(...D.logins.map(l => row([l.login_method_name, l.login_identifier || '', time(l.linked_at)])));
  empty($('#logins'), 3, '로그인 수단이 없습니다');
  $('#statusHistory').replaceChildren(...D.statusHistory.map(h => row([time(h.status_changed_at), `${h.previous_status_name || '(처음)'} → ${h.changed_status_name}`,
    h.status_change_reason || '', h.changed_by_name || '회원·시스템'])));
  empty($('#statusHistory'), 4, '이력이 없습니다');
  $('#gradeHistory').replaceChildren(...D.gradeHistory.map(h => row([time(h.grade_start_at), time(h.grade_end_at) || '지금', h.member_grade_name,
    h.grade_change_reason_name, h.changed_by_name || '시스템'])));
  empty($('#gradeHistory'), 5, '이력이 없습니다');
  const GC = await api('GET', `/members/${id}/grade-check`).catch(() => null);
  if (GC) $('#gradeCheck').replaceChildren(...GC.grades.map(g => row([g.member_grade_name + (g.member_grade_id === GC.targetGradeId ? ' ← 산정 결과' : '') + (g.member_grade_id === D.gradeId ? ' (지금)' : ''),
    `${won(g.minimum_purchase_amount)} 이상 · ${g.calculation_month_count ? '최근 ' + g.calculation_month_count + '개월' : '전체 기간'}`, won(g.purchaseAmount), g.qualified ? '예' : '아니오'])));
  $('#orders').replaceChildren(...D.orders.map(o => row([el('a', {href: 'order.html?id=' + o.order_id}, o.order_number), time(o.ordered_at), won(o.expected_payment_amount)])));
  empty($('#orders'), 3, '주문이 없습니다');
  $('#loginHistory').replaceChildren(...D.loginHistory.map(h => row([time(h.login_at), h.login_method_code,
    el('td', {className: h.is_success ? '' : 'late'}, h.is_success ? '성공' : '실패'), h.ip_address, h.user_agent || ''])));
  empty($('#loginHistory'), 5, '기록이 없습니다');
}

// 회원 정지(사유 필수, POST .../suspend)
$('#suspend').addEventListener('click', e => act(e.target, async () => {
  const reason = $('#suspendReason').value.trim();
  if (!reason) { say('정지 사유를 적어 주세요'); return; }
  await api('POST', `/members/${id}/suspend`, {reason});
  $('#suspendReason').value = '';
  say('정지했습니다', true);
  await load();
}));
// 정지 풀기(POST .../reactivate)
$('#reactivate').addEventListener('click', e => act(e.target, async () => {
  await api('POST', `/members/${id}/reactivate`, {reason: $('#reactivateReason').value.trim()});
  $('#reactivateReason').value = '';
  say('정지를 풀었습니다', true);
  await load();
}));
// 등급 바꾸기(PUT .../grade)
$('#changeGrade').addEventListener('click', e => act(e.target, async () => {
  await api('PUT', `/members/${id}/grade`, {gradeId: Number($('#grade').value)});
  say('등급을 바꿨습니다', true);
  await load();
}));

// 적립금 더하기·빼기(POST .../points, 사유 함께)
$('#pointAdjust').addEventListener('click', () => act($('#pointAdjust'), async () => {
  const amount = Math.trunc(Number($('#pointAmount').value));
  if (!amount) throw new Error('더하거나 뺄 금액을 적어 주세요');
  await api('POST', `/members/${id}/points`, {amount, reason: $('#pointReason').value.trim()});
  $('#pointAmount').value = ''; $('#pointReason').value = '';
  say('적립금을 조정했습니다', true);
  await load();
}));

// 처음 열 때: 위쪽 메뉴를 그리고 권한을 확인한 뒤 회원을 불러옴
(async () => {
  const me = await header('회원 상세', 'MEMBER');
  canEdit = me.full || me.permissions.includes('MEMBER:EDIT');
  await load();
})().catch(e => say(e.message));
