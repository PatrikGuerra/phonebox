// steam-activity: moved out of widgets/pc.js as it was (V2c of android-legacy/docs/plano-vite.md).
import { W } from '../../registry.js';
import { api, h, shortDur, t } from '../../main.js';
import { every } from '../helpers.js';
import { refreshSteamTimes, steamPortrait } from '../pc.js';

// A short local history of public Steam presence changes (not private chat messages).
W['steam-activity'] = {
  needs: ['tick'],
  create(box) {
    let data = null, lastKey = '', failed = false, settled = false;
    const load = async () => {
      try { data = await api('/steam', 'GET', 5000); failed = false; settled = true; return true; }
      catch (_) { failed = true; settled = true; return false; }
    };
    const render = () => {
      const key = JSON.stringify([data, failed, settled]);
      if (key === lastKey) { refreshSteamTimes(box); return; }
      lastKey = key;
      if (!data) { box.replaceChildren(h('div', 'empty', t(failed ? 'w.unavailable' : 'w.loading'))); return; }
      if (!data.enabled) { box.replaceChildren(h('div', 'w-title', t('w.steam.activity.title')), h('div', 'empty', t('w.steam.turnOn'))); return; }
      const s = data.snapshot || {};
      if (!s.connected && !s.activity?.length) {
        box.replaceChildren(h('div', 'w-title', t('w.steam.activity.title')), h('div', 'empty', s.error || t('panel.connecting')));
        return;
      }
      const events = s.activity || [];
      const rows = events.map((e) => {
        const label = e.kind === 'playing' ? t('w.steam.activity.playing', { game: e.game || '' })
          : e.kind === 'offline' ? t('w.steam.activity.offline') : t('w.steam.activity.online');
        const age = e.at ? Date.now() - e.at : 0;
        const time = h('small', 'st-time', age < 60_000 ? t('time.justNow') : t('time.ago', { dur: shortDur(age) }));
        if (e.at) time.dataset.at = String(e.at);
        return h('div', 'st-event', steamPortrait(e),
          h('span', 'st-info', h('b', 'st-name', e.name || t('w.steam.user')), h('small', 'st-sub', label)),
          time);
      });
      box.replaceChildren(h('div', 'st-head', h('div', 'w-title', t('w.steam.activity.title')),
        h('span', 'st-count', events.length)),
      failed || s.error ? h('div', 'st-error', t('w.steam.stale')) : null,
      s.error ? h('div', 'st-error', s.error) : null,
      events.length ? h('div', 'st-list st-activity-list', ...rows) : h('div', 'empty', t('w.steam.activity.empty')));
    };
    const poll = every(30000, async () => { await load(); render(); });
    return { update: () => { poll(); render(); } };
  },
};
