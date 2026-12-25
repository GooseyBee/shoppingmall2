// 마이페이지(5-16, 고객 화면 PDF '회원정보 수정'): 내 정보, 휴대전화 변경(CHANGE_CONTACT), 비밀번호, 수신 동의, 탈퇴
// 내 정보를 불러와(GET /members/me) 정보 수정·휴대전화 바꾸기·비밀번호 바꾸기·광고 수신 동의·탈퇴 칸을 그림. 저장하면 다시 그림
async function show() {
  const me = await api('GET', '/members/me');
  const f = {name: el('input', {value: me.name || ''}), email: el('input', {type: 'email', value: me.email || ''}), birthDate: el('input', {type: 'date', value: me.birthDate || ''}),
    gender: el('select', {}, [['', '고르지 않음'], ['F', '여성'], ['M', '남성']].map(([v, t]) => el('option', {value: v, selected: (me.gender || '') === v}, t)))};
  const save = el('button', {className: 'main', onclick: () => act(save, async () => {
    await api('PATCH', '/members/me', {name: f.name.value.trim() || null, email: f.email.value.trim() || null, birthDate: f.birthDate.value || null, gender: f.gender.value || null});
    say('저장했습니다', true); await show();
  })}, '저장');
  const pv = phoneVerify('CHANGE_CONTACT');
  const phoneBtn = el('button', {onclick: () => act(phoneBtn, async () => { await api('PUT', '/members/me/mobile-phone', {mobilePhone: pv.phone(), verificationId: pv.id()}); say('휴대전화를 바꿨습니다', true); await show(); })}, '번호 바꾸기');
  const cur = el('input', {type: 'password', autocomplete: 'current-password'}), n1 = el('input', {type: 'password', autocomplete: 'new-password'}), n2 = el('input', {type: 'password', autocomplete: 'new-password'});
  const pwBtn = el('button', {onclick: () => act(pwBtn, async () => {
    if (n1.value !== n2.value) throw new Error('새 비밀번호 확인이 맞지 않습니다');
    await api('PUT', '/members/me/password', {currentPassword: cur.value, newPassword: n1.value}); say('비밀번호를 바꿨습니다', true); cur.value = n1.value = n2.value = '';
  })}, '비밀번호 바꾸기');
  const sms = el('input', {type: 'checkbox', checked: me.smsAgreed}), mail = el('input', {type: 'checkbox', checked: me.emailAgreed});
  const mkBtn = el('button', {onclick: () => act(mkBtn, async () => { await api('PUT', '/members/me/marketing', {sms: sms.checked, email: mail.checked}); say('수신 동의를 저장했습니다', true); })}, '저장');
  const wpw = el('input', {type: 'password', autocomplete: 'current-password'});
  const wBtn = el('button', {onclick: () => act(wBtn, async () => {
    if (!confirm('탈퇴하면 개인정보를 지우고 되돌릴 수 없습니다. 탈퇴할까요?')) return;
    await api('POST', '/members/me/withdraw', {password: wpw.value}); location.href = 'index.html';
  })}, '탈퇴');
  $('#info').replaceChildren(...[
    el('section', {className: 'box'}, el('h2', {}, '내 정보'), el('table', {className: 'kv'}, [['아이디', me.loginId || '(소셜 로그인)'], ['등급', me.gradeName], ['휴대전화', me.mobilePhone], ['가입일', time(me.joinedAt).slice(0, 10)], ['마지막 로그인', time(me.lastLoginAt)]]
      .map(([a, b]) => el('tr', {}, el('th', {}, a), el('td', {}, b || '')))), field('이름', f.name), field('이메일', f.email), field('생년월일', f.birthDate), field('성별', f.gender), el('div', {className: 'tools'}, save)),
    el('section', {className: 'box'}, el('h2', {}, '휴대전화 바꾸기'), pv.box, el('div', {className: 'tools'}, phoneBtn)),
    me.loginId && el('section', {className: 'box'}, el('h2', {}, '비밀번호 바꾸기'), field('지금 비밀번호', cur), field('새 비밀번호', n1, '10~16자, 2가지 이상'), field('새 비밀번호 확인', n2), el('div', {className: 'tools'}, pwBtn)),
    el('section', {className: 'box'}, el('h2', {}, '광고 수신 동의'), el('label', {}, sms, ' 문자'), ' ', el('label', {}, mail, ' 이메일'), el('div', {className: 'tools'}, mkBtn)),
    el('section', {className: 'box'}, el('h2', {}, '회원 탈퇴'), el('p', {className: 'note'}, '진행 중인 주문이 있으면 탈퇴할 수 없습니다.'), me.loginId && field('비밀번호', wpw), el('div', {className: 'tools'}, wBtn))].filter(Boolean));   // 소셜 회원은 비밀번호 칸 없음
}
// 처음 열 때: 로그인을 확인하고 위쪽 메뉴를 그린 뒤 내 정보를 보여 줌
(async () => { await needLogin(); await header(); await show(); })().catch(e => say(e.message));
