const forms = ['#login', '#two', '#change'];
const show = id => { forms.forEach(f => $(f).hidden = f !== id); $(id + ' input').focus(); };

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

function submit(form, work) {
  $(form).addEventListener('submit', e => {
    e.preventDefault();
    act($(form + ' button'), async () => {
      try { await next((await work()).next); }
      catch (err) { if (err.code === 'ADMIN_LOGIN_REQUIRED') show('#login'); throw err; }
    });
  });
}
submit('#login', () => api('POST', '/auth/login', {loginId: $('#loginId').value, password: $('#password').value}));
submit('#two', async () => { const code = $('#code').value; $('#code').value = ''; return api('POST', '/auth/two-factor', {code}); });
submit('#change', () => {
  if ($('#pw1').value !== $('#pw2').value) throw new Error('두 비밀번호가 다릅니다');
  return api('POST', '/auth/password', {newPassword: $('#pw1').value});
});
