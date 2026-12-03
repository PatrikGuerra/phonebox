const { test, expect } = require('@playwright/test');

// Each language is its own file (locales/<code>.js): the panel downloads the one in use, and others only when picked.
test('only the language in use is downloaded, others when they are picked', async ({ page }) => {
  const files = [];
  page.on('request', (r) => { const m = /\/locales\/([\w-]+)\.js$/.exec(r.url()); if (m) files.push(m[1]); });
  await page.addInitScript(() => localStorage.setItem('pb-lang', 'de'));
  await page.goto('/panel/');
  expect(files).toEqual(['de']);
  const out = await page.evaluate(async () => {
    const I = window.PhoneBoxI18n;
    I.setLang('de'); // the demo's own config may have picked another language meanwhile
    const german = I.t('panel.allPages');
    const switchedAtOnce = I.setLang('fr'); // not here yet: stays German, asks for the file
    await I.loadFor('fr');
    return { german, switchedAtOnce, switched: I.setLang('fr'), french: I.t('panel.allPages'), lang: I.getLang() };
  });
  expect(out.german).not.toBe('All pages');
  expect(out.switchedAtOnce).toBe(false);
  expect(out.switched).toBe(true);
  expect(out.lang).toBe('fr');
  expect(out.french).not.toBe(out.german);
  expect(files).toEqual(['de', 'fr']);
});

test('English downloads no language file', async ({ page }) => {
  const files = [];
  page.on('request', (r) => { if (/\/locales\//.test(r.url())) files.push(r.url()); });
  await page.addInitScript(() => localStorage.setItem('pb-lang', 'en'));
  await page.goto('/panel/');
  await expect(page.locator('html')).toHaveAttribute('lang', 'en');
  expect(files).toEqual([]);
});
