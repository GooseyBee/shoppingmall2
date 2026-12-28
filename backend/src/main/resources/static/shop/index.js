// 손님 첫 화면(5-14, 디자인 C 2026-12-21, Our Legacy 배치): 왼쪽 큰 제목 + 오른쪽 사진 한 장, 사진 세 장이 화면 너비인 칸을 번갈아.
// 순서 ◆: 첫 기획전 → 카테고리 → … (기획전·카테고리를 섞어 차례로). 영어 작은 제목('New Arrivals' 등)은 Claude가 정함(설계에 없음)
// 화면을 열면 실행: 기획전·카테고리마다 열리는 사진을 모아 큰 제목+사진 칸과 사진 세 장 칸을 번갈아 그림
(async () => {
  const {cats, exh} = await header();
  // go: 그 메뉴의 상품 목록 주소
  const go = g => 'list.html?g=' + g.displayGroupId;
  // 실제로 열리는 사진만(파일이 없으면 뺌)
  const opens = url => new Promise(ok => { const i = new Image(); i.onload = () => ok(true); i.onerror = () => ok(false); i.src = url; });
  // 그 메뉴 상품 중 실제로 열리는 사진이 있는 것만 골라 돌려줌(GET /display-groups/{번호}/products)
  const photosOf = async g => {
    const cs = (await api('GET', `/display-groups/${g.displayGroupId}/products`)).filter(c => c.imageUrl && c.imageUrl.startsWith('/'));
    const ok = await Promise.all(cs.map(c => opens(c.imageUrl)));
    return cs.filter((c, i) => ok[i]);
  };
  // 보여 줄 메뉴 순서: 첫 기획전, 그다음 카테고리 두 개·기획전 하나씩 번갈아
  const order = [];
  const e = [...exh], c = [...cats];
  if (e.length) order.push(e.shift());
  while (e.length || c.length) { if (c.length) order.push(c.shift()); if (c.length) order.push(c.shift()); if (e.length) order.push(e.shift()); }
  const groups = await Promise.all(order.map(async g => ({g, photos: await photosOf(g).catch(() => [])})));
  const sub = g => exh.includes(g) ? (g === exh[0] ? '26 Fall Winter' : 'Exhibition') : 'View All';   // 카테고리마다 같은 'New Arrivals'가 되풀이돼서 바꿈 ◆
  // 메뉴 큰 제목(이름 + 작은 영어 제목)
  const title = g => el('h2', {className: 'big'}, g.displayGroupName, el('span', {className: sub(g) === 'View All' ? 'soft line' : 'soft'}, sub(g)));
  let n = 0;
  const used = new Set();   // 같은 사진이 두 번 나오지 않게(상품이 여러 칸에 진열될 수 있음)
  const parts = groups.map(x => ({...x, photos: x.photos.filter(p => !used.has(p.imageUrl))})).filter(x => x.photos.length).map(({g, photos}) => {
    photos = photos.filter(p => !used.has(p.imageUrl));
    if (!photos.length) return null;
    const wide = n++ % 2 === 1 && photos.length >= 3;
    (wide ? photos.slice(0, 3) : photos.slice(0, 1)).forEach(p => used.add(p.imageUrl));
    const lead = /OUTER/i.test(g.displayGroupName) ? [band()] : [];   // 2026-12-28 사용자: 맨 아래 흐르는 로고를 OUTERWEAR 위로
    if (wide) return [...lead, el('a', {className: 'wide3', href: go(g)}, photos.slice(0, 3).map(p => el('img', {src: p.imageUrl, alt: ''})), el('div', {className: 'over'}, title(g)))];
    return [...lead, el('section', {className: 'feature'},
      el('div', {className: 'txt'}, el('a', {href: go(g)}, title(g))),
      el('a', {className: 'img', href: go(g)}, el('img', {src: photos[0].imageUrl, alt: photos[0].productName})))];
  });
  const items = parts.filter(Boolean).flat();
  if (items.some(x => x.classList.contains('band'))) document.querySelector('footer.foot .band')?.remove();   // 위로 옮겼으면 바닥 띠는 뺌(같은 띠 두 번 안 보이게)
  $('#sections').replaceChildren(...items);
  reveal(items.filter(x => !x.classList.contains('band')));
})().catch(e => say(e.message));
