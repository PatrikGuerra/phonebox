// The rules behind the panel's translation checks, shared by tools/check-i18n.cjs (no browser, a few seconds) and
// tools/ui-tests/panel-strings.spec.js (the browser test in CI), so the two cannot disagree.
const fs = require('fs');
const path = require('path');

const WWW = path.join(__dirname, '..', 'web', 'packages', 'panel');
const js = (dir) => (fs.existsSync(path.join(WWW, dir)) ? fs.readdirSync(path.join(WWW, dir)).filter((f) => f.endsWith('.js')).map((f) => `${dir}/${f}`) : []);
// widgets/<folder>/index.js: one folder per widget (V2c)
const folders = (dir) => fs.readdirSync(path.join(WWW, dir), { withFileTypes: true }).filter((d) => d.isDirectory() && fs.existsSync(path.join(WWW, dir, d.name, 'index.js'))).map((d) => `${dir}/${d.name}/index.js`);
// core/ holds the parts of main.js that were moved out of it (V2b of android-legacy/docs/plano-vite.md)
const FILES = ['main.js', ...js('core'), ...js('widgets'), ...folders('widgets')];
const LIT = String.raw`'((?:[^'\\\n]|\\.)*)'`;
const unquote = (s) => s.replace(/\\'/g, "'");

// Where a widget puts text on screen: h(tag, class, 'text'), toast('text'), an aria-label, or el.textContent / title /
// placeholder = 'text'. A literal there that reads as English words (a capitalised word, or words with a space) is
// text the user sees, and it has to be wrapped. Names, units and symbols ('CPU', 'GB', '—') are not matched.
const SHOWN = [
  new RegExp(String.raw`\bh\(\s*'[\w-]+'\s*,\s*(?:'[^'\n]*'|null)\s*,\s*` + LIT, 'g'),
  new RegExp(String.raw`\btoast\(\s*` + LIT, 'g'),
  new RegExp(String.raw`'aria-label'\s*,\s*` + LIT, 'g'),
  new RegExp(String.raw`\.(?:textContent|title|placeholder)\s*=\s*` + LIT, 'g'),
];
const words = (s) => /[A-Za-z]{3,}/.test(s) && /\s[a-z]|^[A-Z][a-z]+$/.test(s);

/** Literals shown on screen that are not wrapped in tp() / tpv(): ['widgets/glucose.js:13 "Glucose history"', ...]. */
function findBare() {
  const bare = [];
  for (const f of FILES) {
    const src = fs.readFileSync(path.join(WWW, f), 'utf8');
    for (const re of SHOWN) {
      for (const m of src.matchAll(re)) {
        const s = unquote(m[1]);
        if (words(s)) bare.push(`${f}:${src.slice(0, m.index).split('\n').length} ${JSON.stringify(s)}`);
      }
    }
  }
  return bare;
}

/** Every literal handed to tp() / tpv() / en(): the keys each language's PANEL table has to translate. */
function panelLiterals() {
  const used = new Set();
  for (const f of FILES) {
    const src = fs.readFileSync(path.join(WWW, f), 'utf8');
    for (const m of src.matchAll(new RegExp(String.raw`\b(?:tp|tpv)\(\s*` + LIT, 'g'))) used.add(unquote(m[1]));
    for (const m of src.matchAll(/\ben\(([^()]*)\)/g)) for (const x of m[1].matchAll(new RegExp(LIT, 'g'))) used.add(unquote(x[1]));
  }
  return [...used].filter((s) => /[A-Za-z]{2,}/.test(s));
}

/** Keys whose {placeholders} differ between the English text and the translation. */
function placeholderHoles(table) {
  return Object.keys(table).filter((k) =>
    (k.match(/\{\w+\}/g) || []).sort().join() !== (table[k].match(/\{\w+\}/g) || []).sort().join());
}

module.exports = { WWW, FILES, findBare, panelLiterals, placeholderHoles };
