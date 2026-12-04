// plex-queue: moved out of widgets/controls.js as it was (V2c of android-legacy/docs/plano-vite.md).
import { h, haptic, t } from '../../main.js';
import { fail, integrationWidget, plexText } from '../controls.js';

// Plex music (Caldera Amp): the same queue as above without covers. The agent passes on only an id, a name and an artist.
integrationWidget('plex-queue', 'Plex queue', 'plex/state', (root,data,send)=>{
  const text = (name, artist) => h('div','sq-txt', h('div','sq-name',name || ''), artist ? h('div','sq-artist',artist) : null);
  const cur = data.current;
  root.classList.add('sq');
  root.append(h('div','sq-now' + (data.playing ? ' playing' : ''),
    h('div','sq-txt', h('div','sq-label', t(cur ? 'w.nowPlaying' : 'w.nothingPlaying')),
      cur ? h('div','sq-name',cur.name || '') : null, cur?.artist ? h('div','sq-artist',cur.artist) : null)));
  // a connected answer can still carry a reason for an empty queue (the player is playing from another server)
  if (!data.queue?.length) { root.append(h('div','deck-empty',(data.error ? plexText(data.error) : '') || t('w.queueEmpty'))); return; }
  root.append(h('div','sq-head',t('w.upNext')));
  for (const item of data.queue) {
    const b = h('button','sq-item', text(item.name, item.artist));
    b.type = 'button';
    b.setAttribute('aria-label', item.name + (item.artist ? ' · ' + item.artist : ''));
    b.onclick = () => { haptic(); send('play-queued',{id:item.id}).catch(fail); };
    root.append(b);
  }
});
