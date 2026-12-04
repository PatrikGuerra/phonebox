// breathe: moved out of widgets/time.js as it was (V2c of android-legacy/docs/plano-vite.md).
import { W } from '../../registry.js';
import { h, haptic, t, tp } from '../../main.js';

W.breathe = {
  needs: ['tick'],
  create(box, { o }) {
    const PATTERNS = { box: [['Inhale', 4], ['Hold', 4], ['Exhale', 4], ['Hold', 4]], relax: [['Inhale', 4], ['Hold', 7], ['Exhale', 8]], calm: [['Inhale', 5], ['Exhale', 5]] };
    const phases = PATTERNS[o.pattern] || PATTERNS.box;
    const cycle = phases.reduce((a, p) => a + p[1], 0);
    const ball = h('div', 'br-ball'), word = h('div', 'br-w', t('w.tapToStart')), count = h('div', 'br-c');
    box.append(h('div', 'br-stage', ball, h('div', 'br-txt', word, count)));
    let start = null, lastPhase = -1;
    box.addEventListener('click', () => { haptic(); start = start ? null : Date.now(); lastPhase = -1; if (!start) { ball.style.transition = 'transform 1s ease'; ball.style.transform = 'scale(.45)'; word.textContent = t('w.tapToStart'); count.textContent = ''; } });
    ball.style.transform = 'scale(.45)';
    return {
      update() {
        if (!start) return;
        let t = ((Date.now() - start) / 1000) % cycle, i = 0;
        while (t >= phases[i][1]) { t -= phases[i][1]; i++; }
        const [name, secs] = phases[i];
        if (i !== lastPhase) {
          lastPhase = i;
          ball.style.transition = `transform ${secs}s ease-in-out`;
          if (name === 'Inhale') ball.style.transform = 'scale(1)';
          if (name === 'Exhale') ball.style.transform = 'scale(.45)';
          word.textContent = tp(name);
        }
        count.textContent = Math.ceil(secs - t);
      },
    };
  },
};
