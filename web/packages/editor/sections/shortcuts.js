// Settings > Shortcuts: the list of shortcuts and their editor.
// Uses the page script's globals (cfg, $, h, t ...) by name until they move here too.
import { changed, tl, toast } from '../store.js';

function renderDeck() {
  const deck = $('deck');
  deck.style.setProperty('--cols', deckCols());
  deck.textContent = '';
  cfg.shortcuts.forEach((s, i) => {
    const k = h('div', { class: 'key' + (i === selKey ? ' sel' : ''), draggable: 'true', 'data-i': i, style: { '--k': s.color || '#6b7280' },
      onclick: () => { selKey = i; renderDeck(); } },
      h('span', { class: 'ki' }, rich(s.icon || '•')), h('span', { class: 'kl' }, s.label || '(untitled)'));
    k.style.setProperty('--k', s.color || '#6b7280');
    dragSort(k, cfg.shortcuts, (from, to) => { selKey = to; renderDeck(); changed(); });
    deck.append(k);
  });
  deck.append(h('div', { class: 'key add', onclick: addShortcut }, h('span', { class: 'ki' }, icon('plus')), h('span', { class: 'kl' }, t('s.k.newShortcut'))));
  renderEditor();
}

function addShortcut() {
  cfg.shortcuts.push({ id: '', label: t('s.k.newShortcut'), icon: '⭐', color: '#0ea5e9', cmd: '' });
  selKey = cfg.shortcuts.length - 1;
  renderDeck();
  changed();
  setTimeout(() => document.querySelector('#editor input')?.select(), 0);
}

// A bounded page of glyphs keeps the editor responsive even with the full offline catalog.
function lucidePicker(input, compact = false) {
  const catalog = window.PhoneBoxLucide;
  const warning = h('span', { class: 'hint lucide-warning', role: 'status' });
  const validate = () => { const value = input.value.trim(); warning.textContent = value.startsWith('lucide:') && !catalog?.make(value) ? t('s.noResults') + ': ' + value : ''; };
  input.addEventListener('input', validate); validate();
  if (!catalog) return warning;
  let page = 0;
  const search = h('input', { class: 'lucide-search', type: 'search', placeholder: t('s.weather.searchBtn') + ' · Lucide', 'aria-label': t('s.weather.searchBtn') + ' · Lucide' });
  const results = h('div', { class: 'lucide-results' });
  const count = h('span', { class: 'hint', role: 'status' });
  const previous = h('button', { class: 'btn sm', type: 'button', onclick: () => { page--; render(); } }, t('s.js.earlier'));
  const next = h('button', { class: 'btn sm', type: 'button', onclick: () => { page++; render(); } }, t('s.js.later'));
  function render() {
    const query = search.value.trim().toLowerCase(); const matches = catalog.names.filter(name => name.includes(query));
    const pages = Math.max(1, Math.ceil(matches.length / 60)); page = Math.max(0, Math.min(page, pages - 1));
    results.replaceChildren(...matches.slice(page * 60, page * 60 + 60).map(name => h('button', { type: 'button', title: name, 'aria-label': name,
      onclick: () => { input.value = 'lucide:' + name; input.dispatchEvent(new Event('input', { bubbles: true })); } }, catalog.make(name))));
    previous.disabled = page === 0; next.disabled = page >= pages - 1; count.textContent = `${matches.length} · ${page + 1}/${pages}`;
  }
  search.oninput = () => { page = 0; render(); };
  const pickerContent = h('div', { class: 'lucide-picker-content' }, search, results, h('div', { class: 'row' }, previous, next, count));
  const details = h('details', { class: 'lucide-picker' }, h('summary', { title: t('s.ha.iconTitle') + ' · Lucide', 'aria-label': t('s.ha.iconTitle') + ' · Lucide' }, compact ? '⋯' : t('s.ha.iconTitle') + ' · Lucide'), pickerContent);
  details.addEventListener('toggle', () => { if (details.open && !results.childNodes.length) render(); });
  return h('div', {}, warning, details);
}

function renderEditor() {
  const ed = $('editor');
  ed.textContent = '';
  const s = cfg.shortcuts[selKey];
  if (!s) { ed.append(h('p', { class: 'lead', style: { margin: 0 } }, t('s.k.noShortcuts'))); return; }

  const upd = (key, val, rerender = true) => { s[key] = val; if (rerender) renderDeckKeysOnly(); changed(); };
  const text = (key, label, ph = '', hint = '') => h('div', { class: 'field' }, h('label', {}, label),
    h('input', { type: 'text', class: key === 'label' ? '' : 'technical-input', value: s[key] ?? '', placeholder: ph, oninput: (e) => upd(key, e.target.value) }),
    hint ? h('span', { class: 'hint' }, hint) : null);

  const iconIn = h('input', { type: 'text', class: 'icon-input', value: s.icon || '', maxlength: 128, oninput: (e) => upd('icon', e.target.value) });
  const colorIn = h('input', { type: 'color', value: s.color || '#6b7280', oninput: (e) => { upd('color', e.target.value); markSwatch(); } });
  const sw = h('div', { class: 'swatches' }, ...COLORS.map((c) => h('button', { title: c, style: { background: c }, 'data-c': c,
    onclick: () => { colorIn.value = c; upd('color', c); markSwatch(); } })));
  const markSwatch = () => sw.querySelectorAll('button').forEach((b) => b.classList.toggle('on', b.dataset.c === s.color));
  markSwatch();
  const cmdIn = h('input', { type: 'text', class: 'technical-input', value: s.cmd || '', placeholder: t('s.k.cmdPlaceholder'), oninput: (e) => upd('cmd', e.target.value, false) });
  const preset = h('select', { onchange: (e) => { if (e.target.value) { cmdIn.value = e.target.value; upd('cmd', e.target.value, false); cmdIn.focus(); } e.target.value = ''; } },
    ...presets().map(([v, l]) => h('option', { value: v }, tl(l))));

  ed.append(
    h('div', { class: 'row', style: { justifyContent: 'space-between', marginBottom: '12px' } },
      h('h3', { style: { margin: 0 } }, t('s.k.edit')),
      h('div', { class: 'row', style: { gap: '6px' } },
        h('button', { class: 'btn sm', onclick: () => moveKey(-1), disabled: selKey === 0 }, t('s.js.earlier')),
        h('button', { class: 'btn sm', onclick: () => moveKey(1), disabled: selKey === cfg.shortcuts.length - 1 }, t('s.js.later')),
        h('button', { class: 'btn sm', onclick: testKey }, icon('play', 'm'), t('s.test')),
        h('button', { class: 'btn sm danger', onclick: delKey }, t('s.r.del')))),
    h('div', { class: 'grid2' },
      h('div', {},
        text('label', t('s.k.label'), t('s.k.labelHint')),
        h('div', { class: 'field' }, h('label', {}, t('s.z.iconEmoji')), h('div', { class: 'row' }, iconIn),
          lucidePicker(iconIn),
          h('div', { class: 'emojis' }, ...EMOJIS.map((em) => h('button', { 'data-emoji': em, title: em, 'aria-label': em, onclick: () => { iconIn.value = em; upd('icon', em); } }, rich(em))))),
        customIconField(s),
        iconSizeField(s, upd),
        h('div', { class: 'field' }, h('label', {}, t('s.z.colour')), h('div', { class: 'row' }, colorIn), sw)),
      h('div', {}, ...actionFields(s, upd, text, cmdIn, preset),
        h('div', { class: 'field' }, h('label', {}, tc('Id')), s.id ? h('code', {}, s.id) : h('span', { class: 'hint' }, t('s.k.genOnSave'))))));
}

// How big the icon is on the phone's key: default, medium, large, or max (it fills the key). Applies to emoji and pictures.
function iconSizeField(s, upd) {
  const sizes = [['', t('s.k.iconSizeDefault')], ['m', t('s.k.iconSizeM')], ['l', t('s.k.iconSizeL')], ['max', t('s.k.iconSizeMax')]];
  const seg = h('div', { class: 'seg', role: 'group', 'aria-label': t('s.k.iconSize'), style: { flexWrap: 'wrap', maxWidth: '100%' } },
    ...sizes.map(([v, label]) => h('button', { type: 'button', class: (s.iconSize || '') === v ? 'on' : '', 'aria-pressed': String((s.iconSize || '') === v),
      onclick: (e) => {
        upd('iconSize', v || undefined);
        for (const b of seg.children) { const on = b === e.currentTarget; b.classList.toggle('on', on); b.setAttribute('aria-pressed', String(on)); }
      } }, label)));
  return h('div', { class: 'field' }, h('label', {}, t('s.k.iconSize')), h('div', { class: 'row' }, seg),
    h('span', { class: 'hint' }, t('s.k.iconSizeHint')));
}

// A custom icon image (PNG, WEBP or SVG) overrides both the emoji and the auto-detected program icon on the phone.
// Needs a saved shortcut id, so a brand new one must be saved once before it can be uploaded.
function customIconField(s) {
  if (!s.id) return h('div', { class: 'field' }, h('label', {}, t('s.k.customIcon')),
    h('span', { class: 'hint' }, t('s.k.customIconSaveFirst')));

  const preview = h('img', { class: 'custom-icon-preview', alt: '', onerror: () => (preview.style.visibility = 'hidden'), onload: () => (preview.style.visibility = 'visible') });
  // fetch(), not <img src>: an <img> whose request 404s (most shortcuts have no icon at all) logs a console error;
  // fetch()'s own failure does not, and a plain 404 is not an error here — there may be nothing to show.
  let previewUrl = null;
  let refreshSeq = 0;
  const refresh = async () => {
    // guards against two overlapping calls (load, then an upload before it settles): a superseded call must not
    // revoke the newer call's URL out from under the <img>, or overwrite it with its own (stale) response
    const mine = ++refreshSeq;
    preview.style.visibility = 'hidden';
    if (previewUrl) { URL.revokeObjectURL(previewUrl); previewUrl = null; }
    try {
      const res = await fetch(`/api/shortcuts/icon?id=${encodeURIComponent(s.id)}&v=${Date.now()}`);
      if (!res.ok || mine !== refreshSeq) return;
      const blob = await res.blob();
      if (mine !== refreshSeq) return;
      previewUrl = URL.createObjectURL(blob);
      preview.src = previewUrl;
    } catch (_) {}
  };
  refresh();
  const file = h('input', { type: 'file', accept: '.png,.webp,.svg,image/png,image/webp,image/svg+xml', style: { display: 'none' },
    onchange: async (e) => {
      const f = e.target.files[0];
      e.target.value = '';
      if (!f) return;
      try {
        const headers = { 'Content-Type': f.type };
        if (cfgVersion) headers['X-Config-Version'] = cfgVersion;
        const res = await fetch(`/api/settings/shortcut-icon?id=${encodeURIComponent(s.id)}`, { method: 'POST', headers, body: f });
        const j = await res.json().catch(() => ({}));
        if (!res.ok) throw new Error(j.error || t('s.k.uploadFailed'));
        if (j.version) cfgVersion = j.version;
        toast(t('s.k.iconUploaded'));
      } catch (err) { toast(err.message, true); }
      refresh();
    } });
  return h('div', { class: 'field' }, h('label', {}, t('s.k.customIcon')),
    h('div', { class: 'row', style: { alignItems: 'center', gap: '8px' } },
      preview, file,
      h('button', { class: 'btn sm', type: 'button', onclick: () => file.click() }, t('s.k.upload') + '…'),
      h('button', { class: 'btn sm', type: 'button', onclick: async () => {
        try {
          const headers = {};
          if (cfgVersion) headers['X-Config-Version'] = cfgVersion;
          const res = await fetch(`/api/settings/shortcut-icon?id=${encodeURIComponent(s.id)}`, { method: 'DELETE', headers });
          const j = await res.json().catch(() => ({}));
          if (!res.ok) throw new Error(j.error || t('s.k.removeFailed'));
          if (j.version) cfgVersion = j.version;
          toast(t('s.k.iconRemoved'));
        } catch (err) { toast(err.message, true); }
        refresh();
      } }, t('s.k.remove'))),
    h('span', { class: 'hint' }, t('s.k.customIconHint')));
}

// What a key does: run a program, press keys, type text or run a macro; plus the on / off (toggle) options.
const KINDS = () => ({ run: t('s.k.runProgram'), keys: t('s.k.pressKeys'), text: t('s.k.typeText'), macro: t('s.k.runMacro'), cycle: t('s.k.cycle') });
const kindOf = (s) => (s.cmd === 'builtin:keys' ? 'keys' : s.cmd === 'builtin:text' ? 'text' : s.cmd === 'builtin:macro' ? 'macro' : s.cmd === 'builtin:cycle' ? 'cycle' : 'run');
function actionFields(s, upd, text, cmdIn, preset) {
  const kind = kindOf(s);
  const area = (value, ph, rows, oninput) => h('textarea', { rows, class: kind === 'macro' ? 'technical-input' : '', placeholder: ph, spellcheck: 'false', oninput }, value);
  const fields = [h('div', { class: 'field' }, h('label', {}, t('s.k.whatItDoes')),
    h('select', { onchange: (e) => {
      const k = e.target.value;
      s.cmd = k === 'run' ? '' : 'builtin:' + k;
      if (k !== 'macro') delete s.steps;
      if (k !== 'cycle') delete s.cycle; else s.cycle ??= [];
      if (k !== 'run') delete s.value; // only a key that starts a program or opens an address takes a value
      if (k === 'cycle') s.toggle = false;
      s.args = null; s.cwd = null;
      changed(); renderEditor();
    } }, ...Object.entries(KINDS()).map(([k, l]) => h('option', { value: k, selected: k === kind }, l))))];
  if (kind === 'run') {
    fields.push(
      h('div', { class: 'field' }, h('label', {}, t('s.k.command')), cmdIn, preset,
        h('span', { class: 'hint' }, osName === 'windows' ? t('s.js.commandHintWindows') : t('s.js.commandHint'))),
      text('args', t('s.k.arguments'), osName === 'windows' ? t('s.k.argsPlaceholderWindows') : t('s.k.argsPlaceholderUnix')),
      text('cwd', t('s.k.workingFolder'), t('s.k.optional')));
  } else if (kind === 'keys') {
    fields.push(text('args', t('s.k.keys'), 'e.g. ctrl+shift+m', tc('Combine with +, several in a row with commas. Ctrl, Shift, Alt, Win (Cmd on a Mac), letters, digits, F1–F24, enter, tab, esc, space, arrows, home, end, pageup, pagedown, delete, numpad0–numpad9, numpadenter, numpadadd, numpadsubtract, numpadmultiply, numpaddivide, numpaddecimal, playpause, next, prev, mute, volumeup, volumedown.')));
  } else if (kind === 'text') {
    fields.push(h('div', { class: 'field' }, h('label', {}, t('s.k.textToType')), area(s.args || '', tc('Typed into whatever window has the focus'), 3, (e) => upd('args', e.target.value, false)),
      h('span', { class: 'hint' }, t('s.k.textHint')), h('span', { class: 'hint' }, t('s.k.clipboardWarn'))));
  } else if (kind === 'cycle') {
    // each tap runs the next key of the list; the key on the phone shows the one that ran last
    const choices = cfg.shortcuts.filter((o) => o !== s && o.id);
    const rows = (s.cycle ??= []).map((id, i) => h('div', { class: 'row', style: { alignItems: 'center', gap: '8px', marginBottom: '6px' } },
      h('span', { class: 'hint' }, (i + 1) + '.'),
      h('select', { onchange: (e) => { s.cycle[i] = e.target.value; changed(); } },
        ...choices.map((o) => h('option', { value: o.id, selected: o.id === id }, o.label || o.id))),
      h('button', { class: 'btn sm', type: 'button', 'aria-label': t('s.k.remove'), onclick: () => { s.cycle.splice(i, 1); changed(); renderEditor(); } }, '×')));
    fields.push(h('div', { class: 'field' }, h('label', {}, t('s.k.cycleKeys')), ...rows,
      h('button', { class: 'btn sm', type: 'button', disabled: !choices.length || s.cycle.length >= 20, onclick: () => { s.cycle.push(choices[0].id); changed(); renderEditor(); } }, t('s.k.cycleAdd')),
      h('span', { class: 'hint' }, t('s.k.cycleHint')),
      ...(s.cycle.length < 2 ? [h('span', { class: 'hint' }, t('s.k.cycleFew'))] : [])));
  } else {
    fields.push(h('div', { class: 'field' }, h('label', {}, t('s.k.steps')),
      area((s.steps || []).join('\n'), 'keys:ctrl+c\nwait:200\ntext:Hello\nshortcut:terminal', 6, (e) => upd('steps', e.target.value.split('\n').map((x) => x.trim()).filter(Boolean), false)),
      h('span', { class: 'hint' }, t('s.k.macroHint')), h('span', { class: 'hint' }, t('s.k.clipboardWarn'))));
  }
  if (osName === 'macos' && kind !== 'run' && kind !== 'cycle') fields.push(h('p', { class: 'hint' }, t('s.k.macosPermission')));
  if (osName === 'linux' && kind !== 'run' && kind !== 'cycle') fields.push(h('p', { class: 'hint' }, t('s.k.linuxNeedsXdotool')));

  const isMute = s.cmd === 'builtin:mute';
  if (kind !== 'cycle') fields.push(h('label', { class: 'check', style: { marginTop: '4px' } },
    h('input', { type: 'checkbox', checked: !!s.toggle || isMute, disabled: isMute, onchange: (e) => { s.toggle = e.target.checked; if (s.toggle) delete s.value; changed(); renderEditor(); } }),
    isMute ? t('s.k.toggleLabelMute') : t('s.k.toggleLabel')));
  if (kind === 'run' && !s.toggle) {
    // the agent gives a number only to a key that starts a program or opens an address: a built-in command (lock,
    // wake…), typed or picked as a preset, has no range
    const box = h('div', {});
    let shown = null;
    const fill = () => {
      const can = !/^\s*builtin:/i.test(s.cmd || '');
      if (!can) delete s.value;
      if (can !== shown) { shown = can; box.replaceChildren(...(can ? valueFields(s) : [])); }
    };
    cmdIn.addEventListener('input', fill);
    preset.addEventListener('change', fill);
    fill();
    fields.push(box);
  }
  if (s.toggle && !isMute) {
    fields.push(text('stateKey', t('s.k.stateKey'), 'e.g. teams-muted',
      tc('A value pushed to /api/push/<key> (true / on / 1 = on), or <key>=<value> to be on while the key holds that value. Without it the phone shows the state after each tap.')));
    if (kind === 'run') fields.push(text('offCmd', t('s.cd.offCmdPlaceholder'), t('s.cd.offCmdHint')), text('offArgs', t('s.k.offArgs'), ''));
  }
  // holding the key on the phone runs another key (a key that was never saved has no id to point at yet)
  const others = cfg.shortcuts.filter((o) => o !== s && o.id);
  fields.push(h('div', { class: 'field' }, h('label', {}, t('s.k.longPress')),
    h('select', { onchange: (e) => { s.longPress = e.target.value || null; changed(); } },
      h('option', { value: '' }, t('s.k.longPressNone')),
      ...others.map((o) => h('option', { value: o.id, selected: o.id === s.longPress }, o.label || o.id))),
    h('span', { class: 'hint' }, t('s.k.longPressHint'))));
  return fields;
}

// A number sent with a run (phonebox.run(id, value) on a Custom HTML page, or POST /api/run/<id>?value=): off unless
// the key gives a range. The agent checks the number against it and passes it as an argument of its own.
function valueFields(s) {
  const on = !!s.value;
  const fields = [h('label', { class: 'check', style: { marginTop: '4px' } },
    h('input', { type: 'checkbox', checked: on, onchange: (e) => { if (e.target.checked) s.value = { min: 0, max: 100, step: 1 }; else delete s.value; changed(); renderEditor(); } }),
    t('s.k.valueTakes'))];
  if (!on) return fields;
  const num = (key, label) => h('div', { class: 'field' }, h('label', {}, label),
    h('input', { type: 'number', step: 'any', class: 'technical-input', value: s.value[key] ?? '', 'aria-label': label,
      oninput: (e) => { const v = e.target.value.trim(); if (v === '' || !Number.isFinite(Number(v))) delete s.value[key]; else s.value[key] = Number(v); changed(); } }));
  fields.push(h('div', { class: 'row', style: { gap: '8px' } }, num('min', t('s.k.valueMin')), num('max', t('s.k.valueMax')), num('step', t('s.k.valueStep'))),
    h('span', { class: 'hint' }, t('s.k.valueHint')), h('span', { class: 'hint' }, t('s.k.valueAddress')));
  return fields;
}

function renderDeckKeysOnly() {
  const keys = $('deck').querySelectorAll('.key:not(.add)');
  cfg.shortcuts.forEach((s, i) => {
    const k = keys[i];
    if (!k) return;
    k.style.setProperty('--k', s.color || '#6b7280');
    k.querySelector('.ki').replaceChildren(rich(s.icon || '•'));
    k.querySelector('.kl').textContent = s.label || '(untitled)';
  });
}
function moveKey(d) {
  const j = selKey + d;
  [cfg.shortcuts[selKey], cfg.shortcuts[j]] = [cfg.shortcuts[j], cfg.shortcuts[selKey]];
  selKey = j; renderDeck(); changed();
}
function delKey() {
  const s = cfg.shortcuts[selKey];
  if (!confirm(`Delete "${s.label}"?`)) return;
  cfg.shortcuts.splice(selKey, 1);
  // a key that cycles through the deleted one no longer lists it (the select would otherwise show another key for it)
  for (const o of cfg.shortcuts) if (Array.isArray(o.cycle)) o.cycle = o.cycle.filter((id) => id !== s.id);
  selKey = Math.max(0, selKey - 1);
  renderDeck(); changed();
}
async function testKey() {
  const s = cfg.shortcuts[selKey];
  const r = await fetch('/api/shortcuts/test', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(s) });
  const j = await r.json().catch(() => ({}));
  r.ok ? toast(`Ran "${s.label}"`) : toast(j.error || t('s.js.couldNotRun'), true);
}

// the page script and the other parts call these by name
Object.assign(globalThis, { renderDeck, lucidePicker });
