const { test, expect } = require('@playwright/test');
async function start(page, options = {}, size = {w:6,h:5}, fixture) {
  if (fixture) await page.addInitScript(fixture => { window.__demoGlucose = fixture; }, fixture);
  await page.goto('/panel/style.css');
  await page.evaluate(({options, size}) => { localStorage.clear(); localStorage.setItem('pb-demo-config', JSON.stringify({
    night: { enabled:false }, display:{ idleReturnSec:0 }, shortcuts:[],
    pages:[{ id:'demo', title:'Demo', widgets:[{ id:'g', type:'glucose', x:0,y:0,...size, options }] }]
  })); }, {options, size});
  await page.goto('/panel/');
  if (!fixture || fixture.now) await expect(page.locator('.w-glucose .glucose-value')).toHaveText(options.units === 'mmol/L' ? '7.1' : '128');
}
test('glucose renders synthetic values, history and safe optional data', async ({page}) => {
  await page.setViewportSize({width:1280,height:900});
  await start(page);
  await expect(page.locator('.w-glucose .glucose-detail')).toContainText('mg/dL');
  await expect(page.locator('.w-glucose .glucose-value')).toHaveCSS('color', 'rgb(84, 223, 189)');
  await expect(page.locator('.w-glucose .glucose-direction')).toHaveCSS('color', 'rgb(184, 198, 212)');
  await expect(page.locator('.w-glucose svg polyline')).toHaveCount(1);
  await expect(page.locator('.w-glucose .glucose-extra')).toContainText('IOB 1.2 U');
  await expect(page.locator('.w-glucose .glucose-extra')).toContainText('288');
});
test('old and missing synthetic readings have explicit states', async ({page}) => {
  await start(page, {}, {w:6,h:5}, {now:{value:128,time:Date.now()-3600000}, history:[], errors:['offline']});
  await expect(page.locator('.w-glucose .glucose-detail')).toContainText(/old|stale|antiga/i);
  await expect(page.locator('.w-glucose .glucose-error')).toBeVisible();
  await expect(page.locator('.w-glucose .glucose-direction')).toHaveCSS('color', 'rgb(154, 163, 171)');
  await page.close();
});
test('missing reading does not invent a value', async ({page}) => {
  await start(page, {}, {w:6,h:5}, {now:null,history:[],errors:[]});
  await expect(page.locator('.w-glucose .empty')).toBeVisible();
  await expect(page.locator('.w-glucose .glucose-value')).toHaveCount(0);
});
test('Lumose stale flag and synthetic AI brief remain visible', async ({page}) => {
  await start(page, {}, {w:6,h:5}, {source:'lumose',now:{value:128,time:Date.now()-60000,stale:true}, history:[],extras:{brief:'Resumo simulado.'},errors:[]});
  await expect(page.locator('.w-glucose .glucose-detail')).toContainText(/old|stale|antiga/i);
  await expect(page.locator('.w-glucose .glucose-value')).toHaveCSS('color', 'rgb(154, 163, 171)');
  await expect(page.locator('.w-glucose .glucose-extra')).toContainText(/(AI|IA): Resumo simulado\./);
});
test('settings switch between Nightscout and Lumose', async ({page}) => {
  await page.goto('/settings/#general');
  await page.waitForFunction(() => typeof saved === 'string' && saved !== '' && cfg && cfg.pages); // the settings are loaded
  const source = page.locator('[data-bind="glucose.source"]');
  await expect(source).toHaveValue('nightscout');
  await expect(page.locator('#glucoseNightscoutFields')).toBeVisible();
  await source.selectOption('lumose');
  await expect(page.locator('#glucoseNightscoutFields')).toBeHidden();
  await expect(page.locator('#glucoseLumoseFields')).toBeVisible();
  await expect(page.locator('[data-bind="glucose.lumoseApiKey"]')).toHaveAttribute('type', 'password');
});
test('glucose converts to mmol/L and supports hiding extras', async ({page}) => {
  await start(page, {units:'mmol/L', showExtras:false});
  await expect(page.locator('.w-glucose .glucose-detail')).toContainText('mmol/L');
  await expect(page.locator('.w-glucose .glucose-chip')).toHaveCount(0);
});
test('small, medium and large cards progressively show details', async ({page}) => {
  await start(page);
  const card = page.locator('.w-glucose');
  await card.evaluate(e => { e.style.height = '100px'; });
  await expect(card.locator('.glucose-value')).toBeVisible();
  await expect(card.locator('.glucose-chart')).toBeHidden();
  await expect(card.locator('.glucose-extra')).toBeHidden();
  await card.evaluate(e => { e.style.height = '200px'; });
  await expect(card.locator('.glucose-chart')).toBeVisible();
  await expect(card.locator('.glucose-extra')).toBeHidden();
  await card.evaluate(e => { e.style.height = '320px'; });
  await expect(card.locator('.glucose-chart')).toBeVisible();
  await expect(card.locator('.glucose-extra')).toBeVisible();
});
