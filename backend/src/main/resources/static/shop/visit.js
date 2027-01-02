// 화면 방문 기록(2027-01-02 ◆): 화면을 떠날 때 한 줄을 서버에 보냄 — 어느 화면, 어디서 왔나, 보이는 동안 머문 시간.
// 누구인지는 보내지 않음. 탭마다 무작위 번호 하나만 sessionStorage에 두어 한 번의 방문을 이음(탭을 닫으면 사라짐).
(() => {
  try {
    const page = (location.pathname.split('/').pop() || 'index').replace(/\.html$/, '') || 'index';
    let visit = sessionStorage.getItem('visitId');
    if (!visit) { visit = crypto.randomUUID(); sessionStorage.setItem('visitId', visit); }
    const from = sessionStorage.getItem('visitPage');
    let shown = document.hidden ? null : performance.now(), total = 0, sent = false;
    document.addEventListener('visibilitychange', () => {
      if (document.hidden) { if (shown !== null) total += performance.now() - shown; shown = null; }
      else shown = performance.now();
    });
    // 뒤로 가기로 같은 화면이 되살아나면(bfcache) 새로 본 것으로 다시 셈. 앞 화면은 방금 떠난 화면
    let back = false;
    addEventListener('pageshow', e => {
      if (!e.persisted) return;
      back = true; sent = false; total = 0; shown = document.hidden ? null : performance.now();
    });
    addEventListener('pagehide', () => {
      if (sent) return;
      sent = true;
      if (shown !== null) total += performance.now() - shown;
      const prev = back ? sessionStorage.getItem('visitPage') : from;
      sessionStorage.setItem('visitPage', page);
      navigator.sendBeacon('/api/visits', new Blob([JSON.stringify({visit, page, from: prev, dwellMillis: Math.round(total)})], {type: 'application/json'}));
    });
  } catch (e) { /* 기록이 안 돼도 화면은 그대로 씀 */ }
})();
