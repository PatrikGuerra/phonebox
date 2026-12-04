#!/usr/bin/env node
// Checks the panel's translations without a browser (a few seconds), the same rules as tools/ui-tests/panel-strings.spec.js:
//   1. text a widget shows on screen is wrapped in tp() / tpv() (no bare English literals);
//   2. every language has a translation for every tp() / tpv() / en() literal;
//   3. the {placeholders} of each translation match the English text.
// It lists everything wrong at once, per language, and exits with 1 when something is. Run it before you push:
//   node tools/check-i18n.cjs
const fs = require('fs');
const path = require('path');
const vm = require('vm');
const { WWW, findBare, panelLiterals, placeholderHoles } = require('./i18n-rules.cjs');

// The panel loads locale-en.js, the language in use (lang-boot.js) and then i18n.js; here every language file goes before i18n.js.
const order = [...fs.readFileSync(path.join(WWW, 'index.html'), 'utf8').matchAll(/<script src="([^"]+)"><\/script>/g)]
  .map((m) => m[1]).filter((f) => /^locale-/.test(f) || f === 'i18n.js');
if (!order.includes('i18n.js')) { console.error('check-i18n: i18n.js is not loaded by index.html'); process.exit(2); }
order.splice(order.indexOf('i18n.js'), 0, ...fs.readdirSync(path.join(WWW, 'locales')).filter((f) => f.endsWith('.js')).map((f) => `locales/${f}`));

const element = () => new Proxy(function () {}, { get: (t, k) => (k === Symbol.toPrimitive ? () => '' : element()), apply: () => element(), set: () => true });
const sandbox = {
  console, setTimeout, clearTimeout, URL,
  localStorage: { getItem: () => null, setItem() {}, removeItem() {} },
  navigator: { languages: ['en'], language: 'en' },
  document: { documentElement: element(), addEventListener() {}, querySelectorAll: () => [], readyState: 'loading', createElement: element, body: element() },
};
sandbox.window = sandbox; sandbox.globalThis = sandbox; sandbox.self = sandbox;
vm.createContext(sandbox);
for (const f of order) {
  try { vm.runInContext(fs.readFileSync(path.join(WWW, f), 'utf8'), sandbox, { filename: f }); }
  catch (e) { console.error(`check-i18n: ${f} does not load: ${e && e.message}`); process.exit(2); }
}
const tables = sandbox.PhoneBoxI18n && sandbox.PhoneBoxI18n.PANEL;
if (!tables || !Object.keys(tables).length) { console.error('check-i18n: no PANEL tables found after loading i18n.js'); process.exit(2); }

const used = panelLiterals();
let problems = 0;
const bare = findBare();
if (bare.length) {
  problems += bare.length;
  console.log(`Text shown on screen without tp() / tpv() (${bare.length}):`);
  for (const b of bare) console.log('  ' + b);
}
for (const [lang, table] of Object.entries(tables)) {
  const missing = used.filter((s) => !(s in table));
  const holes = placeholderHoles(table);
  if (missing.length) { problems += missing.length; console.log(`${lang}: ${missing.length} missing -> ${missing.map((s) => JSON.stringify(s)).join(', ')}`); }
  if (holes.length) { problems += holes.length; console.log(`${lang}: placeholders differ -> ${holes.map((s) => JSON.stringify(s)).join(', ')}`); }
}
console.log(problems ? `\ncheck-i18n: ${problems} problem(s) in ${Object.keys(tables).length} languages.` : `check-i18n: ok (${used.length} literals, ${Object.keys(tables).length} languages).`);
process.exit(problems ? 1 : 0);
