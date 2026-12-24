// AI 상담 창(에이전트 구현 플랜 3·4단계 ◆). 손님 화면과 관리자 화면이 같이 씀: window.oraeAgent({base, title, intro, fallback}).
// 서버하고만 이야기함(Anthropic 키·세션 번호는 화면에 오지 않음). 답은 text/event-stream을 fetch로 읽음(POST라서 EventSource 못 씀).
// 바꾸는 일(주문 취소, 1:1 문의, 적립금 조정)은 승인 카드에서 '허락'을 눌러야 실행됨.
(function () {
  function h(tag, props, ...kids) {
    const e = document.createElement(tag);
    for (const [k, v] of Object.entries(props || {})) k in e ? e[k] = v : e.setAttribute(k, v);
    for (const k of kids.flat()) if (k != null && k !== false) e.append(k);
    return e;
  }

  window.oraeAgent = function (cfg) {
    if (!document.querySelector('link[data-agent]')) document.head.append(h('link', {rel: 'stylesheet', href: '/shop/agent.css', 'data-agent': '1'}));
    const log = h('div', {className: 'agent-log', role: 'log', 'aria-live': 'polite'});
    const consent = h('input', {type: 'checkbox', id: 'agent-consent'});
    const consentRow = h('label', {className: 'agent-consent', htmlFor: 'agent-consent'}, consent,
      h('span', {}, cfg.local
        ? '연습용 상담입니다. 대화는 바깥으로 보내지 않고 이 쇼핑몰 서버 안에서만 처리합니다. 이에 동의합니다.'
        : '대화 내용과 답에 필요한 주문, 적립금 정보가 AI 처리를 위해 Anthropic(미국)으로 전송되고, 마지막 대화 뒤 30일까지 보관된 다음 지워집니다. 이에 동의합니다.'));
    const input = h('textarea', {rows: 2, maxLength: 1000, placeholder: '궁금한 것을 적어 주세요'});
    const send = h('button', {type: 'submit'}, '보내기');
    const form = h('form', {className: 'agent-form'}, input, send);
    const close = h('button', {type: 'button', className: 'agent-x', 'aria-label': '닫기'}, '×');
    const reset = h('button', {type: 'button', className: 'agent-reset'}, '새 대화');
    const panel = h('section', {className: 'agent-panel', hidden: true, 'aria-label': cfg.title},
      h('header', {}, h('b', {}, cfg.title + (cfg.local ? ' (연습용)' : '')), reset, close),
      log, consentRow, form,
      cfg.fallback ? h('a', {className: 'agent-fallback', href: cfg.fallback}, '사람에게 묻기: 1:1 문의') : null);
    document.body.append(panel);
    let started = false, busy = false, bubble = null;

    const line = (who, text) => { const p = h('p', {className: 'agent-' + who}, text); log.append(p); log.scrollTop = log.scrollHeight; return p; };
    const lock = on => { busy = on; send.disabled = on; input.disabled = on; };

    function card(c) {
      const yes = h('button', {type: 'button'}, '허락'), no = h('button', {type: 'button', className: 'ghost'}, '거절');
      const box = h('div', {className: 'agent-card'}, h('b', {}, '승인이 필요합니다'), h('p', {}, c.what), h('div', {}, yes, no));
      const pick = allow => { yes.disabled = no.disabled = true; box.classList.add('done'); box.append(h('small', {}, allow ? '허락함' : '거절함'));
        stream(cfg.base + '/calls/' + encodeURIComponent(c.eventId), {allow}); };
      yes.onclick = () => pick(true); no.onclick = () => pick(false);
      log.append(box); log.scrollTop = log.scrollHeight;
    }

    function on(event, data) {
      if (event === 'message') { bubble = bubble || line('bot', ''); bubble.textContent += (bubble.textContent ? '\n' : '') + data.text; }
      else if (event === 'approval') { bubble = null; card(data); }
      else if (event === 'tool') { bubble = null; if (data.status === 'FAILED') line('note', '확인 중 문제가 생겼습니다'); }
      else if (event === 'error') { bubble = null; line('note', data.message); }
    }

    async function stream(path, body) {
      lock(true); bubble = null;
      try {
        const res = await fetch(path, {method: 'POST', headers: {'Content-Type': 'application/json'}, body: JSON.stringify(body)});
        if (!res.ok) { const e = await res.json().catch(() => ({})); line('note', e.message || '보내지 못했습니다'); return; }
        started = true; consentRow.hidden = true;
        const reader = res.body.getReader(), dec = new TextDecoder();
        let buf = '';
        for (;;) {
          const {value, done} = await reader.read();
          if (done) break;
          buf += dec.decode(value, {stream: true});
          let i;
          while ((i = buf.indexOf('\n\n')) >= 0) {
            const chunk = buf.slice(0, i); buf = buf.slice(i + 2);
            const ev = /^event: (.*)$/m.exec(chunk), da = /^data: (.*)$/m.exec(chunk);
            if (ev && da) on(ev[1], JSON.parse(da[1]));
          }
        }
      } catch (e) {
        line('note', '연결이 끊겼습니다. 다시 보내 주세요');
      } finally { lock(false); input.focus(); }
    }

    form.onsubmit = e => {
      e.preventDefault();
      const text = input.value.trim();
      if (!text || busy) return;
      if (!started && !consent.checked) { line('note', '먼저 아래 안내에 동의해 주세요'); return; }
      line('me', text); input.value = '';
      stream(cfg.base + '/messages', {text, consent: consent.checked});
    };
    input.onkeydown = e => { if (e.key === 'Enter' && !e.shiftKey && !e.isComposing) { e.preventDefault(); form.requestSubmit(); } };
    close.onclick = () => { panel.hidden = true; };
    reset.onclick = async () => { await fetch(cfg.base + '/end', {method: 'POST'}); log.replaceChildren(); started = false; consentRow.hidden = false; consent.checked = false; line('bot', cfg.intro); };

    let loaded = false;
    return async function open() {
      panel.hidden = !panel.hidden;
      if (panel.hidden || loaded) { input.focus(); return; }
      loaded = true;
      line('bot', cfg.intro);
      // 화면을 다시 열었을 때 승인을 기다리던 일이 있으면 다시 보여 줌(끊긴 뒤 다시 연결)
      const st = await fetch(cfg.base + '/status').then(r => r.json()).catch(() => ({pending: []}));
      if (st.pending && st.pending.length) { started = true; consentRow.hidden = true; st.pending.forEach(card); }
      input.focus();
    };
  };
})();
