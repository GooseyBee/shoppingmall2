// 비회원 주문 조회(5-16): 주문번호 + 비밀번호(5번 틀리면 잠김). 조회한 뒤 같은 화면에서 취소·배송지 변경 등. 동의 철회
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
  $('#revoke').onclick = () => act($('#revoke'), async () => {
    if (!confirm('동의를 철회하면 이 주문을 더는 조회할 수 없습니다. 철회할까요?')) return;
    const r = await api('POST', '/guest-orders/revoke-consent', {orderNumber: num, password: pw});
    $('#view').replaceChildren(el('p', {}, r.archived ? '개인정보를 따로 보관했습니다. 이제 조회할 수 없습니다.' : '철회했습니다. 주문이 끝나면 개인정보를 옮깁니다.'));
    $('#revokeBox').hidden = true;
  });
})().catch(e => say(e.message));
