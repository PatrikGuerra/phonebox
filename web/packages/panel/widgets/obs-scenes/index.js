// obs-scenes: moved out of widgets/controls.js as it was (V2c of android-legacy/docs/plano-vite.md).
import { button, integrationWidget } from '../controls.js';

integrationWidget('obs-scenes', 'OBS scenes', 'obs', (root, data, send) => {
  for (const name of data.scenes || []) { const b=button(name,()=>send('scene',{id:name}));b.classList.toggle('selected',name===data.scene);root.append(b); }
});
