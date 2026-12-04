// A page's photo background (Settings > Pages): the slideshow behind the widgets.
// Moved out of main.js as it was (V2b of android-legacy/docs/plano-vite.md); main.js re-exports its names.
import { api } from '../core/helpers.js';
import { API, PANEL_HEADERS, curPage, nightOn, pages } from '../main.js';

// ---------------------------------------------------------------- a page's photo background (Settings › Pages)
// One dimmed picture from the Photo frame's folder behind a page's widgets. Like the Photo frame widget it keeps
// its two layers crossfading and asks for the next picture on a timer; the only difference is that it is a layer of
// the page itself, so the tick drives it directly instead of a widget emitter.
export const photoBg = new Map(); // page id -> { layer, front, inflight, nextAt, urls, alive }

function bgVisible(id) {
  // a neighbour page and the night screen keep ticking too: only the shown page may change its background
  return !nightOn && pages[curPage]?.id === id;
}

async function bgNext(st) {
  if (st.inflight || !st.order.length) return;
  const id = st.order[st.pos];
  st.pos = (st.pos + 1) % st.order.length;
  const ctl = new AbortController();
  const timer = setTimeout(() => ctl.abort(), 20_000);
  // aborting doesn't always settle a body that stalled half-way, so the read itself has a deadline that rejects
  let late;
  const deadline = new Promise((_, fail) => { late = setTimeout(() => fail(new Error('timeout')), 20_000); });
  deadline.catch(() => {});
  st.inflight = ctl;
  try {
    const r = await Promise.race([fetch(`${API}/photos/${encodeURIComponent(id)}`, { cache: 'no-store', headers: PANEL_HEADERS, signal: ctl.signal }), deadline]);
    if (!r.ok) throw new Error('HTTP ' + r.status);
    const url = URL.createObjectURL(await Promise.race([r.blob(), deadline]));
    if (!st.alive || ctl.signal.aborted) { URL.revokeObjectURL(url); return; }
    st.urls.add(url);
    const next = st.layer[1 - st.front], prev = st.layer[st.front];
    // the request stays in flight until the image has decoded, so a slow photo is never overtaken
    const ok = await new Promise((done) => {
      next.onload = () => done(true);
      next.onerror = () => done(false);
      ctl.signal.addEventListener('abort', () => done(false));
      next.src = url;
    });
    next.onload = next.onerror = null;
    // hidden while it loaded (another page or the night screen): drop it rather than change a hidden page
    if (!ok || !st.alive || ctl.signal.aborted || !bgVisible(st.id)) {
      if (next.src === url) next.removeAttribute('src');
      URL.revokeObjectURL(url); st.urls.delete(url);
      if (!ok) st.nextAt = Date.now() + 5000;
      return;
    }
    next.classList.add('on'); prev.classList.remove('on');
    st.front = 1 - st.front;
    const old = st.shown; st.shown = url;
    // the old image is released once the crossfade is over
    if (old) setTimeout(() => { if (st.urls.delete(old)) URL.revokeObjectURL(old); }, 1200);
  } catch (_) {
    st.nextAt = Date.now() + 5000; // a missing or slow photo: try the next one soon
  } finally { clearTimeout(timer); clearTimeout(late); st.inflight = null; }
}

export function updatePhotoBg() {
  if (nightOn) return;
  for (const [id, st] of photoBg) {
    if (!st.alive || !bgVisible(id)) continue;
    const now = Date.now();
    if (!st.listAt || now - st.listAt > 10 * 60_000) st.listAt = now, st.order = [], st.pos = 0, bgLoadList(st);
    if (st.order.length && now >= st.nextAt) { st.nextAt = now + st.every; bgNext(st); }
  }
}

async function bgLoadList(st) {
  st.listAt = Date.now();
  try {
    const r = await api('/photos', 'GET', 10_000);
    if (!st.alive) return;
    if (r.scanning) { st.listAt = Date.now() - 9 * 60_000; return; } // ask again in a minute
    const list = Array.isArray(r.ids) ? r.ids : [];
    st.order = list; st.pos = 0;
    if (!list.length) st.listAt = Date.now() - 9 * 60_000; // nothing to show: ask again in a minute
  } catch (_) {
    st.listAt = Date.now() - 9 * 60_000; // offline: ask again in a minute
  }
}

