const { test, expect } = require('@playwright/test');

test('restoring live preview initializes navigation and screen controls', async ({ page }) => {
  const errors = [];
  page.on('pageerror', error => errors.push(error.message));
  await page.goto('/panel/style.css');
  await page.evaluate(() => {
    localStorage.clear();
    localStorage.setItem('pb-stage', 'live');
    localStorage.setItem('pb-demo-config', JSON.stringify({
      night: { enabled: false }, shortcuts: [], rules: [],
      display: { idleReturnSec: 0, tabletRows: true },
      pages: [{ id: 'sample', title: 'Sample', widgets: [] }]
    }));
  });
  await page.goto('/settings/#shortcuts');
  await expect(page.locator('#shortcuts')).toBeVisible({timeout: 5000});
  for (const name of ['rules', 'general', 'advanced', 'pages']) {
    await page.locator(`nav a[href="#${name}"]`).click();
    await expect(page.locator(`section#${name}`)).toBeVisible();
  }
  await page.locator('[data-screen="tablet"]').click();
  await expect(page.locator('[data-screen="tablet"]')).toHaveClass(/\bon\b/);
  await expect(page.locator('#stageSeg [data-v="live"]')).toHaveClass(/\bon\b/);
  expect(errors).toEqual([]);
});
