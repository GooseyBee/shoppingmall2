// 손님 첫 화면(5-14, 디자인 C 2026-12-21, Our Legacy 배치): 왼쪽 큰 제목 + 오른쪽 사진 한 장, 사진 세 장이 화면 너비인 칸을 번갈아.
// 순서 ◆: 첫 기획전 → 카테고리 → … (기획전·카테고리를 섞어 차례로). 영어 작은 제목('New Arrivals' 등)은 Claude가 정함(설계에 없음)
(async () => {
  const {cats, exh} = await header();
  const go = g => 'list.html?g=' + g.displayGroupId;
  // 실제로 열리는 사진만(파일이 없으면 뺌)
  const opens = url => new Promise(ok => { const i = new Image(); i.onload = () => ok(true); i.onerror = () => ok(false); i.src = url; });
  const photosOf = async g => {
    const cs = (await api('GET', `/display-groups/${g.displayGroupId}/products`)).filter(c => c.imageUrl && c.imageUrl.startsWith('/'));
    const ok = await Promise.all(cs.map(c => opens(c.imageUrl)));
    return cs.filter((c, i) => ok[i]);
  };
  const order = [];
  const e = [...exh], c = [...cats];
  if (e.length) order.push(e.shift());
  while (e.length || c.length) { if (c.length) order.push(c.shift()); if (c.length) order.push(c.shift()); if (e.length) order.push(e.shift()); }
  const groups = await Promise.all(order.map(async g => ({g, photos: await photosOf(g).catch(() => [])})));
  const sub = g => exh.includes(g) ? (g === exh[0] ? '26 Fall Winter' : 'Exhibition') : 'View All';   // 카테고리마다 같은 'New Arrivals'가 되풀이돼서 바꿈 ◆
  const title = g => el('h2', {className: 'big'}, g.displayGroupName, el('span', {className: 'soft'}, sub(g)));
  let n = 0;
  const used = new Set();   // 같은 사진이 두 번 나오지 않게(상품이 여러 칸에 진열될 수 있음)
  const parts = groups.map(x => ({...x, photos: x.photos.filter(p => !used.has(p.imageUrl))})).filter(x => x.photos.length).map(({g, photos}) => {
    photos = photos.filter(p => !used.has(p.imageUrl));
    if (!photos.length) return null;
    const wide = n++ % 2 === 1 && photos.length >= 3;
    (wide ? photos.slice(0, 3) : photos.slice(0, 1)).forEach(p => used.add(p.imageUrl));
    if (wide) return el('a', {className: 'wide3', href: go(g)}, photos.slice(0, 3).map(p => el('img', {src: p.imageUrl, alt: ''})), el('div', {className: 'over'}, title(g)));
    return el('section', {className: 'feature'},
      el('div', {className: 'txt'}, el('a', {href: go(g)}, title(g))),
      el('a', {className: 'img', href: go(g)}, el('img', {src: photos[0].imageUrl, alt: photos[0].productName})));
  });
  $('#sections').replaceChildren(...parts.filter(Boolean));
  reveal($('#sections').children);
  // 위쪽 줄은 바탕 없이 글자만(첫 화면). 로고 밑에 사진이 지나가면 로고를 흐리게(2026-12-21 사용자 "사진이있으면 opacity 줄여서") ◆
  const brand = document.querySelector('header.top .brand');
  const dim = () => {
    const r = brand.getBoundingClientRect(), y = r.top + r.height / 2;
    const over = [r.left + 4, r.left + r.width / 2, r.right - 4].some(x => document.elementsFromPoint(x, y).some(n => n.tagName === 'IMG' || n.tagName === 'VIDEO'));
    brand.classList.toggle('onphoto', over);
  };
  addEventListener('scroll', dim, {passive: true}); addEventListener('resize', dim); dim();
})().catch(e => say(e.message));
