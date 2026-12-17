async function load(page = 1) {
  const r = await api('GET', '/permission-history?' + new URLSearchParams({from: $('#from').value, to: $('#to').value, targetLoginId: $('#target').value, page}));
  say('');
  $('#rows').replaceChildren(...r.rows.map(h => row([time(h.changedAt), r.types[h.typeCode], h.targetLoginId, h.targetRoleName,
    h.changedRoleName ? `${h.previousRoleName || ''} → ${h.changedRoleName}` : '', h.permissionName, h.reason, h.workerLoginId])));
  pager($('#pager'), r, p => load(p).catch(e => say(e.message)));
}
$('#from').value = day({years: 3});
$('#to').value = day();
$('#find').addEventListener('submit', e => { e.preventDefault(); act($('#find button'), load); });
(async () => { await header('권한변경이력'); await load(); })().catch(e => say(e.message));
