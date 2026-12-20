// 손님 첫 화면(5-14, 다듬기 2026-12-20): 큰 첫 칸 → 기획전 → 카테고리 칸 → 카테고리별 상품
(async () => {
  const {cats, exh} = await header();
  const first = exh[0] || cats[0];
  // 첫 칸. ◆ 문구는 Claude가 씀(설계에 없음). 사진 대신 옷 그림
  const mark = garment('outer', '#2b2b2b');
  mark.classList.add('mark');
  $('#hero').replaceChildren(mark, el('div', {className: 'copy'},
    el('div', {className: 'eyebrow'}, 'SEASON 26'), el('h1', {}, first ? first.displayGroupName : 'NEW IN'),
    el('p', {}, '매일 입는 옷을 오래 입을 수 있게.'), first && el('a', {className: 'cta', href: 'list.html?g=' + first.displayGroupId}, 'SHOP NOW')));
  const section = async (g, box, n) => {
    const cards = await api('GET', `/display-groups/${g.displayGroupId}/products`);
    if (!cards.length) return;
    box.append(el('div', {className: 'sec-head'}, el('h2', {}, g.displayGroupName), el('a', {href: 'list.html?g=' + g.displayGroupId}, 'VIEW ALL')),
      el('div', {className: 'grid'}, cards.slice(0, n).map(card)));
  };
  for (const g of exh) await section(g, $('#exh'), 4);
  const kinds = {OUTER: 'outer', TOP: 'top', BOTTOM: 'pants', ACC: 'cap'};
  const tones = ['#2b2b2b', '#8d9096', '#25304a', '#b9a88f'];
  $('#tiles').replaceChildren(...cats.map((g, i) => el('a', {href: 'list.html?g=' + g.displayGroupId},
    garment(kinds[g.displayGroupName] || 'top', tones[i % tones.length]), el('span', {}, g.displayGroupName))));
  for (const g of cats) await section(g, $('#cats'), 4);
})().catch(e => say(e.message));
