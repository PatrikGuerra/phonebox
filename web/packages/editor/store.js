// The settings page's shared helpers. The page script (index.html, a classic script) and the browser tests use them
// by bare name, so they are also published on globalThis; a module imports them from here.

function toast(msg, err = false) {
  const t = $('toast');
  t.textContent = msg;
  t.className = 'toast on' + (err ? ' err' : '');
  clearTimeout(toast.t);
  t.setAttribute('role', err ? 'alert' : 'status');
  toast.t = setTimeout(() => (t.className = 'toast' + (err ? ' err' : '')), err ? 6000 : 2800);
}
const getPath = (o, p) => p.split('.').reduce((a, k) => (a == null ? a : a[k]), o);
function setPath(o, p, v) {
  const ks = p.split('.');
  let a = o;
  for (const k of ks.slice(0, -1)) a = a[k] ??= {};
  a[ks.at(-1)] = v;
}
function changed() {
  const dirty = JSON.stringify(cfg) !== saved;
  $('save').disabled = !dirty;
  $('revert').disabled = !dirty;
  $('hdr').classList.toggle('is-dirty', dirty);
  $('json').value = JSON.stringify(cfg, null, 2);
  queuePreview();
}

// a text of the page's own (rules, pages) in the active language, or as it is when there is no translation
const tl = (s) => (window.PhoneBoxI18n?.tc ? window.PhoneBoxI18n.tc(s) : s);

export { toast, setPath, changed, getPath, tl };

// the page script and the other parts call these by name
Object.assign(globalThis, { toast, setPath, changed });

// read by name by the page script (a getter keeps it the same value as here)
Object.defineProperty(globalThis, 'getPath', { get: () => getPath, configurable: true });
Object.defineProperty(globalThis, 'tl', { get: () => tl, configurable: true });
