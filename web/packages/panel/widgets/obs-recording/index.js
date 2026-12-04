// obs-recording: moved out of widgets/controls.js as it was (V2c of android-legacy/docs/plano-vite.md).
import { fmtTime, h, tp } from '../../main.js';
import { button, integrationWidget } from '../controls.js';

integrationWidget('obs-recording', 'OBS recording and stream', 'obs', (root,data,send)=>{
  root.append(h('div','deck-track',tp('Recording ')+fmtTime(data.recordMs)),h('div','deck-caption',tp('Stream ')+fmtTime(data.streamMs)),
    button(data.recording?tp('Stop recording'):tp('Start recording'),()=>send('record')),
    button(data.streaming?tp('Stop stream'):tp('Start stream'),()=>send('stream')));
  const pause=button(data.recordPaused?tp('Resume recording'):tp('Pause recording'),()=>send('pause'));pause.disabled=!data.recording;root.append(pause);
});
