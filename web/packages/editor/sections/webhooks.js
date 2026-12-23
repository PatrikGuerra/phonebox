// Settings > Webhooks: the values pushed to the panel, and the test buttons.
// Uses the page script's globals (cfg, $, h, t ...) by name until they move here too.
import { changed, toast } from '../store.js';

function renderWebhooks(lan) {
  const local = `http://127.0.0.1:${location.port || 8765}`;
  const host = lan?.active && lan.hosts?.length ? `https://${lan.hosts[0]}:${lan.port}` : null;
  const token = cfg.lan?.webhookToken || '';
  const ex = [
    [t('s.wh.exNumber'), `curl -X POST ${local}/api/push/temperature -d 21.5`],
    [t('s.wh.exStatus'), `curl -X POST ${local}/api/push/build -H "Content-Type: application/json" -d "{\\"value\\":\\"passed\\",\\"sub\\":\\"main · 3m 12s\\"}"`],
    [t('s.wh.exList'), `curl -X POST ${local}/api/push/todo -H "Content-Type: application/json" -d "[\\"Ship 0.6.2\\",\\"Buy milk\\"]"`],
    [t('s.wh.exTtl'), `curl -X POST "${local}/api/push/door?ttl=600" -d open`],
    [t('s.wh.exNotify'), `curl -X POST ${local}/api/notify -H "Content-Type: application/json" -d "{\\"title\\":\\"Deploy\\",\\"text\\":\\"Production is live\\",\\"level\\":\\"ok\\"}"`],
    [t('s.wh.exGoto'), `curl -X POST ${local}/api/goto/music`],
    [t('s.wh.exGotoNext'), `curl -X POST ${local}/api/goto/next`],
    [t('s.wh.exRefresh'), `curl -X POST ${local}/api/refresh`],
    ['PowerShell', `Invoke-RestMethod -Method Post ${local}/api/push/cpu-fan -Body 1450`],
  ];
  // the label is not called `t`: that name is the translation helper, and shadowing it made these examples throw
  $('whExamples').replaceChildren(...ex.map(([label, c]) => h('div', { class: 'ex' }, h('span', {}, label), h('code', { class: 'cmdline', title: t('s.wh.clickToCopy'), onclick: () => { navigator.clipboard?.writeText(c); toast(t('s.wh.copied')); } }, c))));
  $('whLan').replaceChildren(host
    ? h('div', {}, h('p', { class: 'hint', style: { marginTop: 0 } }, t('s.wh.lanHint')),
      h('div', { class: 'row', style: { gap: '8px', margin: '0 0 8px' } }, h('code', {}, token ? token.slice(0, 6) + '…' : tc('(generated on save)')),
        h('button', { class: 'btn sm', disabled: !token, onclick: () => { navigator.clipboard?.writeText(token); toast(t('s.js.webhookKeyCopied')); } }, t('s.wh.copyKey')),
        h('button', { class: 'btn sm', onclick: () => { cfg.lan = { ...(cfg.lan || {}), webhookToken: '' }; changed(); toast(t('s.js.webhookKeyOnSave')); } }, t('s.k.newKey'))),
      h('code', { class: 'cmdline', onclick: () => { navigator.clipboard?.writeText(`curl -k -X POST ${host}/api/push/temperature -H "Authorization: Bearer ${token}" -d 21.5`); toast(t('s.wh.copied')); } },
        `curl -k -X POST ${host}/api/push/temperature -H "Authorization: Bearer ${token.slice(0, 6)}…" -d 21.5`))
    : h('p', { class: 'hint', style: { margin: 0 } }, tc('Turn on "Wi-Fi & Tailscale" in General to accept webhooks from other machines too. From this PC no token is needed.')));
}

async function loadPushed() {
  if (location.hash !== '#webhooks') return;
  try {
    const r = await (await fetch('/api/push')).json();
    const items = Object.entries(r.items || {}).sort((a, b) => b[1].at - a[1].at);
    $('whItems').replaceChildren(...(items.length ? items.map(([k, v]) => h('tr', {},
      h('td', {}, h('code', {}, k)), h('td', { class: 'val' }, JSON.stringify(v.data)), h('td', { class: 'hint' }, h('bdi', {}, new Date(v.at).toLocaleString())),
      h('td', {}, h('button', { class: 'btn sm danger', onclick: async () => { await fetch('/api/push/' + encodeURIComponent(k), { method: 'DELETE' }); loadPushed(); } }, t('s.r.del')))))
      : [h('tr', {}, h('td', { colspan: 4, class: 'hint' }, t('s.wh.nothingPushed')))]));
  } catch (_) {}
}

async function postJson(url, body) {
  const r = await fetch(url, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: body == null ? '' : JSON.stringify(body) });
  if (!r.ok) throw new Error((await r.json().catch(() => ({}))).error || 'HTTP ' + r.status);
}

/** Minimal HTML5 drag-and-drop reordering. */
function dragSort(el, arr, done) {
  el.addEventListener('dragstart', (e) => { el.classList.add('dragging'); e.dataTransfer.setData('text/plain', el.dataset.i); });
  el.addEventListener('dragend', () => el.classList.remove('dragging'));
  el.addEventListener('dragover', (e) => { e.preventDefault(); el.classList.add('over'); });
  el.addEventListener('dragleave', () => el.classList.remove('over'));
  el.addEventListener('drop', (e) => {
    e.preventDefault();
    el.classList.remove('over');
    const from = +e.dataTransfer.getData('text/plain'), to = +el.dataset.i;
    if (Number.isNaN(from) || from === to) return;
    const [x] = arr.splice(from, 1);
    arr.splice(to, 0, x);
    done(from, to);
  });
}


const whTry = (fn, ok) => async () => { try { await fn(); toast(tc(ok)); loadPushed(); } catch (e) { toast(e.message, true); } };
$('whNotify').onclick = whTry(() => postJson('/api/notify', { title: 'PhoneBox', text: tc('Hello from the settings page'), level: 'ok' }), 'Sent — look at the phone');
$('whPush').onclick = whTry(() => postJson('/api/push/demo', { value: Math.round(Math.random() * 100), unit: '%', sub: tc('sent ') + new Date().toLocaleTimeString() }), 'Pushed "demo"');
$('whRefresh').onclick = whTry(() => postJson('/api/refresh'), 'The panel refreshes');
$('whReload').onclick = whTry(() => postJson('/api/refresh?reload=1'), 'The panel reloads');
$('whClear').onclick = async () => { if (!confirm(t('s.js.deletePushed'))) return; await fetch('/api/push', { method: 'DELETE' }); loadPushed(); };
setInterval(loadPushed, 4000);

// the page script and the other parts call these by name
Object.assign(globalThis, { renderWebhooks, loadPushed, dragSort });
