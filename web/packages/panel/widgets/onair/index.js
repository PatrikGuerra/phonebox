// onair: moved out of widgets/pc.js as it was (V2c of android-legacy/docs/plano-vite.md).
import { W } from '../../registry.js';
import { D, h, rich, tp } from '../../main.js';

// Lights up while the PC's microphone or camera is in use (agent: PrivacyMonitor) or while a pushed value is on.
W.onair = {
  needs: ['state', 'push'],
  create(box, { o }) {
    box.classList.add('w-onair');
    const sign = h('div', 'oa-sign', o.text || o.title || tp('ON AIR')), sub = h('div', 'oa-sub');
    box.append(sign, sub);
    const src = o.source || 'both';
    return {
      update() {
        const p = D.state?.privacy;
        const mic = (src === 'both' || src === 'mic') && !!p?.mic;
        const cam = (src === 'both' || src === 'camera') && !!p?.camera;
        const obs = D.state?.obs;
        const obsLive = (src === 'both' || src === 'obs') && !!obs && (obs.streaming || (obs.recording && !obs.recordPaused));
        const pushKey = o.key ?? 'onair'; // the catalog's default; an emptied field means no pushed value
        let pv = pushKey ? D.push?.[pushKey]?.data : null;
        if (pv && typeof pv === 'object' && 'value' in pv) pv = pv.value;
        const pushed = pv != null && pv !== false && pv !== 0 && !/^(|0|false|off|no)$/i.test(String(pv));
        const on = mic || cam || obsLive || pushed;
        box.classList.toggle('on', on);
        const apps = [...new Set([...(mic ? p.micApps || [] : []), ...(cam ? p.cameraApps || [] : [])])];
        sub.replaceChildren(rich(on
          ? [mic ? '🎙️' : '', cam ? '📷' : '', obsLive ? (obs.streaming ? tp('OBS live') : tp('OBS recording')) : '', apps.join(', ') || (pushed && typeof pv === 'string' ? pv : '')].filter(Boolean).join(' ')
          : (src === 'mic' || src === 'camera') && p && p.mic == null ? tp('Not detectable on this computer') : tp('Off air')));
      },
    };
  },
};
