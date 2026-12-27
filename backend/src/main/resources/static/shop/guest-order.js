// 비회원 주문 조회(5-16): 주문번호 + 비밀번호(5번 틀리면 잠김). 조회한 뒤 같은 화면에서 취소·배송지 변경 등. 동의 철회. 비밀번호를 잊으면 휴대전화 인증으로 다시 정함
// 조회에 쓴 주문번호·비밀번호(다시 그릴 때 또 씀)
let num = '', pw = '';
// 주문번호·비밀번호로 주문을 불러와(POST /guest-orders/lookup) 주문 상세를 그림
async function reload() {
  const o = await api('POST', '/guest-orders/lookup', {orderNumber: num, password: pw});
  await renderOrder(o, $('#view'), reload);
  $('#revokeBox').hidden = false;
}
// 처음 열 때: 조회 폼과 동의 철회 단추(POST /guest-orders/revoke-consent)를 붙임
(async () => {
  await header();
  const given = new URLSearchParams(location.search).get('num');   // 결제 결과 화면에서 넘어오면 주문번호를 채워 둠
  if (given) { $('#num').value = given; $('#pw').focus(); }
  $('#f').addEventListener('submit', e => {
    e.preventDefault();
    act($('#f button'), async () => { num = $('#num').value.trim(); pw = $('#pw').value; await reload(); });
  });
  // 비밀번호를 잊었을 때: 주문번호 + 주문자 휴대전화 인증(GUEST_PASSWORD) → 새 비밀번호(POST /guest-orders/reset-password)
  $('#forgot').onclick = e => {
    e.preventDefault();
    const box = $('#resetBox');
    if (!box.hidden) { box.hidden = true; return; }
    const n = el('input', {autocomplete: 'off', value: $('#num').value.trim()}), pv = phoneVerify('GUEST_PASSWORD');
    const p1 = el('input', {type: 'password', autocomplete: 'new-password'}), p2 = el('input', {type: 'password', autocomplete: 'new-password'});
    const go = el('button', {className: 'main', type: 'button', onclick: () => act(go, async () => {
      if (p1.value !== p2.value) throw new Error('비밀번호 확인이 맞지 않습니다');
      await api('POST', '/guest-orders/reset-password', {orderNumber: n.value.trim(), mobilePhone: pv.phone(), verificationId: pv.id(), newPassword: p1.value});
      $('#num').value = n.value.trim(); $('#pw').value = '';
      box.replaceChildren(el('p', {}, '비밀번호를 바꿨습니다. 새 비밀번호로 조회해 주세요.'));
      $('#pw').focus();
    })}, '비밀번호 바꾸기');
    box.replaceChildren(el('div', {className: 'box'}, el('h2', {}, '주문 비밀번호 다시 정하기'),
      el('p', {className: 'note'}, '주문할 때 적은 주문자 휴대전화로 인증하면 새 비밀번호를 정할 수 있습니다.'),
      field('주문번호', n), pv.box, field('새 비밀번호', p1, '10~16자, 2가지 이상'), field('새 비밀번호 확인', p2), el('div', {className: 'tools'}, go)));
    box.hidden = false;
  };
  $('#revoke').onclick = () => act($('#revoke'), async () => {
    if (!confirm('동의를 철회하면 이 주문을 더는 조회할 수 없습니다. 철회할까요?')) return;
    const r = await api('POST', '/guest-orders/revoke-consent', {orderNumber: num, password: pw});
    $('#view').replaceChildren(el('p', {}, r.archived ? '개인정보를 따로 보관했습니다. 이제 조회할 수 없습니다.' : '철회했습니다. 주문이 끝나면 개인정보를 옮깁니다.'));
    $('#revokeBox').hidden = true;
  });
})().catch(e => say(e.message));
