// Settings > General: save the settings to a file and load them back.
// Uses the page script's globals (cfg, $, h, t ...) by name until they move here too.
import { changed, toast } from '../store.js';

function download(name, obj) {
  const a = h('a', { href: URL.createObjectURL(new Blob([JSON.stringify(obj, null, 2)], { type: 'application/json' })), download: name + '.json' });
  document.body.appendChild(a); a.click(); a.remove();
  setTimeout(() => URL.revokeObjectURL(a.href), 1000);
}
function pickFile() {
  return new Promise((resolve) => {
    const input = h('input', { type: 'file', accept: '.json,application/json', style: { display: 'none' } });
    input.onchange = async () => { const f = input.files[0]; input.remove(); resolve(f ? await f.text() : null); };
    document.body.appendChild(input); input.click();
  });
}
// A page file: { "phonebox": "pages", "version": 1, "pages": [...] }. Command widgets keep their commands.
function exportPages(pages, name) {
  const withCommands = pages.some((p) => (p.widgets || []).some((w) => w.type === 'command' || w.type === 'html'));
  download(name, { phonebox: 'pages', version: 1, exported: new Date().toISOString(), pages: JSON.parse(JSON.stringify(pages)) });
  toast(withCommands ? tc('Exported — it includes command / custom HTML widgets: check them before sharing') : tc('Exported'));
}
async function importPages() {
  const text = await pickFile();
  if (text == null) return;
  let data;
  try { data = JSON.parse(text); } catch (e) { toast(t('s.js.notJson', { error: e.message }), true); return; }
  // a page file, a whole settings file, a list of pages or a single page
  const pages = Array.isArray(data) ? data : Array.isArray(data.pages) ? data.pages : data.widgets ? [data] : null;
  if (!pages?.length || !pages.every((x) => x && typeof x === 'object' && Array.isArray(x.widgets))) { toast(t('s.js.noPagesInFile'), true); return; }
  const known = new Set(catalog.widgets.map((w) => w.type));
  const clean = fitPages(pages.map((x) => ({ ...JSON.parse(JSON.stringify(x)), id: '', widgets: x.widgets.filter((w) => known.has(w.type)).map((w) => ({ ...w, id: '' })) })));
  const dropped = pages.reduce((n, x) => n + x.widgets.length, 0) - clean.reduce((n, x) => n + x.widgets.length, 0);
  // Command widgets run their command on this computer once saved, and custom HTML can run shortcuts: a file from
  // someone else must not bring those in unseen. Show them and keep them only with an explicit yes.
  const risky = clean.flatMap((p) => p.widgets.filter((w) => (w.type === 'command' && (w.options?.command || w.options?.commandUnix)) || (w.type === 'html' && w.options?.html)));
  if (risky.length) {
    const cut = (label, v) => { const t = String(v ?? ''); return t ? `• ${label}: ${t.length > 200 ? t.slice(0, 200) + ` … (${t.length} characters in all)` : t}` : null; };
    const list = risky.flatMap((w) => w.type === 'command'
      ? [cut('Command (Windows)', w.options.command), cut('Command (Linux / macOS)', w.options.commandUnix)].filter(Boolean)
      : [`• Custom HTML (${String(w.options.html).length} characters)`]).join('\n');
    const keep = confirm(tcv('This file contains {n} widget(s) that run code on this computer:\n\n{list}\n\nOK = import them as they are (only if you trust the file)\nCancel = import them empty', { n: risky.length, list }));
    if (!keep) for (const w of risky) { w.options = { ...w.options }; delete w.options.command; delete w.options.commandUnix; if (w.type === 'html') w.options.html = ''; }
  }
  const replace = cfg.pages.length && confirm(tcv('Import {n} page(s).\n\nOK = replace all {total} current pages\nCancel = add them after the current pages', { n: clean.length, total: cfg.pages.length }));
  if (replace) cfg.pages = clean; else cfg.pages.push(...clean);
  selPage = replace ? 0 : cfg.pages.length - clean.length;
  selWidget = -1;
  renderPages(); changed();
  toast(tcv('Imported {n} page(s)', { n: clean.length }) + (dropped ? tcv(' ({n} unknown widget(s) left out)', { n: dropped }) : '') + tc(' — remember to save'));
}
$('downloadJson').onclick = () => download('phonebox-settings', cfg);
$('uploadJson').onclick = async () => {
  const text = await pickFile();
  if (text == null) return;
  try { JSON.parse(text); } catch (e) { $('jsonErr').textContent = e.message; return; }
  if (!confirm(t('s.js.replaceAll'))) return;
  $('json').value = text;
  $('applyJson').click();
};

// the page script and the other parts call these by name
Object.assign(globalThis, { download, exportPages, importPages });
