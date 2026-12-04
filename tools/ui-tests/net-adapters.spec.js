const { test, expect } = require('@playwright/test');

// The network adapters list is the first part of the settings page that lives in its own module (editor/sections/net-adapters.js).
test('the network adapters list is drawn, keeps a saved adapter that is not connected, and a click marks the page changed', async ({ page }) => {
  const errors = [];
  page.on('pageerror', (e) => errors.push(e.message));
  await page.goto('/panel/style.css');
  await page.evaluate(() => {
    localStorage.clear();
    localStorage.setItem('pb-demo-config', JSON.stringify({
      night: { enabled: false }, shortcuts: [], rules: [], ping: { adapters: ['VPN'] },
      display: { idleReturnSec: 0 }, pages: [{ id: 'sample', title: 'Sample', widgets: [] }],
    }));
  });
  await page.goto('/settings/#general');
  // the demo answers /api/network/adapters with Ethernet and Wi-Fi; VPN is saved but not connected now, so it must stay in the list
  await expect(page.locator('#netAdapters label', { hasText: 'Ethernet' })).toBeVisible();
  await expect(page.locator('#netAdapters label', { hasText: 'VPN' }).locator('input')).toBeChecked();
  await expect(page.locator('#save')).toBeDisabled();
  await page.locator('#netAdapters label', { hasText: 'Ethernet' }).locator('input').check();
  await expect(page.locator('#save')).toBeEnabled();
  expect(await page.evaluate(() => cfg.ping.adapters)).toEqual(['VPN', 'Ethernet']);
  expect(errors).toEqual([]);
});
