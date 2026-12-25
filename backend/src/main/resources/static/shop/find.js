// 아이디 찾기·비밀번호 재설정(5-16 ★2, CUS-02·D73): 휴대전화 인증(FIND_ID·RESET_PASSWORD)
// 화면을 열면 실행: 주소의 tab에 따라 아이디 찾기(POST /members/find-id) 또는 비밀번호 재설정(POST /members/reset-password) 칸을 그림
(async () => {
  await header();
  const pw = param('tab') === 'pw';
  (pw ? $('#tabPw') : $('#tabId')).className = 'on';
  if (!pw) {
    const name = el('input', {autocomplete: 'name'}), pv = phoneVerify('FIND_ID');
    const go = el('button', {className: 'main', onclick: () => act(go, async () => {
      const r = await api('POST', '/members/find-id', {name: name.value.trim(), mobilePhone: pv.phone(), verificationId: pv.id()});
      $('#result').replaceChildren(el('div', {className: 'box'}, r.loginId ? [el('p', {}, '아이디: ', el('b', {}, r.loginId)), el('p', {className: 'note'}, `가입일 ${time(r.joinedAt).slice(0, 10)}`), el('a', {href: 'login.html'}, el('button', {className: 'main'}, '로그인'))]
        : el('p', {}, '아이디 없이 소셜 로그인(' + r.loginMethods.join(', ') + ')으로 가입한 회원입니다.')));
    })}, '아이디 찾기');
    $('#form').replaceChildren(el('h1', {}, '아이디 찾기'), field('이름', name), pv.box, el('div', {className: 'tools'}, go));
  } else {
    const loginId = el('input', {autocomplete: 'username'}), pv = phoneVerify('RESET_PASSWORD');
    const p1 = el('input', {type: 'password', autocomplete: 'new-password'}), p2 = el('input', {type: 'password', autocomplete: 'new-password'});
    const go = el('button', {className: 'main', onclick: () => act(go, async () => {
      if (p1.value !== p2.value) throw new Error('비밀번호 확인이 맞지 않습니다');
      await api('POST', '/members/reset-password', {loginId: loginId.value.trim(), mobilePhone: pv.phone(), verificationId: pv.id(), newPassword: p1.value});
      $('#result').replaceChildren(el('div', {className: 'box'}, el('p', {}, '비밀번호를 바꿨습니다.'), el('a', {href: 'login.html'}, el('button', {className: 'main'}, '로그인'))));
    })}, '비밀번호 바꾸기');
    $('#form').replaceChildren(el('h1', {}, '비밀번호 재설정'), field('아이디', loginId), pv.box, field('새 비밀번호', p1, '10~16자, 2가지 이상'), field('새 비밀번호 확인', p2), el('div', {className: 'tools'}, go));
  }
})().catch(e => say(e.message));
