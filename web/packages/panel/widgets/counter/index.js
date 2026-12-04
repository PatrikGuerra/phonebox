// counter: moved out of widgets/time.js as it was (V2c of android-legacy/docs/plano-vite.md).
import { W } from '../../registry.js';
import { en, h, haptic, store, tp } from '../../main.js';

W.counter = {
  needs: ['tick'],
  create(box, { o, page, w }) {
    const key = `ct:${page.id}/${w.id}`;
    let st = store.get(key, null) || { n: 0, day: new Date().toDateString() };
    const step = Number(o.step) || 1;
    const num = h('div', 'ct-n'), minus = h('button', 'pb', '−'), plus = h('button', 'pb main', '+'), reset = h('button', 'mini-btn', tp('Reset'));
    box.style.setProperty('--q', o.color || '#a78bfa');
    box.append(h('div', 'timer-layout', h('div', 'w-title', o.label || en('Counter'), reset), num, h('div', 'pomo-btns', minus, plus)));
    // "Start from zero every day" also when the panel stays open over midnight (it is never rebuilt then)
    const fresh = () => { const today = new Date().toDateString(); if (o.daily !== false && st.day !== today) { st = { n: 0, day: today }; num.textContent = st.n; } };
    const set = (n) => { st.n = n; st.day = new Date().toDateString(); store.set(key, st); num.textContent = st.n; };
    plus.addEventListener('click', () => { haptic(); fresh(); set(st.n + step); });
    minus.addEventListener('click', () => { haptic(); fresh(); set(st.n - step); });
    reset.addEventListener('click', () => { haptic(); set(0); });
    fresh();
    num.textContent = st.n;
    return { update: fresh };
  },
};
