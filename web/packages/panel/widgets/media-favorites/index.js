// media-favorites: moved out of widgets/controls.js as it was (V2c of android-legacy/docs/plano-vite.md).
import { h, t, tp } from '../../main.js';
import { button, integrationWidget } from '../controls.js';

integrationWidget('media-favorites', 'Spotify favorites', 'spotify/state', (root,data,send)=>{
  root.append(h('div','deck-track',data.current?.name || t('w.nothingPlaying')),h('div','deck-caption',data.current?.artist || ''));
  const b=button(tp('Save to library'),()=>send('favorite'));b.disabled=!data.current?.id;root.append(b);
});
