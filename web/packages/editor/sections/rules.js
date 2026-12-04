// Settings > Rules: what happens when (a trigger, a condition and an action).
// Uses the page script's globals (cfg, $, h, t ...) by name until they move here too.
import { changed, tl, toast } from '../store.js';

// The trigger, action, priority and preset tables below are English text that the phone's dictionary cannot key by
// name: they are translated by their English text through the same catalog lookup the widget catalog uses.

const TRIGGERS = {
  'session-waiting': { label: 'an AI session needs me', match: 'any project (or: api|docs, codex)' },
  'session-busy': { label: 'an AI session is working', match: 'any project (or: api|docs, codex)' },
  'media-playing': { label: 'music or video plays', match: 'any app (or: Spotify|Music)' },
  'process-running': { label: 'an app is running', match: 'zoom|Teams|obs64' },
  'app-in-front': { label: 'an app is in front', match: 'Code|obs64|Safari' },
  'mic-in-use': { label: 'the microphone is in use', match: 'any app (or: Zoom|Teams)' },
  'camera-in-use': { label: 'the camera is in use', match: 'any app (or: Zoom|Teams)' },
  'calendar-event': { label: 'a calendar event is on', match: 'any event (or: meeting|call)' },
  'obs-live': { label: 'OBS is recording or streaming' },
  'cpu-above': { label: 'the CPU is busy', value: '% (for 15 s)', def: 85 },
  'cpu-temp-above': { label: 'the CPU temperature is above', value: '°C (for 15 s)', def: 85 },
  'phone-battery-temp-above': { label: 'the phone battery temperature is above', value: '°C', def: 40 },
  idle: { label: 'I am away from the PC', value: 'minutes', def: 5 },
  time: { label: 'it is between', match: '22:00-07:00' },
  push: { label: 'a pushed value', match: 'key, e.g. doorbell' },
  'quota-above': { label: 'an AI quota is above', value: '%', def: 80, match: 'any (or: claude|codex)' },
  'review-requested': { label: 'a GitHub review is requested', match: 'any repo (or: api|web)' },
  'ci-failed': { label: 'CI fails on my pull request', match: 'any repo (or: api|web)' },
  'battery-low': { label: 'a device battery is below', value: '%', def: 20, match: 'any device (or: mouse|headset)' },
  'ping-high': { label: 'the network is slow', value: 'ms (or unreachable)', def: 150 },
  always: { label: 'always (use the days and hours below)' },
};
const ACTIONS = { goto: 'show the page', notify: 'show a notification', push: 'push a value', shortcut: 'run a shortcut', night: 'show the night screen' };
const DAYS = [['mon', 'Mo'], ['tue', 'Tu'], ['wed', 'We'], ['thu', 'Th'], ['fri', 'Fr'], ['sat', 'Sa'], ['sun', 'Su']];
const PRIORITIES = { 2: 'low', 5: 'normal', 8: 'high' };
const pageId = (...ids) => ids.find((id) => cfg.pages.some((p) => p.id === id)) || cfg.pages[0]?.id || '';
const RULE_PRESETS = [
  ['✳️ Claude needs me → AI page', () => ({ name: 'Claude needs me', when: 'session-waiting', then: 'goto', page: pageId('ai', 'work'), whileActive: true })],
  ['🎵 Music plays → music page', () => ({ name: 'Music', when: 'media-playing', match: 'Spotify', then: 'goto', page: pageId('music', 'home'), whileActive: true })],
  ['🔴 On air while the mic is on', () => ({ name: 'On air', when: 'mic-in-use', then: 'notify', text: '{detail} is using the microphone', level: 'warn', whileActive: false })],
  ['📆 In a meeting → on air', () => ({ name: 'In a meeting', when: 'calendar-event', then: 'push', key: 'onair', pushValue: '{detail}', whileActive: true })],
  ['🔥 CPU busy → notification', () => ({ name: 'CPU busy', when: 'cpu-above', value: 90, then: 'notify', text: '{detail} for a while', level: 'warn', whileActive: false })],
  ['🌙 Away → ambient page', () => ({ name: 'Away', when: 'idle', value: 10, then: 'goto', page: pageId('ambient', 'clock', 'calm'), whileActive: true })],
  ['🌑 Away → night screen', () => ({ name: 'Away', when: 'idle', value: 5, then: 'night', whileActive: true })],
  ['🕙 Evenings → calm page', () => ({ name: 'Evenings', when: 'time', match: '22:00-07:00', then: 'goto', page: pageId('calm', 'clock', 'ambient'), whileActive: true })],
  ['🔔 Doorbell → notification', () => ({ name: 'Doorbell', when: 'push', match: 'doorbell', then: 'notify', text: 'Someone is at the door', level: 'warn', whileActive: false })],
  ['🎯 Quota above 80 % → warning', () => ({ name: 'Quota', when: 'quota-above', value: 80, then: 'notify', text: '{detail}', level: 'warn', whileActive: false, cooldownMin: 60 })],
  ['👀 Review requested → work page', () => ({ name: 'Review requested', when: 'review-requested', then: 'goto', page: pageId('work', 'devops'), whileActive: false, priority: 2, cooldownMin: 30, days: 'mon,tue,wed,thu,fri', during: '09:00-18:00' })],
  ['❌ CI failed → notification', () => ({ name: 'CI failed', when: 'ci-failed', then: 'notify', text: '{detail}', level: 'error', whileActive: false })],
  ['🌅 Workday mornings → daily page', () => ({ name: 'Morning', when: 'always', during: '08:30-09:30', days: 'mon,tue,wed,thu,fri', then: 'goto', page: pageId('daily', 'home'), whileActive: true, priority: 2 })],
  ['🔋 Mouse battery low', () => ({ name: 'Battery low', when: 'battery-low', value: 15, then: 'notify', text: '{detail} — time to charge', level: 'warn', whileActive: false, cooldownMin: 240 })],
  ['🌡️ Too warm (webhook value)', () => ({ name: 'Too warm', when: 'push', match: 'temperature', op: '>', arg: '28', then: 'notify', text: 'It is {detail} °C', level: 'warn', whileActive: false, cooldownMin: 60 })],
  ['➕ Empty rule', () => ({ name: '', when: 'session-waiting', then: 'goto', page: pageId('home'), whileActive: true })],
];
let activeRules = [];

function renderRules() {
  cfg.rules ??= []; cfg.calendars ??= []; cfg.feeds ??= []; cfg.cameras ??= { ffmpeg: '', sources: [] }; cfg.photos ??= { source: 'folder', folder: '', subfolders: true, immichUrl: '', immichKey: '', immichAlbum: '', immichAlbumName: '' }; cfg.console ??= { profiles: [] }; cfg.phones ??= []; cfg.homeAssistant ??= {}; cfg.mqtt ??= { enabled: false, port: 1883, transport: 'tcp', webSocketPath: '/mqtt', keepAliveSec: 60, cleanSession: true, subscriptions: [], actions: [] }; cfg.obs ??= { enabled: false, url: 'ws://127.0.0.1:4455' }; cfg.phoneMic ??= { enabled: false, source: 'mic-camcorder', endpoint: 'CABLE Input', latencyMs: 50, maxBufferMs: 150, gain: 1, serverPath: null, startMuted: false }; cfg.discord ??= { enabled: false }; cfg.steam ??= { enabled: false };
  $('rulePresets').replaceChildren(...RULE_PRESETS.map(([label, make]) => h('button', { class: 'btn', onclick: () => {
    cfg.rules.push({ id: '', enabled: true, ...make() });
    renderRules(); changed();
  } }, rich(tl(label)))));
  const list = $('ruleList');
  if (!cfg.rules.length) { list.replaceChildren(h('p', { class: 'hint' }, t('s.r.noRules'))); return; }
  list.replaceChildren(...cfg.rules.map((r, i) => ruleCard(r, i)));
}

// per rule being edited: the comparison value and the stale seconds that are not shown right now (see the operator select)
const RULE_ARGS = new WeakMap();

function ruleCard(r, i) {
  const set = (k, v, rerender = false) => { r[k] = v; changed(); if (rerender) renderRules(); };
  const trig = TRIGGERS[r.when] || TRIGGERS['session-waiting'];
  const sel = (value, options, onchange) => h('select', { onchange: (e) => onchange(e.target.value) },
    ...Object.entries(options).map(([k, v]) => h('option', { value: k, selected: k === value }, tl(typeof v === 'string' ? v : v.label))));
  const text = (key, placeholder, cls = '') => h('input', { type: 'text', class: ['match', 'key', 'during'].includes(key) ? cls + ' technical-input' : cls, value: r[key] ?? '', placeholder, oninput: (e) => set(key, e.target.value || null) });

  const cond = [];
  // the trigger table keeps English as its key, so the example value inside the box is translated too
  if (trig.match) cond.push(text('match', tl(trig.match), 'grow'));
  if (r.when === 'push') cond.push(sel(r.op || 'on', { on: 'is on', '>': 'is above', '>=': 'is at least', '<': 'is below', '<=': 'is at most', '=': 'equals', '!=': 'is not', stale: 'has no update for' },
    (v) => {
      // the seconds of "has no update for" and the value of a comparison are kept apart, so trying one operator and
      // going back does not overwrite the other (only the selected operator's value is saved)
      if ((r.op === 'stale') !== (v === 'stale')) {
        const kept = RULE_ARGS.get(r) || {};
        if (r.op === 'stale') kept.stale = r.arg; else kept.compare = r.arg;
        r.arg = v === 'stale' ? (+kept.stale > 0 ? kept.stale : '60') : (kept.compare ?? null);
        RULE_ARGS.set(r, kept);
      }
      set('op', v === 'on' ? null : v, true);
    }),
    r.op === 'stale' ? h('input', { type: 'number', min: 1, max: 86400, style: 'width:90px', value: r.arg ?? '60', oninput: (e) => set('arg', e.target.value || null) }) : r.op ? text('arg', tl('value'), '') : null,
    r.op === 'stale' ? h('span', { class: 'hint' }, tl('seconds')) : null);
  if (trig.value) cond.push(h('input', { type: 'number', min: 0, style: 'width:90px', value: r.value ?? trig.def, oninput: (e) => set('value', e.target.value === '' ? null : +e.target.value) }), h('span', { class: 'hint' }, tl(trig.value)));

  const act = [];
  if (r.then === 'goto') act.push(h('select', { onchange: (e) => set('page', e.target.value) },
    ...(cfg.pages.some((p) => p.id === r.page) ? [] : [h('option', { value: r.page || '', selected: true }, t('s.r.pickPage'))]),
    ...cfg.pages.map((p) => h('option', { value: p.id, selected: p.id === r.page }, plain(`${p.icon || ''} ${p.title}`)))));
  if (r.then === 'notify') act.push(text('text', t('s.r.textPlaceholder'), 'grow'),
    sel(r.level || 'info', { info: 'info', ok: 'ok', warn: 'warning', error: 'error' }, (v) => set('level', v)));
  if (r.then === 'push') act.push(text('key', t('s.r.keyPlaceholder')), text('pushValue', t('s.r.valuePlaceholder'), 'grow'));
  if (r.then === 'shortcut') act.push(h('select', { onchange: (e) => set('shortcut', e.target.value || null) }, h('option', { value: '' }, t('s.r.pickShortcut')),
    ...(cfg.shortcuts || []).map((s) => h('option', { value: s.id, selected: s.id === r.shortcut }, plain(`${s.icon || ''} ${s.label}`) || s.id))));

  const num = (key, min, max, width = 64) => h('input', { type: 'number', min, max, style: `width:${width}px`, value: r[key] ?? '', placeholder: '0',
    oninput: (e) => set(key, e.target.value === '' ? (key === 'countdownSec' ? null : 0) : +e.target.value) });
  const days = (r.days || '').split(',').filter(Boolean);
  const dayBtns = h('span', { class: 'days' }, ...DAYS.map(([d, l]) => h('button', { class: 'day' + (!days.length || days.includes(d) ? ' on' : ''), title: t('s.r.onlyTheseDays'),
    onclick: () => {
      const cur = days.length ? days : DAYS.map(([x]) => x);
      const next = cur.includes(d) ? cur.filter((x) => x !== d) : [...cur, d];
      set('days', next.length === 7 || !next.length ? null : DAYS.map(([x]) => x).filter((x) => next.includes(x)).join(','), true);
    } }, tl(l))));
  const opts = h('details', { class: 'ropts', open: !!(r.days || r.during || r.forSec || r.cooldownMin || (r.priority ?? 5) !== 5 || r.countdownSec != null) },
    h('summary', {}, t('s.r.options'), h('span', { class: 'hint' }, ' ' + ruleSummary(r))),
    h('div', { class: 'line' }, h('b', {}, t('s.r.only')), dayBtns, h('span', { class: 'hint' }, t('s.r.between')), text('during', t('s.r.allDay'))),
    h('div', { class: 'line' }, h('b', {}, t('s.r.wait')), h('span', { class: 'hint' }, t('s.r.actWhenLasts')), num('forSec', 0, 3600), h('span', { class: 'hint' }, t('s.r.thenRest')), num('cooldownMin', 0, 1440),
      h('span', { class: 'hint' }, t('s.r.minBeforeAgain'))),
    r.then === 'goto' ? h('div', { class: 'line' }, h('b', {}, t('s.r.page')), h('span', { class: 'hint' }, t('s.r.priority')),
      sel(String(r.priority ?? 5), PRIORITIES[r.priority ?? 5] ? PRIORITIES : { ...PRIORITIES, [r.priority]: String(r.priority) }, (v) => set('priority', +v)),
      h('span', { class: 'hint' }, '· ' + t('s.r.countdown')), num('countdownSec', 0, 30, 56), h('span', { class: 'hint' }, t('s.r.countdownEmpty', { n: cfg.display.switchCountdownSec ?? 3 }))) : null);

  const live = activeRules.includes(r.id);
  return h('div', { class: 'card rule' + (r.enabled === false ? ' off' : '') },
    h('div', { class: 'line' },
      h('label', { class: 'switch', title: t('s.r.enabled') }, h('input', { type: 'checkbox', checked: r.enabled !== false, onchange: (e) => set('enabled', e.target.checked, true) }), h('span')),
      h('input', { type: 'text', class: 'grow', value: r.name || '', placeholder: t('s.r.namePlaceholder'), oninput: (e) => set('name', e.target.value) }),
      live ? h('span', { class: 'live' }, '● ' + t('s.r.activeNow')) : null,
      r.then !== 'night' ? h('button', { class: 'btn sm', title: t('s.r.runOnce'), onclick: async () => {
        const res = await fetch('/api/rules/test', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(r) });
        toast(res.ok ? t('s.r.done') : t('s.js.couldNotRun'), !res.ok);
      } }, t('s.r.test')) : null,
      h('button', { class: 'btn sm danger', onclick: () => { cfg.rules.splice(i, 1); renderRules(); changed(); } }, t('s.r.del'))),
    h('div', { class: 'line' }, h('b', {}, t('s.r.when')), sel(r.when, TRIGGERS, (v) => { r.match = null; r.value = null; set('when', v, true); }), ...cond),
    h('div', { class: 'line' }, h('b', {}, t('s.r.then')), sel(r.then, ACTIONS, (v) => { if (v === 'goto' && !cfg.pages.some((p) => p.id === r.page)) r.page = cfg.pages[0]?.id || null; set('then', v, true); }), ...act),
    r.then === 'night' ? h('span', { class: 'hint' }, t('s.r.onlyWhileNight')) :
      r.then !== 'notify' ? h('label', { class: 'check' }, h('input', { type: 'checkbox', checked: r.whileActive !== false, onchange: (e) => set('whileActive', e.target.checked) }),
        r.then === 'goto' ? t('s.r.onlyWhileGoto') : r.then === 'shortcut' ? t('s.r.onlyWhileShortcut') : t('s.r.onlyWhileValue')) : null,
    opts);
}

function ruleSummary(r) {
  const parts = [];
  if (r.days) parts.push(r.days.split(',').map(d => tl(DAYS.find(([id]) => id === d)?.[1] || d)).join(' '));
  if (r.during) parts.push(r.during);
  if (r.forSec) parts.push(t('s.r.afterSec', { n: r.forSec }));
  if (r.cooldownMin) parts.push(t('s.r.restMin', { n: r.cooldownMin }));
  if (r.then === 'goto' && (r.priority ?? 5) !== 5) parts.push(t('s.r.priorityPart', { level: tl(PRIORITIES[r.priority] || r.priority) }));
  if (r.then === 'goto' && r.countdownSec != null) parts.push(r.countdownSec ? t('s.r.countdownSec', { n: r.countdownSec }) : t('s.r.noCountdown'));
  return parts.length ? '· ' + parts.join(' · ') : '· ' + t('s.r.everyDayAtOnce');
}

// shows which rules hold right now while the Rules section is open
async function pollRules() {
  if (!$('rules').classList.contains('on')) return;
  try {
    const s = await (await fetch('/api/state')).json();
    const next = s.rules || [];
    rulesPausedUntil = s.rulesPaused || null;
    $('rulesPauseBtn').textContent = rulesPausedUntil ? t('s.r.resumeRules') : t('s.rules.pause1h');
    $('rulesPausedState').textContent = rulesPausedUntil ? t('s.rules.pausedUntil', { time: new Date(rulesPausedUntil).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }) })
      : t('s.rules.countdown');
    if (next.join() !== activeRules.join()) { activeRules = next; if (!document.activeElement?.closest?.('#ruleList')) renderRules(); }
  } catch (_) {}
}
setInterval(pollRules, 2000);
let rulesPausedUntil = null;
$('rulesPauseBtn').onclick = async () => {
  await fetch(`/api/rules/pause?minutes=${rulesPausedUntil ? 0 : 60}`, { method: 'POST' });
  pollRules();
};

// the page script and the other parts call these by name
Object.assign(globalThis, { renderRules });
