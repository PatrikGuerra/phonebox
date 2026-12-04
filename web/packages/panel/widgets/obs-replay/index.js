// obs-replay: moved out of widgets/controls.js as it was (V2c of android-legacy/docs/plano-vite.md).
import { tp } from '../../main.js';
import { button, integrationWidget } from '../controls.js';

integrationWidget('obs-replay', 'OBS replay buffer', 'obs', (root,data,send)=>{
  const toggle=button(data.replayActive?tp('Stop replay buffer'):tp('Start replay buffer'),()=>send('replay'));toggle.disabled=!data.replayAvailable;
  const save=button(tp('Save replay'),()=>send('save-replay'));save.disabled=!data.replayActive;root.append(toggle,save);
});
