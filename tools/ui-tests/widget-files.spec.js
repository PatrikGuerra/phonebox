// Each widget lives in web/packages/panel/widgets/<folder>/: index.js registers it and manifest.json holds its
// catalog entry. The panel loads a folder only when a page shows one of its widgets (widget-files.js, built from the
// manifests). A type missing from a manifest, or listed under the wrong folder, would never appear on the phone.
const { test, expect } = require('@playwright/test');
const fs = require('fs');
const path = require('path');

const WIDGETS = path.join(__dirname, '..', '..', 'web', 'packages', 'panel', 'widgets');
const manifests = () => fs.readdirSync(WIDGETS, { withFileTypes: true }).filter((d) => d.isDirectory())
  .map((d) => ({ folder: d.name, entries: JSON.parse(fs.readFileSync(path.join(WIDGETS, d.name, 'manifest.json'), 'utf8')) }));

test('each folder registers the types its manifest lists, and nothing else is registered', async ({ page }) => {
  // a page with no known widget, so the panel loads no folder by itself (its own saved copy too: no fallback pages first)
  await page.addInitScript(() => {
    const cfg = JSON.stringify({
      display: { language: 'en' }, night: { enabled: false }, pages: [{ id: 'p', title: 'P', widgets: [{ id: 'x', type: 'not-a-widget', x: 0, y: 0, w: 2, h: 2 }] }],
    });
    localStorage.setItem('pb-demo-config', cfg);
    localStorage.setItem('cfg', cfg);
  });
  await page.goto('/panel/');
  await page.waitForFunction(() => window.__pbUp);
  const found = await page.evaluate(async () => {
    const { WIDGET_FILES } = await import('/panel/widget-files.js');
    const { W } = await import('/panel/registry.js');
    const missing = [];
    // a folder may load another one it builds on (meeting-status draws On air), so check presence, not the difference
    for (const [folder, { load, types }] of Object.entries(WIDGET_FILES)) {
      await load();
      for (const type of types) if (!W[type]) missing.push(`${type}: not registered by widgets/${folder}/`);
    }
    return { missing, registered: Object.keys(W).sort() };
  });
  const listed = manifests().flatMap((m) => m.entries.map((w) => w.type)).sort();
  expect(found).toEqual({ missing: [], registered: listed });
});

test('the manifests hold the catalog, each type once and the same entry', async ({ request }) => {
  const catalog = await (await request.get('/widgets.json')).json();
  const entries = manifests().flatMap((m) => m.entries);
  const types = entries.map((w) => w.type);
  expect(types.filter((t, i) => types.indexOf(t) !== i)).toEqual([]);
  expect([...types].sort()).toEqual(catalog.map((w) => w.type).sort());
  for (const w of catalog) expect(entries.find((e) => e.type === w.type)).toEqual(w);
});

test('a page loads only the widget folders it shows', async ({ page }) => {
  const asked = [];
  page.on('request', (r) => { const m = r.url().match(/\/assets\/w-([\w-]+)-[\w-]{8}\.js$/); if (m) asked.push(m[1]); });
  await page.addInitScript(() => localStorage.setItem('pb-demo-config', JSON.stringify({
    display: { language: 'en' },
    pages: [{ id: 'p', title: 'P', widgets: [{ id: 'g', type: 'glucose', x: 0, y: 0, w: 6, h: 4 }] }],
  })));
  await page.goto('/panel/');
  await expect(page.locator('.w-glucose')).toBeVisible();
  // the first start ever draws the fallback pages until the settings arrive; from then on the panel starts from its saved copy
  asked.length = 0;
  await page.reload();
  await expect(page.locator('.w-glucose')).toBeVisible();
  expect(asked).toEqual(['glucose']);
});
