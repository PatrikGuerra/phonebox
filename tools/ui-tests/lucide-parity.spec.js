const { test, expect } = require('@playwright/test');
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');
const root = path.resolve(__dirname, '../..');
const legacy = path.join(root, 'android-legacy/app/src/main/assets/lucide');
const web = path.join(root, 'android/app/src/main/assets/www');

test('web uses the legacy catalog, glyph codes, and font', async ({page}) => {
  await page.goto('/panel/');
  const expected = JSON.parse(fs.readFileSync(path.join(legacy, 'codepoints.json'), 'utf8'));
  const result = await page.evaluate(() => ({ names: PhoneBoxLucide.names, codes: PhoneBoxLucide.names.map(n => PhoneBoxLucide.make(n).dataset.glyph.charCodeAt(0)) }));
  expect(result.names).toEqual(Object.keys(expected).sort());
  expect(result.codes).toEqual(result.names.map(n => expected[n]));
  const emoji = JSON.parse(fs.readFileSync(path.join(legacy, 'emoji.json'), 'utf8'));
  const actualEmoji = await page.evaluate(keys => keys.map(key => PhoneBoxLucide.emoji(key)?.dataset.glyph.charCodeAt(0)), Object.keys(emoji));
  expect(actualEmoji).toEqual(Object.values(emoji).map(name => expected[name]));
  const hash = file => crypto.createHash('sha256').update(fs.readFileSync(file)).digest('hex');
  expect(hash(path.join(web, 'lucide.ttf'))).toBe(hash(path.join(legacy, 'lucide.ttf')));
  expect(await page.evaluate(() => document.fonts.load('20px PhoneBoxLucide', String.fromCharCode(PhoneBoxLucide.make('house').dataset.glyph.charCodeAt(0))).then(a => a.length))).toBeGreaterThan(0);
});

test('editor searches, selects and previews page icons and flags unknown names', async ({page}) => {
  await page.setViewportSize({width:1280,height:1000});
  await page.goto('/settings/#pages');
  const input = page.locator('#peHead .icon-input');
  await expect(input).toHaveAttribute('maxlength', '128');
  const picker = page.locator('#peHead .lucide-picker');
  await picker.locator('summary').click();
  await picker.locator('input').fill('heart-pulse');
  await expect(picker.locator('.lucide-results button')).toHaveCount(1);
  await picker.getByRole('button', {name:'heart-pulse', exact:true}).click();
  await expect(input).toHaveValue('lucide:heart-pulse');
  await expect(page.locator('.pt-ico [data-icon="heart-pulse"]')).toHaveCount(1);
  await input.fill('lucide:this-icon-does-not-exist');
  await expect(page.locator('#peHead .lucide-warning')).not.toBeEmpty();
});

test('widget canvas icon is centered without text spacing', async ({page}) => {
  await page.setViewportSize({width:1280,height:900});
  await page.goto('/settings/#pages');
  const icon = page.locator('#canvas .wb-ico .lucide-glyph').first();
  await expect(icon).toBeVisible();
  const alignment = await icon.evaluate(el => {
    const glyph = el.getBoundingClientRect(), box = el.closest('.wb-in').getBoundingClientRect(), row = el.parentElement.getBoundingClientRect();
    return { dx: glyph.left + glyph.width / 2 - box.left - box.width / 2,
      dy: glyph.top + glyph.height / 2 - row.top - row.height / 2, margin: getComputedStyle(el).marginRight };
  });
  expect(Math.abs(alignment.dx)).toBeLessThan(1);
  expect(Math.abs(alignment.dy)).toBeLessThan(1);
  expect(alignment.margin).toBe('0px');
});

test('panel renders configured names and mapped emoji with the same glyph', async ({page}) => {
  await page.goto('/panel/style.css');
  await page.evaluate(() => localStorage.setItem('pb-demo-config', JSON.stringify({ night:{enabled:false},display:{idleReturnSec:0},shortcuts:[],pages:[{id:'p',title:'Demo',icon:'lucide:heart-pulse',widgets:[]},{id:'q',title:'Other',widgets:[]}]})));
  await page.goto('/panel/');
  const glyph = page.locator('#dots [data-icon="heart-pulse"]');
  await expect(glyph).toHaveCount(1);
  await expect(glyph).toHaveCSS('font-family', /PhoneBoxLucide/);
  expect(await page.evaluate(() => PhoneBoxLucide.emoji('🏠').dataset.glyph === PhoneBoxLucide.make('house').dataset.glyph)).toBe(true);
  expect(await page.evaluate(() => PhoneBoxLucide.make('not-an-icon'))).toBeNull();
  const unknown = await page.evaluate(async () => {
    const { rich } = await import('/panel/main.js'); const el = document.createElement('div'); el.append(rich('lucide:house.invalid'));
    return { text: el.textContent, icons: el.querySelectorAll('.lucide-glyph').length };
  });
  expect(unknown).toEqual({ text: 'lucide:house.invalid', icons: 0 });
});

test('shortcut icon can be picked, saved, reloaded and shown on the panel', async ({page}) => {
  await page.goto('/panel/style.css');
  await page.evaluate(() => localStorage.setItem('pb-demo-config', JSON.stringify({
    display:{language:'en'}, night:{enabled:false}, rules:[],
    shortcuts:[{id:'key',label:'Demo',icon:'🏠',color:'#6b7280',cmd:'builtin:mute'}],
    pages:[{id:'page',title:'Demo',widgets:[{id:'b',type:'button',x:0,y:0,w:4,h:4,options:{id:'key'}}]}]
  })));
  await page.setViewportSize({width:1280,height:1000}); await page.goto('/settings/#shortcuts');
  const picker = page.locator('#editor .lucide-picker');
  await picker.locator('summary').click(); await picker.locator('input').fill('alarm-clock');
  await picker.getByRole('button', {name:'alarm-clock', exact:true}).click();
  await expect(page.locator('#editor .icon-input')).toHaveValue('lucide:alarm-clock');
  await expect(page.locator('#deck [data-icon="alarm-clock"]')).toHaveCount(1);
  await page.locator('#save').click(); await expect(page.locator('#save')).toBeDisabled();
  expect(await page.evaluate(async () => (await (await fetch('/api/settings')).json()).shortcuts[0].icon)).toBe('lucide:alarm-clock');
  await page.goto('/panel/');
  await expect(page.locator('.w-button .k-icon [data-icon="alarm-clock"]')).toHaveCount(1);
});
