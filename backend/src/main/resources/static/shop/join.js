// 회원가입(5-16, 고객 화면 PDF '회원가입'): 약관, 아이디 중복, 휴대전화 인증(JOIN), 비밀번호, 이름·이메일·생년월일(아이디 가입 필수)·성별(선택)
// 화면을 열면 실행: 약관(GET /terms/join)과 입력 칸을 그리고, 가입하기를 누르면 POST /members 뒤 바로 로그인해 마이페이지로 감
(async () => {
  await header();
  const terms = await api('GET', '/terms/join');
  const f = {loginId: el('input', {autocomplete: 'username'}), password: el('input', {type: 'password', autocomplete: 'new-password'}), password2: el('input', {type: 'password', autocomplete: 'new-password'}),
    name: el('input', {autocomplete: 'name'}), email: el('input', {type: 'email', autocomplete: 'email'}), birthDate: el('input', {type: 'date'}),
    gender: el('select', {}, el('option', {value: ''}, '고르지 않음'), el('option', {value: 'F'}, '여성'), el('option', {value: 'M'}, '남성'))};
  const idState = el('span', {className: 'note'});
  const check = el('button', {type: 'button', onclick: () => act(check, async () => {
    const r = await api('GET', '/members/login-id-available?loginId=' + encodeURIComponent(f.loginId.value.trim()));
    idState.textContent = r.available ? '사용할 수 있는 아이디입니다' : '사용할 수 없는 아이디입니다';
  })}, '중복 확인');
  const pv = phoneVerify('JOIN');
  const checks = terms.map(t => el('input', {type: 'checkbox', value: t.termsId}));
  const all = el('input', {type: 'checkbox', onchange: () => checks.forEach(c => { c.checked = all.checked; })});
  $('#form').replaceChildren(
    el('h2', {}, '정보 입력'), withButton(field('아이디 (필수)', f.loginId), check, idState),
    field('비밀번호 (필수)', f.password, '10~16자, 영문 대소문자·숫자·특수문자 중 2가지 이상'), field('비밀번호 확인 (필수)', f.password2), field('이름 (필수)', f.name), pv.box,
    field('이메일 (필수)', f.email), field('생년월일 (필수)', f.birthDate), field('성별', f.gender),
    // 약관은 입력 칸 아래, 가입하기 바로 위(사용자 지시 2026-12-28)
    el('h2', {}, '약관 동의'), el('label', {}, all, ' 모두 동의'),
    ...terms.map((t, k) => el('div', {}, el('label', {}, checks[k], ` ${t.title} (${t.required ? '필수' : '선택'})`), el('div', {className: 'terms'}, t.content))));
  $('#join').onclick = () => act($('#join'), async () => {
    if (f.password.value !== f.password2.value) throw new Error('비밀번호 확인이 맞지 않습니다');
    await api('POST', '/members', {loginId: f.loginId.value.trim(), password: f.password.value, name: f.name.value.trim() || null, mobilePhone: pv.phone(), verificationId: pv.id(),
      email: f.email.value.trim() || null, birthDate: f.birthDate.value || null, gender: f.gender.value || null, agreedTermsIds: checks.filter(c => c.checked).map(c => Number(c.value))});
    await api('POST', '/auth/login', {loginId: f.loginId.value.trim(), password: f.password.value});
    location.href = 'mypage.html';
  });
})().catch(e => say(e.message));
