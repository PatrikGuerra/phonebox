const assert = require('node:assert/strict');
require('../android/app/src/main/assets/www/appearance.js');

const values = {};
const element = { dataset: {}, style: {
  setProperty: (name, value) => { values[name] = value; },
  removeProperty: name => { delete values[name]; },
} };
PhoneBoxAppearance.pagePalette(element, { background: '#123456', surface: '#ABCDEF', text: 'url(evil)' });
assert.equal(values['--page-background'], '#123456');
assert.equal(values['--card'], '#ABCDEF');
assert.equal(values['--text'], undefined);
assert.equal(element.dataset.paletteBackground, 'true');
PhoneBoxAppearance.pagePalette(element, null);
assert.equal(values['--page-background'], undefined);
assert.equal(element.dataset.paletteBackground, undefined);
console.log('Page palette validation and reset: OK');
