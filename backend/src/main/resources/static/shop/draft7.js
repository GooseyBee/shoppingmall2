// 시안 7(가~마) 공통 (2026-12-29). 사용자: "가안이 제일좋아. 다른건 다 버리고, 다른추천 5개 더 만들어줘"
// 6-가(영상 한 벌)를 바탕으로 영상을 보여 주는 방법만 다르게 한 5안. draft6.css·draft6.js 위에 얹음.
// 영상이 있는 우리 상품(폴더 번호 → 상품 번호는 seed V39.1에서 찾음). API의 videoUrl이 비어 있어 파일 경로를 직접 씀(실제 적용 땐 videoUrl 데이터 필요).
const D7 = (() => {
  const ITEMS = [
    {id: 605, dir: 'P109', name: '코트', price: 404100},
    {id: 48, dir: 'P21', name: '데일리 레이어드 다운 자켓', price: 440300},
    {id: 823, dir: 'P760', name: '트위드 칼라 카디건', price: 159000},
    {id: 337, dir: 'P26', ext: 'png', name: '칼라 MA-1 봄버', price: 449000},
  ];
  const poster = it => `img/${it.dir}/${it.dir}_1.${it.ext || 'jpg'}`;
  const video = (it, preload = 'none') => `<video muted playsinline loop preload="${preload}" poster="${poster(it)}" aria-hidden="true"><source src="img/${it.dir}/${it.dir}_video.mp4" type="video/mp4"></video>`;
  const play = v => { if (!v || D6.still) return; v.preload = 'auto'; v.play().catch(() => {}); };
  const ICON_PAUSE = '<path d="M7 5h3.5v14H7zM13.5 5H17v14h-3.5z"/>', ICON_PLAY = '<path d="M8 5l11 7-11 7z"/>';
  // 멈춤 단추(5초 넘게 움직이는 것은 멈출 수 있어야 함, WCAG 2.2.2). onChange(paused)
  function pauseButton(btn, onChange) {
    let paused = D6.still;
    const draw = () => { btn.setAttribute('aria-label', paused ? '영상 재생' : '영상 멈춤'); btn.innerHTML = `<svg viewBox="0 0 24 24" aria-hidden="true">${paused ? ICON_PLAY : ICON_PAUSE}</svg>`; };
    btn.addEventListener('click', () => { paused = !paused; draw(); onChange(paused); });
    draw();
    return () => paused;
  }
  // 소재 글: "겉감 울 80% · 나일론 20%"
  function materials(ms) {
    const by = {};
    (ms || []).forEach(m => { (by[m.part.name] = by[m.part.name] || []).push(`${m.fiber.name} ${m.rate}%`); });
    return Object.entries(by).map(([p, f]) => `${p} ${f.join(' · ')}`).join(' / ');
  }
  return {ITEMS, poster, video, play, pauseButton, materials};
})();
