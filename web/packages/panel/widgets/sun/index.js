// sun: moved out of widgets/sky.js as it was (V2c of android-legacy/docs/plano-vite.md).
import { D, fmtDur, fmtHM, t, tp } from '../../main.js';
import { W } from '../../registry.js';
import { moonLitPath, moonPhase } from '../sky.js';

// A small inline moon icon drawn to the phase, in the same line style as the other icons.
function moonIcon(m) {
  const t = document.createElement('template');
  t.innerHTML = `<svg class="ico m" viewBox="0 0 100 100" aria-hidden="true"><circle cx="50" cy="50" r="44" fill="none" stroke="currentColor" stroke-width="8"/><path d="${moonLitPath(m, 44)}" fill="currentColor"/></svg>`;
  return t.content.firstElementChild;
}

W.sun = {
  needs: ['weather', 'tick'],
  create(box) {
    box.innerHTML = '<div class="w-title"><span class="w-sub"></span></div>' +
      '<svg class="sun-arc" viewBox="0 0 200 80" preserveAspectRatio="xMidYMax meet"><path class="sa-bg" d="M10 75 A90 70 0 0 1 190 75"/><path class="sa-fg" d="M10 75 A90 70 0 0 1 190 75"/><line class="sa-h" x1="2" y1="75" x2="198" y2="75"/><circle class="sa-sun" r="7" cx="10" cy="75"/></svg>' +
      '<div class="sun-row"><span class="sr"></span><span class="sl"></span><span class="ss"></span></div><div class="moon"></div>';
    const q = (s) => box.querySelector(s);
    q('.w-title').prepend(tp('Sun & moon'));
    const fg = q('.sa-fg'), sun = q('.sa-sun');
    const len = fg.getTotalLength();
    fg.style.strokeDasharray = len;
    let shown = '';
    return {
      update() {
        const d = D.weather?.daily;
        const rise = new Date(d?.sunrise?.[0] ?? NaN), set = new Date(d?.sunset?.[0] ?? NaN);
        if (!(set > rise)) {
          if (shown) {
            shown = '';
            fg.style.strokeDashoffset = len;
            box.classList.remove('night');
            for (const selector of ['.sr', '.ss', '.w-sub', '.moon']) q(selector).textContent = '';
          }
          sun.style.display = 'none';
          q('.sl').textContent = D.weather === null ? t('w.loading') : t('w.weatherUnavailable');
          return;
        }
        const now = new Date();
        const key = [Math.floor(now.getTime() / 60_000), rise.getTime(), set.getTime(),
          d.daylight_duration?.[0], d.uv_index_max?.[0]].join(':');
        if (key === shown) return;
        shown = key;
        sun.style.display = '';
        const f = Math.max(0, Math.min(1, (now - rise) / (set - rise)));
        fg.style.strokeDashoffset = len * (1 - f);
        const pt = fg.getPointAtLength(len * f);
        sun.setAttribute('cx', pt.x.toFixed(1)); sun.setAttribute('cy', pt.y.toFixed(1));
        box.classList.toggle('night', now < rise || now > set);
        const hm = fmtHM;
        q('.sr').textContent = '↑ ' + hm(rise);
        q('.ss').textContent = hm(set) + ' ↓';
        q('.sl').textContent = now < rise ? t('w.risesIn', { dur: fmtDur(rise - now) }) : now > set ? t('w.afterSunset') : t('w.lightLeft', { dur: fmtDur(set - now) });
        q('.w-sub').textContent = t('w.day') + ' ' + fmtDur((d.daylight_duration?.[0] ?? (set - rise) / 1000) * 1000) + (d.uv_index_max?.[0] != null ? ` · UV ${Math.round(d.uv_index_max[0])}` : '');
        const m = moonPhase(now);
        q('.moon').replaceChildren(moonIcon(m), `${tp(m.name)} · ${Math.round(m.illum * 100)}%`);
      },
    };
  },
};
