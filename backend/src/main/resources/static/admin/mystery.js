// 미스터리 쇼퍼 기록 화면(2026-12-28 사용자 요청: "실행 단추 없이, 문서에 있는 회차 결과만 보여 주는 화면").
// 쇼퍼 코드는 실험 브랜치 exp/zero-downtime(deploy/zdd/bin/mystery_shopper.py)에 있고 이 서버에는 없음. 그래서 API 없이
// 문서 docs/implementation/무중단배포/미스터리쇼퍼/README.md(2026-12-27 회차)의 숫자를 그대로 옮겨 보여 줌. 문서가 바뀌면 여기도 같이 고침
const SOURCE = 'docs/implementation/무중단배포/미스터리쇼퍼/README.md · 2026-12-27 회차 · 실험 커밋 57c10d0 · 042bd83 · b21be13';
const FLOW = ['IDLE', 'BUILDING', 'WARMING_UP', 'SHADOWING', 'VALIDATING', 'CANARY 1·10·50%', 'ACTIVE'];
const FLOW_NOTE = {SHADOWING: '응답 비교', VALIDATING: '기준 + 미스터리 쇼퍼'};
const SHOPPERS = [
  ['둘러보기', '분류 → 상품 상세 → 금액 미리 보기', '응답 정상'],
  ['첫 주문(비회원)', '미리 보기 → 약관 → 주문 → 주문 조회', '미리 본 금액 = 주문 금액 = DB 금액, 잡아 둔 재고 +1'],
  ['변심 고객', '약관 → 주문 → 입금 전 취소 → 주문 조회', '상태 모두 CANCELED, 취소 이력 정확히 1줄, 잡아 둔 재고 원래대로'],
  ['마지막 재고 경쟁', '6명이 동시에 주문, 남은 수량 3개', '성공 3, 나머지 409 거절(서버 오류 없음), 잡아 둔 수 ≤ 재고'],
  ['주문 버튼 두 번', '같은 요청키로 주문을 동시에 2번', '둘 다 성공하고 같은 주문, 요청키 하나에 주문 1건, 잡아 둔 재고 +1']
];
// [회차, A, B, 응답 비교, 판정, 다른 값·규칙 위반, 결과]
const ROUNDS = [
  ['M4 정상', 'v19', 'v19', '-', 'PASS', '규칙 A 26/26 · B 26/26, 다른 값 0', '정상'],
  ['M5 금액 100원 결함', 'v19', 'v19-bad-price', '-', 'BLOCK', '미리 보기 금액 A 170,100원 / B 170,000원. B 안에서도 미리 본 금액 170,000 ≠ 주문 금액 170,100. HTTP는 모두 200', '결함 발견'],
  ['M6 결함 내린 뒤 다시', 'v19', 'v19', '-', 'PASS', '다른 값 0 (이어서 M7도 PASS)', '정상'],
  ['배포 v19-bad-price', 'blue v19', 'v19-bad-price', '1,203건 모두 일치', 'BLOCK', '미리 보기 금액 A 170,100 / B 170,000', '배포 보류, blue v19 그대로'],
  ['배포 v19', 'blue v19', 'v19', '기준 통과', 'PASS', '-', 'Canary 1 → 10 → 50% → green v19(약 3분)'],
  ['M8 기준(새 가상 고객 포함)', 'v20', 'v20', '-', 'PASS', '33/33 · 33/33', '정상'],
  ['배포 v21-cancel-noop', 'blue v20', 'v21-cancel-noop', '기록 못 남김', 'BLOCK', '취소 뒤 상태 PENDING, 취소 이력 0줄, 잡아 둔 재고 3 → 4', '배포 보류, blue v20 그대로'],
  ['배포 v21-stock-double', 'blue v20', 'v21-stock-double', '4,721건 중 4,720건 일치, 불일치 0', 'BLOCK', '잡아 둔 재고: 첫 주문 4 → 6, 변심 6 → 7, 두 번 누르기 7 → 9', '배포 보류, blue v20 그대로'],
  ['배포 v21', 'blue v20', 'v21', '기준 통과', 'PASS', '-', 'Canary 1 → 10 → 50% → green v21'],
  ['같은 정상 빌드 15번', 'v21', 'v21', '-', 'PASS', '15/15, 회차마다 66/66', '잘못 막은 것 0']
];
const LIMITS = [
  'AI는 아직 쓰지 않음: 계획은 사람이 정한 고정 계획, 판정은 모두 코드. 계획을 고정해야 두 버전을 비교할 수 있음',
  '회원 흐름(로그인·적립금·내 주문)은 비교 못 함: Shadow는 다른 암호화 키를 써서 복사한 회원 정보를 풀지 못함. 그래서 비회원 주문으로 검사',
  '응답 비교기는 읽기 요청만 비교해서 세 결함 모두 "일치"였음. 쓰기 흐름의 결함은 쇼퍼가 직접 주문·취소해 봐야 드러남',
  '결함 배포는 결함마다 1번씩. 시험한 결함이 3가지뿐이라 "모든 결함을 잡는다"는 뜻은 아님'
];

header('미스터리 쇼퍼').then(() => {
  const block = ROUNDS.filter(r => r[4] === 'BLOCK').length, pass = ROUNDS.length - block;
  $('#counts').replaceChildren(...[['회차', ROUNDS.length], ['PASS', pass], ['BLOCK', block], ['가상 고객', SHOPPERS.length]]
    .map(([t, n]) => el('div', {}, el('strong', {}, String(n)), t)));
  $('#flow').replaceChildren(...FLOW.flatMap((s, i) => [i ? el('span', {className: 'ms-arrow', 'aria-hidden': 'true'}, '→') : null,
    el('span', {className: 'ms-step' + (s === 'VALIDATING' ? ' on' : '')}, s, FLOW_NOTE[s] ? el('small', {}, FLOW_NOTE[s]) : null)]).filter(Boolean),
    el('p', {className: 'note'}, '하나라도 어긋나면 FAILED → IDLE(배포 보류). 손님은 지금 버전을 그대로 씀'));
  $('#shoppers').replaceChildren(el('thead', {}, el('tr', {}, ['가상 고객', '계획', '규칙 검사'].map(t => el('th', {}, t)))),
    el('tbody', {}, SHOPPERS.map(r => el('tr', {}, el('td', {}, el('b', {}, r[0])), el('td', {}, r[1]), el('td', {}, r[2])))));
  $('#rounds').replaceChildren(...ROUNDS.map(([name, a, b, shadow, verdict, diff, result]) => el('article', {className: 'ms-round ' + (verdict === 'PASS' ? 'ok' : 'bad')},
    el('div', {className: 'ms-head'}, el('span', {className: 'badge ' + (verdict === 'PASS' ? 'ok' : 'bad')}, verdict), el('b', {}, name)),
    el('dl', {}, el('dt', {}, 'A · B(Shadow)'), el('dd', {}, a + ' · ' + b), el('dt', {}, '응답 비교'), el('dd', {}, shadow),
      el('dt', {}, verdict === 'PASS' ? '검사' : '다른 값'), el('dd', {}, diff), el('dt', {}, '결과'), el('dd', {}, result)))));
  $('#limits').replaceChildren(...LIMITS.map(t => el('li', {}, t)));
  $('#source').textContent = '출처: ' + SOURCE;
}).catch(e => say(e.message));
