// 관리자 화면 공통. 서버에서 온 글은 모두 글자로만 넣는다(innerHTML을 쓰지 않음: 로그인 실패 아이디처럼 남이 넣은 글이 화면에서 실행되지 않게)
// $: 화면에서 고른 것 하나 찾기(document.querySelector 줄임)
const $ = s => document.querySelector(s);

// 화면 요소 만들기: 태그 이름, 속성, 안에 넣을 것(글자는 글자로만 넣음)을 받아 요소를 돌려줌
function el(tag, props = {}, ...kids) {
  const e = document.createElement(tag);
  for (const [k, v] of Object.entries(props)) k in e ? e[k] = v : e.setAttribute(k, v);
  e.append(...kids.flat(Infinity).filter(k => k !== null && k !== undefined && k !== false).map(k => k instanceof Node ? k : String(k)));
  return e;
}

/** 상품 사진 작은 그림. 주소가 열리지 않으면(예: 설계 예시 주소 img.example.com) 깨진 그림 대신 빈 회색 칸 ◆ */
const thumb = (url, cls) => el('img', {src: url, alt: '', className: cls, onerror: e => e.target.replaceWith(el('span', {className: cls + ' noimg', title: '사진을 불러오지 못함'}))});

const lastQuery = {};   // 목록마다 마지막으로 찾은 조건(내려받기가 같은 조건을 씀)
// 관리자 서버 부르기: /api/admin 아래 주소로 보내고 답을 돌려줌. 로그인·비밀번호 변경이 필요하면 로그인 화면으로 보내고, 실패하면 오류를 던짐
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

// 안내 글을 #msg 칸(또는 box)에 보여 주고 오른쪽 아래 알림도 띄움
function say(text, good = false, box = $('#msg')) {
  box.className = 'msg ' + (good ? 'good' : 'bad');
  box.textContent = text;
  if (text) toast(text, good);
}

/** 오른쪽 아래에 잠깐 뜨는 알림(화면 위쪽 글은 그대로 남음) */
function toast(text, good = true) {
  let wrap = $('#toasts');
  if (!wrap) document.body.append(wrap = el('div', {id: 'toasts', role: 'status', 'aria-live': 'polite'}));
  const t = el('div', {className: 'toast ' + (good ? 'good' : 'bad')}, good ? '✓ ' : '! ', text);
  wrap.append(t);
  setTimeout(() => t.classList.add('bye'), good ? 2600 : 5000);
  setTimeout(() => t.remove(), good ? 3000 : 5400);
}

/** 단추를 누르는 동안 두 번 눌리지 않게 하고, 오류는 화면에 보여 줌 */
async function act(button, work, box) {
  button.disabled = true;
  try { await work(); } catch (e) { say(e.message, false, box); } finally { button.disabled = false; }
}

// time: 서버 날짜를 '년-월-일 시:분'으로, day: 오늘(back.years만큼 앞) 날짜를 '년-월-일'로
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
// facts: [이름, 값] 목록을 표로(빈 값은 뺌), row: 칸 목록을 표의 한 줄로, options: {값: 이름}을 고르기 칸 항목으로
const facts = list => el('table', {className: 'facts'}, el('tbody', {}, list.filter(([, v]) => v !== null && v !== undefined && v !== '').map(([k, v]) => el('tr', {}, el('th', {}, k), el('td', {}, v)))));
const row = cells => el('tr', {}, cells.map(c => c instanceof HTMLTableCellElement ? c : el('td', {}, c ?? '')));
const options = (map, first) => [first && el('option', {value: ''}, first), ...Object.entries(map).map(([v, t]) => el('option', {value: v}, t))];

/**
 * 왼쪽 메뉴: 대분류 띠 + 옆 칸(중분류 > 메뉴). 위 줄은 '대분류 › 중분류 › 메뉴' 경로.
 * 2026-12-27 사용자 "카페24 관리자페이를 그대로 복제하지는 말되 비슷하게": 카페24 도움말이 메뉴를 '대분류 > 중분류 > 메뉴'로 안내하는 구조만 따름 ◆.
 * 배치·색·아이콘·이름은 우리 것. 화면은 새로 만들지 않고 있던 30개를 옮겨 담음. 보기 권한이 있는 화면만 나옴(권한 규칙은 그대로).
 * [아이콘, 대분류, [[중분류(없으면 null), [[화면, 이름, 필요한 권한]...]]...]]
 */
const NAV = [
  ['home', '대시보드', [[null, [['dashboard', '대시보드', null], ['todo', '오늘 할 일', null]]]]],
  ['spark', 'AI 운영센터', [[null, [['operations', 'AI 에이전트', 'ADMIN'], ['mystery', '미스터리 쇼퍼', 'ADMIN']]],   // 미스터리 쇼퍼: 배포 검증 기록 보기 전용(2026-12-28)   // 2026-12-28 사용자: 큰 메뉴로 따로
    ['에이전트', [['agent?code=RECONCILE', '거래 정합성 감사관', 'ADMIN'], ['agent?code=SECURITY', 'AI 보안 관제관', 'ADMIN'], ['agent?code=GOVERNANCE', 'AI 행동 감사관', 'ADMIN'],
      ['agent?code=RECOVERY', '주문 복구', 'ADMIN'], ['agent?code=INCIDENT', '장애 원인 분석', 'ADMIN'], ['agent?code=PRIVACY', '개인정보 보호', 'ADMIN'],
      ['agent?code=RELEASE', '배포 안전 검증', 'ADMIN'], ['agent?code=TWIN', '디지털 트윈', 'ADMIN']]]]],   // 2026-12-28 사용자: 에이전트마다 하위 메뉴(이름은 /agents와 같게)
  ['truck', '주문', [['주문 관리', [['orders', '주문 목록', 'ORDER']]],
    ['배송 관리', [['shipping', '출고 대상', 'DELIVERY'], ['deliveries', '송장', 'DELIVERY'], ['issues', '배송 문제', 'DELIVERY']]],
    ['취소·교환·반품·환불', [['returns', '반품·교환', 'RETURN'], ['refunds', '환불 처리', 'PAYMENT']]]]],
  ['box', '상품', [['상품 관리', [['products', '상품 목록', 'PRODUCT'], ['product', '상품 등록', 'PRODUCT:EDIT']]],
    ['진열', [['display', '카테고리·기획전', 'DISPLAY']]], ['재고', [['stock', '재고 목록', 'STOCK']]]]],
  ['people', '고객', [[null, [['members', '회원 목록', 'MEMBER'], ['consultations', '상담·1:1 문의', 'INQUIRY']]]]],
  ['board', '게시판', [[null, [['inquiries', '상품 문의', 'INQUIRY'], ['reviews', '후기', 'INQUIRY'], ['faqs', 'FAQ', 'INQUIRY']]]]],
  ['chart', '통계', [
    [null, [['stats', '통계 개요', ['PAYMENT', 'ORDER', 'RETURN', 'MEMBER']]]],
    ['매출 분석', [
      ['stats?view=sales', '기간별 매출', 'PAYMENT'], ['stats?view=methods', '결제 수단별 매출', 'PAYMENT'],
      ['stats?view=orders', '주문·객단가', 'ORDER'], ['stats?view=channel', '기기별 주문', 'ORDER'],
      ['stats?view=source', '구매 경로별 주문', 'ORDER']]],
    ['상품 분석', [
      ['stats?view=products', '판매 상품 순위', 'ORDER'], ['stats?view=category', '판매 분류 순위', 'ORDER'],
      ['stats?view=options', '판매 옵션 순위', 'ORDER'], ['stats?view=maker', '제조사 순위', 'ORDER'],
      ['stats?view=canceled', '취소 상품 순위', 'ORDER'], ['stats?view=claims', '반품·교환 상품', 'RETURN'],
      ['stats?view=returns', '반품·교환 사유', 'RETURN']]],
    ['관심 상품 분석', [
      ['stats?view=cart', '장바구니 순위', 'PRODUCT'], ['stats?view=cartOptions', '장바구니 상세', 'PRODUCT'],
      ['stats?view=wishlist', '관심 상품 순위', 'PRODUCT'], ['stats?view=likes', '좋아요 순위', 'PRODUCT']]],
    ['고객 분석', [
      ['stats?view=weekday', '요일별 주문', 'ORDER'], ['stats?view=hour', '시간대별 주문', 'ORDER'],
      ['stats?view=zone', '배송 권역별 주문', 'ORDER'], ['stats?view=buyer', '회원·비회원 주문', 'ORDER'],
      ['stats?view=members', '회원 가입 추이', 'MEMBER'], ['stats?view=grade', '회원 등급 분포', 'MEMBER'],
      ['stats?view=points', '적립금 변동', 'MEMBER']]]
  ]],
  ['gear', '설정', [['운영 기준', [['order-policy', '주문 기준', 'ORDER'], ['payment-policy', '결제 기한', 'PAYMENT'], ['return-policy', '반품·교환 기준', 'RETURN'],
    ['delivery-policy', '배송비·지역', 'DELIVERY'], ['carriers', '택배사', 'DELIVERY'], ['grades', '등급 기준', 'MEMBER'], ['point-policy', '적립금 기준', 'MEMBER']]],
    ['관리자', [['accounts', '관리자 계정관리', 'FULL'], ['roles', '역할과 권한', 'ADMIN'], ['permission-history', '권한변경이력', 'ADMIN'], ['access-log', '접속기록', 'ADMIN']]]]]
];
/** 화면 하나씩 펼친 목록: {p 화면, t 이름, need 권한, cat 대분류, sub 중분류} */
/** 화면 키 → 주소. 'agent?code=TWIN'처럼 물음표가 있으면 그 뒤를 주소 뒤에 붙임 */
const pageHref = p => p.includes('?') ? `/admin/${p.replace('?', '.html?')}` : `/admin/${p}.html`;
const PAGES = NAV.flatMap(([, cat, subs]) => subs.flatMap(([sub, items]) => items.map(([p, t, need]) => ({p, t, need, cat, sub}))));
/** 역할 코드 → 꼬리표 글자(admin_role 이름과 같음) */
const ROLE_NAME = {FULL: '전체 관리', PRODUCT: '상품', CS: '상담', SHIPPING: '출고', NONE: '역할 없음'};
/** 상세 화면 → 메뉴에서 밝힐 목록 화면 */
const PARENT_PAGE = {order: 'orders', delivery: 'deliveries', return: 'returns', member: 'members', 'stock-item': 'stock', agent: 'operations'};
/** 화면마다 '여기서 하는 일' 한 줄 */
const HELP = {
  operations: '내 실행 기록과 근거를 확인합니다. 분석은 로컬 규칙으로 실행하며 외부 AI를 호출하지 않습니다.',
  dashboard: '매출·주문·회원 그래프와 매출 요약, 주문 처리 현황을 먼저 봅니다. 처리할 일은 \'오늘 할 일\'에 있습니다.',
  mystery: '배포 전에 가상 고객이 지금 버전과 새 버전에서 똑같이 쇼핑해 본 결과입니다. 기록 보기 전용이고, 실행은 배포 단계에서 합니다.',
  todo: '지금 처리할 일과 메뉴별 건수를 봅니다. 빨간 숫자는 처리할 일이고, 누르면 그 목록으로 갑니다.',
  stats: '기간을 고르면 매출·주문·많이 팔린 상품·반품·회원을 그림으로 봅니다. 막대나 점에 마우스를 올리면 숫자가 나옵니다.',
  orders: '주문을 찾고, 주문번호를 눌러 상세에서 취소·메모·결제 보류를 합니다.',
  order: '주문 한 건의 상품·결제·배송·이력을 봅니다. 출고 전이면 아래에서 바로 취소할 수 있습니다.',
  shipping: '보낼 주문을 고르고 송장을 만듭니다. 결제 보류 중인 주문은 나오지 않습니다.',
  deliveries: '만든 송장을 찾고 출고·배송 상태를 봅니다.', delivery: '송장 한 건의 상품과 진행 상태를 봅니다.',
  issues: '분실·파손·주소 오류 같은 배송 문제를 적고 처리합니다.',
  returns: '손님이 낸 반품·교환 신청을 단계별로 처리합니다(신청 → 도착 → 검수 → 완료).', return: '반품·교환 한 건을 다음 단계로 넘깁니다.',
  refunds: '돌려줄 돈을 처리합니다. 기한이 지났거나 실패한 환불부터 보세요.',
  products: '상품을 찾고, 이름을 눌러 수정합니다. 새 상품은 왼쪽 메뉴의 \u2018상품 등록\u2019에서.',
  product: '기본 정보 → 단품(색·사이즈) → 가격 → 사진 → 판매 시작 순서로 채웁니다. 빠진 것은 판매 시작 전에 알려 줍니다.',
  display: '쇼핑몰 메뉴(카테고리)와 기획전을 만들고, 그 안에 상품을 넣고 순서를 바꿉니다.',
  stock: '단품별 재고를 봅니다. 모자라거나 알림 수량 아래인 것만 골라 볼 수 있습니다.', 'stock-item': '단품 한 개의 재고를 넣거나 빼고 이력을 봅니다.',
  members: '회원을 찾고 상세에서 등급·상태를 봅니다.', member: '회원 한 명의 정보와 주문·적립금·등급 이력을 봅니다.',
  consultations: '전화·1:1 문의를 적고 답합니다.', inquiries: '상품 화면에 올라온 질문에 답합니다.', reviews: '후기를 보고 필요하면 숨깁니다.',
  faqs: '쇼핑몰 FAQ를 쓰고 고칩니다. 답의 {자리}는 지금 정책 값으로 바뀌어 보입니다. 고치면 비슷한 질문 찾기에도 바로 반영됩니다.',
  'order-policy': '주문 관련 기준값을 바꿉니다. 바꾼 뒤에 들어오는 주문부터 적용됩니다.', 'payment-policy': '입금 기한 같은 결제 기준을 바꿉니다.',
  'return-policy': '반품·교환을 받을 수 있는 기간과 비용 기준을 바꿉니다.', 'delivery-policy': '배송비와 추가 배송비 지역을 관리합니다.',
  'point-policy': '기본 적립률, 적립금 사용 한도, 소멸 기간을 바꿉니다.', carriers: '쓰는 택배사를 관리합니다.', grades: '회원 등급과 등급별 기준을 봅니다.',
  accounts: '관리자 계정을 만들고 잠금을 풉니다.', roles: '역할마다 어떤 메뉴에서 무엇을 할 수 있는지 정합니다.',
  'permission-history': '누가 언제 권한을 바꿨는지 봅니다.', 'access-log': '관리자가 무엇을 보고 바꿨는지 기록을 봅니다.'
};

/** 메뉴 찾기에서 함께 맞춰 볼 비슷한 말 */
const ALIAS = {
  dashboard: '홈 첫화면 대시보드 요약 통계 그래프', todo: '오늘 할일 처리할 일 업무 건수', mystery: '미스터리쇼퍼 가상고객 배포검증 shadow 섀도 블록', stats: '통계 매출 리포트 분석 그래프 차트 판매량 순위 베스트', orders: '주문조회 결제 취소 주문서', shipping: '출고 발송 포장 송장만들기', deliveries: '운송장 택배 배송조회',
  issues: '분실 파손 오배송 주소오류 배송사고', returns: '반품 교환 회수 검수', refunds: '환불 돈 돌려주기 계좌', products: '상품조회 상품수정 가격',
  product: '새상품 상품추가 등록', display: '카테고리 메뉴 기획전 진열 전시 노출', stock: '재고 입고 수량 품절',
  members: '회원조회 고객 손님', consultations: '상담 문의 전화 1대1 cs', inquiries: '상품문의 질문 qna', reviews: '후기 리뷰 별점', faqs: 'faq 자주묻는질문 도움말 질문답변',
  'order-policy': '주문설정', 'payment-policy': '입금기한 결제설정 가상계좌', 'return-policy': '반품기간 교환비용', 'delivery-policy': '배송비 도서산간 제주 추가배송비',
  'point-policy': '적립금 포인트 적립률 마일리지 소멸 사용한도', carriers: '택배사 운송사', grades: '등급 vip 멤버십', accounts: '계정 직원 비밀번호 잠금', roles: '권한 역할', 'permission-history': '권한기록', 'access-log': '로그 기록 감사'
};

// 왼쪽 메뉴 묶음 아이콘(SVG)을 이름으로 만들어 돌려줌
function icon(name) {
  const paths = {
    home: 'M3 11l9-7 9 7v9a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z',
    truck: 'M3 6h11v10H3zM14 10h4l3 3v3h-7zM7 19a2 2 0 1 0 0-.01M17 19a2 2 0 1 0 0-.01',
    box: 'M3 7l9-4 9 4v10l-9 4-9-4zM3 7l9 4 9-4M12 11v10',
    people: 'M9 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM2 21c0-4 3-6 7-6s7 2 7 6M17 11a3 3 0 1 0 0-6M22 21c0-3-2-5-5-5',
    gear: 'M12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM19 12l2-1-2-4-2 1-2-2V4h-4v2L9 8 7 7 5 11l2 1v2l-2 1 2 4 2-1 2 2v2h4v-2l2-2 2 1 2-4-2-1z',
    shield: 'M12 3l8 3v6c0 5-4 8-8 9-4-1-8-4-8-9V6z',
    board: 'M4 4h16v12H8l-4 4zM8 8h8M8 12h5',
    chart: 'M4 20V4M4 20h16M8 16v-5M12 16V8M16 16v-3',
    menu: 'M4 6h16M4 12h16M4 18h16',
    spark: 'M12 3l1.8 5.2L19 10l-5.2 1.8L12 17l-1.8-5.2L5 10l5.2-1.8zM19 15l.8 2.2L22 18l-2.2.8L19 21l-.8-2.2L16 18l2.2-.8z'
  };
  const ns = 'http://www.w3.org/2000/svg', svg = document.createElementNS(ns, 'svg'), path = document.createElementNS(ns, 'path');
  svg.setAttribute('viewBox', '0 0 24 24'); svg.setAttribute('aria-hidden', 'true'); svg.setAttribute('class', 'ico');
  path.setAttribute('d', paths[name]); svg.append(path);
  return svg;
}

/** AI 관리자 도우미(에이전트 구현 플랜 4단계 ◆): 켜져 있으면 오른쪽 아래 단추. 도구마다 서버가 메뉴 권한을 다시 확인하고 접속기록을 남김 */
async function attachAgent(me) {
  const st = await api('GET', '/agent/status').catch(() => null);
  if (!st || !st.enabled) return;
  await new Promise((ok, no) => document.head.append(el('script', {src: '/shop/agent.js', onload: ok, onerror: no}))).catch(() => null);
  if (!window.oraeAgent) return;
  const open = window.oraeAgent({base: '/api/admin/agent', title: 'AI 업무 도우미', local: st.local, variant: 'admin',
    subtitle: '맡은 메뉴만 답하고, 바꾸는 일은 승인 뒤 실행',
    // 예시 단추는 그 일을 할 권한이 있을 때만(권한 없는 일은 어차피 거절됨: 제7차 점검 13번) ◆
    examples: [['오늘 할 일', '오늘 할 일', null], ['재고 부족', '재고 부족', 'STOCK:VIEW'], ['주문 찾기', '주문 20261125-7K3F9Q', 'ORDER:VIEW'],
      ['적립금 조정', 'user05 적립금 1000원', 'MEMBER:EDIT']].filter(([, , n]) => !n || !me || me.full || me.permissions.includes(n)).map(([l, t]) => [l, t]),
    intro: '안녕하세요. 오늘 할 일 건수, 주문 찾기, 재고 부족 단품을 바로 알려 드립니다. 적립금 조정처럼 바꾸는 일은 승인 카드에서 허락하신 뒤에 진행합니다.'});
  // 단추: 반짝 아이콘 + 글자(2026-12-25 ◆)
  const spark = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
  spark.setAttribute('viewBox', '0 0 24 24'); spark.setAttribute('fill', 'currentColor'); spark.setAttribute('aria-hidden', 'true');
  spark.innerHTML = '<path d="M12 2l1.9 5.6L19.5 9.5l-5.6 1.9L12 17l-1.9-5.6L4.5 9.5l5.6-1.9z"/><path d="M19 15l.8 2.2L22 18l-2.2.8L19 21l-.8-2.2L16 18l2.2-.8z"/>';
  document.body.append(el('button', {type: 'button', className: 'agent-open', 'aria-label': 'AI 업무 도우미 열기', title: 'AI 업무 도우미', onclick: open}, spark, 'AI 도우미'));
}

// 모든 관리자 화면 위쪽을 그림: 내 정보(GET /auth/me)를 불러와 권한에 맞는 왼쪽 메뉴·메뉴 찾기·지금 위치·로그아웃·화면 제목과 설명을 붙이고 내 정보를 돌려줌
async function header(title, area = 'ADMIN') {
  const me = await api('GET', '/auth/me');
  const can = need => need === null || me.full || (Array.isArray(need) ? need.some(m => me.permissions.includes(m + ':VIEW')) : need === 'FULL' ? false : need.includes(':') ? me.permissions.includes(need) : me.permissions.includes(need + ':VIEW'));
  const page = location.pathname.split('/').pop().replace('.html', '');
  const editing = page === 'product' && new URLSearchParams(location.search).has('id');
  const agentKey = page === 'agent' && 'agent?code=' + new URLSearchParams(location.search).get('code');   // 에이전트 화면은 그 에이전트 메뉴를 켬
  const statsKey = page === 'stats' && 'stats?view=' + new URLSearchParams(location.search).get('view');
  const here = statsKey && PAGES.some(x => x.p === statsKey) ? statsKey : editing ? 'products' : agentKey && PAGES.some(x => x.p === agentKey) ? agentKey : PARENT_PAGE[page] || page;
  const cur = PAGES.find(x => x.p === here) || null;
  const group = cur && cur.cat, sub = cur && cur.sub, label = cur && cur.t;
  // 대분류 띠(rail): 누르면 그 대분류의 첫 번째 하위 메뉴(보기 권한 있는 것 중) 화면으로 감(2026-12-28 사용자 요청)
  const cats = NAV.map(([ico, g, subs]) => [ico, g, subs.map(([s2, items]) => [s2, items.filter(([, , need]) => can(need))]).filter(([, items]) => items.length)]).filter(([, , subs]) => subs.length);
  let openCat = group && cats.some(c => c[1] === group) ? group : cats[0] && cats[0][1];
  const railBtns = new Map();
  const rail = el('nav', {className: 'rail', 'aria-label': '대분류'}, el('a', {className: 'brand', href: '/admin/dashboard.html', title: 'ORAE 관리자 대시보드'}, 'O'),
    cats.map(([ico, g, subs]) => {
      const first = subs[0][1][0][0];
      const b = el('a', {href: pageHref(first)}, icon(ico), el('span', {}, g));
      b.className = g === group ? 'on' : '';
      railBtns.set(g, b);
      return b;
    }));
  const nav = el('nav', {className: 'menu', 'aria-label': '관리자 메뉴'}, cats.map(([, g, subs]) => el('div', {className: 'cat', 'data-cat': g},
    el('div', {className: 'cattitle'}, g),
    subs.map(([s2, items]) => el('div', {className: 'grp'}, s2 && el('div', {className: 'gt'}, s2),
      items.map(([p, t]) => el('a', {href: pageHref(p), className: p === here ? 'on' : '', 'aria-current': p === here ? 'page' : 'false'}, t)))))));
  // showCat: 옆 칸에 대분류 하나만 보임. 띠에서 고른 것(밝힘)은 지금 화면의 대분류와 따로 표시
  function showCat(g, focus) {
    openCat = g;
    nav.querySelectorAll('.cat').forEach(c => { c.hidden = c.dataset.cat !== g; });
    railBtns.forEach((b, k) => b.classList.toggle('open', k === g));
    if (focus) { document.body.classList.add('menu-open'); const a = nav.querySelector(`.cat[data-cat="${g}"] a`); if (a) a.focus(); }
  }
  // 메뉴 찾기(사용자 "관리자페이지에 메뉴를 검색하는기능도 추가" ◆): 화면 이름·묶음·설명·비슷한 말로 걸러 냄. Enter = 첫 결과로, ⌘K·Ctrl+K = 찾기 칸으로
  const find = el('input', {type: 'search', className: 'menufind', placeholder: '메뉴 찾기 (⌘K)', 'aria-label': '메뉴 찾기', autocomplete: 'off'});
  const none = el('p', {className: 'menunone', hidden: true}, '맞는 메뉴가 없습니다');
  // norm: 비교용으로 소문자로 바꾸고 띄어쓰기·기호를 뺌, filter: 메뉴 찾기 글자에 맞는 메뉴만 보이고 그룹·'없음' 안내를 정리
  const norm = t => t.toLowerCase().replace(/[\s·:/()]/g, '');
  const filter = () => {
    const q = norm(find.value);
    let shown = 0;
    if (!q) { nav.querySelectorAll('.grp,.cat a').forEach(x => { x.hidden = false; x.classList.remove('hit'); }); showCat(openCat); none.hidden = true; return; }
    nav.querySelectorAll('.cat').forEach(c => { c.hidden = false; });
    nav.querySelectorAll('.grp').forEach(g => {
      const gt = g.closest('.cat').dataset.cat + (g.querySelector('.gt')?.textContent || '');
      let any = false;
      g.querySelectorAll('a').forEach(a => {
        const p = a.getAttribute('href').split('/').pop().replace('.html', '');
        const hit = !q || norm(gt + a.textContent + (HELP[p] || '') + (ALIAS[p] || '')).includes(q);
        a.hidden = !hit; a.classList.toggle('hit', !!q && hit);
        if (hit) { any = true; shown++; }
      });
      g.hidden = !any;
    });
    nav.querySelectorAll('.cat').forEach(c => { c.hidden = !c.querySelector('.grp:not([hidden])'); });
    none.hidden = shown > 0;
  };
  find.addEventListener('input', filter);
  find.addEventListener('keydown', e => {
    if (e.key === 'Enter') { const a = nav.querySelector('a:not([hidden])'); if (a) location.href = a.href; }
    if (e.key === 'Escape') { find.value = ''; filter(); find.blur(); }
  });
  document.addEventListener('keydown', e => {
    if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === 'k') { e.preventDefault(); document.body.classList.add('menu-open'); find.focus(); find.select(); }
  });
  if (here.startsWith('stats?')) requestAnimationFrame(() => nav.querySelector('a.on')?.scrollIntoView({block:'nearest'}));
  const panel = el('div', {className: 'panel'}, el('a', {className: 'brand', href: '/admin/dashboard.html'}, el('b', {}, 'ORAE'), el('span', {}, '관리자')), find, none, nav);
  const side = el('aside', {className: 'side'}, rail, panel);
  showCat(openCat);
  const out = el('button', {className: 'small ghost', onclick: () => act(out, async () => { await api('POST', '/auth/logout'); location.href = '/admin/login.html'; })}, '로그아웃');
  const burger = el('button', {className: 'burger', 'aria-label': '메뉴 열기', onclick: () => document.body.classList.toggle('menu-open')}, icon('menu'));
  const crumbs = el('div', {className: 'crumbs'}, burger, group && el('span', {}, group), sub && el('span', {}, sub), label && el('span', {}, label),
    (!label || title !== label) && PARENT_PAGE[page] || editing ? el('span', {className: 'now'}, title) : null);
  // 역할 꼬리표·색(2026-12-27 사용자 "권한레벨마다 페이지에 차별되는 ui" ◆). 권한 판단은 그대로 permissions, 이건 보이는 표시만
  const roles = (me.roles && me.roles.length ? me.roles : [me.full ? 'FULL' : 'NONE']);
  const lead = roles.includes('FULL') ? 'FULL' : roles[0];
  document.body.classList.add('role-' + lead);
  const tags = el('span', {className: 'roletags'}, roles.map(r => el('span', {className: 'roletag role-' + r}, ROLE_NAME[r] || r)));
  const top = el('div', {className: 'topbar'}, crumbs, el('div', {className: 'who'}, el('span', {className: 'avatar', 'aria-hidden': 'true'}, (me.name || '?').slice(0, 1)),
    el('span', {}, el('b', {}, me.name, ' ', el('small', {className: 'loginid'}, me.loginId)), tags), out));
  document.body.classList.add('has-side');
  document.body.prepend(side, top);
  attachAgent(me);
  const shown = PARENT_PAGE[page] || editing || !label ? title : label;
  document.title = `${shown} - ORAE 관리자`;
  // 칸이 많은 화면(4묶음 이상)은 위에 '바로 가기' 줄: 누르면 그 묶음으로 내려감
  const heads = [...document.querySelectorAll('main section.box > h2, main .box > h2')].filter(h => !h.closest('[hidden]'));
  heads.forEach((h, i) => { if (!h.id) h.id = 'part' + i; });
  const jump = heads.length >= 4 ? el('nav', {className: 'jump', 'aria-label': '이 화면 안 바로 가기'}, heads.map(h => el('a', {href: '#' + h.id}, h.textContent))) : null;
  // 보기 전용 띠: 이 화면 메뉴에 보기 권한만 있고 고치기 권한이 없을 때(고치는 단추는 화면마다 이미 숨김. 이유를 미리 알려 줌) ◆
  const need = cur ? cur.need : null;
  const menu = typeof need === 'string' && need !== 'FULL' && !need.includes(':') ? need : null;
  const viewOnly = menu && !me.full && me.permissions.includes(menu + ':VIEW') && !me.permissions.includes(menu + ':EDIT');
  const band = viewOnly ? el('p', {className: 'viewonly', role: 'note'}, el('b', {}, '보기 전용'),
    ` 이 화면에서는 볼 수만 있고 고칠 수 없습니다 (내 역할: ${me.roleName}). 고칠 일이 있으면 담당 관리자에게 요청해 주세요.`) : null;
  // 설명 접기: 처음 들어온 화면은 펼쳐 두고, 그 뒤로는 접힘. '?' 단추로 펼치고 접으며, 고른 상태는 이 브라우저에 기억 ◆
  let help = null, qbtn = null;
  if (HELP[page] && !here.startsWith('stats?')) {
    const key = 'admin.help.' + page, saved = localStorage.getItem(key);
    const openNow = saved === null ? true : saved === 'open';
    if (saved === null) localStorage.setItem(key, 'closed');
    help = el('p', {className: 'help', id: 'pagehelp', hidden: !openNow}, HELP[page]);
    qbtn = el('button', {type: 'button', className: 'qhelp', 'aria-controls': 'pagehelp', 'aria-expanded': String(openNow), title: '이 화면 설명 보기·접기',
      onclick: () => { help.hidden = !help.hidden; qbtn.setAttribute('aria-expanded', String(!help.hidden)); localStorage.setItem(key, help.hidden ? 'closed' : 'open'); }}, '?');
  }
  $('main').prepend(el('div', {className: 'pagehead'}, el('h1', {}, shown, qbtn), help, band, jump));
  // 목록 화면: '/'를 누르면 첫 찾기 칸으로
  document.addEventListener('keydown', e => {
    if (e.key !== '/' || /INPUT|TEXTAREA|SELECT/.test(document.activeElement.tagName)) return;
    const f = document.querySelector('main form input:not([type=hidden]), main .tools input');
    if (f) { e.preventDefault(); f.focus(); }
  });
  return me;
}

/** 상태 칸(머리글에 '상태'가 든 칸)의 글자를 색 있는 표시로. 뜻은 글자 그대로라 새 규칙 없음 ◆ */
const TONES = [['bad', /취소|실패|거절|반려|품절|중지|보류|잠김|정지|탈퇴|넘김|분실|파손|불가/], ['wait', /대기|준비|신청|접수|요청|처리 ?중|검수|도착|입금 ?전|예약/],
  ['go', /배송중|출고|진행|발송/], ['ok', /완료|판매중|확정|정상|사용|활성|답변/], ['off', /종료|만료|끝|숨김|미사용/]];
// 표에서 '상태' 머리글 아래 칸의 글자를 색 있는 표시(badge)로 바꿈. 한 번 바꾼 칸은 표시해 두고 다시 안 봄
function badgeCells(root) {
  root.querySelectorAll('td:not([data-b])').forEach(td => {
    td.dataset.b = '1';
    const t = td.textContent.trim();
    if (!t || t.length > 14 || td.children.length) return;
    const th = td.closest('table')?.querySelector(`thead th:nth-child(${td.cellIndex + 1})`);
    if (!th || !/상태|^결제$/.test(th.textContent.trim())) return;
    const tone = (TONES.find(([, re]) => re.test(t)) || ['plain'])[0];
    td.replaceChildren(el('span', {className: 'badge ' + tone}, t));
  });
}
// 화면에 새 줄이 생길 때마다 상태 칸 색 표시를 다시 함
new MutationObserver(() => badgeCells(document)).observe(document.documentElement, {childList: true, subtree: true});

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
    // ★4: 개인정보가 든 파일이라 사유를 받아 접속기록에 남김(고시 제8조 2항)
    const why = await ask('내려받기', '내려받은 파일에는 개인정보가 들어 있을 수 있습니다. 왜 내려받는지 적어 주세요. 접속기록에 남습니다.', '사유', true);
    if (why === null) return;
    const q = new URLSearchParams(lastQuery[listPath] || '');
    q.delete('page');
    q.set('reason', why);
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

/** 단계 탭(카페24·스마트스토어 관리자의 '단계별 메뉴' 참고, 2026-12-27 ◆). list: [[값, 이름, 묶음, 처리할 일이면 true]...], 값 ''은 전체.
 *  처리할 일 탭만 건수가 0이 아닐 때 빨갛게(끝난 단계 건수는 회색).
 *  count(값) → 건수 Promise. 묶음이 바뀌는 자리에 칸막이를 넣는다. 누르면 pick(값). 돌려주는 set(값)으로 밝힌 탭을 바꿈 */
function tabs(box, list, current, pick, count) {
  const btns = new Map();
  let prev = null;
  box.replaceChildren(...list.flatMap(([v, name, group, todo]) => {
    const n = el('span', {className: 'cnt'}, '…');
    const b = el('button', {type: 'button', role: 'tab', 'aria-selected': String(v === current), onclick: () => { set(v); pick(v); }}, name, n);
    btns.set(v, b);
    count(v).then(c => { n.textContent = c == null ? '–' : Number(c).toLocaleString(); if (todo && c > 0) n.classList.add('has'); }).catch(() => { n.textContent = '–'; });
    const out = prev !== null && group !== prev ? [el('span', {className: 'sep', 'aria-hidden': 'true'}), b] : [b];
    prev = group;
    return out;
  }));
  box.setAttribute('role', 'tablist');
  function set(v) { btns.forEach((b, k) => b.setAttribute('aria-selected', String(k === v))); }
  return set;
}

/** 기간 빠른 단추(cafe24 주문 조회의 '오늘·7일·1개월' 흐름을 참고, 2026-12-23).
 *  찾기 칸에 날짜 칸이 두 개(시작 ~ 끝) 있으면 그 뒤에 붙인다. 누르면 날짜를 넣고 바로 찾는다 */
document.querySelectorAll('form').forEach(form => {
  const d = form.querySelectorAll('input[type=date]');
  if (d.length !== 2 || form.querySelector('.seg')) return;   // 통계는 자기 빠른 단추가 있음
  const ymd = t => `${t.getFullYear()}-${String(t.getMonth() + 1).padStart(2, '0')}-${String(t.getDate()).padStart(2, '0')}`;
  const quick = [['오늘', 0, 0], ['7일', 6, 0], ['1개월', 0, 1], ['3개월', 0, 3]].map(([name, days, months]) =>
    el('button', {type: 'button', className: 'small', onclick: () => {
      const from = new Date();
      from.setMonth(from.getMonth() - months);
      from.setDate(from.getDate() - days);
      d[0].value = ymd(from); d[1].value = ymd(new Date());
      form.requestSubmit();
    }}, name));
  d[1].after(el('span', {className: 'quick'}, ...quick));
  // 이름표·날짜 두 칸·빠른 단추가 줄바꿈으로 갈라지지 않게 한 묶음으로
  const label = form.querySelector(`label[for="${d[0].id}"]`), range = el('span', {className: 'range'});
  if (!label || label.parentNode !== d[0].parentNode) return;
  label.before(range);
  while (range.nextSibling) { const n = range.nextSibling; range.append(n); if (n.classList?.contains('quick')) break; }
});

/** 상세 검색 접기(카페24 주문 조회처럼 자주 쓰는 칸만 먼저 보임 ◆): 찾기 칸 안의 .adv 묶음을 '상세 검색' 단추로 펼치고 접음. 값이 든 칸이 있으면 펼쳐 둠 */
document.querySelectorAll('form .adv').forEach(adv => {
  const filled = () => [...adv.querySelectorAll('input,select')].some(i => i.type === 'checkbox' ? i.checked : i.value);
  const b = el('button', {type: 'button', className: 'small ghost advbtn', 'aria-expanded': 'false', onclick: () => set(adv.hidden)}, '상세 검색 ▾');
  function set(open) { adv.hidden = !open; b.setAttribute('aria-expanded', String(open)); b.textContent = open ? '상세 검색 ▴' : '상세 검색 ▾'; }
  adv.before(b);
  set(filled());
  adv.addEventListener('change', () => { if (filled()) set(true); });
});
