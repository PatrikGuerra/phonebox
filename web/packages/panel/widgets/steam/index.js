// steam: moved out of widgets/pc.js as it was (V2c of android-legacy/docs/plano-vite.md).
import { api, h, shortDur, t, tick } from '../../main.js';
import { W } from '../../registry.js';
import { every } from '../helpers.js';
import { refreshSteamTimes, steamPortrait } from '../pc.js';

function steamFriendRow(friend, sub) {
  const classes = ['st-row'];
  if (Number.isInteger(friend.state)) classes.push(`state-${friend.state}`);
  if (friend.state > 0) classes.push('online');
  const detail = h('small', 'st-sub', sub);
  if (friend.state <= 0 && !friend.game && friend.lastLogoff) detail.dataset.lastLogoff = String(friend.lastLogoff);
  return h('div', classes.join(' '),
    steamPortrait(friend), h('span', 'st-info', h('b', 'st-name', friend.name || t('w.steam.user')), detail));
}

W.steam = {
  needs: ['tick'],
  create(box, { o }) {
    let data = null, lastKey = '', failed = false, settled = false;
    const load = async () => {
      try { data = await api('/steam', 'GET', 5000); failed = false; settled = true; return true; }
      catch (_) { failed = true; settled = true; return false; }
    };
    const stateLabel = (state) => ({
      1: t('w.steam.state.online'), 2: t('w.steam.state.busy'), 3: t('w.steam.state.away'),
      4: t('w.steam.state.snooze'), 5: t('w.steam.state.trade'), 6: t('w.steam.state.play'),
    }[state] || t('w.offline'));
    const render = () => {
      const key = JSON.stringify([data, o.offline, box.clientHeight, failed, settled]);
      if (key === lastKey) { refreshSteamTimes(box); return; }
      lastKey = key;
      if (!data) { box.replaceChildren(h('div', 'empty', t(failed ? 'w.unavailable' : 'w.loading'))); return; }
      if (!data.enabled) { box.replaceChildren(h('div', 'w-title', t('w.steam.title')), h('div', 'empty', t('w.steam.turnOn'))); return; }
      const s = data.snapshot || {};
      if (!s.connected && !s.friends?.length) {
        box.replaceChildren(h('div', 'w-title', t('w.steam.title')), h('div', 'empty', s.error || t('panel.connecting')));
        return;
      }
      const all = s.friends || [];
      const friends = (o.offline ? all : all.filter((f) => f.state > 0))
        .sort((a, b) => Number(!!b.game) - Number(!!a.game) || a.name.localeCompare(b.name));
      const body = [];
      if (failed || s.error) body.push(h('div', 'st-error', t('w.steam.stale')));
      if (s.error) body.push(h('div', 'st-error', s.error));
      if (!s.totalFriends) body.push(h('div', 'empty', t('w.steam.noFriends')));
      else if (!all.length) body.push(h('div', 'empty', t('w.steam.noVisibleFriends')));
      else if (!friends.length) body.push(h('div', 'empty', t('w.steam.noOnline')));
      else body.push(h('div', 'st-list', ...friends.map((f) => steamFriendRow(f,
        f.game ? t('w.steam.playing', { game: f.game })
          : f.state > 0 ? stateLabel(f.state)
            : f.lastLogoff ? t('w.steam.lastSeen', { time: shortDur(Date.now() - f.lastLogoff * 1000) })
              : Number.isInteger(f.state) ? stateLabel(f.state) : '?'))));
      box.replaceChildren(h('div', 'st-head', h('div', 'w-title', t('w.steam.title')),
        h('span', 'st-count', t('w.steam.onlineCount', { online: s.onlineCount || 0, total: s.totalFriends || 0 }))), ...body);
    };
    const tick = every(15000, async () => { await load(); render(); });
    return { update: () => { tick(); render(); } };
  },
};
