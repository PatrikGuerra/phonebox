// Settings > Phones: the paired phones and the preview device.
// Uses the page script's globals (cfg, $, h, t ...) by name until they move here too.
import { changed } from '../store.js';

let phonesSeen = [];
async function loadPhones(renderList = true) {
  try { phonesSeen = await (await fetch('/api/phones')).json(); } catch (_) { return; }
  previewPhones = phonesSeen.filter(p => p.viewport && Date.now() - p.lastSeen < 45_000);
  if (!previewPhones.some(p => p.id === previewDeviceId)) previewDeviceId = '';
  if (!previewPhones.some(p => p.id === automaticPreviewDeviceId))
    automaticPreviewDeviceId = previewPhones[0]?.id ?? '';
  syncPreviewViewports();
  if (renderList) renderPhones();
}

setInterval(() => {
  if (stageMode !== 'layout' || appearancePreviewFrame?.parentElement?.hidden === false) loadPhones(false);
}, 5000);
function renderPhones() {
  cfg.phones ??= [];
  const ago = (ms) => { if (!ms) return tc('not seen since the agent started'); const s = (Date.now() - ms) / 1000; return s < 15 ? tc('connected now') : s < 3600 ? tcv('seen {n} min ago', { n: Math.round(s / 60) }) : tcv('seen {n} h ago', { n: Math.round(s / 3600) }); };
  const list = phonesSeen.length ? phonesSeen : [];
  if (!list.length) { $('phoneList').replaceChildren(h('p', { class: 'hint', 'data-i18n': 's.phones.empty' }, t('s.phones.empty'))); return; }
  const entry = (id) => { let e = cfg.phones.find((x) => x.id === id); if (!e) { e = { id, name: '', pages: null, homePage: null }; cfg.phones.push(e); } return e; };
  $('phoneList').replaceChildren(...list.map((ph) => {
    const conf = cfg.phones.find((x) => x.id === ph.id);
    const chosen = conf?.pages || null;
    const all = !chosen?.length;
    const wvMajor = ph.webView ? ph.webView.split('/')[1]?.split(/[.-]/)[0] : '';
    return h('div', { class: 'phone-row' },
      h('div', { class: 'row' },
        h('input', { type: 'text', value: conf?.name || '', placeholder: ph.model || 'Phone', style: { maxWidth: '220px' }, oninput: (e) => { entry(ph.id).name = e.target.value; changed(); } }),
        h('span', { class: 'hint' }, `${ph.model || tc('Android device')} · ${ago(ph.lastSeen)}${ph.via ? tc(' over ') + ph.via : ''}${wvMajor ? ' · WebView ' + wvMajor : ''}`)),
      ph.webviewProblem ? h('p', { class: 'hint', style: { margin: '6px 0 0', color: 'var(--warn)' } }, icon('warn', 'm'), ph.webviewProblem) : null,
      h('label', { class: 'check', style: { marginTop: '8px' } },
        h('input', { type: 'checkbox', checked: all, onchange: (e) => { entry(ph.id).pages = e.target.checked ? null : cfg.pages.map((p) => p.id).filter(Boolean); changed(); renderPhones(); } }),
        t('s.js.showsAllPages')),
      all ? null : h('div', { class: 'phone-pages' }, ...cfg.pages.filter((p) => p.id).map((p) => h('label', { class: 'check' },
        h('input', { type: 'checkbox', checked: chosen.includes(p.id), 'data-phone': ph.id, 'data-page': p.id, onchange: (e) => {
          const e2 = entry(ph.id);
          const set = new Set(e2.pages || []);
          if (e.target.checked) set.add(p.id); else set.delete(p.id);
          e2.pages = cfg.pages.map((x) => x.id).filter((id) => set.has(id));
          changed();
          renderPhones(); // the home page choices follow the pages it shows
          // the list was rebuilt: keep the keyboard on the box just changed
          [...$('phoneList').querySelectorAll('input[data-page]')].find((x) => x.dataset.phone === ph.id && x.dataset.page === p.id)?.focus();
        } }), rich(`${p.icon || ''} ${p.title}`.trim())))),
      // this device's own home page: empty follows the global one (Pages › page switching)
      h('div', { class: 'field', style: { maxWidth: '260px', marginTop: '8px' } },
        h('label', {}, t('s.pageSwitch.homePage')),
        h('select', { onchange: (e) => { entry(ph.id).homePage = e.target.value || null; changed(); } },
          h('option', { value: '' }, t('s.phones.homeDefault')),
          ...cfg.pages.filter((p) => p.id && (all || chosen.includes(p.id))).map((p) =>
            h('option', { value: p.id, selected: p.id === conf?.homePage }, plain(`${p.icon || ''} ${p.title}`))))));
  }));
}

// the page script and the other parts call these by name
Object.assign(globalThis, { loadPhones, renderPhones });
