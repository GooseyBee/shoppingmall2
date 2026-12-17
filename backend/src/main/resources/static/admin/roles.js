let me, data, picked;

async function load() {
  data = await api('GET', '/roles');
  picked = picked || (data.roles.find(r => r.code !== 'FULL') || data.roles[0]).roleId;
  draw();
}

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

$('#save').onclick = () => act($('#save'), async () => {
  const permissionIds = [...document.querySelectorAll('#menus input:checked')].map(c => Number(c.value));
  const r = await api('PUT', `/roles/${picked}/permissions`, {permissionIds, reason: $('#reason').value});
  $('#reason').value = '';
  say(r.changed ? `권한 ${r.changed}개를 바꿨습니다` : '바뀐 권한이 없습니다', true);
  await load();
});

(async () => { me = await header('역할과 권한'); await load(); })().catch(e => say(e.message));
