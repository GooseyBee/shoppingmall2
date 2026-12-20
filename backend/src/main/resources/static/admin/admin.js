// 관리자 화면 공통. 서버에서 온 글은 모두 글자로만 넣는다(innerHTML을 쓰지 않음: 로그인 실패 아이디처럼 남이 넣은 글이 화면에서 실행되지 않게)
const $ = s => document.querySelector(s);

function el(tag, props = {}, ...kids) {
  const e = document.createElement(tag);
  for (const [k, v] of Object.entries(props)) k in e ? e[k] = v : e.setAttribute(k, v);
  e.append(...kids.flat(Infinity).filter(k => k !== null && k !== undefined && k !== false).map(k => k instanceof Node ? k : String(k)));
  return e;
}

const lastQuery = {};   // 목록마다 마지막으로 찾은 조건(내려받기가 같은 조건을 씀)
async function api(method, path, body) {
  if (method === 'GET' && path.includes('?')) lastQuery[path.split('?')[0]] = path.split('?')[1];
  const res = await fetch('/api/admin' + path, {method, headers: body ? {'Content-Type': 'application/json'} : {}, body: body && JSON.stringify(body)});
  const data = await res.json().catch(() => ({}));
  if (res.ok) return data;
  if (['ADMIN_LOGIN_REQUIRED', 'PASSWORD_CHANGE_REQUIRED'].includes(data.code) && !location.pathname.endsWith('/login.html')) {
    location.href = '/admin/login.html';
    return new Promise(() => {});
  }
  throw Object.assign(new Error(data.message || '처리하지 못했습니다(' + res.status + ')'), {code: data.code});
}

function say(text, good = false, box = $('#msg')) {
  box.className = 'msg ' + (good ? 'good' : 'bad');
  box.textContent = text;
}

/** 단추를 누르는 동안 두 번 눌리지 않게 하고, 오류는 화면에 보여 줌 */
async function act(button, work, box) {
  button.disabled = true;
  try { await work(); } catch (e) { say(e.message, false, box); } finally { button.disabled = false; }
}

const time = s => s ? String(s).replace('T', ' ').slice(0, 16) : '';
const day = (back = {}) => {
  const d = new Date();
  d.setFullYear(d.getFullYear() - (back.years || 0));
  return [d.getFullYear(), String(d.getMonth() + 1).padStart(2, '0'), String(d.getDate()).padStart(2, '0')].join('-');
};
/** 지금 시각을 datetime-local 칸에 넣을 모양으로 */
const minute = () => { const d = new Date(), two = n => String(n).padStart(2, '0'); return `${day()}T${two(d.getHours())}:${two(d.getMinutes())}`; };
/** 받는 곳 표. 비어 있는 칸은 뺀다 */
const address = o => [['받는 분', o.recipientName], ['휴대전화', o.recipientMobilePhone], ['전화', o.recipientPhone], ['주소', [o.postalCode && `(${o.postalCode})`, o.baseAddress, o.detailAddress].filter(Boolean).join(' ')], ['배송메시지', o.deliveryMessage]];
const facts = list => el('table', {className: 'facts'}, el('tbody', {}, list.filter(([, v]) => v !== null && v !== undefined && v !== '').map(([k, v]) => el('tr', {}, el('th', {}, k), el('td', {}, v)))));
const row = cells => el('tr', {}, cells.map(c => c instanceof HTMLTableCellElement ? c : el('td', {}, c ?? '')));
const options = (map, first) => [first && el('option', {value: ''}, first), ...Object.entries(map).map(([v, t]) => el('option', {value: v}, t))];

/** 위쪽 메뉴. 화면이 있는 메뉴만 누를 수 있다. area는 지금 화면의 메뉴 */
async function header(title, area = 'ADMIN') {
  const me = await api('GET', '/auth/me');
  const menus = {ORDER: '주문', PAYMENT: '결제', DELIVERY: '배송', RETURN: '반품', PRODUCT: '상품', DISPLAY: '전시', STOCK: '재고', MEMBER: '회원', INQUIRY: '상담', ADMIN: '관리자'};
  const can = m => me.full || me.permissions.includes(m + ':VIEW');
  const pages = {
    HOME: [['dashboard', '오늘 할 일', true]],
    ORDER: [['orders', '주문 목록', can('ORDER')], ['order-policy', '주문 기준', can('ORDER')]],
    PAYMENT: [['refunds', '환불 처리', can('PAYMENT')], ['payment-policy', '결제 기한', can('PAYMENT')]],
    RETURN: [['returns', '반품·교환', can('RETURN')], ['return-policy', '반품·교환 기준', can('RETURN')]],
    STOCK: [['stock', '재고 목록', can('STOCK')]],
    MEMBER: [['members', '회원 목록', can('MEMBER')], ['grades', '등급 기준', can('MEMBER')]],
    PRODUCT: [['products', '상품 목록', can('PRODUCT')], ['product', '상품 등록', me.full || me.permissions.includes('PRODUCT:EDIT')]],
    DISPLAY: [['display', '카테고리·기획전', can('DISPLAY')]],
    INQUIRY: [['consultations', '상담·1:1 문의', can('INQUIRY')], ['inquiries', '상품 문의', can('INQUIRY')], ['reviews', '후기', can('INQUIRY')]],
    DELIVERY: [['shipping', '출고 대상', can('DELIVERY')], ['deliveries', '송장', can('DELIVERY')], ['issues', '배송 문제', can('DELIVERY')], ['carriers', '택배사', can('DELIVERY')], ['delivery-policy', '배송비·지역', can('DELIVERY')]],
    ADMIN: [['accounts', '관리자 계정', me.full], ['roles', '역할과 권한', can('ADMIN')], ['permission-history', '권한변경이력', can('ADMIN')], ['access-log', '접속기록', can('ADMIN')]]
  };
  const out = el('button', {className: 'small', onclick: () => act(out, async () => { await api('POST', '/auth/logout'); location.href = '/admin/login.html'; })}, '로그아웃');
  document.body.prepend(el('header', {}, el('a', {className: 'logo', href: '/admin/dashboard.html'}, 'ADMIN'),
    el('nav', {}, Object.entries(menus).filter(([m]) => can(m)).map(([m, t]) => {
      const first = (pages[m] || []).find(p => p[2]);
      return first ? el('a', {href: `/admin/${first[0]}.html`, className: m === area ? 'on' : ''}, t) : el('span', {title: '준비 중'}, t);
    })),
    el('span', {className: 'who'}, `${me.name}(${me.roleName})`, out)));
  $('main').prepend(el('h1', {}, title), el('div', {className: 'sub'}, pages[area].filter(p => p[2]).map(([p, t]) =>
    el('a', {href: `/admin/${p}.html`, className: location.pathname.endsWith(`/${p}.html`) ? 'on' : ''}, t))));
  return me;
}

/** 사유를 묻는 창. 취소하면 null */
function ask(title, text, label = '사유', required = false) {
  return new Promise(done => {
    const input = el('textarea', {id: 'askText', maxLength: 1000}), warn = el('div', {className: 'msg bad'});
    const d = el('dialog', {}, el('h2', {}, title), text && el('p', {}, text), label && el('label', {htmlFor: 'askText'}, label + (required ? '(꼭 적어야 함)' : '(없으면 비워 둠)')), label && input, warn,
      el('div', {className: 'row'}, el('button', {className: 'main', onclick: () => {
        if (required && !input.value.trim()) { warn.textContent = label + '를 적어 주세요'; return; }
        d.returnValue = 'ok'; d.close('ok');
      }}, '확인'), el('button', {onclick: () => d.close('')}, '취소')));
    d.addEventListener('close', () => { d.remove(); done(d.returnValue === 'ok' ? input.value.trim() : null); });
    document.body.append(d);
    d.showModal();
  });
}

/** 내려받기 단추(권한 메뉴 × DOWNLOAD, D277). 권한이 없으면 만들지 않음. 화면에서 마지막으로 찾은 조건 그대로, 모든 쪽을 CSV로 ◆ */
function downloadButton(me, menu, listPath, place = $('#pages')) {
  if (!(me.full || me.permissions.includes(menu + ':DOWNLOAD'))) return;
  const b = el('button', {type: 'button', className: 'small', onclick: () => act(b, async () => {
    const q = new URLSearchParams(lastQuery[listPath] || '');
    q.delete('page');
    const res = await fetch('/api/admin' + listPath + '/download?' + q);
    if (!res.ok) { const d = await res.json().catch(() => ({})); throw new Error(d.message || '내려받지 못했습니다(' + res.status + ')'); }
    const name = decodeURIComponent((res.headers.get('Content-Disposition') || '').split("filename*=UTF-8''")[1] || 'download.csv');
    const a = el('a', {href: URL.createObjectURL(await res.blob()), download: name});
    a.click();
    URL.revokeObjectURL(a.href);
  })}, '내려받기(CSV)');
  place.after(el('div', {className: 'tools'}, b));
}

/** 쪽 이동 단추 */
function pager(box, r, go) {
  const last = Math.max(1, Math.ceil(r.total / r.pageSize));
  box.replaceChildren(el('button', {disabled: r.page <= 1, onclick: () => go(r.page - 1)}, '이전'), ` ${r.page} / ${last}쪽 · 모두 ${r.total}줄 `,
    el('button', {disabled: r.page >= last, onclick: () => go(r.page + 1)}, '다음'));
}
