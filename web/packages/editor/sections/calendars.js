// Settings > Calendars and the other integrations of that tab (Home Assistant, Vikunja, glucose, photos, MQTT).
// Uses the page script's globals (cfg, $, h, t ...) by name until they move here too.
import { changed } from '../store.js';

const CAL_COLORS = ['#60a5fa', '#f472b6', '#34d399', '#fbbf24', '#a78bfa', '#f87171'];
function renderCalendars() {
  cfg.calendars ??= [];
  $('calList').replaceChildren(...cfg.calendars.map((c, i) => h('div', { class: 'cal-row' },
    h('input', { type: 'text', value: c.name || '', placeholder: 'Name, e.g. Work', oninput: (e) => { c.name = e.target.value; changed(); } }),
    h('input', { type: 'text', class: 'cal-url', value: c.url || '', placeholder: 'https://calendar.google.com/calendar/ical/…/basic.ics', spellcheck: 'false',
      oninput: (e) => { c.url = e.target.value.trim(); changed(); } }),
    h('input', { type: 'color', value: c.color || CAL_COLORS[i % CAL_COLORS.length], title: 'Colour', oninput: (e) => { c.color = e.target.value; changed(); } }),
    h('button', { class: 'btn sm danger', onclick: () => { cfg.calendars.splice(i, 1); renderCalendars(); changed(); } }, t('s.js.remove')))));
}
$('installApp').onclick = async () => {
  $('installApp').disabled = true;
  $('appMissingText').textContent = tc('downloading and installing… (allow it on the phone if it asks)');
  try {
    const r = await fetch('/api/phone/install', { method: 'POST' });
    const j = await r.json().catch(() => ({}));
    $('appMissingText').textContent = r.ok ? tc('Installed — the panel opens in a few seconds') : (j.error || tc('Could not install it'));
  } catch (_) { $('appMissingText').textContent = 'Could not install it'; }
  $('installApp').disabled = false;
  setTimeout(loadInfo, 4000);
};
// Photo frame: show the fields of the chosen source; the Immich album list is only fetched on request
let immichAlbums = [];   // the last list the agent sent; the chosen album is shown against it, also after Apply JSON or Revert
let immichFor = '';      // the address and key that list was loaded with (compared in memory, never put in the page)
let immichLoadSeq = 0;   // the newest Load albums request: an older answer is dropped
const immichConnection = () => JSON.stringify([cfg.photos.immichUrl, cfg.photos.immichKey]);
function renderPhotoSource() {
  const immich = cfg.photos.source === 'immich';
  $('photosFolderBox').hidden = immich;
  $('photosImmichBox').hidden = !immich;
  // another server (or key) has other albums: the list is kept only for the connection it came from
  if (immichAlbums.length && immichFor !== immichConnection()) { immichAlbums = []; immichFor = ''; $('photosImmichState').textContent = ''; }
  fillAlbums(immichAlbums, cfg.photos.immichAlbum, cfg.photos.immichAlbumName);
}
function fillAlbums(albums, current, currentName) {
  const sel = $('photosImmichAlbum');
  sel.replaceChildren();
  const add = (value, label) => { const o = document.createElement('option'); o.value = value; o.textContent = label; sel.appendChild(o); };
  if (!albums.length) add(current || '', current ? (currentName || t('s.js.immichChosen')) : t('s.js.immichLoadFirst'));
  else {
    add('', t('s.js.immichChoose'));
    if (current && !albums.some((a) => a.id === current)) add(current, currentName || t('s.js.immichChosen'));
    for (const a of albums) add(a.id, `${a.name || t('s.js.immichUntitled')} (${a.count})`);
  }
  sel.value = current || '';
}
$('photosImmichAlbum').onchange = () => {
  const o = $('photosImmichAlbum').selectedOptions[0];
  cfg.photos.immichAlbum = o ? o.value : '';
  cfg.photos.immichAlbumName = o && o.value ? o.textContent.replace(/ \(\d+\)$/, '') : '';
  changed();
};
$('photosImmichLoad').onclick = async () => {
  const state = $('photosImmichState');
  const conn = immichConnection(), seq = ++immichLoadSeq;
  state.textContent = t('s.js.immichLoading');
  // the agent gives up on the server after 30 s; this is a little longer, so a lost agent doesn't leave "Loading…" for good
  const abort = new AbortController();
  const timer = setTimeout(() => abort.abort(), 35000);
  try {
    const r = await (await fetch('/api/immich/albums', { method: 'POST', signal: abort.signal, headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ url: cfg.photos.immichUrl, key: cfg.photos.immichKey }) })).json();
    if (seq !== immichLoadSeq) return; // a newer request is the one that counts
    if (conn !== immichConnection()) { state.textContent = ''; return; } // the address or key changed while it was out
    if (r.error) { state.textContent = r.error; return; }
    immichAlbums = r.albums;
    immichFor = conn;
    fillAlbums(immichAlbums, cfg.photos.immichAlbum, cfg.photos.immichAlbumName);
    state.textContent = r.albums.length ? t('s.js.immichCount', { n: r.albums.length }) : t('s.js.immichNone');
  } catch (_) {
    // only the newest request speaks for the status; if the address or key changed meanwhile, there is nothing to report for it
    if (seq === immichLoadSeq) state.textContent = conn === immichConnection() ? t('s.js.immichFailed') : '';
  }
  finally { clearTimeout(timer); }
};
$('haTest').onclick = async () => {
  $('haState').textContent = 'checking…';
  try {
    const r = await (await fetch('/api/ha/test', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(cfg.homeAssistant || {}) })).json();
    $('haState').textContent = r.result;
  } catch (_) { $('haState').textContent = 'Could not check'; }
};
// Vikunja: the token is write-only like the MQTT password. The test sends what is on the page; without a typed token the
// agent uses the stored one, for the stored address only.
$('vikunjaTest').onclick = async () => {
  $('vikunjaState').textContent = 'checking.';
  try {
    const v = cfg.vikunja || {};
    const r = await (await fetch('/api/vikunja/test', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ url: v.url, token: v.token }) })).json();
    $('vikunjaState').textContent = r.result;
  } catch (_) { $('vikunjaState').textContent = 'Could not check'; }
};
$('glucoseTest').onclick = async () => {
  $('glucoseState').textContent = '…';
  try {
    const g = cfg.glucose || {};
    const r = await fetch('/api/glucose/test', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ source: g.source, nightscoutUrl: g.nightscoutUrl, nightscoutToken: g.nightscoutToken, lumoseUrl: g.lumoseUrl, lumoseApiKey: g.lumoseApiKey }) });
    const result = await r.json(); $('glucoseState').textContent = result.result || t('s.glucose.failed');
  } catch (_) { $('glucoseState').textContent = t('s.glucose.failed'); }
};
$('glucoseClear').onclick = () => { cfg.glucose ||= {}; cfg.glucose[cfg.glucose.source === 'lumose' ? 'lumoseApiKey' : 'nightscoutToken'] = ''; changed(); bindForm(); };
function renderGlucoseSource() { const lumose = cfg.glucose?.source === 'lumose'; $('glucoseNightscoutFields').style.display = lumose ? 'none' : ''; $('glucoseLumoseFields').hidden = false; $('glucoseLumoseFields').style.display = lumose ? '' : 'none'; }
// MQTT: the password is write-only. The page never gets it back, only "passwordSet"; typing one replaces it, and a save
// without one keeps the stored one. "Remove" sends an empty one.
function renderMqtt() {
  const saved = !!cfg.mqtt.passwordSet && cfg.mqtt.password !== '';
  // what is on the page is what is sent: after Revert the field shows a typed password again, or nothing
  $('mqttPassword').value = typeof cfg.mqtt.password === 'string' ? cfg.mqtt.password : '';
  $('mqttPassword').placeholder = saved ? '••••••••' : '';
  $('mqttPasswordRemove').hidden = !saved;
  renderMqttSubs();
  renderMqttActions();
}
// the actions: what an MQTT widget may publish, by id. The agent applies the same rules on save (MqttConfig.NormalizedActions)
// and drops an action that breaks them, so such a row is marked here and the page does not save while one is there
const MQTT_ACTIONS_MAX = 32;
const mqttTopicOk = (t) => t.length > 0 && t.length <= 256 && !t.startsWith('$') && !/[\u0000-\u001f\u007f-\u009f+#]/.test(t);
const mqttKeyOk = (k) => /^[A-Za-z0-9_.-]{1,64}$/.test(k);
function mqttActionProblem(rows, i) {
  const a = rows[i], id = String(a.id ?? '').trim(), topic = String(a.topic ?? '').trim(), kind = a.kind || 'button';
  const stateKey = String(a.stateKey ?? '').trim();
  if (i >= MQTT_ACTIONS_MAX || !mqttKeyOk(id) || !mqttTopicOk(topic) || rows.findIndex((r) => String(r.id ?? '').trim() === id) !== i) return true;
  if (stateKey && !mqttKeyOk(stateKey)) return true;
  // a message over the limit drops the action (MqttConfig.MaxMessage): it is never cut
  if (String(a.payload ?? '').length > 1024 || String(a.payloadOff ?? '').length > 1024) return true;
  if (kind === 'toggle') return !a.payload || !a.payloadOff || !stateKey;
  if (kind === 'slider') return !String(a.payload ?? '').includes('{value}') || !a.range;
  return kind !== 'button';
}
function markMqttActions() {
  const rows = cfg.mqtt.actions ?? [];
  [...$('mqttActions').children].forEach((row, i) => {
    const bad = mqttActionProblem(rows, i);
    row.title = bad ? t('s.mqtt.actionBad') : '';
    for (const input of row.querySelectorAll('input[type=text], input[type=number], textarea')) {
      input.setAttribute('aria-invalid', String(bad));
      input.setCustomValidity(bad ? t('s.mqtt.actionBad') : '');
    }
  });
}
function renderMqttActions() {
  const rows = cfg.mqtt.actions ??= [];
  $('mqttActions').replaceChildren(...rows.map((a, i) => {
    const kind = a.kind || 'button';
    const text = (key, label, flex, max) => h('input', { type: 'text', value: a[key] ?? '', placeholder: label, 'aria-label': label, maxlength: max, spellcheck: 'false', autocomplete: 'off', style: { flex, minWidth: '0' }, oninput: (e) => { a[key] = e.target.value; markMqttActions(); changed(); } });
    // a message may hold new lines ("OPEN\n"), which a one-line input would drop: one row that grows as it is typed into
    // no maxlength: the browser would cut a longer pasted message (half a JSON object) before it is checked; the row is
    // marked instead (mqttActionProblem), and a valid 1024-character message still passes
    const area = (key, label, flex) => h('textarea', { rows: 1, placeholder: label, 'aria-label': label, spellcheck: 'false', autocomplete: 'off', style: { flex, minWidth: '0', resize: 'vertical' }, oninput: (e) => { a[key] = e.target.value; markMqttActions(); changed(); } }, a[key] ?? '');
    const num = (key, label) => h('input', { type: 'number', value: a.range?.[key] ?? '', placeholder: label, 'aria-label': label, step: 'any', style: { flex: '1 1 70px', minWidth: '0' }, oninput: (e) => { a.range ??= { min: 0, max: 100, step: 1 }; a.range[key] = e.target.value === '' ? undefined : +e.target.value; markMqttActions(); changed(); } });
    // shown as the agent reads it: ask first is on unless it says false, retain is off unless it says true
    const check = (key, label, extra) => h('label', { class: 'check' }, h('input', { type: 'checkbox', checked: key === 'askFirst' ? a[key] !== false : a[key] === true, onchange: (e) => { a[key] = e.target.checked; if (extra) renderMqttActions(); changed(); } }), label);
    const select = h('select', { 'aria-label': t('s.mqtt.actionKind'), onchange: (e) => { a.kind = e.target.value; if (a.kind === 'slider') a.range ??= { min: 0, max: 100, step: 1 }; renderMqttActions(); changed(); } },
      ...[['button', t('s.mqtt.kindButton')], ['toggle', t('s.mqtt.kindToggle')], ['slider', t('s.mqtt.kindSlider')]].map(([v, l]) => h('option', { value: v, selected: kind === v }, l)));
    const qos = h('select', { 'aria-label': t('s.mqtt.qos'), onchange: (e) => { a.qos = +e.target.value; changed(); } }, ...[0, 1, 2].map((q) => h('option', { value: q, selected: (a.qos ?? 0) === q }, t('s.mqtt.qos') + ' ' + q)));
    const payloadLabel = kind === 'toggle' ? t('s.mqtt.payloadOn') : kind === 'slider' ? t('s.mqtt.payloadValue') : t('s.mqtt.payload');
    return h('div', { class: 'ha-row mqtt-action' },
      h('div', { class: 'row', style: { gap: '6px', flexWrap: 'wrap' } }, text('id', t('s.mqtt.actionId'), '1 1 110px', 64), text('name', t('s.mqtt.actionName'), '1 1 140px', 64), select,
        h('button', { class: 'btn sm', title: t('s.ha.remove'), 'aria-label': t('s.ha.remove'), onclick: () => { rows.splice(i, 1); renderMqttActions(); changed(); } }, '✕')),
      h('div', { class: 'row', style: { gap: '6px', marginTop: '6px', flexWrap: 'wrap' } }, text('topic', t('s.mqtt.topic'), '2 1 180px', 256), area('payload', payloadLabel, '2 1 160px'),
        kind === 'toggle' ? area('payloadOff', t('s.mqtt.payloadOff'), '1 1 120px') : null),
      kind === 'button' ? null : h('div', { class: 'row', style: { gap: '6px', marginTop: '6px', flexWrap: 'wrap' } }, text('stateKey', t('s.mqtt.stateKey'), '1 1 160px', 64),
        ...(kind === 'slider' ? [num('min', t('s.k.valueMin')), num('max', t('s.k.valueMax')), num('step', t('s.k.valueStep'))] : [])),
      h('div', { class: 'row', style: { gap: '10px', marginTop: '4px', flexWrap: 'wrap', alignItems: 'center' } }, qos, check('retain', t('s.mqtt.retain'), true), check('askFirst', t('s.mqtt.askFirst'))),
      a.retain ? h('span', { class: 'hint', style: { display: 'block' } }, t('s.mqtt.retainWarn')) : null);
  }));
  markMqttActions();
  $('mqttActionAdd').disabled = rows.length >= MQTT_ACTIONS_MAX;
}
$('mqttActionAdd').onclick = () => {
  const rows = cfg.mqtt.actions ??= [];
  if (rows.length >= MQTT_ACTIONS_MAX) return;
  // a new action asks first and is not retained, as the agent's defaults
  rows.push({ id: '', name: '', kind: 'button', topic: '', payload: '', qos: 0, retain: false, askFirst: true });
  renderMqttActions();
  $('mqttActions').querySelector('.mqtt-action:last-child input')?.focus();
  changed();
};
// the subscriptions: one row per pushed key. The agent applies the same rules on save (a valid topic and key, each key once,
// at most 32), and drops a row that breaks them: so such a row is marked here, and the page does not save while one is there
const MQTT_SUBS_MAX = 32;
function mqttSubProblem(rows, i) {
  const topic = String(rows[i].topic ?? '').trim(), key = String(rows[i].key ?? '').trim();
  if (!topic && !key) return false; // an empty row is dropped without a word
  if (!topic || !key) return true;
  // more than 32 (a pasted config can have them): the agent keeps the first 32, so the rest are marked
  if (rows.slice(0, i).filter((r) => String(r.topic ?? '').trim() || String(r.key ?? '').trim()).length >= MQTT_SUBS_MAX) return true;
  const levels = topic.split('/');
  const badTopic = topic.length > 256 || /[\u0000-\u001f\u007f-\u009f]/.test(topic) || topic.startsWith('$share/')
    || levels.some((l, n) => (l.includes('#') && (l !== '#' || n !== levels.length - 1)) || (l.includes('+') && l !== '+'));
  return badTopic || !/^[A-Za-z0-9_.-]{1,64}$/.test(key) || rows.findIndex((r) => String(r.key ?? '').trim() === key) !== i;
}
function markMqttSubs() {
  const rows = cfg.mqtt.subscriptions ?? [];
  [...$('mqttSubs').children].forEach((row, i) => {
    const bad = mqttSubProblem(rows, i);
    row.title = bad ? t('s.mqtt.subBad') : '';
    for (const input of row.querySelectorAll('input')) {
      input.setAttribute('aria-invalid', String(bad));
      input.setCustomValidity(bad ? t('s.mqtt.subBad') : '');
    }
  });
}
function renderMqttSubs() {
  const rows = cfg.mqtt.subscriptions ??= [];
  $('mqttSubs').replaceChildren(...rows.map((r, i) => {
    const text = (key, label, flex, max) => h('input', { type: 'text', value: r[key] ?? '', placeholder: label, 'aria-label': label, maxlength: max, spellcheck: 'false', autocomplete: 'off', style: { flex, minWidth: '0' }, oninput: (e) => { r[key] = e.target.value; markMqttSubs(); changed(); } });
    return h('div', { class: 'row mqtt-sub', style: { gap: '6px', flexWrap: 'wrap', marginBottom: '6px' } },
      text('topic', t('s.mqtt.topic'), '2 1 200px', 256), text('key', t('s.mqtt.key'), '1 1 120px', 64),
      text('field', t('s.mqtt.field'), '1 1 140px', 128), text('unit', t('s.mqtt.unit'), '0 0 90px', 16),
      h('button', { class: 'btn sm', title: t('s.ha.remove'), 'aria-label': t('s.ha.remove'), onclick: () => { rows.splice(i, 1); renderMqttSubs(); changed(); } }, '✕'));
  }));
  markMqttSubs();
  $('mqttSubAdd').disabled = rows.length >= MQTT_SUBS_MAX;
}
$('mqttSubAdd').onclick = () => {
  const rows = cfg.mqtt.subscriptions ??= [];
  if (rows.length >= MQTT_SUBS_MAX) return;
  rows.push({ topic: '', key: '', field: '', unit: '' });
  renderMqttSubs();
  $('mqttSubs').querySelector('.mqtt-sub:last-child input')?.focus();
  changed();
};
$('mqttPassword').oninput = () => {
  if ($('mqttPassword').value) cfg.mqtt.password = $('mqttPassword').value;
  else delete cfg.mqtt.password; // emptied again: the stored one stays
  changed();
};
$('mqttPasswordRemove').onclick = () => { cfg.mqtt.password = ''; $('mqttPassword').value = ''; renderMqtt(); changed(); };
const mqttError = (kind) => t('s.mqtt.err.' + (['dns', 'refused', 'timeout'].includes(kind) ? 'network' : ['tls', 'auth', 'config'].includes(kind) ? kind : 'other'));
let mqttTestedAt = 0;
$('mqttTest').onclick = async () => {
  mqttTestedAt = Date.now();
  $('mqttState').textContent = t('panel.connecting');
  try {
    const { passwordSet, ...sent } = cfg.mqtt; // a typed password goes along; otherwise the agent uses the stored one for the same broker
    const r = await (await fetch('/api/mqtt/test', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(sent) })).json();
    $('mqttState').textContent = r.ok ? t('s.cd.connected') : mqttError(r.errorKind);
  } catch (_) { $('mqttState').textContent = mqttError('other'); }
};
// the live connection's state (only its kind of error), while the section is switched on
async function renderMqttState() {
  // a test's answer stays for a while before the live state takes the line over again
  if (document.hidden || !cfg?.mqtt?.enabled || Date.now() - mqttTestedAt < 15000) return;
  try {
    const asked = mqttTestedAt;
    const s = await (await fetch('/api/mqtt/status', { cache: 'no-store' })).json();
    if (asked !== mqttTestedAt) return; // a test ran while this was on its way: its answer stays
    $('mqttState').textContent = s.state === 'connected' ? t('s.cd.connected') : s.state === 'connecting' ? t('panel.connecting') : s.state === 'error' ? mqttError(s.errorKind) : '';
  } catch (_) { $('mqttState').textContent = ''; }
}
setInterval(renderMqttState, 3000);
// Phone mic: live state under the settings (Windows only; the agent leaves it off elsewhere).
async function renderPhoneMicState() {
  if (document.hidden || !$('phoneMicState')) return;
  try {
    const r = await (await fetch('/api/phone-mic', { cache: 'no-store' })).json();
    const m = r.mic;
    const parts = [m.output && m.state === 'live' ? m.text + ' → ' + m.output : m.text];
    if (m.problem) parts.push(m.problem);
    if (m.outputProblem && m.enabled) parts.push(m.outputProblem);
    if (m.reconnects) parts.push(t('s.phoneMic.reconnects', { n: m.reconnects, ms: m.lastRecoveryMs }));
    $('phoneMicState').textContent = parts.join(' · ');
    $('phoneMicMute').disabled = !m.enabled;
  } catch (_) { $('phoneMicState').textContent = ''; }
}
// Set up (the only thing that turns the mic on besides its switch): runs on the agent, which saves the settings
// itself, so the page reloads them afterwards; unsaved edits would be lost, so it asks for a save first.
for (const id of ['phoneMicSetup']) {
  $(id).onclick = async () => {
    const b = $(id), out = $(id + 'State');
    if (JSON.stringify(cfg) !== saved) { out.textContent = t('s.phoneMic.saveFirst'); return; }
    b.disabled = true; out.textContent = t('s.phoneMic.settingUp');
    try {
      const r = await (await fetch(b.dataset.setup, { method: 'POST' })).json();
      out.textContent = r.message;
      // reloaded only when nothing was changed while Set up ran: those edits stay, and saving them reports the conflict
      if (r.ok && JSON.stringify(cfg) === saved) { await load(); $(id + 'State').textContent = r.message; }
    } catch (_) { out.textContent = t('s.phoneMic.setupFailed'); }
    b.disabled = false;
  };
}
$('phoneMicMute').onclick = async () => {
  try { await fetch('/api/phone-mic/mute', { method: 'POST' }); } catch (_) {}
  renderPhoneMicState();
};
setInterval(renderPhoneMicState, 2000);

$('obsTest').onclick = async () => {
  $('obsState').textContent = 'connecting…';
  try {
    const r = await (await fetch('/api/obs-test', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(cfg.obs || {}) })).json();
    $('obsState').textContent = r.result;
  } catch (_) { $('obsState').textContent = 'Could not check'; }
};

// the page script and the other parts call these by name
Object.assign(globalThis, { renderCalendars, renderPhotoSource, renderGlucoseSource, renderMqtt, renderPhoneMicState });
