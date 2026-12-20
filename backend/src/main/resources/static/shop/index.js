// 손님 첫 화면(5-14, 디자인 A 2026-12-21): 화면을 채우는 첫 칸 → 첫 기획전 상품 → 다른 기획전 큰 칸 → 카테고리 칸
// ◆ 문구·순서는 Claude가 정함(설계에 없음). 카테고리별 상품 줄은 목록과 겹쳐 뺌. 사진 대신 옷 그림
(async () => {
  const {cats, exh} = await header();
  const first = exh[0] || cats[0];
  const go = g => 'list.html?g=' + g.displayGroupId;
  const cardsOf = g => api('GET', `/display-groups/${g.displayGroupId}/products`);
  const firstCards = first ? await cardsOf(first) : [];
  const lead = firstCards[0];

  // 첫 칸: 첫 기획전의 첫 상품 그림을 크게
  const mark = garment(lead ? garmentKind(lead.productEnglishName) : 'outer', lead && lead.colors[0] ? lead.colors[0].code : '#b9b4aa');
  mark.classList.add('mark');
  $('#hero').replaceChildren(mark, el('div', {className: 'copy'},
    el('div', {className: 'eyebrow'}, '26 FALL / WINTER'), el('h1', {}, first ? first.displayGroupName : 'NEW IN'),
    el('p', {}, '매일 입는 옷을 오래 입을 수 있게.'), first && el('a', {className: 'cta', href: go(first)}, 'SHOP NOW')));

  if (firstCards.length) $('#exh').replaceChildren(el('div', {className: 'sec-head'}, el('h2', {}, first.displayGroupName), el('a', {href: go(first)}, 'VIEW ALL')),
    el('div', {className: 'grid'}, firstCards.slice(0, 8).map(card)));

  // 다른 기획전: 큰 칸(그림 + 이름)
  const rest = exh.slice(1);
  const banners = await Promise.all(rest.map(async g => {
    const c = (await cardsOf(g))[0];
    const art = garment(c ? garmentKind(c.productEnglishName) : 'top', c && c.colors[0] ? c.colors[0].code : '#b9b4aa');
    return el('a', {className: 'banner', href: go(g)}, art, el('div', {className: 'cap'}, el('span', {}, 'EXHIBITION'), el('b', {}, g.displayGroupName), el('u', {}, 'VIEW')));
  }));
  $('#banners').replaceChildren(...banners);
  $('#banners').classList.toggle('one', banners.length === 1);

  const kinds = {OUTER: 'outer', TOP: 'top', BOTTOM: 'pants', ACC: 'cap'};
  const tones = ['#2b2b2b', '#8d9096', '#25304a', '#b9a88f'];
  $('#tiles-head').replaceChildren(el('h2', {}, 'CATEGORY'));
  $('#tiles').replaceChildren(...cats.map((g, i) => el('a', {href: go(g)},
    garment(kinds[g.displayGroupName] || 'top', tones[i % tones.length]), el('span', {}, g.displayGroupName))));
})().catch(e => say(e.message));
