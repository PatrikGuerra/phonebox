// chargecare: moved out of widgets/pc.js as it was (V2c of android-legacy/docs/plano-vite.md).
import { W } from '../../registry.js';
import { bridge, cfg, emo, tp, tpv } from '../../main.js';
import { every } from '../helpers.js';

// The phone's battery with the charge guard's band (Settings › General › Battery care).
W.chargecare = {
  needs: ['tick'],
  create(box) {
    const C = 2 * Math.PI * 42;
    box.innerHTML = '<div class="w-title"></div><div class="cc-body"><div class="cc-wrap"><svg viewBox="0 0 100 100" class="cc-ring">' +
      '<circle class="cc-bg" cx="50" cy="50" r="42"/><circle class="cc-band" cx="50" cy="50" r="42"/><circle class="cc-fg" cx="50" cy="50" r="42"/></svg>' +
      '<b class="cc-pct">—</b></div></div><div class="cc-sub"><span class="cc-state"></span> <span class="cc-text"></span></div>';
    const q = (s) => box.querySelector(s);
    q('.w-title').textContent = tp('Battery care');
    const load = every(15_000, () => {
      const ch = cfg.charge || {};
      const min = ch.min ?? 50, max = ch.max ?? 80;
      const band = q('.cc-band');
      band.style.strokeDasharray = `${(C * (max - min)) / 100} ${C}`;
      band.style.strokeDashoffset = String((-C * min) / 100);
      band.style.opacity = ch.enabled ? '' : '0';
      if (!bridge?.battery) { q('.cc-pct').textContent = '—'; q('.cc-text').textContent = tp('Only on the phone'); return; }
      let b;
      try { b = JSON.parse(bridge.battery()); } catch (_) { return; }
      if (!(b.level >= 0)) return;
      q('.cc-fg').style.strokeDasharray = `${(C * b.level) / 100} ${C}`;
      q('.cc-pct').textContent = b.level + '%';
      q('.cc-state').replaceChildren(emo(b.plugged ? '⚡' : '🔋'));
      const col = b.level <= 20 ? '#ef4444' : ch.enabled && b.level > max ? '#f59e0b' : b.plugged ? '#22c55e' : 'rgb(var(--ambient))';
      box.style.setProperty('--cc', col);
      q('.cc-text').textContent = !ch.enabled ? tp('Battery care is off') + (b.temp ? ` · ${b.temp.toFixed(0)} °C` : '')
        : b.plugged ? tpv('Charges up to {n}%', { n: max }) + (b.level >= max ? tp(' · power off soon') : '') : tpv('Charges again at {n}%', { n: min });
    });
    return { update: load };
  },
};
