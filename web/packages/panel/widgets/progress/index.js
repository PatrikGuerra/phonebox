// progress: moved out of widgets/time.js as it was (V2c of android-legacy/docs/plano-vite.md).
import { W } from '../../registry.js';
import { en, h, tp } from '../../main.js';
import { weekStartDay } from '../time.js';

W.progress = {
  needs: ['tick'],
  create(box) {
    const rows = ['Day', 'Week', 'Month', 'Year'].map((n) => {
      const pct = h('span'), bar = h('i');
      const row = h('div', 'pr-row', h('div', 'm-row', h('span', null, tp(n)), pct), h('div', 'track', bar));
      return { pct, bar, row };
    });
    box.append(h('div', 'w-title', en('Time')), h('div', 'pr-list', rows.map((r) => r.row)));
    let shown;
    return {
      update() {
        const now = new Date();
        const firstDay = weekStartDay();
        const key = Math.floor(now.getTime() / 60_000) + '/' + firstDay;
        if (key === shown) return;
        shown = key;
        const day0 = new Date(now.getFullYear(), now.getMonth(), now.getDate());
        const day1 = new Date(now.getFullYear(), now.getMonth(), now.getDate() + 1);
        const wk0 = new Date(day0); wk0.setDate(day0.getDate() - ((day0.getDay() - firstDay + 7) % 7));
        const wk1 = new Date(wk0); wk1.setDate(wk0.getDate() + 7);
        const m0 = new Date(now.getFullYear(), now.getMonth(), 1), m1 = new Date(now.getFullYear(), now.getMonth() + 1, 1);
        const y0 = new Date(now.getFullYear(), 0, 1), y1 = new Date(now.getFullYear() + 1, 0, 1);
        const vals = [(now - day0) / (day1 - day0), (now - wk0) / (wk1 - wk0), (now - m0) / (m1 - m0), (now - y0) / (y1 - y0)];
        vals.forEach((v, i) => { rows[i].pct.textContent = (v * 100).toFixed(i === 3 ? 1 : 0) + '%'; rows[i].bar.style.width = v * 100 + '%'; });
      },
    };
  },
};
