// html: moved out of widgets/pc.js as it was (V2c of android-legacy/docs/plano-vite.md).
import { D, api, cfg, gotoPageRef, h, haptic, t, toast } from '../../main.js';
import { W } from '../../registry.js';
import { HTML_KINDS, HTML_PRELUDE, VALUE_GAP, httpUrl, webFrame } from '../pc.js';

// The value runs of each key, shared by every Custom HTML widget (two widgets can drive the same key). A value asked
// for before one already taken is dropped. One request at a time, at most one every VALUE_GAP ms whichever widget sent
// it, and only the newest waits, so the agent runs them in order and the key ends on the latest. A value the agent
// refused as too fast (429: another page or script used the key's 4 a second) is tried once more a second later, when
// that window has passed, unless a newer value came meanwhile; refused again, the panel says so instead of dropping it
// unseen. A widget that goes away leaves its last value to finish.
const valueRuns = new Map(); // shortcut id -> { asked, sent, busy, timer, next }

function runValue(id, value, asked) {
  let st = valueRuns.get(id);
  if (!st) valueRuns.set(id, st = { asked: -Infinity, sent: -Infinity, busy: false, timer: 0, next: null });
  // a tie (two widgets in the same clock tick) goes to the value already taken
  if (Number.isFinite(asked)) { if (asked <= st.asked) return; st.asked = asked; }
  st.next = { value };
  pumpValue(id, st);
}

function pumpValue(id, st) {
  if (st.busy || st.timer || !st.next) return;
  const wait = st.sent + VALUE_GAP - performance.now();
  if (wait > 0) { st.timer = setTimeout(() => { st.timer = 0; pumpValue(id, st); }, wait); return; }
  const { value, retry = false } = st.next;
  st.next = null;
  if (!retry && performance.now() - st.sent > 1000) haptic(); // once when a drag starts
  const sentAt = st.sent = performance.now();
  st.busy = true;
  // the page's arithmetic can leave 0.30000000000000004: twelve decimals are kept, as the agent takes
  api('/run/' + encodeURIComponent(id) + '?value=' + encodeURIComponent(String(+value.toFixed(12))), 'POST', 5000)
    .then(() => null, (err) => err?.status ?? 0)
    .then((status) => {
      st.busy = false;
      if (st.next) { pumpValue(id, st); return; }
      if (status === 429 && !retry) setTimeout(() => { if (st.sent === sentAt && !st.busy && !st.next) { st.next = { value, retry: true }; pumpValue(id, st); } }, 1000);
      else if (status === 400 || status === 429) toast(t('panel.valueRefused'), 'err');
      else if (status !== null) toast(t('panel.pcNoAnswer'), 'err');
    });
}

W.html = {
  needs: HTML_KINDS,
  create(box, { o }) {
    if (o.transparent) box.classList.add('bare-html');
    const url = httpUrl(o.url);
    if (url) {
      webFrame(box, url);
      return { update() {}, destroy() {} };
    }
    const frame = h('iframe', 'html-frame');
    frame.setAttribute('sandbox', 'allow-scripts');
    frame.setAttribute('referrerpolicy', 'no-referrer');
    // a token of this frame's own in its prelude: its messages are known by it even once the iframe is gone (a removed
    // frame has no contentWindow left to compare), and no other widget's page can read it
    const token = Array.from(crypto.getRandomValues(new Uint8Array(16)), (b) => b.toString(16).padStart(2, '0')).join('');
    frame.srcdoc = HTML_PRELUDE.replace('__PB_FRAME__', token) + (o.html || '');
    box.append(frame);
    const send = (kind) => { if (D[kind] != null) try { frame.contentWindow?.postMessage({ phonebox: 'data', kind, value: D[kind] }, '*'); } catch (_) {} };
    frame.addEventListener('load', () => HTML_KINDS.forEach(send));
    let gone = false;
    const onMsg = (e) => {
      if (!e.data || (e.source !== frame.contentWindow && e.data.frame !== token)) return;
      const m = e.data;
      if (gone && !(m.phonebox === 'run' && 'value' in m)) return;
      if (m.phonebox === 'run' && (cfg.shortcuts || []).some((s) => s.id === m.id)) {
        if (!('value' in m)) { haptic(); api('/run/' + encodeURIComponent(m.id), 'POST', 5000).catch(() => toast(t('panel.pcNoAnswer'), 'err')); }
        else if (typeof m.value === 'number' && Number.isFinite(m.value)) runValue(m.id, m.value, m.asked);
      }
      if (m.phonebox === 'goto') gotoPageRef(m.page);
    };
    window.addEventListener('message', onMsg);
    return {
      update(kind) { if (HTML_KINDS.includes(kind)) send(kind); },
      // a moment more for the value a removed frame sends as it unloads
      destroy() { gone = true; setTimeout(() => window.removeEventListener('message', onMsg), 1000); },
    };
  },
};
