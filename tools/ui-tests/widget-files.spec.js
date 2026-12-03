// The panel loads a widgets/*.js file only when a page shows one of its widgets, using the list in widget-files.js.
// A widget missing from that list, or listed under the wrong file, would never appear on the phone.
const { test, expect } = require('@playwright/test');

test('widget-files.js lists every widget type, and each one is there once its file has loaded', async ({ page }) => {
  await page.goto('/panel/');
  const result = await page.evaluate(async () => {
    const { WIDGET_FILES } = await import('/panel/widget-files.js');
    const { W } = await import('/panel/registry.js');
    const wrong = [];
    // each listed type is registered once its file has loaded (a file may also bring the files it imports)
    for (const [file, { load, types }] of Object.entries(WIDGET_FILES)) {
      await load();
      for (const type of types) if (!W[type]) wrong.push(`${type}: not registered by widgets/${file}.js`);
    }
    const listed = Object.values(WIDGET_FILES).flatMap((f) => f.types);
    const unlisted = Object.keys(W).filter((type) => !listed.includes(type));
    const twice = listed.filter((type, i) => listed.indexOf(type) !== i);
    return { wrong, unlisted, twice };
  });
  expect(result).toEqual({ wrong: [], unlisted: [], twice: [] });
});

test('every widget in the catalog has a file to load', async ({ page, request }) => {
  const catalog = await (await request.get('/widgets.json')).json();
  await page.goto('/panel/');
  const listed = await page.evaluate(async () => Object.values((await import('/panel/widget-files.js')).WIDGET_FILES).flatMap((f) => f.types));
  expect(catalog.map((w) => w.type).filter((type) => !listed.includes(type))).toEqual([]);
});

test('a page loads only the widget files it shows', async ({ page }) => {
  const asked = [];
  page.on('request', (r) => { const m = r.url().match(/\/panel\/widgets\/([\w-]+)\.js$/); if (m) asked.push(m[1]); });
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
  expect(asked).toContain('glucose');
  expect(asked).not.toContain('pc');
  expect(asked).not.toContain('controls');
});
