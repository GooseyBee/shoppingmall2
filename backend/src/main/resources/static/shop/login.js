// 로그인(5-16): 성공하면 비회원 장바구니는 서버가 회원 것과 합침(장바구니 조건 9)
(async () => {
  await header();
  const next = param('next');
  $('#f').addEventListener('submit', e => {
    e.preventDefault();
    act($('#f button'), async () => {
      await api('POST', '/auth/login', {loginId: $('#loginId').value.trim(), password: $('#password').value});
      location.href = next && next.startsWith('/shop/') ? next : 'index.html';   // 다른 사이트로 보내지 않음
    });
  });
})().catch(e => say(e.message));
