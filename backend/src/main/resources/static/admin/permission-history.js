// 관리자 권한변경이력 화면: 기간·대상 아이디로 누가 언제 권한을 바꿨는지 찾음
// 조건으로 권한변경이력을 쪽 단위로 불러와(GET /permission-history) 표를 그림
async function load(page = 1) {
  const r = await api('GET', '/permission-history?' + new URLSearchParams({from: $('#from').value, to: $('#to').value, targetLoginId: $('#target').value, page}));
  say('');
  $('#rows').replaceChildren(...r.rows.map(h => row([time(h.changedAt), r.types[h.typeCode], h.targetLoginId, h.targetRoleName, h.permissionName, h.reason, h.workerLoginId])));
  pager($('#pager'), r, p => load(p).catch(e => say(e.message)));
}
// 기간 기본값은 3년 전부터 오늘까지, 찾기를 누르면 불러옴
$('#from').value = day({years: 3});
$('#to').value = day();
$('#find').addEventListener('submit', e => { e.preventDefault(); act($('#find button'), load); });
// 처음 열 때: 위쪽 메뉴를 그리고 불러옴
(async () => { await header('권한변경이력'); await load(); })().catch(e => say(e.message));
