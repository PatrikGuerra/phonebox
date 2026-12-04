// timer: moved out of widgets/time.js as it was (V2c of android-legacy/docs/plano-vite.md).
import { W } from '../../registry.js';
import { dialEl, lines } from '../helpers.js';
import { buzz, chime, en, fmtTime, h, haptic, icon, labelled, store, toast, tp } from '../../main.js';
import { tr } from '../time.js';

W.timer = {
  needs: ['tick'],
  always: true, // the alarm goes off on whatever page is showing
  create(box, { o, page, w }) {
    const key = `tm:${page.id}/${w.id}`;
    const presets = lines(o.presets, ['1', '3', '5', '10', '15', '25']).map(Number)
      .filter((n) => n > 0 && Number.isFinite(n * 60_000)).slice(0, 8);
    let st = store.get(key, null) || { endsAt: null, left: 0, total: 0 };
    const save = () => store.set(key, st);
    const dial = dialEl(), btns = h('div', 'tm-btns');
    box.append(h('div', 'timer-layout', h('div', 'w-title', o.label || en('Timer')), dial, btns));
    box.style.setProperty('--q', o.color || '#38bdf8');
    const remaining = () => (st.endsAt ? Math.max(0, st.endsAt - Date.now()) : st.left);
    const renderBtns = () => {
      btns.classList.toggle('presets', !st.total);
      if (!st.total) {
        btns.replaceChildren(...presets.map((m) => { const b = h('button', 'chip-btn', m + 'm'); b.addEventListener('click', () => { haptic(); st = { endsAt: Date.now() + m * 60000, left: m * 60000, total: m * 60000 }; save(); renderBtns(); render(); }); return b; }));
      } else {
        const p = labelled(h('button', 'pb main', icon(st.endsAt ? 'pause' : 'play')), tr(st.endsAt ? 'w.a.pause' : 'w.a.start')), x = labelled(h('button', 'pb', icon('x')), tr('w.a.clear'));
        p.addEventListener('click', () => {
          haptic();
          if (st.endsAt) {
            const left = remaining();
            if (left <= 0) { render(); return; }
            st.left = left;
            st.endsAt = null;
          } else st.endsAt = Date.now() + st.left;
          save();
          renderBtns();
        });
        x.addEventListener('click', () => { haptic(); st = { endsAt: null, left: 0, total: 0 }; save(); renderBtns(); render(); });
        btns.replaceChildren(x, p);
      }
    };
    const render = () => {
      if (st.endsAt && remaining() <= 0) {
        st = { endsAt: null, left: 0, total: 0 }; save(); renderBtns();
        buzz('0,300,150,300,150,600');
        if (o.sound === true) chime(o.soundVolume, true);
        toast(tp('Time is up'), 'ok', '⏳ ' + (o.label || tp('Timer')), 6);
      }
      const left = remaining();
      dial.set(st.total ? 100 * (left / st.total) : 0, st.total ? fmtTime(left + 999) : '—');
      box.classList.toggle('run', !!st.endsAt);
    };
    renderBtns();
    return { update: render };
  },
};
