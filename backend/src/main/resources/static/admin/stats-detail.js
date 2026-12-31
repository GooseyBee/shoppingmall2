// 상세 통계는 메뉴별로 필요한 집계만 요청한다. 화면의 값은 모두 기존 조회 권한 범위 안이다.
const statDetail = (() => {
  const order = ['orders', '주문일 기준 결제 주문 · 이후 취소 포함 · 결제 예정 금액 기준', {n:'주문 건수', amount:'주문액', shipping:'배송비', points:'사용 적립금'}];
  const goods = ['orders', '주문일 기준 결제 주문 · 취소된 상품 제외 · 상품별 주문 건수는 중복될 수 있음', {qty:'판매 수량', amount:'상품 결제액', n:'주문 건수'}];
  const cart = ['interest', '선택 기간에 추가되어 현재 유효한 장바구니에 남은 항목 · 수량은 현재 기준', {qty:'담긴 수량', n:'장바구니 수'}];
  const wish = ['interest', '선택 기간에 등록하고 지금까지 유지한 항목', {n:'등록 건수'}];
  const configs = {
    channel:order, source:order, buyer:order, weekday:order, hour:order,
    zone:['orders', order[1] + ' · 배송지 우편번호 앞 두 자리 기준', order[2]],
    products:goods, category:['orders', goods[1] + ' · 현재 대표 분류 기준',goods[2]],
    options:goods, maker:goods,
    canceled:['orders', '주문일 기준 결제 주문 중 현재 취소된 상품 · 주문 당시 금액으로 실제 환불액과 다를 수 있음',
      {qty:'취소 수량', amount:'상품 주문액', n:'주문 건수'}],
    claims:['claims', '신청일 기준 · 철회 제외 · 한 신청에 여러 상품 포함 가능', {qty:'신청 수량', exchanged:'교환 수량', returned:'반품 수량', n:'신청 건수'}],
    cart, cartOptions:cart, wishlist:wish, likes:wish,
    grade:['members', '선택 기간에 가입한 회원의 현재 등급과 상태', {n:'가입자',active:'활성 회원',withdrawn:'탈퇴 회원'}],
    points:['members', '변동일 기준 · 지급과 사용 취소는 증가, 사용과 차감은 감소', {added:'증가액', deducted:'감소액', amount:'순변동', n:'처리 건수'}],
    methods:['sales','결제 승인일 기준 · 환불 차감 전', {amount:'승인 금액',n:'승인 건수'}],
    returns:['returns','신청일 기준 · 철회 제외', {n:'신청 건수'}]
  };
  const names = new Map(Object.entries({CART:'장바구니',DIRECT:'바로 구매',PC:'PC',APP:'앱',MOBILE:'모바일 웹',
    EARN:'구매확정 적립',USE:'주문 사용',USE_CNCL:'사용 취소',ADJ:'관리자 조정',EXPIRE:'소멸',EARN_CNCL:'적립 취소'}));
  function label(view, value) {
    if (view === 'weekday') return '월화수목금토일'[value] + '요일';
    if (view === 'hour') return String(value).padStart(2,'0') + '시';
    if (view === 'zone') return value === '--' ? '정보 없음' : value + '***';
    return ['points','source','channel'].includes(view) ? names.get(value) || value : value;
  }

  async function fetchRows(view, from, to) {
    const [source] = configs[view];
    const query = new URLSearchParams({from, to, report:view, unit:'MONTH'});
    const path = ['sales','returns'].includes(source) ? source : 'detail/' + source;
    const data = await api('GET','/stats/' + path + '?' + query);
    if (view === 'methods' || view === 'returns')
      return (data.methods || data.reasons).map(r => ({gid:r.code, label:r.name, n:r.count, amount:r.amount}));
    if (view === 'claims') return data.map(r => ({...r, exchanged:r.exchanges, returned:r.qty-r.exchanges}));
    if (view === 'hour' || view === 'weekday') {
      const byTime = new Map(data.map(r => [+r.label,r]));
      return Array.from({length:view === 'hour' ? 24 : 7}, (_,i) => byTime.get(i) || {label:i,n:0,amount:0,points:0,shipping:0});
    }
    return data;
  }

  function render(view, current, previous) {
    const [,hint,cols] = configs[view];
    const keys = Object.keys(cols);
    const numeric = n => Number(n).toLocaleString('ko-KR');
    const unit = k => ['amount','shipping','points','added','deducted'].includes(k) ? '원'
      : ['qty','exchanged','returned'].includes(k) ? '개' : view === 'grade' ? '명' : '건';
    const format = (k,n) => numeric(n) + unit(k);
    const key = r => view === 'options' ? JSON.stringify([r.gid,r.label]) : String(r.gid ?? r.label);
    const before = new Map(previous.map(r => [key(r),r]));
    const rows = current.map(r => ({...r, old:before.get(key(r)), name:label(view,r.label)}));
    const present = new Set(current.map(key));
    const zero = Object.fromEntries(keys.map(k => [k,0]));
    const lost = previous.filter(r => !present.has(key(r))).map(r => ({...zero, gid:r.gid, old:r, name:label(view,r.label)}));
    const includeLost = el('input',{type:'checkbox','aria-label':'직전 기간에만 있던 항목 포함'});
    const box = el('section',{className:'box chart breakdown'});
    const cards = el('div',{className:'kpis'});
    const heading = el('h2');
    const chart = el('div',{className:'rankChart'});
    const search = el('input',{type:'search',placeholder:'결과 내 검색','aria-label':'결과 내 검색'});
    const order = el('select',{'aria-label':'정렬'},el('option',{value:'desc'},'높은 순'),el('option',{value:'asc'},'낮은 순'));
    const time = ['hour','weekday'].includes(view);
    if (time) order.prepend(el('option',{value:'time',selected:true},'시간순'));
    const table = el('table');
    const pager = el('div',{className:'statPager'});
    let metric = keys[0], page = 0;
    const size = 20;
    const total = (data,k) => data.reduce((sum,r) => sum + Number(r[k]),0);
    const diff = n => (n>0 ? '+' : '') + numeric(n);
    const cardButtons = keys.map(k => {
      const now = total(current,k), prev = total(previous,k);
      const repeated = k === 'n' && ['products','category','options','maker','canceled','claims','cart','cartOptions'].includes(view);
      return el('button',{type:'button',className:'kpi',onclick:()=>{metric=k;page=0;draw();}},
        el('span',{className:'k'}, cols[k] + (repeated ? ' 합계(중복 포함)' : '')),
        el('b',{},format(k,now)), el('small',{},'직전 ' + format(k,prev) + '  (' + diff(now-prev) + unit(k) + ')'));
    });
    cards.append(...cardButtons);
    function draw() {
      cardButtons.forEach((c,i) => c.setAttribute('aria-pressed',String(keys[i] === metric)));
      const filtered = (includeLost.checked ? rows.concat(lost) : rows).filter(r => r.name.toLowerCase().includes(search.value.trim().toLowerCase()));
      if (order.value !== 'time') filtered.sort((a,b) => (a[metric]-b[metric]) * (order.value === 'desc' ? -1 : 1));
      const plotted = filtered.slice(0,time ? 24 : 10);
      heading.textContent = cols[metric] + ' · ' + order.selectedOptions[0].text + ' ' + plotted.length + '개';
      const max = Math.max(1, ...plotted.flatMap(r => [Math.abs(r[metric]),Math.abs(r.old?.[metric] || 0)]));
      const bar = (n,old) => {
        const node = el('i',{className:(old ? 'prior ' : '') + (n < 0 ? 'negative' : ''),title:format(metric,n)});
        node.style.width = (Math.abs(n)/max*100) + '%';
        return node;
      };
      chart.replaceChildren(...plotted.map(r => el('div',{className:'rankLine'},el('span',{title:r.name},r.name),
        el('div',{},bar(r[metric],false),bar(r.old?.[metric] || 0,true)),el('b',{},format(metric,r[metric])))));
      const head = ['순번','항목',...Object.values(cols),'직전 ' + cols[metric],'증감','비중'];
      const sum = total(current,metric);
      const clickable = ['products','canceled','claims','cart','wishlist','likes'].includes(view);
      const body = filtered.slice(page*size,(page+1)*size).map((r,i) => {
        const old = r.old?.[metric] || 0;
        const name = clickable ? el('a',{href:'product.html?id='+r.gid},r.name) : r.name;
        const share = sum > 0 && !(view==='points' && metric==='amount') ? (r[metric]/sum*100).toFixed(1)+'%' : '—';
        const cells = [page*size+i+1,name,...keys.map(k=>format(k,r[k])),format(metric,old),diff(r[metric]-old)+unit(metric),share];
        return el('tr',{},cells.map((v,j)=>el('td',{className:keys.indexOf(metric)+2===j?'highlight':''},v)));
      });
      table.replaceChildren(el('thead',{},el('tr',{},head.map(h=>el('th',{},h)))),el('tbody',{},body));
      table.hidden = !filtered.length;
      const move = n => {page += n; draw();};
      pager.replaceChildren(el('button',{disabled:!page,onclick:()=>move(-1)},'이전'),
        filtered.length ? (page+1)+' / '+Math.ceil(filtered.length/size)+'쪽 · 총 '+numeric(filtered.length)+'개' : '해당하는 내역이 없습니다.',
        el('button',{disabled:(page+1)*size>=filtered.length,onclick:()=>move(1)},'다음'));
    }
    includeLost.onchange = search.oninput = order.onchange = () => {page=0;draw();};
    box.append(el('p',{className:'metricInfo'},hint),cards,
      el('div',{className:'plotHead'},heading,search,order),
      el('div',{className:'periodLine'},el('p',{className:'statLegend'},'조회 기간',el('span',{},'직전 기간')),
        lost.length > 0 && el('label',{className:'lostRows'},includeLost, ' 직전 기간에만 있던 항목 포함 (' + lost.length + '개)')),chart,
      el('h3',{},'조회 기간 상세 · 선택 지표의 증감 및 전체 대비 비중'),el('div',{className:'statScroll'},table),pager);
    draw();
    return box;
  }
  return {fetchRows,render};
})();
