// button: moved out of widgets/basic.js as it was (V2c of android-legacy/docs/plano-vite.md).
import { W } from '../../registry.js';
import { cfg, h, keyButton, t } from '../../main.js';
import { applyToggles } from '../basic.js';

W.button = {
  bare: true, needs: ['state'],
  create(box, { o }) {
    const s = (cfg.shortcuts || []).find((x) => x.id === o.id) || (cfg.shortcuts || [])[0];
    box.append(s ? keyButton(s, { cover: o.cover === true, label: o.showLabel !== false }) : h('div', 'empty', t('w.pickShortcut')));
    return { update: () => applyToggles(box) };
  },
};
