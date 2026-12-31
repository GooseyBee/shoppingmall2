// 관리자 로그인 화면: 아이디·비밀번호 → (처음이면 2단계 인증 등록) 2단계 인증 코드 → (필요하면) 비밀번호 바꾸기 순서로 진행
// forms: 단계별 폼, show: 그 폼만 보이고 첫 칸에 커서
const forms = ['#login', '#two', '#change'];
const codeInput = $('#code');
const confirmCode = $('#two button');
const localHost = ['localhost', '127.0.0.1', '[::1]'].includes(location.hostname);
const acceptsLocalFormat = () => localHost && $('#setup').hidden;
const validCode = () => /^[0-9]{6}$/.test(codeInput.value) ||
  (acceptsLocalFormat() && /^[0-9]{4}$/.test(codeInput.value));
function updateCode() {
  const raw = codeInput.value;
  const clean = text => text.replace(/[\s-]/g, '');
  const value = clean(raw);
  if (value !== raw) {
    const caret = clean(raw.slice(0, codeInput.selectionStart)).length;
    codeInput.value = value;
    codeInput.setSelectionRange(caret, caret);
  }
  const invalid = /\D/.test(value) || value.length > 6;
  codeInput.setAttribute('aria-invalid', String(invalid));
  confirmCode.disabled = codeInput.readOnly || !validCode();
  $('#msg').className = 'msg bad';
  $('#msg').textContent = invalid ? '인증번호 형식을 확인해 주세요. 숫자만 입력할 수 있습니다.' : '';
}
codeInput.addEventListener('input', updateCode);
codeInput.addEventListener('change', updateCode);
const show = id => {
  forms.forEach(f => $(f).hidden = f !== id);
  codeInput.value = '';
  updateCode();
  $(id + ' input').focus();
};

// 서버가 알려 준 다음 단계로 감: 2단계 인증 등록(QR·비밀 글), 비밀번호 바꾸기, 인증 코드, 끝나면 첫 화면으로
async function next(step) {
  say('');
  if (step === 'SETUP_TWO_FACTOR') {
    const s = await api('GET', '/auth/two-factor/setup');
    $('#qr').src = s.qrImage;
    $('#secret').textContent = s.secret.match(/.{1,4}/g).join(' ');
  }
  $('#setup').hidden = step !== 'SETUP_TWO_FACTOR';
  $('#codeHelp').textContent = acceptsLocalFormat()
    ? '로컬 개발용 번호 4자리 또는 인증 앱의 번호 6자리를 입력하세요.'
    : '인증 앱에 표시된 6자리 번호를 입력하세요.';
  if (step === 'CHANGE_PASSWORD') return show('#change');
  if (step !== 'DONE') return show('#two');
  location.href = '/admin/dashboard.html';   // 첫 화면 '오늘 할 일'(맡은 메뉴의 카드만 보임)
}

// 폼을 보내면 work(서버 부르기)를 하고 받은 다음 단계로 넘어감. 로그인이 풀렸으면 처음 폼으로
function submit(form, work) {
  $(form).addEventListener('submit', e => {
    e.preventDefault();
    const button = $(form + ' button');
    if (button.disabled || (form === '#two' && !validCode())) return;
    act(button, async () => {
      try { await next((await work()).next); }
      catch (err) {
        if (err.code === 'ADMIN_LOGIN_REQUIRED') show('#login');
        else if (form === '#two') {
          if (err.code === 'TWO_FACTOR_FAILED') codeInput.value = '';
          codeInput.focus();
          codeInput.select();
        }
        throw err;
      }
    }).finally(() => {
      if (form === '#two') confirmCode.disabled = !validCode();
    });
  });
}
// 단계별 폼: 로그인(POST /auth/login), 2단계 인증(POST /auth/two-factor), 비밀번호 바꾸기(POST /auth/password)
submit('#login', () => api('POST', '/auth/login', {loginId: $('#loginId').value, password: $('#password').value}));
submit('#two', async () => {
  codeInput.readOnly = true;
  try { return await api('POST', '/auth/two-factor', {code: codeInput.value}); }
  finally { codeInput.readOnly = false; }
});
submit('#change', () => {
  if ($('#pw1').value !== $('#pw2').value) throw new Error('두 비밀번호가 다릅니다');
  return api('POST', '/auth/password', {newPassword: $('#pw1').value});
});
