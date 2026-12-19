// 손님 첫 화면(5-14): 기획전과 카테고리의 상품
(async () => {
  const {cats, exh} = await header();
  const section = async (g, box) => {
    const cards = await api('GET', `/display-groups/${g.displayGroupId}/products`);
    if (!cards.length) return;
    box.append(el('h2', {}, el('a', {href: 'list.html?g=' + g.displayGroupId}, g.displayGroupName)), el('div', {className: 'grid'}, cards.slice(0, 4).map(card)));
  };
  for (const g of exh) await section(g, $('#exh'));
  for (const g of cats) await section(g, $('#cats'));
})().catch(e => say(e.message));
