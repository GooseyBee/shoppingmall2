// 상품 상세(5-14, 상품 화면 PDF '상품 상세'): 색상·사이즈 고르기(품절·판매중지), 수량(최대 구매수량), 장바구니, 고시, 함께 스타일링
const id = param('id');
let P, color = null, size = null, qty = 1, ME = null, MY = null;

const variant = () => P.variants.find(v => v.color.code === color && v.size.code === size);
const pickable = v => v && !v.soldOut && !v.saleStopped;

/** 사진(디자인 C): 오른쪽 절반에 세로로 모두. 열리는 사진(/로 시작)이 있으면 그것만, 없으면 첫 장(그림) 하나 */
function showImages() {
  const imgs = P.images.filter(i => !color || !i.colorCode || i.colorCode === color);
  const list = imgs.length ? imgs : P.images;
  const real = list.filter(i => i.imageUrl && i.imageUrl.startsWith('/'));
  const hint = {name: P.productEnglishName, color};
  $('#big').replaceChildren(...(real.length ? real : list.slice(0, 1)).map((i, n) => pic(i && i.imageUrl, n ? '' : P.productName, hint)));
  if (!list.length) $('#big').append(pic(null, P.productName, hint));
  // 휴대폰: 사진을 옆으로 넘김, 몇 번째인지 표시(◆ 2026-12-21, 상품 정보가 사진 15장 아래로 밀리던 것 고침)
  const big = $('#big'), n = big.children.length;
  let cnt = document.querySelector('.gcount');
  if (!cnt) { cnt = el('span', {className: 'gcount', 'aria-hidden': 'true'}); big.after(cnt); big.addEventListener('scroll', () => { cnt.textContent = `${Math.round(big.scrollLeft / big.clientWidth) + 1} / ${big.children.length}`; }, {passive: true}); }
  big.scrollLeft = 0; cnt.textContent = `1 / ${n}`; cnt.hidden = n < 2;
  // PC: 사진 한 장 = 화면 한 칸. 지금 몇 번째 사진인지 사진 칸 아래에 표시하고, 사진이 끝나면 숨김(◆ 2026-12-21)
  if (!showImages.bound) {
    showImages.bound = true;
    const two = k => String(k).padStart(2, '0');
    const sync = () => {
      if (!matchMedia('(min-width: 901px)').matches) return;
      const pics = [...big.children], mid = innerHeight / 2;
      const k = pics.findIndex(p => { const r = p.getBoundingClientRect(); return r.top <= mid && r.bottom > mid; });
      cnt.classList.toggle('off', k < 0);
      if (k >= 0) cnt.textContent = `${two(k + 1)} / ${two(pics.length)}`;
    };
    addEventListener('scroll', sync, {passive: true}); addEventListener('resize', sync); showImages.sync = sync;
  }
  showImages.sync();
}

function showOptions() {
  const colors = [...new Map(P.variants.map(v => [v.color.code, v.color])).values()];
  // 색: 네모 색 + 이름(The Row 배치), 사이즈: 글자만, 품절은 줄(디자인 C) ◆
  $('#colorOpts').hidden = colors.length < 2;   // 색이 하나면 이름 아래 색 이름만
  $('#colorOpts').replaceChildren(...colors.map(c => el('span', {className: 'opt' + (c.code === color ? ' on' : ''), role: 'button', tabIndex: 0, 'aria-pressed': String(c.code === color),
    onclick: () => { color = c.code; if (!pickable(variant())) size = null; showOptions(); showImages(); }}, c.name || c.code)));
  const cur = colors.find(c => c.code === color);
  $('#en').textContent = cur ? (cur.name || cur.code) : '';
  const sizes = P.variants.filter(v => v.color.code === color);
  $('#sizeOpts').replaceChildren(...(color ? sizes.map(v => {
    const why = v.saleStopped ? ' 판매중지' : v.soldOut ? ' 품절' : '';
    return el('span', {className: 'opt' + (v.size.code === size ? ' on' : '') + (why ? ' out' : ''), role: 'button', tabIndex: 0, 'aria-disabled': String(v.saleStopped),
      'aria-label': (v.size.name || v.size.code) + why, title: why.trim(),
      onclick: () => { if (v.saleStopped) return; size = v.size.code; showOptions(); }}, v.size.name || v.size.code);
  }) : [el('span', {className: 'note'}, '색상을 먼저 고릅니다')]));
  // 수량 칸은 두지 않음(Our Legacy 배치): 1개씩 담고, 장바구니에서 수량을 바꿈 ◆
  const ok = P.purchasable && pickable(variant());
  $('#toCart').disabled = $('#buyNow').disabled = !ok;
  $('#toCart').textContent = P.purchasable && !size ? '사이즈 선택' : '장바구니 담기';
  showMine();
}

/** 좋아요(다시 누르면 취소)·위시리스트·품절 옵션 재입고 알림(D5·D17). 회원만, 비회원은 로그인으로 */
function showMine() {
  if (!MY) return;
  const login = () => { location.href = 'login.html?next=' + encodeURIComponent(location.pathname + location.search); };
  const set = r => { MY = r; showMine(); };
  const like = el('button', {className: 'icon' + (MY.liked ? ' on' : ''), 'aria-pressed': String(MY.liked), onclick: () => ME ? act(like, async () => set(await api('POST', '/members/me/likes/' + id))) : login()},
    (MY.liked ? '♥ ' : '♡ ') + '좋아요 ' + MY.likeCount);
  const wish = el('button', {className: 'icon' + (MY.wished ? ' on' : ''), 'aria-pressed': String(MY.wished), onclick: () => ME ? act(wish, async () => {
    set(await api(MY.wished ? 'DELETE' : 'PUT', '/members/me/wishlist/' + id)); say(MY.wished ? '위시리스트에 담았습니다' : '위시리스트에서 뺐습니다', true, $('#msg2'));
  }) : login()}, MY.wished ? '위시리스트에 있음' : '위시리스트');
  const v = variant(), out = v && v.soldOut && !v.saleStopped && P.saleStatusCode !== 'END';
  let alert = null;
  if (out) {
    const waiting = MY.waitingVariantIds.includes(v.productVariantId);
    alert = waiting ? el('span', {className: 'note'}, '이 옵션은 재입고 알림을 신청했습니다(마이페이지에서 취소)')
      : el('button', {className: 'icon', onclick: () => ME ? act(alert, async () => { set(await api('POST', '/members/me/restock-alerts', {productVariantId: v.productVariantId})); say('들어오면 알려 드릴게요', true, $('#msg2')); }) : login()}, '재입고 알림 신청');
  }
  $('#mine').replaceChildren(like, wish, alert || '');
}

async function addToCart() {
  await api('POST', '/cart/items', {productVariantId: variant().productVariantId, quantity: qty});
}

(async () => {
  ({me: ME} = await header());
  [P, MY] = await Promise.all([api('GET', '/products/' + id), api('GET', `/products/${id}/my`).catch(() => null)]);
  document.title = P.productName + ' | ORAE';
  $('#crumb').replaceChildren(...['홈', ...P.path.map(p => [' › ', el('a', {href: 'list.html?g=' + p.displayGroupId}, p.displayGroupName)])].flat());
  $('#name').textContent = P.productName;
  $('#price').replaceChildren(price(P.price));
  $('#state').replaceChildren(P.saleStatusCode === 'END' ? el('p', {className: 'msg bad'}, '판매가 끝난 상품입니다') : P.soldOut ? el('p', {className: 'msg bad'}, '품절된 상품입니다') : '');
  const first = P.variants.find(pickable) || P.variants[0];
  color = first ? first.color.code : null;
  showImages();
  showOptions();
  // 정보 칸은 하나만 열림: 하나를 열면 다른 칸은 닫힘(Our Legacy와 같게). name 속성을 모르는 브라우저를 위해 직접도 닫음
  document.querySelectorAll('.acc details').forEach(d => d.addEventListener('toggle', () => {
    if (d.open) document.querySelectorAll('.acc details').forEach(o => { if (o !== d) o.open = false; });
  }));
  $('#toCart').onclick = () => act($('#toCart'), async () => { await addToCart(); say('장바구니에 담았습니다', true, $('#msg2')); });
  // 바로구매(DIRECT): 장바구니에 담지 않고 주문서로(장바구니 조건 10, D260)
  $('#buyNow').onclick = () => { location.href = `order.html?p=${P.productId}&v=${variant().productVariantId}&q=${qty}`; };
  $('#desc').replaceChildren(el('p', {}, P.productDescription || ''), el('p', {className: 'note'}, [P.productEnglishName, P.productCode].filter(Boolean).join(' · ')));
  $('#sizeGuide').onclick = e => { e.preventDefault(); $('#measureBox').open = true; $('#measureBox').scrollIntoView({block: 'nearest'}); };
  $('#materials').replaceChildren(...P.materials.map(m => el('div', {}, `· ${m.part.name || m.part.code} ${m.fiber.name || m.fiber.code} ${m.rate}%`)));
  const parts = [...new Map(P.measurements.map(m => [m.part.code, m.part])).values()];
  const sizes = [...new Map(P.measurements.map(m => [m.size.code, m.size])).values()];
  $('#measure').replaceChildren(sizes.length ? el('table', {}, el('tr', {}, el('th', {}, ''), parts.map(p => el('th', {}, p.name || p.code))),
    sizes.map(s => el('tr', {}, el('td', {}, s.name || s.code), parts.map(p => { const m = P.measurements.find(x => x.size.code === s.code && x.part.code === p.code); return el('td', {}, m ? m.lengthCm : ''); }))))
    : el('p', {className: 'note'}, '실측 정보가 없습니다'));
  $('#stylingBox').hidden = !P.stylingWith.length;
  $('#styling').replaceChildren(...P.stylingWith.map(card));
  const n = P.notice;
  const ym = n.manufactureYearMonth && /^\d{6}$/.test(n.manufactureYearMonth) ? `${n.manufactureYearMonth.slice(0, 4)}년 ${Number(n.manufactureYearMonth.slice(4))}월` : n.manufactureYearMonth;
  const rows = [['제조사', n.manufactureCompanyName], ['수입자', n.importerName], ['제조국', n.manufactureCountry && (n.manufactureCountry.name || n.manufactureCountry.code)],
    ['제조연월', ym], ['세탁 방법', n.washingMethodContent], ...n.items.map(i => [i.item.name || i.item.code, i.content]),
    ['품질보증기준', n.qualityWarrantyStandardContent], ['A/S', [n.asManagerName, n.asPhoneNumber].filter(Boolean).join(' ')]].filter(r => r[1]);
  $('#notice').replaceChildren(el('table', {}, rows.map(([a, b]) => el('tr', {}, el('th', {}, a), el('td', {}, b)))));
  await showReviews(P.productId);
  qnaForm(P.productId);
  await showQna(P.productId);
})().catch(e => say(e.message));

/** 후기(5-23 ◆): 숨기지 않은 것만, 최근 것부터 20개씩. 쓴 사람은 아이디 앞 3자만 */
async function showReviews(productId, page = 1) {
  const r = await api('GET', `/products/${productId}/reviews?page=${page}`);
  $('#reviewTitle').replaceChildren('후기', r.count ? el('small', {}, `${r.count}개 · 평균 ★ ${r.average}`) : '');
  $('#reviews').replaceChildren(...(r.rows.length ? r.rows.map(x => el('div', {className: 'review-item'},
    el('div', {}, el('b', {}, '★'.repeat(x.rating) + '☆'.repeat(5 - x.rating)), ` ${x.writer} · ${time(x.writtenAt).slice(0, 10)}${x.editedAt ? ' (고침)' : ''} · ${x.colorName || ''} / ${x.sizeName || ''}`),
    el('p', {}, x.content))) : [el('p', {className: 'note'}, '아직 후기가 없습니다. 구매확정한 뒤 주문 상세에서 쓸 수 있습니다.')]));
  const last = Math.max(1, Math.ceil(r.total / r.pageSize));
  $('#reviewPages').replaceChildren(last > 1 ? el('div', {}, el('button', {disabled: page <= 1, onclick: () => showReviews(productId, page - 1)}, '이전'), ` ${page} / ${last} `,
    el('button', {disabled: page >= last, onclick: () => showReviews(productId, page + 1)}, '다음')) : '');
}

/** 상품 문의(5-24 ◆): 회원만 씀, 비밀문의는 쓴 사람만 내용·답변을 봄, 답변 전에만 고치기·지우기 */
function qnaForm(productId) {
  if (!ME) { $('#qnaForm').replaceChildren(el('p', {className: 'note'}, el('a', {href: 'login.html?next=' + encodeURIComponent(location.pathname + location.search)}, '로그인'), '하면 문의를 남길 수 있습니다.')); return; }
  const text = el('textarea', {maxLength: 1000, rows: 3, placeholder: '사이즈·소재 등 궁금한 것을 적어 주세요(5자 이상)', 'aria-label': '문의 내용'});
  const secret = el('input', {type: 'checkbox', id: 'qnaSecret'});
  const b = el('button', {type: 'button', onclick: () => act(b, async () => {
    await api('POST', `/products/${productId}/inquiries`, {content: text.value.trim(), secret: secret.checked});
    text.value = ''; secret.checked = false; say('문의를 남겼습니다', true); await showQna(productId);
  })}, '문의 남기기');
  $('#qnaForm').replaceChildren(el('div', {className: 'review'}, text, el('div', {}, secret, el('label', {htmlFor: 'qnaSecret'}, ' 비밀 문의(나와 관리자만 봄) '), b)));
}

async function showQna(productId, page = 1) {
  const r = await api('GET', `/products/${productId}/inquiries?page=${page}`);
  $('#qnaTitle').replaceChildren('상품 문의', r.total ? el('small', {}, `${r.total}개`) : '');
  $('#qna').replaceChildren(...(r.rows.length ? r.rows.map(q => {
    const hiddenText = q.secret && q.content === null;
    const tools = q.mine && !q.answeredAt ? el('div', {},
      el('button', {type: 'button', className: 'small', onclick: e => {
        const item = e.target.closest('.review-item'), t = el('textarea', {maxLength: 1000, rows: 3, 'aria-label': '문의 고치기'});
        t.value = q.content;
        const save = el('button', {type: 'button', className: 'small', onclick: () => act(save, async () => {
          await api('PUT', '/members/me/inquiries/' + q.inquiryId, {content: t.value.trim(), secret: q.secret}); await showQna(productId, page);
        })}, '저장');
        item.querySelector('p').replaceWith(el('div', {className: 'review'}, t, save, ' ', el('button', {type: 'button', className: 'small', onclick: () => showQna(productId, page)}, '그만두기')));
      }}, '고치기'), ' ',
      el('button', {type: 'button', className: 'small', onclick: e => act(e.target, async () => { await api('DELETE', '/members/me/inquiries/' + q.inquiryId); await showQna(productId, page); })}, '지우기')) : '';
    return el('div', {className: 'review-item'},
      el('div', {}, el('b', {}, q.answeredAt ? '답변완료' : '답변대기'), ` ${q.writer} · ${time(q.writtenAt).slice(0, 10)}${q.secret ? ' · 🔒 비밀' : ''}`),
      el('p', {}, hiddenText ? '비밀 문의입니다.' : q.content),
      !hiddenText && q.answer ? el('p', {className: 'note'}, '↳ 답변: ' + q.answer) : '', tools);
  }) : [el('p', {className: 'note'}, '아직 문의가 없습니다.')]));
  const last = Math.max(1, Math.ceil(r.total / r.pageSize));
  $('#qnaPages').replaceChildren(last > 1 ? el('div', {}, el('button', {disabled: page <= 1, onclick: () => showQna(productId, page - 1)}, '이전'), ` ${page} / ${last} `,
    el('button', {disabled: page >= last, onclick: () => showQna(productId, page + 1)}, '다음')) : '');
}
