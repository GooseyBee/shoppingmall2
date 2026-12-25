// 관리자 역할과 권한 화면: 역할 켜기·끄기, 역할을 골라 메뉴 × 작업 권한을 바꿈
// me: 로그인한 나, data: 역할·메뉴·권한 목록, picked: 고른 역할 번호
let me, data, picked;

// 역할·권한 목록을 불러와(GET /roles) 처음엔 FULL이 아닌 첫 역할을 고르고 그림
async function load() {
  data = await api('GET', '/roles');
  picked = picked || (data.roles.find(r => r.code !== 'FULL') || data.roles[0]).roleId;
  draw();
}

// 역할 표(사용 켜기·끄기)와 고른 역할의 메뉴 × 작업 권한 체크 표를 그림. 전체 관리자만 고칠 수 있음
function draw() {
  const role = data.roles.find(r => r.roleId === picked), full = role.code === 'FULL', edit = me.full && !full;
  $('#roles').replaceChildren(...data.roles.map(r => {
    const used = el('input', {type: 'checkbox', checked: r.used, disabled: !me.full || r.code === 'FULL', 'aria-label': r.name + ' 사용'});
    used.onchange = () => act(used, async () => {
      try { await api('PUT', `/roles/${r.roleId}/used`, {used: used.checked}); } catch (e) { used.checked = !used.checked; throw e; }
      say(r.name + ' 역할을 ' + (used.checked ? '켰습니다' : '껐습니다'), true);
    });
    const tr = row([el('td', {}, el('button', {className: 'small', onclick: () => { picked = r.roleId; say(''); draw(); }}, r.code)), r.name, r.description, el('td', {className: 'center'}, used)]);
    if (r.roleId === picked) tr.className = 'pick';
    return tr;
  }));
  $('#title').textContent = role.name + ' 역할의 권한';
  $('#tasks').replaceChildren(el('tr', {}, el('th', {}, '메뉴 \\ 작업'), ['VIEW', 'EDIT', 'DELETE', 'DOWNLOAD'].map(t => el('th', {className: 'center'}, data.tasks[t]))));
  $('#menus').replaceChildren(...Object.entries(data.menus).map(([m, name]) => row([name, ...['VIEW', 'EDIT', 'DELETE', 'DOWNLOAD'].map(t => {
    const p = data.permissions.find(p => p.menuCode === m && p.taskCode === t);
    return el('td', {className: 'center'}, p && el('input', {type: 'checkbox', value: p.permissionId, title: p.name, 'aria-label': p.name,
      checked: full || role.permissionIds.includes(p.permissionId), disabled: !edit || (m === 'ADMIN' && t !== 'VIEW')}));
  })])));
  $('#saveBox').hidden = !edit;
}

// 권한 저장: 체크한 권한들을 사유와 함께 PUT /roles/{번호}/permissions
$('#save').onclick = () => act($('#save'), async () => {
  const permissionIds = [...document.querySelectorAll('#menus input:checked')].map(c => Number(c.value));
  const r = await api('PUT', `/roles/${picked}/permissions`, {permissionIds, reason: $('#reason').value});
  $('#reason').value = '';
  say(r.changed ? `권한 ${r.changed}개를 바꿨습니다` : '바뀐 권한이 없습니다', true);
  await load();
});

// 처음 열 때: 위쪽 메뉴를 그리고 불러옴
(async () => { me = await header('역할과 권한'); await load(); })().catch(e => say(e.message));
