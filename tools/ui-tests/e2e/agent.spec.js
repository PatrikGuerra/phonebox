// End to end: the settings page and the panel as the real agent serves them (its embedded web build and its real API).
// CI starts a published agent with its own settings file and runs this with E2E_URL (see .github/workflows/build.yml,
// job "e2e"). Without E2E_URL, playwright.e2e.config.js runs it against the web demo, which only checks the test itself.
const { test, expect } = require('@playwright/test');

const SETTINGS = process.env.E2E_URL ? '/' : '/settings/'; // the agent serves the settings page at /, the demo at /settings/

// page errors and failed requests of the page's own files; widget data the agent cannot give on a CI machine is not a file
function watch(page) {
  const problems = [];
  page.on('pageerror', (e) => problems.push(`page error: ${e.message}`));
  page.on('response', (r) => { if (/\.(js|css|html|ttf)$/.test(new URL(r.url()).pathname) && r.status() >= 400) problems.push(`${r.status()} ${r.url()}`); });
  return problems;
}
const settingsLoaded = (page) => page.waitForFunction(() => typeof saved === 'string' && saved !== '' && cfg && cfg.pages);

test('the settings page loads its settings and catalog from the agent', async ({ page }) => {
  const problems = watch(page);
  await page.goto(SETTINGS + '#pages');
  await settingsLoaded(page);
  await expect(page.locator('#pages')).toBeVisible();
  expect(await page.evaluate(() => catalogRaw?.widgets?.length)).toBeGreaterThan(100);
  await expect(page.locator('#save')).toBeDisabled(); // nothing changed yet
  expect(problems).toEqual([]);
});

test('the panel loads, draws its widgets from their own folders and is online', async ({ page }) => {
  const problems = watch(page);
  const chunks = [];
  page.on('request', (r) => { const m = r.url().match(/\/assets\/w-([\w-]+)-[\w-]{8}\.js$/); if (m) chunks.push(m[1]); });
  await page.goto('/panel/');
  await page.waitForFunction(() => window.__pbUp);
  await expect(page.locator('.w').first()).toBeVisible();
  expect(chunks.length).toBeGreaterThan(0);
  // the state comes from the agent (/agent/api/state on the local port)
  await expect.poll(() => page.evaluate(async () => (await import('/panel/main.js')).online), { timeout: 15_000 }).toBe(true);
  expect(problems).toEqual([]);
});

test('a setting saved in the editor is kept by the agent and reaches the panel', async ({ page, request }) => {
  await page.goto(SETTINGS + '#general');
  await settingsLoaded(page);
  const theme = page.locator('[data-bind="display.theme"]');
  const chosen = (await theme.inputValue()) === 'graphite' ? 'warm' : 'graphite';
  await theme.selectOption(chosen);
  await expect(page.locator('#save')).toBeEnabled();
  await page.locator('#save').click();
  await expect(page.locator('#toast')).toHaveText(/^Saved/);
  // the agent kept it
  if (process.env.E2E_URL) expect((await (await request.get('/api/settings')).json()).display.theme).toBe(chosen);
  // and the panel uses it
  await page.goto('/panel/');
  await page.waitForFunction(() => window.__pbUp);
  await expect.poll(() => page.evaluate(async () => (await import('/panel/main.js')).cfg.display?.theme), { timeout: 15_000 }).toBe(chosen);
});

test('the editor shows the real panel in its live preview', async ({ page }) => {
  const problems = watch(page);
  await page.setViewportSize({ width: 1280, height: 860 });
  await page.goto(SETTINGS + '#pages');
  await settingsLoaded(page);
  await page.locator('#stageSeg button[data-v="live"]').click(); // Pages: Layout | Live
  const preview = page.frameLocator('#previewBox iframe');
  await expect(preview.locator('.w').first()).toBeVisible({ timeout: 15_000 });
  expect(problems).toEqual([]);
});
