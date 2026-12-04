// Settings > Display: the wallpaper, uploaded and removed on its own.
// Uses the page script's globals (cfg, $, h, t ...) by name until they move here too.
import { toast } from '../store.js';

// Uploaded and removed on its own, like a shortcut icon: the agent bumps the settings version, which tells the phones.
// Each refresh is numbered: an older one that answers late (the first load racing an upload) must not undo a newer one.
let wallpaperRefresh = 0, wallpaperShown = null;
async function refreshWallpaper() {
  const img = $('wallpaperPreview');
  const mine = ++wallpaperRefresh;
  try {
    const res = await fetch('/api/wallpaper?v=' + Date.now(), { cache: 'no-store' });
    if (mine !== wallpaperRefresh) return;
    if (!res.ok) throw new Error();
    const blob = await res.blob();
    if (mine !== wallpaperRefresh) return;
    if (img.dataset.url) URL.revokeObjectURL(img.dataset.url);
    img.dataset.url = URL.createObjectURL(blob);
    img.src = img.dataset.url;
    img.style.display = '';
    $('wallpaperRemove').style.display = '';
    wallpaperShown = 'settings-' + mine; // a new address for each picture, which the agent never caches
  } catch (_) {
    if (mine !== wallpaperRefresh) return;
    img.style.display = 'none';
    $('wallpaperRemove').style.display = 'none';
    wallpaperShown = null;
  }
  queuePreview();
}
async function sendWallpaper(method, body, type) {
  const headers = {};
  if (type) headers['Content-Type'] = type;
  if (cfgVersion) headers['X-Config-Version'] = cfgVersion;
  try {
    const res = await fetch('/api/settings/wallpaper', { method, headers, body });
    const j = await res.json().catch(() => ({}));
    // first: a removal that failed still moved the settings version (409 with the new one), and an old one here would
    // make the next upload or removal fail as a conflict
    if (j.version) cfgVersion = j.version;
    if (!res.ok) throw new Error(j.error || t('s.k.uploadFailed'));
    toast(t(method === 'DELETE' ? 's.display.wallpaperRemoved' : 's.display.wallpaperSaved'));
  } catch (err) { toast(err.message, true); }
  refreshWallpaper();
}
$('wallpaperUpload').onclick = () => $('wallpaperFile').click();
$('wallpaperFile').onchange = (e) => {
  const f = e.target.files[0];
  e.target.value = '';
  if (f) sendWallpaper('POST', f, f.type);
};
$('wallpaperRemove').onclick = () => sendWallpaper('DELETE');
refreshWallpaper();

// the browser tests call it by name
Object.assign(globalThis, { refreshWallpaper });

// read by name by the page script (a getter keeps it the same value as here)
Object.defineProperty(globalThis, 'wallpaperShown', { get: () => wallpaperShown, configurable: true });
