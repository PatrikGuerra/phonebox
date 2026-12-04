// pcswitch: moved out of widgets/pc.js as it was (V2c of android-legacy/docs/plano-vite.md).
import { W } from '../../registry.js';
import { bridge, en, h, icon, pairedPcs, switchPc, t, tp, transport } from '../../main.js';

// The computers this phone is paired with, one tap to switch (as in the page overview). A USB cable always wins, so
// the buttons wait while one is plugged in.
W.pcswitch = {
  needs: ['state'],
  create(box, { o }) {
    const row = h('div', 'pcs-row'), sub = h('div', 'pcs-sub');
    box.append(o.title === '' ? '' : h('div', 'w-title', o.title || en('Computers')), row, sub);
    let shown = '';
    const render = () => {
      const pcs = pairedPcs(), usb = transport() === 'usb';
      const key = JSON.stringify([pcs, usb, !!bridge]);
      if (key === shown) return;
      shown = key;
      if (!bridge) { row.replaceChildren(h('div', 'empty', tp('Only on the phone'))); sub.textContent = ''; return; }
      if (pcs.length < 2) {
        row.replaceChildren(h('div', 'empty', pcs.length ? tp('Pair another computer over Wi-Fi to switch here') : tp('No computer paired over Wi-Fi')));
        sub.textContent = '';
        return;
      }
      row.replaceChildren(...pcs.map((pc) => {
        const b = h('button', 'ov-pc' + (pc.active && !usb ? ' on' : ''), icon('monitor', 'm'), pc.name || t('panel.computer'));
        b.disabled = usb;
        b.addEventListener('click', (e) => { e.stopPropagation(); switchPc(pc); });
        return b;
      }));
      sub.textContent = usb ? tp('USB cable connected: the panel uses that computer') : '';
    };
    render();
    return { update: render };
  },
};
