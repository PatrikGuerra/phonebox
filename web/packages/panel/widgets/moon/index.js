// moon: moved out of widgets/sky.js as it was (V2c of android-legacy/docs/plano-vite.md).
import { W } from '../../registry.js';
import { tp, tpv } from '../../main.js';
import { moonLitPath, moonPhase } from '../sky.js';

// The moon tonight, drawn to its phase, with the next full and new moon.
W.moon = {
  needs: ['tick'],
  create(box) {
    box.innerHTML = '<div class="w-title"></div><div class="mo-body"><svg viewBox="0 0 100 100" class="mo-disc"><circle class="mo-dark" cx="50" cy="50" r="44"/><path class="mo-lit"/></svg>' +
      '<div class="mo-text"><b class="mo-name"></b><span class="mo-ill"></span><small class="mo-next"></small></div></div>';
    const q = (s) => box.querySelector(s);
    q('.w-title').textContent = tp('Moon');
    let shown = -1;
    return {
      update() {
        const now = new Date();
        const hour = Math.floor(now / 36e5);
        if (hour === shown) return;
        shown = hour;
        const syn = 29.530588853;
        const age = ((((now - Date.UTC(2000, 0, 6, 18, 14)) / 864e5) % syn) + syn) % syn;
        const m = moonPhase(now);
        q('.mo-lit').setAttribute('d', moonLitPath(m));
        q('.mo-name').textContent = tp(m.name);
        q('.mo-ill').textContent = tpv('{n}% lit', { n: Math.round(m.illum * 100) });
        const next = (target, which) => {
          const dd = ((target - age) % syn + syn) % syn;
          return dd < 0.5 ? tp(`${which} tonight`) : dd < 1.5 ? tp(`${which} tomorrow`) : tpv(`${which} in {n} days`, { n: Math.round(dd) });
        };
        q('.mo-next').textContent = age < syn / 2 ? next(syn / 2, 'Full moon') : next(syn, 'New moon');
      },
    };
  },
};
