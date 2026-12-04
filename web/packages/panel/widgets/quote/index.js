// quote: moved out of widgets/time.js as it was (V2c of android-legacy/docs/plano-vite.md).
import { W } from '../../registry.js';
import { lines } from '../helpers.js';
import { h, haptic } from '../../main.js';
import { QUOTES } from '../time.js';

W.quote = {
  needs: ['tick'],
  create(box, { o }) {
    const custom = lines(o.quotes, []).map((l) => { const i = l.lastIndexOf(' — '); return i > 0 ? [l.slice(0, i), l.slice(i + 3)] : [l, '']; });
    const list = custom.length ? custom : QUOTES;
    const mins = Math.max(1, Number(o.minutes) || 30);
    const q = h('div', 'qt-q'), a = h('div', 'qt-a');
    box.append(h('div', 'qt-mark', '“'), q, a);
    let offset = 0, shown = -1;
    const pick = () => {
      const idx = (Math.floor(Date.now() / (mins * 60000)) + offset) % list.length;
      if (idx === shown) return;
      shown = idx;
      q.textContent = list[idx][0];
      a.textContent = list[idx][1] ? '— ' + list[idx][1] : '';
      box.style.setProperty('--qf', list[idx][0].length < 40 ? 1.25 : list[idx][0].length < 80 ? 1 : 0.8);
    };
    box.addEventListener('click', () => { haptic(); offset++; pick(); });
    return { update: pick };
  },
};
