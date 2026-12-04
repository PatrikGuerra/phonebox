// obs-camera: moved out of widgets/controls.js as it was (V2c of android-legacy/docs/plano-vite.md).
import { tp } from '../../main.js';
import { button, integrationWidget } from '../controls.js';

integrationWidget('obs-camera', 'OBS virtual camera', 'obs', (root,data,send)=>{
  const b=button(data.cameraActive?tp('Stop virtual camera'):tp('Start virtual camera'),()=>send('camera'));b.disabled=!data.cameraAvailable;root.append(b);
});
