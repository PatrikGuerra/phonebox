const { test, expect } = require('@playwright/test');
async function start(page, options = {}) {
  await page.goto('/panel/style.css');
  await page.evaluate(options => { localStorage.clear(); localStorage.setItem('pb-demo-config', JSON.stringify({
    night: { enabled:false }, display:{ idleReturnSec:0 }, shortcuts:[],
    pages:[{ id:'demo', title:'Demo', widgets:[{ id:'g', type:'glucose', x:0,y:0,w:6,h:5, options }] }]
  })); }, options);
  await page.goto('/panel/');
  await expect(page.locator('.w-glucose .glucose-value')).toHaveText(options.units === 'mmol/L' ? '7.1' : '128');
}
test('glucose renders synthetic values, history and safe optional data', async ({page}) => {
  await page.setViewportSize({width:1280,height:900});
  await start(page);
  await expect(page.locator('.w-glucose .glucose-detail')).toContainText('mg/dL');
  await expect(page.locator('.w-glucose svg polyline')).toHaveCount(1);
  await expect(page.locator('.w-glucose .glucose-extra')).toContainText('IOB 1.2 U');
  await expect(page.locator('.w-glucose .glucose-extra')).toContainText('288');
});
test('glucose converts to mmol/L and supports hiding extras', async ({page}) => {
  await start(page, {units:'mmol/L', showExtras:false});
  await expect(page.locator('.w-glucose .glucose-detail')).toContainText('mmol/L');
  await expect(page.locator('.w-glucose .glucose-chip')).toHaveCount(0);
});
