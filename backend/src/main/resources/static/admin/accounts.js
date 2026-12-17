let me, roles;

async function load() {
  const list = await api('GET', '/accounts');
  $('#count').textContent = list.length + '명';
  $('#rows').replaceChildren(...list.map(a => {
    const active = a.statusCode === 'ACTIVE', self = a.adminId === me.adminId;
    const button = (text, work) => { const b = el('button', {className: 'small', onclick: () => act(b, async () => { if (await work() !== false) await load(); })}, text); return b; };
    const pick = el('select', {disabled: !active || self, title: self ? '자기 역할은 바꿀 수 없습니다' : '역할 바꾸기', 'aria-label': a.loginId + ' 역할'},
      roles.filter(r => r.used || r.roleId === a.roleId).map(r => el('option', {value: r.roleId}, r.name)));
    pick.value = a.roleId;
    pick.onchange = () => act(pick, async () => {
      const name = pick.selectedOptions[0].textContent, reason = await ask('역할 바꾸기', `${a.loginId}: ${a.roleName} → ${name}`);
      if (reason === null) { pick.value = a.roleId; return; }
      try { await api('PUT', `/accounts/${a.adminId}/role`, {roleId: Number(pick.value), reason}); } catch (e) { pick.value = a.roleId; throw e; }
      say(`${a.loginId}의 역할을 바꿨습니다: ${name}`, true);
      await load();
    });
    const todo = self ? ['(나)'] : active ? [
      button('중지', async () => {
        const reason = await ask('계정 중지', `${a.loginId}(${a.name}) 계정을 중지합니다. 로그인해 있어도 바로 풀립니다.`);
        if (reason === null) return false;
        await api('POST', `/accounts/${a.adminId}/suspend`, {reason});
        say(a.loginId + ' 계정을 중지했습니다', true);
      }),
      button('비밀번호 초기화', async () => {
        if (await ask('비밀번호 초기화', `${a.loginId}의 비밀번호를 새 임시 비밀번호로 바꿉니다.`, null) === null) return false;
        issued(await api('POST', `/accounts/${a.adminId}/reset-password`), '비밀번호를 초기화했습니다');
      }),
      a.twoFactorRegistered ? button('2단계 인증 초기화', async () => {
        if (await ask('2단계 인증 초기화', `${a.loginId}의 휴대폰 등록을 지웁니다. 다음 로그인 때 QR 코드를 다시 찍어야 합니다. 본인이 맞는지 먼저 확인하세요.`, null) === null) return false;
        await api('POST', `/accounts/${a.adminId}/reset-two-factor`);
        say(a.loginId + '의 2단계 인증을 초기화했습니다', true);
      }) : null] : a.removed ? ['이름을 지움'] : [
      button('다시 사용', async () => {
        const reason = await ask('다시 사용', `${a.loginId}(${a.name}) 계정을 다시 사용합니다.`);
        if (reason === null) return false;
        await api('POST', `/accounts/${a.adminId}/reactivate`, {reason});
        say(a.loginId + ' 계정을 다시 사용합니다', true);
      })];
    return row([a.loginId, a.name, el('td', {}, pick), (active ? '사용' : '중지') + (a.locked ? ' · 잠김' : ''), a.twoFactorRegistered ? '등록함' : '등록 전', time(a.lastLoginAt), el('td', {}, todo)]);
  }));
}

function issued(r, text) {
  const box = $('#issued');
  box.hidden = false;
  box.replaceChildren(el('b', {}, `${r.loginId}: ${text}`), el('p', {}, '임시 비밀번호 ', el('span', {className: 'secret'}, r.temporaryPassword)),
    el('p', {className: 'note'}, '지금만 보입니다. 본인에게 직접 알려 주세요. 첫 로그인 때 바꿔야 합니다.'), el('button', {onclick: () => { box.hidden = true; box.replaceChildren(); }}, '닫기'));
  box.scrollIntoView({block: 'center'});
}

$('#issue').addEventListener('submit', e => {
  e.preventDefault();
  act($('#issue button'), async () => {
    const r = await api('POST', '/accounts', {loginId: $('#loginId').value.trim(), name: $('#name').value, roleId: Number($('#role').value)});
    $('#issue').reset();
    say('');
    issued(r, '계정을 발급했습니다');
    await load();
  }).then(() => $('#msg').textContent && $('#msg').scrollIntoView({block: 'center'}));
});

(async () => {
  me = await header('관리자 계정');
  roles = (await api('GET', '/roles')).roles;
  $('#role').replaceChildren(el('option', {value: ''}, '고르기'), ...roles.filter(r => r.used).map(r => el('option', {value: r.roleId}, r.name)));
  await load();
})().catch(e => say(e.message));
