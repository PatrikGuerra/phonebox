// The panel's widgets write some text as English literals. Those go through tp() / tpv() (i18n.js PANEL, keyed by the
// English text), so a language can translate them without touching the widgets. These tests keep it that way.
const { test, expect } = require('@playwright/test');
const { findBare, panelLiterals, placeholderHoles } = require('../i18n-rules.cjs'); // the rules live there, shared with tools/check-i18n.cjs

test('widget text shown on screen goes through the PANEL table', () => {
  expect(findBare(), 'wrap these in tp() / tpv() and add them to PANEL').toEqual([]);
});

test('every language in PANEL translates each panel literal and keeps its placeholders', async ({ page }) => {
  const used = panelLiterals();
  expect(used.length).toBeGreaterThan(150); // the parser still finds the call sites
  await page.goto('/panel/');
  await page.evaluate(() => window.PhoneBoxI18n.loadAll()); // the languages load on demand
  const tables = await page.evaluate(() => window.PhoneBoxI18n.PANEL);
  expect(Object.keys(tables).length).toBeGreaterThan(0);
  for (const [lang, table] of Object.entries(tables)) {
    expect(used.filter((s) => !(s in table)), `${lang}: missing`).toEqual([]);
    expect(placeholderHoles(table), `${lang}: placeholders`).toEqual([]);
  }
});

test('tp() translates panel labels and preserves unknown text', async ({ page }) => {
  await page.goto('/panel/');
  await page.evaluate(() => window.PhoneBoxI18n.loadAll()); // the languages load on demand
  const out = await page.evaluate(async () => {
    const I = window.PhoneBoxI18n;
    const main = await import('/panel/main.js');
    I.setLang('de');
    const de = I.tp('Waiting for GitHub data…');
    I.setLang('pt-BR');
    return {
      de,
      pt: I.tp('No detection'),
      repeat: I.tp('Track'),
      power: main.tpv('{n}% power', { n: 40 }),
      quota: main.quotaText('5-hour session · Opus'),
      unknown: I.tp('A label entered by the user'),
      // an agent label that happens to name an Object member is text, not the inherited member
      inherited: [I.tp('constructor'), I.tc('toString'), main.quotaText('constructor')],
    };
  });
  expect(out.inherited).toEqual(['constructor', 'toString', 'constructor']);
  expect(out.de).toMatch(/GitHub/);
  expect(out.de).not.toBe('Waiting for GitHub data…');
  expect(out.unknown).toBe('A label entered by the user');
  expect(out.pt).toBe('Sem detecção');
  expect(out.repeat).toBe('Faixa');
  expect(out.power).toBe('40% de energia');
  expect(out.quota).toMatch(/ · Opus$/);
  expect(out.quota).not.toMatch(/^5-hour session/);
});
