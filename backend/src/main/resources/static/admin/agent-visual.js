// AI 에이전트 결과 그림: 실행 한 건(run)의 보고서를 에이전트마다 한눈에 보이는 판(판정·장부 대조·전후 비교·영수증 비교·부하 시험·규칙별 막대)으로 그림
// 숫자는 모두 서버 보고서(report.facts·findings·evaluations, run.recovery)에 있는 값만 씀. 없는 값은 그리지 않음
const won = n => Number(n || 0).toLocaleString('ko-KR') + '원';
const num = n => Number(n || 0).toLocaleString('ko-KR');
// 합성·쇼핑몰 주문 스냅숏 칸 이름
const SNAP = {expected: '주문 금액', approved: '결제 승인 금액', approvals: '승인 횟수', inFlight: '응답 대기', pending: '결제 대기',
  collected: '수금 완료', fulfilled: '출고 가능', used: '적립금 사용', allocated: '적립금 배분', restored: '적립금 복원', due: '미수금', stockDifferences: '재고 차이'};

// 자주 나오는 발견 코드의 한글 이름(서버 코드 이름 그대로 옆에 함께 보임)
const FINDING = {PAYMENT_UNKNOWN: '결제 결과 미확인', PG_DELAY: '결제사 응답 지연', TOTAL: '결제 합계 차이', ALLOCATION: '적립금 배분 차이',
  RETENTION: '보관·파기 지연', ARCHIVE_OVERDUE: '분리보관 기한 경과', AUDIT_INPUT_INTEGRITY: '도구 입력 변조 의심',
  MULTIPLE_APPROVALS: '중복 승인', AMOUNT: '승인 금액 차이', PAYMENT_STATE: '결제 상태 어긋남', POINT_TOTAL: '적립금 합 차이', POINT_RETURN: '적립금 복원 누락',
  STOCK: '출고 재고 차이', LOGIN_SPIKE: '로그인 실패 급증', DENIALS: '권한 거절 반복', DATA_VIEWS: '개인정보 대량 조회', BULK_DOWNLOAD: '대량 내려받기',
  ROLE_CHANGE: '권한 변경 직후 작업', LOGIN_FAILURE: '인증 실패 집중', ORDER_ERROR: '주문 처리 장애', SHIPPING: '배송비 차이', STATUS: '상태 차이',
  AUDIT_TOOL: '등록 안 된 도구', AUDIT_DUPLICATE: '중복 호출', AUDIT_SENSITIVE: '민감정보 노출', AUDIT_APPROVAL: '승인 없는 변경', AUDIT_OWNER: '주인 불일치',
  AUDIT_ADMIN_GATE: '관리자 권한 불일치', AUDIT_RESULT: '업무 기록 불일치', AUDIT_ORDER_OWNER: '남의 주문 조회', REFUND_AMOUNT: '환불 금액 차이', REFUND_UNKNOWN: '환불 결과 미확인'};
// 위쪽 판정 띠: 문제 수에 따라 정상(초록)·확인 필요(주황)·위험(빨강), 오른쪽에 걸린 시간 등 작은 정보
function verdict(run, extra = []) {
  const f = run.report ? run.report.findings : [];
  const high = f.some(x => ['HIGH', 'CRITICAL'].includes(x.severity));
  const kind = !f.length ? 'ok' : high ? 'bad' : 'warn';
  const title = !f.length ? '이상 없음' : high ? '위험 ' + f.length + '건' : '확인 필요 ' + f.length + '건';
  return el('div', {className: 'vz-verdict ' + kind},
    el('span', {className: 'vz-mark', 'aria-hidden': 'true'}, !f.length ? '✓' : '!'),
    el('div', {}, el('b', {}, title), el('small', {}, f.length ? f.map(x => (FINDING[x.code] ? FINDING[x.code] + ' · ' : '') + x.code).join('  /  ') : '규칙 검사를 모두 통과했습니다')),
    el('div', {className: 'vz-meta'}, ...extra, run.report.facts && run.report.facts['입력'] ? el('span', {className: 'vz-input'}, run.report.facts['입력']) : null, el('span', {}, '외부 AI 호출 0')));
}
// 큰 숫자 칸 하나(이름·값·작은 설명). tone: ok·bad·warn·plain
const tile = (label, value, sub, tone = 'plain') => el('div', {className: 'vz-tile ' + tone}, el('small', {}, label), el('b', {}, value), sub ? el('span', {}, sub) : null);
const tiles = list => el('div', {className: 'vz-tiles'}, ...list.filter(Boolean));
// 두 값 비교 막대: 기준 대비 비교 값 길이, 같으면 초록·다르면 빨강
function pairBar(label, a, b, aName, bName, fmt = num) {
  const max = Math.max(a, b, 1), same = a === b;
  return el('div', {className: 'vz-pair ' + (same ? 'ok' : 'bad')},
    el('div', {className: 'vz-pair-h'}, el('b', {}, label), el('span', {}, same ? '✓ 일치' : '✗ 불일치 ' + fmt(Math.abs(a - b)))),
    el('div', {className: 'vz-bar'}, el('i', {style: 'width:' + (a / max * 100) + '%'}), el('em', {}, aName + ' ' + fmt(a))),
    el('div', {className: 'vz-bar b'}, el('i', {style: 'width:' + (b / max * 100) + '%'}), el('em', {}, bName + ' ' + fmt(b))));
}
// 사건 흐름(시간 순 칸 줄). AI가 찾은 칸은 강조
function timeline(events) {
  if (!Array.isArray(events) || !events.length) return null;
  // 시각을 마이크로초까지: 초까지는 Date.parse, 소수점 아래는 글자에서 직접(Date는 밀리초까지만 읽음)
  const micros = at => { const m = /^(.*T\d\d:\d\d:\d\d)(?:\.(\d+))?(.*)$/.exec(String(at)); return m ? Date.parse(m[1] + m[3]) * 1000 + Number(((m[2] || '') + '000000').slice(0, 6)) : NaN; };
  const t0 = micros(events[0].at);
  return el('div', {className: 'vz-block'}, el('h4', {}, '사건 흐름'), el('ol', {className: 'vz-flow'}, ...events.map(e => {
    const us = micros(e.at) - t0;
    return el('li', {className: 'actor-' + String(e.actor).toLowerCase()}, el('small', {}, {CUSTOMER: '손님', SYSTEM: '시스템', AI: '에이전트'}[e.actor] || e.actor),
      el('b', {}, e.detail), el('span', {}, isNaN(us) ? '' : '+' + num(us) + 'μs'));
  })));
}
// 주문 스냅숏 장부 대조: 금액·적립금·재고·응답 대기
function ledger(s) {
  if (!s) return null;
  return el('div', {className: 'vz-block'}, el('h4', {}, '장부 대조'),
    pairBar('주문 금액 ↔ 결제 승인', s.expected, s.approved, '주문', '결제', won),
    pairBar('적립금 배분 ↔ 사용', s.allocated, s.used, '배분', '사용'),
    tiles([tile('응답 대기 결제', num(s.inFlight) + '건', s.inFlight ? '결제사 답이 안 옴' : '없음', s.inFlight ? 'bad' : 'ok'),
      tile('재고 차이', num(s.stockDifferences) + '개', null, s.stockDifferences ? 'bad' : 'ok'),
      tile('수금', s.collected ? '완료' : '미완료', null, s.collected ? 'ok' : 'warn'),
      tile('출고', s.fulfilled ? '가능' : '보류', null, s.fulfilled ? 'ok' : 'warn')]));
}

// 에이전트마다 판 그리기
const VISUAL = {
  RECONCILE(run, f) {
    const s = f['합성 주문'] || f['주문'];
    return [s ? ledger(s) : tiles([tile('검사한 주문', num(f['검사 주문']) + '건', '오늘 주문 전체'), tile('불일치', num(run.report.findings.length) + '건', null, run.report.findings.length ? 'bad' : 'ok')]),
      timeline(f['합성 사건'])];
  },
  INCIDENT(run, f) {
    const o = f['관측'] || {};
    const metric = Object.entries(o).map(([k, v]) => tile(k, typeof v === 'number' ? num(Math.round(v * 100) / 100) : String(v), null, Number(v) > 0 ? 'bad' : 'ok'));
    const extra = ['HTTP 최대 ms', 'HTTP 5xx 비율'].filter(k => f[k] != null).map(k => tile(k, String(f[k])));
    const hyp = run.report.findings.map(x => el('div', {className: 'vz-hyp'}, el('b', {}, '가설'), x.evidence, el('span', {}, '→ ' + x.advice)));
    return [el('div', {className: 'vz-block'}, el('h4', {}, '관측 지표'), tiles([...metric, ...extra])), hyp.length ? el('div', {className: 'vz-block'}, ...hyp) : null, timeline(f['합성 사건'])];
  },
  RECOVERY(run, f) {
    const stage = run.recovery ? 3 : run.approval === 'ASKED' ? 2 : run.report.findings.length ? 1 : 0;
    const steps = ['문제 발견', '복구 계획', '사람 승인', '모의 실행'];
    const flow = el('ol', {className: 'vz-steps'}, ...steps.map((s, i) => el('li', {className: i < stage ? 'done' : i === stage ? 'now' : ''}, el('i', {}, i + 1), s)));
    const blocks = [el('div', {className: 'vz-block'}, el('h4', {}, '복구 단계 · ' + (f['계획'] || '')), flow)];
    if (run.recovery) {
      const {before: b, after: a} = run.recovery;
      blocks.push(el('div', {className: 'vz-block'}, el('h4', {}, '모의 복구 전 → 후 (' + num(run.recovery.simulationMicros) + 'μs)'),
        el('table', {className: 'vz-ba'}, el('tbody', {}, ...['approved', 'approvals', 'inFlight', 'pending', 'collected', 'fulfilled'].map(k => {
          const show = v => typeof v === 'boolean' ? (v ? '예' : '아니오') : k === 'approved' ? won(v) : num(v);
          const changed = b[k] !== a[k];
          return el('tr', {className: changed ? 'chg' : ''}, el('th', {}, SNAP[k]), el('td', {}, show(b[k])), el('td', {className: 'arr'}, changed ? '→' : '='), el('td', {}, show(a[k])));
        })))));
    } else blocks.push(ledger(f['합성 주문'] || f['주문']));
    blocks.push(timeline(f['합성 사건']));
    return blocks;
  },
  RELEASE(run, f) {
    const base = f['고정 기준'], cand = f['고정 후보'];
    if (!base || !cand) return [];
    const rows = [['product', '상품 금액'], ['discount', '할인'], ['points', '적립금'], ['shipping', '배송비'], ['total', '결제 합계'], ['shares', '적립금 배분'], ['status', '상태']];
    const show = (k, v) => Array.isArray(v) ? v.map(num).join(' / ') : typeof v === 'number' ? won(v) : v;
    const diff = rows.filter(([k]) => JSON.stringify(base[k]) !== JSON.stringify(cand[k])).length;
    const receipt = (title, r, other) => el('div', {className: 'vz-receipt'}, el('h5', {}, title),
      ...rows.map(([k, n]) => el('p', {className: JSON.stringify(r[k]) !== JSON.stringify(other[k]) ? 'diff' : ''}, el('span', {}, n), el('b', {}, show(k, r[k])))));
    return [el('div', {className: 'vz-block'}, el('h4', {}, '영수증 비교 · ' + (diff ? diff + '칸 다름 → 배포 보류' : '모두 같음 → 배포 진행')),
      el('div', {className: 'vz-receipts'}, receipt('지금 버전(기준)', base, cand), el('span', {className: 'vz-vs'}, diff ? '≠' : '='), receipt('새 버전(후보)', cand, base)))];
  },
  TWIN(run, f) {
    const t = f.trial;
    if (!t) return [];
    const stock = t.sold + t.remaining;
    const cells = el('div', {className: 'vz-stock'}, ...Array.from({length: stock}, (_, i) => el('i', {className: i < t.sold ? 'sold' : ''})));
    return [el('div', {className: 'vz-block'}, el('h4', {}, '동시 주문 ' + num(t.requests) + '건 → 재고 ' + stock + '개'),
      el('div', {className: 'vz-funnel'}, el('div', {}, el('b', {}, num(t.requests)), el('small', {}, '동시 요청')), el('span', {}, '→'),
        el('div', {}, el('b', {}, num(t.sold)), el('small', {}, '판매')), el('span', {}, '→'), el('div', {}, cells, el('small', {}, '재고 ' + stock + '개 중 ' + t.sold + '개 판매'))),
      tiles([tile('초과 판매', num(t.oversold), '0이어야 정상', t.oversold ? 'bad' : 'ok'), tile('중복 결제', num(t.duplicatePayments), null, t.duplicatePayments ? 'bad' : 'ok'),
        tile('동시 처리 최대', num(t.peak)), tile('응답 p95 / p99', t.p95Micros + ' / ' + t.p99Micros + 'μs'),
        t.detectionMicros ? tile('문제 감지 시간', num(t.detectionMicros) + 'μs', '응답 유실 → 에이전트 발견', 'warn') : null])),
      timeline(t.timeline)];
  },
  SECURITY(run, f) {
    const lim = f['탐지 기준'] || {};
    const names = {failures: '로그인 실패', views: '개인정보 조회', downloads: '내려받기', denials: '권한 거절'};
    return [el('div', {className: 'vz-block'}, el('h4', {}, '최근 ' + (lim.minutes || '') + '분 관리자 접속기록 ' + num(f['접속 기록 수']) + '건 검사'),
      tiles(Object.entries(names).map(([k, n]) => tile(n + ' 기준', num(lim[k]) + '회', '넘으면 경보')))),
      ...Object.entries(f).filter(([k, v]) => k.endsWith('최근 기록') && Array.isArray(v)).map(([k, list]) => {
        // 서버 detect와 같은 방식으로 세어 기준 대비 막대로(거절은 따로, 개인정보 메뉴 조회만, 내려받기는 건수 합)
        const c = {failures: 0, denials: 0, views: 0, downloads: 0};
        for (const e of list) {
          if (e.denied) { c.denials++; continue; }
          if (e.task === 'LOGIN_FAIL') c.failures++;
          if (e.task === 'VIEW' && ['MEMBER', 'ORDER', 'RETURN', 'DELIVERY', 'INQUIRY'].includes(e.menu)) c.views += e.quantity;
          if (e.task === 'DOWNLOAD') c.downloads += e.quantity;
        }
        const changed = list.filter(e => e.changed && ['EDIT', 'DELETE', 'DOWNLOAD'].includes(e.task)).length;
        return el('div', {className: 'vz-block'}, el('h4', {}, k.replace(' 최근 기록', '') + ' · 기준 대비'),
          ...Object.entries(names).map(([m, n]) => {
            const over = c[m] >= (lim[m] || Infinity);
            return el('div', {className: 'vz-limit' + (over ? ' over' : '')}, el('span', {}, n),
              el('div', {}, el('i', {style: 'width:' + Math.min(100, c[m] / (lim[m] || 1) * 100) + '%'})), el('em', {}, num(c[m]) + ' / ' + num(lim[m])));
          }),
          changed ? el('p', {className: 'vz-hyp'}, el('b', {}, '권한 변경'), '권한이 바뀐 직후 ' + changed + '번 작업') : null);
      }),
      el('p', {className: 'note'}, '관리자마다 묶어 급증·반복·대량 조회와 권한이 바뀐 직후의 작업을 찾습니다.')];
  },
  GOVERNANCE(run, f) {
    const ev = run.report.evaluations || [];
    const by = {};
    for (const e of ev) (by[e.rule] ||= {PASS: 0, UNVERIFIED: 0, FAIL: 0})[e.result]++;
    const rules = {TOOL: '등록된 도구', DUPLICATE: '중복 호출', SENSITIVE: '민감정보', APPROVAL: '승인 확인', OWNER: '주인 확인', ORDER_OWNER: '주문 주인',
      RESULT: '업무 기록 대조', INPUT_INTEGRITY: '입력 변조', ADMIN_GATE: '관리자 권한', DAILY_LIMIT: '하루 한도'};
    const st = f['처리 상태'] || {};
    return [tiles([tile('검사한 도구 호출', num(f['최근 도구 호출']) + '건'), tile('규칙 평가', num(ev.length) + '회'),
      tile('실패', num(ev.filter(e => e.result === 'FAIL').length) + '회', null, ev.some(e => e.result === 'FAIL') ? 'bad' : 'ok'), tile('하루 한도 초과', num(f['한도 초과 주체']) + '명', null, f['한도 초과 주체'] ? 'bad' : 'ok')]),
      el('div', {className: 'vz-block'}, el('h4', {}, '규칙별 결과'), el('div', {className: 'vz-legend'}, el('i', {className: 'p'}), '통과 ', el('i', {className: 'u'}), '확인 못 함 ', el('i', {className: 'f'}), '실패'),
        ...Object.entries(by).sort((a, b) => b[1].PASS + b[1].UNVERIFIED + b[1].FAIL - a[1].PASS - a[1].UNVERIFIED - a[1].FAIL).map(([r, c]) => {
          const all = c.PASS + c.UNVERIFIED + c.FAIL;
          return el('div', {className: 'vz-stack'}, el('span', {}, rules[r] || r), el('div', {},
            ...[['p', c.PASS], ['u', c.UNVERIFIED], ['f', c.FAIL]].filter(x => x[1]).map(([k, n]) => el('i', {className: k, style: 'flex:' + n, title: n + '회'}))), el('em', {}, c.FAIL ? '실패 ' + c.FAIL : num(all)));
        })),
      Object.keys(st).length ? el('div', {className: 'vz-block'}, el('h4', {}, '도구 호출 처리 상태'), tiles(Object.entries(st).map(([k, n]) => tile({DONE: '완료', ASKED: '승인 대기', FAILED: '실패', APPROVED: '승인', REJECTED: '거절'}[k] || k, num(n) + '건', null, k === 'FAILED' ? 'warn' : 'plain')))) : null];
  },
  PRIVACY(run, f) {
    const keys = Object.entries(f).filter(([, v]) => typeof v === 'number');
    return [el('div', {className: 'vz-block'}, el('h4', {}, '보관·파기 현황'), tiles(keys.map(([k, v]) => {
      const late = /지연|경과|대기|실패/.test(k);
      return tile(k.replace('_archive', ' 분리보관'), num(v) + '건', null, late ? (v ? 'bad' : 'ok') : 'plain');
    })))];
  }
};

/** 실행 한 건을 그림 판으로. 모르는 에이전트나 보고서가 없으면 판정 띠만 */
function agentVisual(run) {
  if (!run.report) return null;
  const f = run.report.facts || {};
  const parts = (VISUAL[run.code] ? VISUAL[run.code](run, f) : []).filter(Boolean);
  return el('div', {className: 'vz'}, verdict(run), ...parts);
}
