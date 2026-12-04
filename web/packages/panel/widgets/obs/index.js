// obs: moved out of widgets/pc.js as it was (V2c of android-legacy/docs/plano-vite.md).
import { W } from '../../registry.js';
import { API, PANEL_HEADERS, api, emo, en, h, haptic, pad, t, tick, toast, tp } from '../../main.js';
import { every } from '../helpers.js';

// OBS Studio: live / recording state with timers, the current scene, and (when allowed) buttons and scene switching.
W.obs = {
  needs: ['tick'],
  create(box, { o }) {
    let data = null, lastKey = '', fetchedAt = 0, busy = null;
    const load = async () => { try { data = await api('/obs'); fetchedAt = Date.now(); } catch (_) {} };
    const dur = (ms) => { const s = Math.floor(ms / 1000); return (s >= 3600 ? Math.floor(s / 3600) + ':' : '') + pad(Math.floor(s / 60) % 60) + ':' + pad(s % 60); };
    const act = async (action, scene) => {
      haptic();
      busy = action + (scene || ''); render(true);
      try {
        const r = await fetch(`${API}/obs/${action}` + (scene ? '?scene=' + encodeURIComponent(scene) : ''), { method: 'POST', cache: 'no-store', headers: PANEL_HEADERS });
        if (!r.ok) toast((await r.json().catch(() => ({}))).error || tp('OBS did not do it'), 'err');
      } catch (_) { toast(t('panel.pcNoAnswer'), 'err'); }
      setTimeout(async () => { await load(); busy = null; render(true); }, 600);
    };
    const render = (force = false) => {
      const s = data?.snapshot;
      const since = Date.now() - fetchedAt; // timers keep running between polls
      const key = JSON.stringify([data, busy, Math.floor(Date.now() / 1000), box.clientHeight]);
      if (!force && key === lastKey) return;
      lastKey = key;
      if (!data) { box.replaceChildren(h('div', 'empty', t('w.loading'))); return; }
      if (!data.enabled) { box.replaceChildren(h('div', 'w-title', en('OBS')), h('div', 'empty', tp('Turn on OBS in Settings › General'))); return; }
      if (!s.connected) { box.replaceChildren(h('div', 'w-title', en('OBS')), h('div', 'empty', s.error || t('panel.connecting'))); return; }
      const ctl = data.control;
      const pill = (on, label, cls, time, action) => {
        const el = h('div', 'obs-pill ' + cls + (on ? ' on' : '') + (ctl ? ' can' : '') + (busy === action ? ' busy' : ''), h('span', 'obs-led'), h('b', null, label), h('span', 'obs-time', on ? dur(time + since) : 'off'));
        if (ctl) el.addEventListener('click', () => act(action));
        return el;
      };
      const recLabel = s.recordPaused ? tp('PAUSED') : 'REC';
      const kids = [
        h('div', 'obs-top', pill(s.streaming, 'LIVE', 'live', s.streamMs, 'stream'), pill(s.recording, recLabel, 'rec', s.recordPaused ? s.recordMs - since : s.recordMs, 'record')),
        h('div', 'obs-scene', h('span', null, tp('Scene')), h('b', null, s.scene || '—'),
          s.micMuted != null ? h('span', 'obs-mic' + (s.micMuted ? ' muted' : ''), emo(s.micMuted ? '🔇' : '🎙️')) : null),
      ];
      if (o.scenes !== false && s.scenes.length) {
        kids.push(h('div', 'obs-scenes', ...s.scenes.map((name) => {
          const b = h('button', 'obs-sc' + (name === s.scene ? ' cur' : '') + (busy === 'scene' + name ? ' busy' : ''), name);
          if (ctl && name !== s.scene) b.addEventListener('click', () => act('scene', name));
          return b;
        })));
      }
      box.replaceChildren(...kids);
      const mic = box.querySelector('.obs-mic');
      if (mic && ctl) mic.addEventListener('click', (e) => { e.stopPropagation(); act('mic'); });
    };
    const tick = every(2000, async () => { await load(); render(); });
    return { update: () => { tick(); render(); } };
  },
};
