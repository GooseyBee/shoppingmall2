// 관리자 로그인 화면: 아이디·비밀번호 → (처음이면 2단계 인증 등록) 2단계 인증 코드 → (필요하면) 비밀번호 바꾸기 순서로 진행
// forms: 단계별 폼, show: 그 폼만 보이고 첫 칸에 커서
const forms = ['#login', '#two', '#change'];
const show = id => { forms.forEach(f => $(f).hidden = f !== id); $(id + ' input').focus(); };

// 서버가 알려 준 다음 단계로 감: 2단계 인증 등록(QR·비밀 글), 비밀번호 바꾸기, 인증 코드, 끝나면 첫 화면으로
async function next(step) {
  say('');
  if (step === 'SETUP_TWO_FACTOR') {
    const s = await api('GET', '/auth/two-factor/setup');
    $('#qr').src = s.qrImage;
    $('#secret').textContent = s.secret.match(/.{1,4}/g).join(' ');
  }
  $('#setup').hidden = step !== 'SETUP_TWO_FACTOR';
  if (step === 'CHANGE_PASSWORD') return show('#change');
  if (step !== 'DONE') return show('#two');
  location.href = '/admin/dashboard.html';   // 첫 화면 '오늘 할 일'(맡은 메뉴의 카드만 보임)
}

// 폼을 보내면 work(서버 부르기)를 하고 받은 다음 단계로 넘어감. 로그인이 풀렸으면 처음 폼으로
function submit(form, work) {
  $(form).addEventListener('submit', e => {
    e.preventDefault();
    act($(form + ' button'), async () => {
      try { await next((await work()).next); }
      catch (err) { if (err.code === 'ADMIN_LOGIN_REQUIRED') show('#login'); throw err; }
    });
  });
}
// 단계별 폼: 로그인(POST /auth/login), 2단계 인증(POST /auth/two-factor), 비밀번호 바꾸기(POST /auth/password)
submit('#login', () => api('POST', '/auth/login', {loginId: $('#loginId').value, password: $('#password').value}));
submit('#two', async () => { const code = $('#code').value; $('#code').value = ''; return api('POST', '/auth/two-factor', {code}); });
submit('#change', () => {
  if ($('#pw1').value !== $('#pw2').value) throw new Error('두 비밀번호가 다릅니다');
  return api('POST', '/auth/password', {newPassword: $('#pw1').value});
});
