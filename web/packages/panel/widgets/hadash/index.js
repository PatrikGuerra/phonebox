// hadash: moved out of widgets/pc.js as it was (V2c of android-legacy/docs/plano-vite.md).
import { W } from '../../registry.js';
import { cfg, curPage, h, pages, t, tp } from '../../main.js';
import { httpUrl, webFrame, webPagesAllowed } from '../pc.js';

// A Home Assistant dashboard as it is: the phone opens the server itself (the address in Settings › General, or the
// widget's own). Until the server answers, the widget says so and keeps trying; when it answers again after an outage,
// the page is reloaded. Without an address of its own the widget tries the one from Settings first, then the IP
// addresses the computer found for a .local name: the computer may be on another network than the phone, so the first
// one that answers is used.
// Sign-in is Home Assistant's own: its sign-in page shows in the frame once (or a trusted network skips it), and Home
// Assistant keeps the session in the frame's own storage. The token from Settings › General stays on the computer.
// "kiosk" adds ?kiosk, which kiosk-mode (a Home Assistant add-on) reads to hide the header and the sidebar in this
// frame only; without kiosk-mode it does nothing.
const HA_DASH_PATH = /^[\w.~-]+(\/[\w.~-]+)*$/;

W.hadash = {
  needs: [],
  create(box, { o, page }) {
    if (o.transparent !== false) box.classList.add('bare-html');
    const own = httpUrl(o.address);
    const bases = [...new Set((own ? [own] : [cfg.homeAssistant?.url, ...(cfg.homeAssistant?.alternatives || [])])
      .map(httpUrl).filter(Boolean).map((b) => b.replace(/\/+$/, '')))];
    const message = (text) => box.replaceChildren(h('div', 'empty', text));
    if (!bases.length) { message(t('w.hadash.setup')); return { update() {}, destroy() {} }; }
    if (!webPagesAllowed) { message(tp('A web page needs Android 7 or later')); return { update() {}, destroy() {} }; }
    const path = String(o.dashboard || '').trim().replace(/^\/+|\/+$/g, '');
    const dashboard = '/' + (HA_DASH_PATH.test(path) ? path : 'lovelace');
    // ?kiosk asks kiosk-mode to hide Home Assistant's header and sidebar
    const query = o.kiosk !== false ? '?kiosk' : '';
    // a no-cors request: it fails only when the server cannot be reached, which is all this needs to know
    const answers = async (base) => {
      const abort = new AbortController();
      const stop = setTimeout(() => abort.abort(), 8000);
      try { await fetch(base + '/manifest.json', { mode: 'no-cors', cache: 'no-store', signal: abort.signal }); return true; } catch (_) { return false; } finally { clearTimeout(stop); }
    };
    let frame = null, shown = '', down = false, timer = 0, gone = false, due = 0;
    // Home Assistant is asked only while the widget is on screen (not on a neighbouring page, a Smart Stack card that
    // isn't showing or with the app in the background); it catches up within a second of showing. A dashboard
    // already open stays loaded, so that going back to the page does not sign in and load it again.
    const visible = () => box.isConnected && !document.hidden && pages[curPage] === page && !box.closest('.stack-item:not(.active)');
    const check = async () => {
      if (gone) return;
      if (!visible() || Date.now() < due) { timer = setTimeout(check, 1000); return; }
      // the address in use first, then the others in order
      let up = '';
      for (const base of shown ? [shown, ...bases.filter((b) => b !== shown)] : bases) {
        if (await answers(base)) { up = base; break; }
        if (gone) return;
      }
      if (gone) return;
      if (up && (!frame || down || up !== shown)) { box.replaceChildren(); frame = webFrame(box, up + dashboard + query); shown = up; }
      else if (!up && !frame) message(t('w.hadash.offline'));
      down = !up;
      due = Date.now() + (up ? 60000 : 15000);
      timer = setTimeout(check, 1000);
    };
    check();
    return { update() {}, destroy() { gone = true; clearTimeout(timer); } };
  },
};
