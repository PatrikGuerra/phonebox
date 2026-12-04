// obs-transition: moved out of widgets/controls.js as it was (V2c of android-legacy/docs/plano-vite.md).
import { t, tp } from '../../main.js';
import { button, integrationWidget, slider } from '../controls.js';

integrationWidget('obs-transition', 'OBS transition', 'obs', (root,data,send)=>{
  for(const t of data.transitions || []) {const b=button(t.transitionName,()=>send('transition',{id:t.transitionName}));b.classList.toggle('selected',data.transition===t.transitionName);root.append(b);}
  const s=slider(tp('Transition duration'),value=>send('duration',{value}),10000);s.input.min=50;s.input.step=50;s.set(data.duration || 300);s.input.disabled=data.duration==null;root.append(s.input,s.number);
});
