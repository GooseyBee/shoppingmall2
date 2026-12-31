// 관리자 상품 등록·수정 화면: 기본 정보, 판매상태, 단품·재고, 소재·고시·실측, 사진, 가격, 전시(진열·대표 카테고리·함께 스타일링)를 다룸
let id = new URLSearchParams(location.search).get('id'), C = {}, P = null, canEdit = false, canStock = false, canDelete = false;
// nm: 코드값을 이름으로, val: 칸 글자(비면 null), num: 칸 숫자, local: datetime-local 칸에 넣을 모양, won: 원 단위 표시
const nm = (g, v) => (C[g] || {})[v] || v || '';
const val = s => { const v = $(s).value.trim(); return v === '' ? null : v; };
const num = s => { const v = val(s); return v === null ? null : Number(v); };
const local = s => s ? String(s).slice(0, 16) : '';
const won = n => n == null ? '' : Number(n).toLocaleString() + '원';

/** 줄 편집기: cols = [[이름, 'select'|'text'|'number', 코드그룹 또는 속성]] */
function editor(box, cols, rows, save) {
  const tbody = el('tbody');
  const add = r => {
    const tr = el('tr', {}, cols.map(([k, type, g]) => el('td', {}, type === 'select'
      ? Object.assign(el('select', {'data-k': k}, ...options(C[g], '고르기')), {value: r[k] ?? ''})
      : el('input', {type, value: r[k] ?? '', 'data-k': k, ...(g || {})}))),
      el('td', {}, el('button', {type: 'button', className: 'small', onclick: () => tr.remove()}, '빼기')));
    tbody.append(tr);
  };
  rows.forEach(add);
  const read = () => [...tbody.rows].map(tr => Object.fromEntries([...tr.querySelectorAll('[data-k]')].map(i => [i.dataset.k, i.value.trim() === '' ? null : i.type === 'number' ? Number(i.value) : i.value.trim()])));
  const saveBtn = el('button', {type: 'button', className: 'main', onclick: () => act(saveBtn, async () => { await api('PUT', `/products/${id}/${save}`, read()); say('저장했습니다', true); await load(); })}, '저장');
  box.replaceChildren(el('div', {className: 'scroll'}, el('table', {}, el('thead', {}, el('tr', {}, cols.map(c => el('th', {}, c[3])), el('th'))), tbody)),
    canEdit ? el('div', {className: 'row'}, el('button', {type: 'button', className: 'small', onclick: () => add({})}, '줄 더하기'), saveBtn) : '');
}

// 기본 정보 칸들을 읽어 상품 저장(POST·PUT /products)에 보낼 모양으로 만듦
function baseBody() {
  return {productCode: val('#productCode'), productName: val('#productName'), productEnglishName: val('#productEnglishName'),
    productDescription: val('#productDescription'), seasonCode: val('#seasonCode'), saleEndAt: val('#saleEndAt'),
    maxPurchaseQuantity: num('#maxPurchaseQuantity'), noticeTypeCode: val('#noticeTypeCode'), manufactureCompanyName: val('#manufactureCompanyName'),
    importerName: val('#importerName'), manufactureCountryCode: val('#manufactureCountryCode'), manufactureYearMonth: val('#manufactureYearMonth'),
    washingMethodContent: val('#washingMethodContent'), heeledWomenShoes: $('#heeledWomenShoes').checked,
    functionalProduct: $('#functionalProduct').checked, kcCertificationTarget: $('#kcCertificationTarget').checked, productVideoUrl: val('#productVideoUrl')};
}

// 상품 한 건을 불러와(GET /products/{id}) 기본 정보·판매상태·단품·소재·고시·실측·가격·이력 칸을 모두 다시 채움
async function load() {
  P = await api('GET', '/products/' + id);
  document.title = P.product_name + ' - 관리자';
  for (const k of ['productName', 'productEnglishName', 'productDescription', 'productVideoUrl', 'seasonCode', 'maxPurchaseQuantity', 'noticeTypeCode',
    'manufactureCompanyName', 'manufactureCountryCode', 'importerName', 'manufactureYearMonth', 'washingMethodContent'])
    $('#' + k).value = P[k.replace(/[A-Z]/g, c => '_' + c.toLowerCase())] ?? '';
  $('#productCode').value = P.product_code; $('#productCode').readOnly = true;
  $('#heeledWomenShoes').checked = !!P.is_heeled_women_shoes; $('#functionalProduct').checked = !!P.is_functional_product;
  $('#kcCertificationTarget').checked = !!P.is_kc_certification_target;
  $('#saleEndAt').value = local(P.sale_end_at);
  $('#rest').hidden = false;
  $('#videoBox').hidden = !P.product_video_url;
  if (P.product_video_url) $('#videoPreview').src = P.product_video_url; else $('#videoPreview').removeAttribute('src');
  $('#missing').hidden = !P.missingForSale.length;
  $('#missing').textContent = '판매하려면 채울 것: ' + P.missingForSale.join(', ');

  // 판매상태
  const st = P.sale_status_code;
  $('#statusNow').textContent = `: ${nm('SALE_STAT', st)}${P.sale_start_at ? ` · 시작 ${time(P.sale_start_at)}` : ''}${P.sale_end_at ? ` · 종료 ${time(P.sale_end_at)}` : ''}`;
  const moves = {READY: [['ON_SALE', '지금 판매 시작']], ON_SALE: [['PAUSE', '일시중지'], ['END', '판매종료']], PAUSE: [['ON_SALE', '다시 판매'], ['END', '판매종료']], END: [['ON_SALE', '다시 판매']]}[st] || [];
  $('#statusTools').replaceChildren(...(canEdit ? moves.map(([to, t]) => {
    const b = el('button', {className: 'main', onclick: () => act(b, async () => {
      if (to === 'END' && !confirm('판매종료하면 목록에서 사라집니다. 바꿀까요?')) return;
      await api('POST', `/products/${id}/status`, {saleStatusCode: to}); say(t + ': 바꿨습니다', true); await load();
    })}, t);
    return b;
  }) : []));
  $('#reserve').hidden = $('#unreserve').hidden = $('#reserveAt').hidden = !(canEdit && st === 'READY');
  $('#reserveAt').value = st === 'READY' ? local(P.sale_start_at) : '';

  // 단품
  $('#variants').replaceChildren(...P.variants.map(v => row([nm('COLR', v.color_code), nm('SIZE', v.size_code), v.product_variant_code, v.stock_quantity,
    v.reserved_quantity, v.held_quantity, v.sellable_quantity, v.stock_alert_quantity ?? '', v.is_variant_sale_stopped ? '판매중지' : '판매', el('td', {}, canStock && el('button', {className: 'small', onclick: async () => {
      const q = await ask('입고', `${nm('COLR', v.color_code)} / ${nm('SIZE', v.size_code)}: 들어온 개수`, '개수', true);
      if (q === null) return;
      try { await api('POST', `/product-variants/${v.product_variant_id}/stock-in`, {quantity: Number(q)}); say('입고했습니다', true); await load(); } catch (e) { say(e.message); }
    }}, '입고'), canEdit && el('button', {className: 'small', onclick: async () => {
      const q = await ask('재고 알림 기준', '팔 수 있는 개수가 이 개수 이하가 되면 알립니다. 비우면 알리지 않습니다', '개수');
      if (q === null) return;
      try { await api('PUT', `/product-variants/${v.product_variant_id}`, {stockAlertQuantity: q === '' ? null : Number(q)}); await load(); } catch (e) { say(e.message); }
    }}, '알림 기준'), canEdit && el('button', {className: 'small', onclick: async () => {
      const stop = !v.is_variant_sale_stopped;
      if (!confirm(v.product_variant_code + (stop ? ' 단품 판매를 멈출까요? 장바구니 담기·주문이 막히고, 이미 받은 주문은 그대로 보냅니다' : ' 단품을 다시 팔까요?'))) return;
      try { await api('PUT', `/product-variants/${v.product_variant_id}/sale-stopped`, {saleStopped: stop}); say(stop ? '판매를 멈췄습니다' : '다시 팝니다', true); await load(); } catch (e) { say(e.message); }
    }}, v.is_variant_sale_stopped ? '판매 다시 시작' : '판매중지'), canDelete && el('button', {className: 'small', onclick: async () => {
      if (!confirm(v.product_variant_code + ' 단품을 지울까요? 주문·재고 기록이 있으면 지울 수 없습니다')) return;
      try { await api('DELETE', `/product-variants/${v.product_variant_id}`); say('지웠습니다', true); await load(); } catch (e) { say(e.message); }
    }}, '지우기'))])));

  // 이미지
  images = P.images.map(i => ({imageUrl: i.image_url, colorCode: i.color_code}));
  drawImages();

  editor($('#materials'), [['materialPartCode', 'select', 'MATR_PART', '부위'], ['fiberCode', 'select', 'FIBR', '섬유'], ['materialRate', 'number', {min: 1, max: 100, className: 'w6'}, '혼용률(%)']],
    P.materials.map(m => ({materialPartCode: m.material_part_code, fiberCode: m.fiber_code, materialRate: m.material_rate})), 'materials');
  editor($('#notices'), [['noticeItemCode', 'select', 'NOTICE_ITEM', '항목'], ['noticeContent', 'text', {size: 50}, '내용']],
    P.notices.map(n => ({noticeItemCode: n.notice_item_code, noticeContent: n.notice_content})), 'notices');
  editor($('#measurements'), [['sizeCode', 'select', 'SIZE', '사이즈'], ['measurementPartCode', 'select', 'MSR_PART', '부위'], ['measurementLength', 'number', {step: '0.1', min: '0.1', className: 'w6'}, '길이(cm)']],
    P.measurements.map(m => ({sizeCode: m.size_code, measurementPartCode: m.measurement_part_code, measurementLength: m.measurement_length})), 'measurements');

  // 가격
  const now = new Date();
  $('#prices').replaceChildren(...P.prices.map(p => row([`${time(p.price_start_at)} ~ ${p.price_end_at ? time(p.price_end_at) : ''}`, won(p.normal_price),
    p.discount_method_code === 'RATE' ? p.discount_rate + '%' : p.discount_method_code === 'PRICE' ? won(p.discount_price) : '없음',
    el('td', {}, canDelete && new Date(p.price_start_at) > now && el('button', {className: 'small', onclick: async () => {
      if (!confirm('예약한 가격을 지울까요?')) return;
      try { await api('DELETE', `/products/${id}/prices?priceStartAt=${encodeURIComponent(p.price_start_at)}`); await load(); } catch (e) { say(e.message); }
    }}, '예약 지우기'))])));
  $('#history').replaceChildren(...P.statusHistory.map(h => row([time(h.sale_status_changed_at),
    `${h.previous_sale_status_code ? nm('SALE_STAT', h.previous_sale_status_code) + ' → ' : ''}${nm('SALE_STAT', h.changed_sale_status_code)}`, h.worker_id ? '관리자 ' + h.worker_id : '자동'])));
}

// 화면에서 고치는 중인 사진 목록('이미지 저장'을 눌러야 서버에 들어감)
let images = [];
// 사진 목록을 그림: 사진마다 색 고르기, 위로(순서 바꾸기), 빼기 단추. 첫 사진이 대표
function drawImages() {
  const colors = Object.fromEntries([...new Set(P.variants.map(v => v.color_code))].map(c => [c, nm('COLR', c)]));
  $('#images').replaceChildren(...images.map((im, i) => el('div', {className: 'row'}, thumb(im.imageUrl, 'thumb80'),
    `${i + 1}${i === 0 ? '(대표)' : ''}`, Object.assign(el('select', {onchange: e => im.colorCode = e.target.value || null}, ...options(colors, '모든 색')), {value: im.colorCode || ''}),
    canEdit && el('button', {type: 'button', className: 'small', disabled: i === 0, onclick: () => { images.splice(i - 1, 0, images.splice(i, 1)[0]); drawImages(); }}, '위로'),
    canEdit && el('button', {type: 'button', className: 'small', onclick: () => { images.splice(i, 1); drawImages(); }}, '빼기'))));
  if (!images.length) $('#images').append(el('p', {className: 'note'}, '이미지가 없습니다'));
}

// 사진 파일을 고르면 파일마다 POST /product-images로 올리고 사진 목록에 더함
$('#file').onchange = () => act($('#file'), async () => {
  for (const f of $('#file').files) {
    const fd = new FormData(); fd.append('file', f);
    const res = await fetch('/api/admin/product-images', {method: 'POST', body: fd});
    const data = await res.json().catch(() => ({}));
    if (!res.ok) throw new Error(data.message || '올리지 못했습니다');
    images.push({imageUrl: data.imageUrl, colorCode: null});
  }
  $('#file').value = '';
  drawImages();
  say('올렸습니다. "이미지 저장"을 눌러야 상품에 들어갑니다', true);
});
// 이미지 저장: 지금 사진 목록과 순서를 PUT /products/{id}/images로 저장
$('#saveImages').onclick = () => act($('#saveImages'), async () => { await api('PUT', `/products/${id}/images`, images); say('이미지를 저장했습니다', true); await load(); });

// 기본 정보 저장: 상품 번호가 있으면 고치고(PUT), 없으면 새로 등록(POST)한 뒤 주소에 번호를 붙이고 다시 불러옴
$('#base').addEventListener('submit', e => {
  e.preventDefault();
  act($('#saveBase'), async () => {
    if (id) { await api('PUT', '/products/' + id, baseBody()); say('저장했습니다', true); await load(); return; }
    const r = await api('POST', '/products', baseBody());
    id = r.productId;
    history.replaceState(null, '', 'product.html?id=' + id);
    say('등록했습니다(준비중). 아래에서 단품·이미지·가격을 채워 주세요', true);
    await load();
  }).then(() => $('#msg').scrollIntoView({block: 'center'}));
});

// 판매 예약: 고른 일시에 판매가 시작되게 저장. 바로 아래 줄은 예약 취소
$('#reserve').onclick = () => act($('#reserve'), async () => {
  if (!val('#reserveAt')) throw new Error('예약 일시를 적어 주세요');
  await api('POST', `/products/${id}/status`, {saleStatusCode: 'READY', saleStartAt: val('#reserveAt')}); say('판매를 예약했습니다', true); await load();
});
$('#unreserve').onclick = () => act($('#unreserve'), async () => { await api('POST', `/products/${id}/status`, {saleStatusCode: 'READY'}); say('예약을 취소했습니다', true); await load(); });

// 단품 만들기: 고른 색 × 사이즈로 단품을 만들고(POST .../variants), 첫 입고 수량을 적었으면 단품마다 입고
$('#addVariants').onclick = () => act($('#addVariants'), async () => {
  const pick = box => [...box.querySelectorAll('input:checked')].map(i => i.value);
  const r = await api('POST', `/products/${id}/variants`, {colorCodes: pick($('#colors')), sizeCodes: pick($('#sizes')), stockAlertQuantity: num('#alertQty')});
  const first = num('#firstQty') || 0;
  if (first > 0) for (const v of r.productVariantIds) await api('POST', `/product-variants/${v}/stock-in`, {quantity: first});
  say(`단품 ${r.productVariantIds.length}개를 만들었습니다${first > 0 ? `(각 ${first}개 입고)` : ''}`, true);
  await load();
});

// 할인 방식에 따라 할인율·할인금액 칸을 보이거나 숨김
$('#method').onchange = () => { $('#rate').hidden = $('#method').value !== 'RATE'; $('#dcPrice').hidden = $('#method').value !== 'PRICE'; };
// 가격 넣기: 정상가·할인·시작 일시를 POST /products/{id}/prices로 저장
$('#addPrice').onclick = () => act($('#addPrice'), async () => {
  const m = $('#method').value || 'NONE';
  await api('POST', `/products/${id}/prices`, {normalPrice: num('#normalPrice'), discountMethodCode: m, discountRate: m === 'RATE' ? num('#rate') : null,
    discountPrice: m === 'PRICE' ? num('#dcPrice') : null, priceStartAt: val('#priceStart')});
  say('가격을 넣었습니다', true);
  $('#priceStart').value = '';
  await load();
});

// ───────── 전시: 진열된 곳·대표 카테고리·함께 스타일링(5-10, DISPLAY 권한) ─────────
let canDisplay = false, canDisplayEdit = false, links = [];
// 전시 정보를 불러와(GET /products/{id}/display) 진열된 곳·대표 카테고리 고르기·함께 스타일링 목록을 채움
async function loadDisplay() {
  if (!canDisplay || !id) return;
  const d = await api('GET', `/products/${id}/display`);
  $('#displayBox').hidden = false;
  $('#displayedIn').textContent = d.groups.length ? d.groups.map(g => g.display_group_name + (g.display_type_code === 'EXH' ? '(기획전)' : '')).join(', ') : '아직 없음';
  $('#representative').replaceChildren(el('option', {value: ''}, '없음'),
    ...d.groups.filter(g => g.display_type_code === 'CAT').map(g => el('option', {value: g.display_group_id}, g.display_group_name)));
  $('#representative').value = d.representativeDisplayGroupId ?? '';
  links = d.links.map(l => ({id: l.linked_product_id, code: l.product_code, name: l.product_name, status: l.sale_status_code}));
  drawLinks();
}
// 함께 스타일링 상품 표를 그림: 순서 바꾸기(↑↓)·빼기 단추
function drawLinks() {
  $('#links').replaceChildren(...links.map((l, i) => row([i + 1, l.id, l.code || '', l.name || '(저장하면 보임)', nm('SALE_STAT', l.status),
    el('td', {},
      el('button', {type: 'button', className: 'small', disabled: !canDisplayEdit || i === 0, onclick: () => { [links[i - 1], links[i]] = [links[i], links[i - 1]]; drawLinks(); }}, '↑'),
      el('button', {type: 'button', className: 'small', disabled: !canDisplayEdit || i === links.length - 1, onclick: () => { [links[i + 1], links[i]] = [links[i], links[i + 1]]; drawLinks(); }}, '↓'),
      el('button', {type: 'button', className: 'small', disabled: !canDisplayEdit, onclick: () => { links.splice(i, 1); drawLinks(); }}, '빼기'))])));
  if (!links.length) $('#links').append(el('tr', {}, el('td', {colSpan: 6, className: 'center'}, '연결한 상품이 없습니다')));
}
// 상품 번호로 함께 스타일링 줄 더하기
$('#addLink').onclick = () => { const n = num('#linkNo'); if (n) { links.push({id: n}); $('#linkNo').value = ''; drawLinks(); } };
// 함께 스타일링 목록 저장(PUT /products/{id}/links)
$('#saveLinks').onclick = () => act($('#saveLinks'), async () => {
  await api('PUT', `/products/${id}/links`, links.map(l => ({linkedProductId: l.id, productLinkTypeCode: 'STYLING'}))); say('함께 스타일링 된 아이템을 저장했습니다', true); await loadDisplay();
});
// 대표 카테고리 저장(PUT /products/{id}/representative-category)
$('#saveRepresentative').onclick = () => act($('#saveRepresentative'), async () => {
  await api('PUT', `/products/${id}/representative-category`, {displayGroupId: val('#representative') && Number(val('#representative'))}); say('대표 카테고리를 저장했습니다', true); await loadDisplay();
});

// 처음 열 때: 위쪽 메뉴를 그리고 권한(수정·삭제·재고·전시)을 확인, 코드 목록으로 고르기 칸을 채운 뒤 상품 번호가 있으면 불러옴
(async () => {
  const me = await header(id ? '상품 수정' : '상품 등록', 'PRODUCT');
  canEdit = me.full || me.permissions.includes('PRODUCT:EDIT');
  canDelete = me.full || me.permissions.includes('PRODUCT:DELETE');
  canStock = me.full || me.permissions.includes('STOCK:EDIT');
  C = await api('GET', '/product-codes');
  for (const [sel, g] of [['#seasonCode', 'SEASON'], ['#noticeTypeCode', 'NOTICE_TYPE'], ['#manufactureCountryCode', 'COUNTRY']]) $(sel).replaceChildren(...options(C[g], '없음'));
  $('#method').replaceChildren(...options(C.DC_MTHD));
  const boxes = (g) => Object.entries(C[g]).map(([v, t]) => el('label', {}, el('input', {type: 'checkbox', value: v}), t, ' '));
  $('#colors').replaceChildren(...boxes('COLR'));
  $('#sizes').replaceChildren(...boxes('SIZE'));
  if (!canEdit) { for (const e of document.querySelectorAll('#base input, #base select, #base textarea, #base button')) e.disabled = true; }
  for (const s of ['#addVariants', '#saveImages', '#file', '#addPrice']) $(s).disabled = !canEdit;
  canDisplay = me.full || me.permissions.includes('DISPLAY:VIEW');
  canDisplayEdit = me.full || me.permissions.includes('DISPLAY:EDIT');
  for (const s of ['#saveRepresentative', '#representative', '#addLink', '#saveLinks', '#linkNo']) $(s).disabled = !canDisplayEdit;
  if (id) { await load(); await loadDisplay(); }
})().catch(e => say(e.message));
