// Settings > News: the feed list and the feed import.
// Uses the page script's globals (cfg, $, h, t ...) by name until they move here too.
import { changed, toast } from '../store.js';

function parseFeedsInput(text, defaultCategory = '') {
  const list = [];
  if (text.includes('<opml') || text.includes('<outline')) {
    try {
      const doc = new DOMParser().parseFromString(text, 'text/xml');
      const outlines = doc.querySelectorAll('outline[xmlUrl], outline[xmlurl]');
      outlines.forEach((o) => {
        const url = (o.getAttribute('xmlUrl') || o.getAttribute('xmlurl') || '').trim();
        if (!url) return;
        const name = (o.getAttribute('title') || o.getAttribute('text') || '').trim();
        let cat = '';
        let p = o.parentElement;
        while (p && p.tagName.toLowerCase() === 'outline') {
          const pTitle = (p.getAttribute('title') || p.getAttribute('text') || '').trim();
          if (pTitle) { cat = pTitle; break; }
          p = p.parentElement;
        }
        list.push({ name, url, category: cat || defaultCategory || '' });
      });
      if (list.length > 0) return list;
    } catch (_) {}
  }
  const lines = text.split(/\r?\n/).map((l) => l.trim()).filter((l) => l && !l.startsWith('#'));
  for (const line of lines) {
    let parts;
    if (line.includes('|')) {
      parts = line.split('|').map((p) => p.trim());
    } else if (line.includes('\t')) {
      parts = line.split('\t').map((p) => p.trim());
    } else if (line.includes(',')) {
      parts = line.match(/(?:^|,)("(?:[^"]|"")*"|[^,]*)/g)?.map((s) => s.replace(/^,/, '').trim().replace(/^"|"$/g, '').replace(/""/g, '"').trim()) || line.split(',').map((p) => p.trim());
    } else {
      parts = [line.trim()];
    }
    let category = defaultCategory || '', name = '', url = '';
    if (parts.length >= 3) {
      category = parts[0] || defaultCategory || ''; name = parts[1]; url = parts[2];
    } else if (parts.length === 2) {
      if (parts[0].startsWith('http://') || parts[0].startsWith('https://')) {
        url = parts[0]; name = parts[1];
      } else if (parts[1].startsWith('http://') || parts[1].startsWith('https://')) {
        name = parts[0]; url = parts[1];
      }
    } else {
      url = parts[0];
    }
    if (!url || (!url.startsWith('http://') && !url.startsWith('https://'))) continue;
    list.push({ name, url, category });
  }
  return list;
}

function openFeedImportModal() {
  const fileInput = h('input', { type: 'file', accept: '.opml,.xml,.txt', style: 'display:none' });
  const fileBtn = h('button', { class: 'btn sm', onclick: () => fileInput.click() }, t('s.feeds.chooseFile'));
  const fileLabel = h('span', { class: 'hint', style: 'margin-left:8px' }, t('s.feeds.noFileChosen'));
  const countLabel = h('span', { class: 'hint', style: 'margin-left:auto;font-weight:500;' }, '');
  const textarea = h('textarea', {
    placeholder: t('s.feeds.pastePlaceholder'),
    style: 'width:100%;height:140px;margin-top:8px;box-sizing:border-box;font-family:ui-monospace,Consolas,monospace;font-size:12px;padding:8px;border-radius:8px;background:var(--bg);border:1px solid var(--border);color:inherit;'
  });
  const skipExisting = h('input', { type: 'checkbox', checked: true });
  const defaultCategory = h('input', { type: 'text', placeholder: t('s.feeds.categoryPlaceholder'), maxlength: '40', style: 'max-width:180px;' });

  const updateCount = () => {
    const raw = textarea.value.trim();
    if (!raw) { countLabel.textContent = ''; return; }
    const feeds = parseFeedsInput(raw, defaultCategory.value.trim());
    countLabel.textContent = feeds.length > 0 ? t('s.feeds.foundCount', { count: feeds.length }) : '';
  };

  textarea.oninput = updateCount;
  defaultCategory.oninput = updateCount;

  fileInput.onchange = (e) => {
    const file = e.target.files?.[0];
    if (!file) return;
    fileLabel.textContent = file.name;
    const reader = new FileReader();
    reader.onload = () => { textarea.value = reader.result; updateCount(); };
    reader.readAsText(file);
  };

  const normUrl = (u) => {
    try {
      const parsed = new URL((u || '').trim());
      parsed.hash = '';
      return parsed.href;
    } catch (_) {
      return (u || '').trim();
    }
  };

  const doImport = () => {
    const raw = textarea.value.trim();
    if (!raw) { toast(t('s.feeds.chooseFileOrPaste'), true); return; }
    const feeds = parseFeedsInput(raw, defaultCategory.value.trim());
    if (!feeds.length) { toast(t('s.feeds.noFeedsFound'), true); return; }
    cfg.feeds ??= [];
    const MAX_FEEDS = 30;
    const existingUrls = new Set(cfg.feeds.map((f) => normUrl(f.url)));
    let added = 0, updated = 0, skippedLimit = 0;
    for (const f of feeds) {
      const key = normUrl(f.url);
      if (existingUrls.has(key)) {
        if (!skipExisting.checked) {
          const target = cfg.feeds.find((x) => normUrl(x.url) === key);
          if (target) {
            if (f.name) target.name = f.name;
            if (f.category) target.category = f.category;
            updated++;
          }
        }
      } else {
        if (cfg.feeds.length >= MAX_FEEDS) {
          skippedLimit++;
          continue;
        }
        cfg.feeds.push(f);
        existingUrls.add(key);
        added++;
      }
    }
    closeModal();
    renderFeeds();
    changed();
    const catCount = new Set(cfg.feeds.map((f) => f.category).filter(Boolean)).size;
    const limitMsg = skippedLimit ? t('s.feeds.skippedLimitToast', { count: skippedLimit, max: MAX_FEEDS }) : '';
    const toastMsg = updated
      ? t('s.feeds.importedUpdatedToast', { added, updated, categories: catCount })
      : t('s.feeds.importedToast', { added, categories: catCount });
    toast(toastMsg + limitMsg);
  };

  $('modalBody').replaceChildren(
    h('h3', {}, t('s.feeds.importTitle')),
    h('p', { class: 'hint', style: 'margin:0 0 12px' }, t('s.feeds.importHint')),
    h('div', { style: 'display:flex;align-items:center;margin-bottom:8px;flex-wrap:wrap;gap:4px;' }, fileBtn, fileLabel, fileInput, countLabel),
    textarea,
    h('div', { style: 'display:flex;flex-direction:column;gap:8px;margin:12px 0;' },
      h('label', { class: 'check' }, skipExisting, t('s.feeds.skipExisting')),
      h('div', { style: 'display:flex;gap:8px;align-items:center;' },
        h('span', { class: 'hint' }, t('s.feeds.fallbackCategory')), defaultCategory
      )
    )
  );

  $('feedImportDo')?.remove();
  const importBtn = h('button', { id: 'feedImportDo', class: 'btn primary', onclick: doImport }, t('s.feeds.doImport'));
  $('modalClose').before(importBtn);
  onModalClose = () => { importBtn.remove(); };

  $('modal').hidden = false;
}

function renderFeeds() {
  cfg.feeds ??= [];
  $('feedList').replaceChildren(...cfg.feeds.map((f, i) => h('div', { class: 'cal-row feed-row' },
    h('input', { type: 'text', value: f.category || '', maxlength: '40', placeholder: t('s.feeds.categoryPlaceholder'), title: t('s.feeds.categoryTitle'), oninput: (e) => { f.category = e.target.value; changed(); } }),
    h('input', { type: 'text', value: f.name || '', maxlength: '60', placeholder: t('s.feeds.namePlaceholder'), title: t('s.feeds.nameTitle'), oninput: (e) => { f.name = e.target.value; changed(); } }),
    h('input', { type: 'text', class: 'cal-url', value: f.url || '', placeholder: t('s.feeds.urlPlaceholder'), spellcheck: 'false', title: t('s.feeds.urlTitle'),
      oninput: (e) => { f.url = e.target.value.trim(); changed(); } }),
    h('button', { class: 'btn sm danger', onclick: () => { cfg.feeds.splice(i, 1); renderFeeds(); changed(); } }, t('s.js.remove')))));
}
$('feedAdd').onclick = () => {
  cfg.feeds ??= [];
  cfg.feeds.push({ name: '', url: '', category: '' });
  renderFeeds(); changed();
};
$('feedImport').onclick = openFeedImportModal;

// the page script and the other parts call these by name
Object.assign(globalThis, { renderFeeds });
