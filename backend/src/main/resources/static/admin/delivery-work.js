// 송장 목록과 송장 상세가 함께 쓰는 처리. 했으면 true
// 고른 송장들을 택배사에 넘긴 것으로 바꿈: 확인 창 뒤 POST /deliveries/hand-over
async function handOver(ids) {
  if (await ask('택배사에 넘김', `송장 ${ids.length}장을 택배사에 넘긴 것으로 바꿉니다. 넘긴 뒤에는 송장을 취소할 수 없고, 손님 화면에 배송중으로 보입니다.`, null) === null) return false;
  await api('POST', '/deliveries/hand-over', {deliveryIds: ids});
  return true;
}

/** 도착한 일시를 묻고 한 번 더 확인한다(되돌릴 수 없음) */
function complete(ids) {
  return new Promise((done, fail) => {
    const at = el('input', {id: 'at', type: 'datetime-local', value: minute(), max: minute(), required: true}), place = el('input', {id: 'place', maxLength: 100, placeholder: '경비실 등, 없으면 비워 둠'});
    const ok = el('button', {className: 'main'}, '배송완료'), sure = el('input', {id: 'sure', type: 'checkbox', required: true});
    const form = el('form', {}, el('h2', {}, '배송완료'), el('p', {}, `송장 ${ids.length}장을 배송완료로 바꿉니다.`),
      el('div', {className: 'row'}, el('label', {htmlFor: 'at'}, '도착한 일시'), at), ids.length === 1 && el('div', {className: 'row'}, el('label', {htmlFor: 'place'}, '수령장소'), place),
      el('div', {className: 'row'}, sure, el('label', {htmlFor: 'sure', style: 'width:auto'}, '도착한 것을 확인했습니다. 되돌릴 수 없습니다.')),
      el('div', {className: 'row'}, ok, el('button', {type: 'button', onclick: () => d.close()}, '취소')));
    const d = el('dialog', {}, form);
    let finished = false;
    form.addEventListener('submit', async e => {
      e.preventDefault();
      ok.disabled = true;
      finished = true;
      try { await api('POST', '/deliveries/complete', {deliveryIds: ids, completedAt: at.value, receivePlace: ids.length === 1 ? place.value : null}); done(true); } catch (x) { fail(x); }
      d.close();
    });
    d.addEventListener('close', () => { d.remove(); if (!finished) done(false); });
    document.body.append(d);
    d.showModal();
  });
}
