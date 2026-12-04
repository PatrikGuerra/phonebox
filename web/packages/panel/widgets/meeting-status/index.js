// meeting-status: moved out of widgets/controls.js as it was (V2c of android-legacy/docs/plano-vite.md).
// It draws the On air widget, so that folder loads with this one. (pc.js also had W['meeting-status'] = W.onair;
// controls.js loaded after it and replaced it with this, so that line went.)
import { W } from '../../registry.js';
import '../onair/index.js';

W['meeting-status'] = { needs: ['state', 'push'], create: (box, ctx) => W.onair.create(box, ctx) };
