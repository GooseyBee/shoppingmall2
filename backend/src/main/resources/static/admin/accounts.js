// 관리자 계정 화면: 계정 발급, 역할 바꾸기, 중지·다시 사용, 비밀번호·2단계 인증 초기화
// me: 로그인한 나, roles: 모든 역할 목록
let me, roles;

/** 역할 체크 칸. 꺼진 역할은 이미 맡은 것만 보임(빼기만 할 수 있음) */
const roleBoxes = mine => roles.filter(r => r.used || mine.includes(r.roleId)).map(r =>
  el('label', {className: 'check'}, el('input', {type: 'checkbox', value: r.roleId, checked: mine.includes(r.roleId)}), ' ' + r.name + ' '));
// 체크 칸 묶음에서 고른 역할 번호들
const picked = box => [...box.querySelectorAll('input:checked')].map(i => Number(i.value));

/** 역할 고르는 창. 취소하면 null */
function askRoles(a, mine) {
  return new Promise(done => {
    const box = el('div', {className: 'row'}, el('span', {}, ...roleBoxes(mine))), reason = el('textarea', {id: 'roleReason', maxLength: 1000}), warn = el('div', {className: 'msg bad'});
    const d = el('dialog', {}, el('h2', {}, '역할 바꾸기'), el('p', {}, `${a.loginId}(${a.name})이 맡을 역할을 모두 고르세요. 로그인해 있어도 바로 바뀝니다.`), box,
      el('label', {htmlFor: 'roleReason'}, '사유(없으면 비워 둠)'), reason, warn,
      el('div', {className: 'row'}, el('button', {className: 'main', onclick: () => {
        const now = picked(box);
        if (!now.length) { warn.textContent = '역할을 1개 이상 골라 주세요'; return; }
        if (now.length === mine.length && now.every(r => mine.includes(r))) { warn.textContent = '바뀐 역할이 없습니다'; return; }
        d.close('ok');
      }}, '확인'), el('button', {onclick: () => d.close('')}, '취소')));
    d.addEventListener('close', () => { d.remove(); done(d.returnValue === 'ok' ? {roleIds: picked(box), reason: reason.value.trim()} : null); });
    document.body.append(d);
    d.showModal();
  });
}

// 계정 목록을 불러와(GET /accounts) 표를 그림. 줄마다 상태에 맞는 단추(역할 바꾸기·중지·비밀번호 초기화·2단계 인증 초기화·다시 사용)
async function load() {
  const list = await api('GET', '/accounts');
  $('#count').textContent = list.length + '명';
  $('#rows').replaceChildren(...list.map(a => {
    const active = a.statusCode === 'ACTIVE', self = a.adminId === me.adminId;
    // button: 누르면 work를 하고(false를 돌려주면 그만둠) 목록을 다시 불러오는 단추
    const button = (text, work) => { const b = el('button', {className: 'small', onclick: () => act(b, async () => { if (await work() !== false) await load(); })}, text); return b; };
    const names = a.roles.map(r => r.name).join(', ');
    const change = active && !self && button('바꾸기', async () => {
      const mine = a.roles.map(r => r.roleId), next = await askRoles(a, mine);
      if (!next) return false;
      await api('PUT', `/accounts/${a.adminId}/roles`, next);
      say(`${a.loginId}의 역할을 바꿨습니다: ${names} → ${roles.filter(r => next.roleIds.includes(r.roleId)).map(r => r.name).join(', ')}`, true);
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
    return row([a.loginId, a.name, el('td', {}, names + ' ', change || ''), (active ? '사용' : '중지') + (a.locked ? ' · 잠김' : ''), a.twoFactorRegistered ? '등록함' : '등록 전', time(a.lastLoginAt), el('td', {}, todo)]);
  }));
}

// 발급·초기화한 임시 비밀번호를 한 번만 보여 주는 칸
function issued(r, text) {
  const box = $('#issued');
  box.hidden = false;
  box.replaceChildren(el('b', {}, `${r.loginId}: ${text}`), el('p', {}, '임시 비밀번호 ', el('span', {className: 'secret'}, r.temporaryPassword)),
    el('p', {className: 'note'}, '지금만 보입니다. 본인에게 직접 알려 주세요. 첫 로그인 때 바꿔야 합니다.'), el('button', {onclick: () => { box.hidden = true; box.replaceChildren(); }}, '닫기'));
  box.scrollIntoView({block: 'center'});
}

// 계정 발급: 아이디·이름·역할로 POST /accounts 뒤 임시 비밀번호를 보여 줌
$('#issue').addEventListener('submit', e => {
  e.preventDefault();
  act($('#issue button'), async () => {
    const r = await api('POST', '/accounts', {loginId: $('#loginId').value.trim(), name: $('#name').value, roleIds: picked($('#roles'))});
    $('#issue').reset();
    say('');
    issued(r, '계정을 발급했습니다');
    await load();
  }).then(() => $('#msg').textContent && $('#msg').scrollIntoView({block: 'center'}));
});

// 처음 열 때: 위쪽 메뉴를 그리고 역할 목록을 불러와 발급 칸·계정 목록을 채움
(async () => {
  me = await header('관리자 계정관리');
  roles = (await api('GET', '/roles')).roles;
  $('#roles').replaceChildren(...roleBoxes([]));
  await load();
})().catch(e => say(e.message));
