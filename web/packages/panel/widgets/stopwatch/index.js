// stopwatch: moved out of widgets/time.js as it was (V2c of android-legacy/docs/plano-vite.md).
import { W } from '../../registry.js';
import { en, h, haptic, icon, labelled, pad, store, t } from '../../main.js';
import { tr } from '../time.js';

W.stopwatch = {
  needs: ['fast'],
  create(box, { page, w }) {
    const key = `sw:${page.id}/${w.id}`;
    let st = store.get(key, null) || { start: null, acc: 0, laps: [] };
    const save = () => store.set(key, st);
    const t = h('div', 'sw-t'), laps = h('div', 'sw-laps');
    const a = labelled(h('button', 'pb main', icon('play')), tr('w.a.start')), b = labelled(h('button', 'pb', icon('rotate-ccw')), tr('w.a.restart'));
    box.append(h('div', 'timer-layout', h('div', 'w-title', en('Stopwatch')), t, h('div', 'pomo-btns', b, a), laps));
    const elapsed = () => st.acc + (st.start ? Date.now() - st.start : 0);
    const fmtSw = (ms) => { const s = Math.floor(ms / 1000); const hh = Math.floor(s / 3600); return (hh ? hh + ':' + pad(Math.floor((s % 3600) / 60)) : Math.floor(s / 60)) + ':' + pad(s % 60) + '.' + Math.floor((ms % 1000) / 100); };
    const renderLaps = () => laps.replaceChildren(...st.laps.slice(-6).reverse().map((l, i, arr) => h('div', 'sw-lap', h('span', null, '#' + (st.laps.length - i)), h('span', null, fmtSw(l)))));
    const paint = () => { a.replaceChildren(icon(st.start ? 'pause' : 'play')); b.replaceChildren(icon(st.start ? 'flag' : 'rotate-ccw')); labelled(a, tr(st.start ? 'w.a.pause' : 'w.a.start')); labelled(b, tr(st.start ? 'w.a.lap' : 'w.a.restart')); box.classList.toggle('run', !!st.start); };
    a.addEventListener('click', () => { haptic(); if (st.start) { st.acc = elapsed(); st.start = null; } else st.start = Date.now(); save(); paint(); });
    b.addEventListener('click', () => { haptic(); if (st.start) st.laps.push(elapsed()); else st = { start: null, acc: 0, laps: [] }; save(); paint(); renderLaps(); });
    paint(); renderLaps();
    return { update() { t.textContent = fmtSw(elapsed()); } };
  },
};
