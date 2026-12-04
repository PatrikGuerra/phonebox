// Shortcut buttons and keys sent to the PC.
// Moved out of main.js as it was (V2b of android-legacy/docs/plano-vite.md); main.js re-exports its names.
import { api, h, haptic, icon, rich } from '../core/helpers.js';
import { API } from '../main.js';

// ---------------------------------------------------------------- shortcuts
export async function runShortcut(btn, id, hold = false) {
  haptic();
  btn.classList.remove('ok', 'err');
  btn.classList.add('busy');
  let ok = false;
  // hold: the agent runs the key's own long-press shortcut; the phone still sends only this key's id
  try { await api('/run/' + encodeURIComponent(id) + (hold ? '?hold=true' : ''), 'POST', 5000); ok = true; } catch (_) {}
  btn.classList.remove('busy');
  btn.classList.add(ok ? 'ok' : 'err');
  setTimeout(() => btn.classList.remove('ok', 'err'), 900);
}

const ICON_SIZES = new Set(['m', 'l', 'max']); // the agent only sends these; anything else is ignored, never a bad class token
const ICON_SIZE_CLASSES = [...ICON_SIZES].map((z) => 'k-isz-' + z);

/** A shortcut key. The Big button's options: with `cover`, a picture the user uploaded becomes the key's background
 *  instead of the centred icon; without `label`, the key shows no name (screen readers still get it). */
export function keyButton(s, { cover = false, label = true } = {}) {
  const icon = h('span', 'k-icon', s.icon ? rich(s.icon) : '•');
  const b = h('button', 'key' + (s.toggle ? ' toggle' : '') + (s.cycle ? ' cycle' : '') + (label ? '' : ' k-nolabel'), icon, h('span', 'k-label', s.label));
  // The agent accepts a blank label, and a filled key hides its icon, so the id keeps the button named when no text
  // is shown; visible text names it otherwise.
  const name = String(s.label || '').trim();
  if (!label || !name) b.setAttribute('aria-label', name || s.id);
  b.style.setProperty('--k', s.color || '#6b7280');
  if (ICON_SIZES.has(s.iconSize)) b.classList.add('k-isz-' + s.iconSize);
  b.dataset.id = s.id;
  b._cover = cover;
  if (s.hold) holdToRun(b, s.id);
  else b.addEventListener('click', () => runShortcut(b, s.id));
  // Only an upload fills the key: a program's own icon is 32 px on Windows, 64 px on macOS, and on Linux whatever logo
  // the icon theme has, none of them a picture the user chose for the button. The agent says which is which, since the
  // picture's size cannot tell (an SVG reports a default size, often 24 px from an icon set). The same goes for the
  // icon size: only an upload is sized by it, a program's own icon keeps its size.
  if (s.iconRev != null) applyShortcutIcon(b, icon, s.id, cover && s.iconUpload === true, s.iconUpload === true);
  return b;
}

const HOLD_MS = 500, HOLD_SLOP = 12;
/** A key with a long press: a tap runs the key, holding it for half a second runs its long-press shortcut instead (and
 *  the tap that ends the hold does nothing). Moving the finger more than a few pixels turns it into a scroll, not a hold.
 *  Only the pointer that started the press counts (a second finger, or a mouse's right button, never starts or ends one). */
function holdToRun(b, id) {
  let timer = 0, held = false, owner = null, x0 = 0, y0 = 0;
  const cancel = () => { clearTimeout(timer); timer = 0; };
  b.addEventListener('pointerdown', (e) => {
    if (owner !== null || (e.pointerType === 'mouse' && e.button !== 0)) return;
    owner = e.pointerId; held = false; x0 = e.clientX; y0 = e.clientY; cancel();
    timer = setTimeout(() => { timer = 0; held = true; runShortcut(b, id, true); }, HOLD_MS);
  });
  b.addEventListener('pointermove', (e) => { if (timer && e.pointerId === owner && Math.hypot(e.clientX - x0, e.clientY - y0) > HOLD_SLOP) cancel(); });
  // the press is over when its own pointer lifts or is taken over (a scroll); `held` stays set until the click that follows
  for (const ev of ['pointerup', 'pointercancel', 'pointerleave']) b.addEventListener(ev, (e) => { if (e.pointerId === owner) { cancel(); owner = null; } });
  b.addEventListener('contextmenu', (e) => e.preventDefault()); // Android's WebView opens a menu on a long press
  b.addEventListener('click', () => { if (held) held = false; else runShortcut(b, id); });
}

/** Shows another shortcut's face on a key: a cycle key shows the key that ran last, with its icon (emoji, program icon or
 *  upload) and name; the key's own picture is taken off. Shown with the key's own shortcut it restores the key's face. */
export function setKeyFace(b, s, cover = false) {
  b.dataset.face = s.id === b.dataset.id ? '' : s.id;
  b.querySelectorAll('.k-bg, .k-shade').forEach((n) => n.remove());
  b.classList.remove('k-cover', ...ICON_SIZE_CLASSES);
  if (ICON_SIZES.has(s.iconSize)) b.classList.add('k-isz-' + s.iconSize);
  const icon = b.querySelector('.k-icon');
  icon.classList.remove('k-icon-img', 'k-icon-up');
  icon.replaceChildren(s.icon ? rich(s.icon) : '•');
  b.querySelector('.k-label').textContent = s.label;
  // a key that had no visible name is named by its id; the name follows the face
  if (b.hasAttribute('aria-label')) b.setAttribute('aria-label', String(s.label || '').trim() || s.id);
  if (s.iconRev != null) applyShortcutIcon(b, icon, s.id, cover && s.iconUpload === true, s.iconUpload === true);
}

/** `cover`: ask for the upload only and fill the key with it. `upload`: the picture the agent serves is an upload, so the
 *  key's icon size applies to it (k-icon-up); a program's own icon is not resized. */
function applyShortcutIcon(b, icon, id, cover, upload) {
  // a picture that arrives after the key changed face (a cycle key) is not the face any more: it is dropped
  const current = () => (b.dataset.face || b.dataset.id) === id;
  const url = `${API}/shortcuts/icon?id=${encodeURIComponent(id)}`;
  const img = new Image();
  if (cover) {
    // the upload only: if it was removed since the config was read, the key falls back to the centred icon (the
    // program's own, or the emoji) instead of the agent's next choice stretched across it
    img.onload = () => {
      if (!current()) return;
      img.className = 'k-bg';
      img.alt = '';
      b.prepend(img, h('span', 'k-shade'));
      b.classList.add('k-cover');
    };
    img.onerror = () => applyShortcutIcon(b, icon, id, false, false); // the upload is gone: what is served now is not one
    img.src = url + '&upload=true'; // "true", not "1": the agent binds it as a bool and answers 400 to "1"
    return;
  }
  img.onload = () => { if (!current()) return; icon.replaceChildren(img); icon.classList.add('k-icon-img'); icon.classList.toggle('k-icon-up', upload === true); };
  img.src = url;
}

