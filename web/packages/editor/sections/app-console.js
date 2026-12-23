// Settings > Apps: the console widget's program list.
// Uses the page script's globals (cfg, $, h, t ...) by name until they move here too.
import { changed } from '../store.js';

const consoleKeysText = (p) => (p.keys || []).map((k) => (k.label && k.label !== k.keys ? `${k.label} = ${k.keys}` : k.keys)).join('\n');
const consoleKeysParse = (text) => text.split('\n').map((line) => line.trim()).filter(Boolean).map((line) => {
  const at = line.lastIndexOf('=');
  // "minus" and "equals" name those keys, so "=" separates the label; nothing after it ("ctrl+=") is kept as keys,
  // so saving says what is wrong instead of dropping the line. More than 12 keys is refused on save too.
  return at > 0 && line.slice(at + 1).trim() ? { label: line.slice(0, at).trim(), keys: line.slice(at + 1).trim() } : { label: '', keys: line };
});
function renderConsole() {
  cfg.console ??= { profiles: [] };
  cfg.console.profiles ??= [];
  const field = (p, key, placeholder) => h('input', { type: 'text', value: p[key] || '', placeholder, spellcheck: 'false',
    oninput: (e) => { p[key] = e.target.value.trim() || null; changed(); } });
  $('consoleList').replaceChildren(...cfg.console.profiles.map((p, i) => h('div', { class: 'console-row' },
    h('input', { type: 'text', value: p.label || '', maxlength: '40', placeholder: 'Name, e.g. Photoshop', oninput: (e) => { p.label = e.target.value; changed(); } }),
    h('input', { type: 'text', value: p.apps || '', placeholder: 'Apps, e.g. photoshop, gimp-2.10', spellcheck: 'false', oninput: (e) => { p.apps = e.target.value; changed(); } }),
    h('textarea', { rows: '4', spellcheck: 'false', placeholder: 'Undo = ctrl+z\nRedo = ctrl+shift+z\nBrush = b',
      oninput: (e) => { p.keys = consoleKeysParse(e.target.value); changed(); } }, consoleKeysText(p)),
    h('div', { class: 'console-dial' },
      field(p, 'dialLeft', tc('Dial left, e.g. [')), field(p, 'dialRight', tc('Dial right, e.g. ]')), field(p, 'dialPress', tc('Dial press, e.g. ctrl+0'))),
    h('button', { class: 'btn sm danger', onclick: () => { cfg.console.profiles.splice(i, 1); renderConsole(); changed(); } }, t('s.js.remove')))));
}
$('consoleAdd').onclick = () => {
  cfg.console ??= { profiles: [] };
  cfg.console.profiles.push({ label: '', apps: '', keys: [] });
  renderConsole(); changed();
};

// the page script and the other parts call these by name
Object.assign(globalThis, { renderConsole });
