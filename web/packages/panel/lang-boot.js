// Loads the file of the language in use (locales/<code>.js) before i18n.js runs, so the first draw is already
// translated. Other languages are loaded on demand by i18n.js. The code list and the matching rules are the same as
// in i18n.js; tools/check-release.py compares the lists.
(() => {
  'use strict';
  const CODES = ['tr', 'de', 'fr', 'es', 'it', 'pt', 'pt-BR', 'ro', 'nl', 'pl', 'ru', 'el', 'vi', 'zh', 'ja', 'ko', 'id', 'th', 'uk', 'hi', 'cs', 'ar', 'zh-Hant'];
  const src = document.currentScript && document.currentScript.src;
  const base = src ? src.slice(0, src.lastIndexOf('/') + 1) + 'locales/' : 'locales/';
  window.PhoneBoxLocaleBase = base;

  let pref = 'auto';
  try { pref = localStorage.getItem('pb-lang') || 'auto'; } catch (_) {}
  const known = new Map(CODES.map((c) => [c.toLowerCase(), c]));

  function resolve(p) {
    if (typeof p === 'string' && known.has(p.toLowerCase())) return known.get(p.toLowerCase());
    const navs = Array.isArray(navigator.languages) && navigator.languages.length ? navigator.languages : [navigator.language || 'en'];
    const native = Array.isArray(window.__phoneboxLanguages) ? window.__phoneboxLanguages : [];
    for (const raw of [...native, ...navs]) {
      if (!raw) continue;
      const lower = String(raw).toLowerCase().replace(/_/g, '-');
      if (known.has(lower)) return known.get(lower);
      if (/^zh-(?:hant|tw|hk|mo)(?:-|$)/.test(lower)) return 'zh-Hant';
      const b = lower.split('-')[0];
      if (b === 'in') return 'id';
      if (known.has(b)) return known.get(b);
    }
    return 'en';
  }

  const code = resolve(pref);
  if (code !== 'en') document.write('<script src="' + base + code + '.js"><\/script>');
})();
