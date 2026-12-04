// wordclock: moved out of widgets/time.js as it was (V2c of android-legacy/docs/plano-vite.md).
import { W } from '../../registry.js';
import { LOCALE, h, t } from '../../main.js';
import { timeInWords } from '../time.js';

W.wordclock = {
  bare: true, needs: ['tick'],
  create(box) {
    const lead = h('div', 'wc-lead'), main = h('div', 'wc-main'), date = h('div', 'wc-date');
    box.append(lead, main, date);
    let shown = '', shownDay = '';
    return {
      update() {
        const now = new Date();
        const day = now.toDateString();
        if (day !== shownDay) {
          shownDay = day;
          date.textContent = now.toLocaleDateString(LOCALE, { weekday: 'long', day: 'numeric', month: 'long' });
        }
        const t = timeInWords(now);
        const k = t.lead + t.main.join(' ');
        if (k === shown) return;
        shown = k;
        lead.textContent = t.lead;
        main.replaceChildren(...t.main.map((w, i) => h('span', i === t.main.length - 1 || t.main.length === 1 ? 'hr' : null, w + ' ')));
      },
    };
  },
};
