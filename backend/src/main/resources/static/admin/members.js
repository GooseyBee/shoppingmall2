// 관리자 회원 목록(5-17). 목록에는 이름·연락처를 넣지 않음(상세에서만)
// 고르기 칸(상태·등급)을 이미 채웠나
let ready = false;

// 조건(아이디·휴대전화·상태·등급·가입 기간)으로 회원을 쪽 단위로 불러와(GET /members) 표를 그림
async function load(page = 1) {
  const q = new URLSearchParams({page, loginId: $('#loginId').value.trim(), mobilePhone: $('#mobilePhone').value.replace(/\D/g, ''),
    status: $('#status').value, gradeId: $('#gradeId').value, from: $('#from').value, to: $('#to').value});
  for (const [k, v] of [...q]) if (v === '') q.delete(k);
  const r = await api('GET', '/members?' + q);
  if (!ready) {
    ready = true;
    $('#status').replaceChildren(...options(r.statuses, '모두'));
    $('#gradeId').replaceChildren(el('option', {value: ''}, '모두'), ...r.grades.map(g => el('option', {value: g.member_grade_id}, g.member_grade_name)));
  }
  $('#rows').replaceChildren(...r.rows.map(m => row([el('a', {href: 'member.html?id=' + m.member_id}, m.member_id), m.logins || '', m.member_grade_name,
    el('td', {className: m.member_status_code === 'SUSPENDED' ? 'late' : ''}, m.member_status_name), time(m.joined_at), time(m.last_login_at), m.order_count + '건'])));
  if (!r.rows.length) $('#rows').append(el('tr', {}, el('td', {colSpan: 7, className: 'center'}, '회원이 없습니다')));
  pager($('#pages'), r, load);
}

// 찾기: 첫 쪽부터 다시 불러옴
$('#find').addEventListener('submit', e => { e.preventDefault(); act($('#find button'), () => load(1)); });
// 처음 열 때: 위쪽 메뉴, 내려받기 단추를 붙이고 불러옴
(async () => {
  const me = await header('회원', 'MEMBER');
  downloadButton(me, 'MEMBER', '/members');
  await load();
})().catch(e => say(e.message));
