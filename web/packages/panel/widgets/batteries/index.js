// batteries: moved out of widgets/pc.js as it was (V2c of android-legacy/docs/plano-vite.md).
import { W } from '../../registry.js';
import { api, bridge, emo, en, h, t, tick, tp } from '../../main.js';
import { every } from '../helpers.js';
import { BAT_ICONS } from '../pc.js';

W.batteries = {
  needs: ['tick'],
  create(box, { o }) {
    const low = +o.low || 20;
    let data = null, lastKey = '';
    const list = h('div', 'bt-list');
    box.append(h('div', 'w-title', o.title || en('Batteries')), list);
    const load = async () => { try { data = await api('/batteries'); } catch (_) {} };
    const render = () => {
      const devices = [...(data?.devices || [])];
      if (o.phone !== false && bridge) {
        try { const b = JSON.parse(bridge.battery()); if (b.level >= 0) devices.push({ name: tp('This phone'), level: b.level, kind: 'phone', charging: b.plugged }); } catch (_) {}
      }
      const key = JSON.stringify([devices, box.clientHeight]);
      if (key === lastKey) return;
      lastKey = key;
      if (!data && !devices.length) { list.replaceChildren(h('div', 'empty', t('w.loading'))); return; }
      if (!devices.length) { list.replaceChildren(h('div', 'empty', tp('No wireless devices report a battery level'))); return; }
      list.replaceChildren(...devices.map((d) => {
        const col = d.level <= low ? '#ef4444' : d.level <= low * 2 ? '#f59e0b' : '#22c55e';
        const row = h('div', 'bt-row' + (d.level <= low ? ' low' : ''),
          h('span', 'bt-ico', emo(BAT_ICONS[d.kind] || '🔋')),
          h('span', 'bt-name', d.name),
          h('span', 'bt-bar', h('i')),
          h('b', 'bt-pct', d.charging ? emo('⚡') : '', d.level + '%'));
        row.style.setProperty('--c', col);
        row.style.setProperty('--v', d.level / 100);
        return row;
      }));
    };
    const tick = every(20_000, async () => { await load(); render(); });
    return { update: () => { tick(); render(); } };
  },
};
