// Which widget types each file in widgets/ registers. The panel loads a file only when a page shows one of its widgets.
// tools/ui-tests/widget-files.spec.js checks this list against what the files register. A new widget goes here too.
export const WIDGET_FILES = {
  basic: { load: () => import('./widgets/basic.js'), types: ['button', 'calendar', 'chart', 'clock', 'codexbar', 'command', 'countdown', 'focushistory', 'forecast', 'gauge', 'github', 'inbox', 'label', 'llama-swap', 'media', 'meters', 'mqtt', 'note', 'pagebuttons', 'pomodoro', 'processes', 'push', 'quotas', 'sessions', 'shortcuts', 'stat', 'weather', 'worldclock'] },
  camera: { load: () => import('./widgets/camera.js'), types: ['camera'] },
  console: { load: () => import('./widgets/console.js'), types: ['app-console'] },
  controls: { load: () => import('./widgets/controls.js'), types: ['app-dock', 'app-volume', 'audio-balance', 'audio-ducking', 'audio-inputs', 'audio-meter', 'audio-mixer', 'audio-outputs', 'audio-profiles', 'audio-routing', 'brightness', 'desktops', 'dev-servers', 'device-volume', 'discord-controls', 'display-profiles', 'external-mixer', 'focus-profile', 'hotkeys', 'macro-pad', 'media-favorites', 'media-modes', 'media-queue', 'media-remote', 'media-seek', 'media-sleep', 'media-sources', 'meeting-controls', 'meeting-profile', 'meeting-timer', 'microphone', 'mics-camera-off', 'midi-pad', 'obs-camera', 'obs-mixer', 'obs-recording', 'obs-replay', 'obs-scenes', 'obs-sources', 'obs-transition', 'osc-pad', 'panic-mute', 'pc-listen', 'playlists', 'plex-playlists', 'plex-queue', 'power-controls', 'power-plans', 'presentation', 'project-launcher', 'push-to-talk', 'radio', 'script-pad', 'services', 'snippets', 'soundboard', 'system-keys', 'task-runner', 'trackpad', 'window-layouts', 'workflow-runner'] },
  dictate: { load: () => import('./widgets/dictate.js'), types: ['dictate'] },
  glucose: { load: () => import('./widgets/glucose.js'), types: ['glucose'] },
  lyrics: { load: () => import('./widgets/lyrics.js'), types: ['lyrics'] },
  pc: { load: () => import('./widgets/pc.js'), types: ['agenda', 'apps', 'batteries', 'battery', 'chargecare', 'discord', 'discord-bar', 'docker', 'gpu', 'ha', 'hadash', 'html', 'meeting-status', 'nextup', 'obs', 'onair', 'pcswitch', 'quotaring', 'rules', 'steam', 'steam-activity', 'topprocs', 'volume'] },
  photos: { load: () => import('./widgets/photos.js'), types: ['photos'] },
  sky: { load: () => import('./widgets/sky.js'), types: ['air', 'moon', 'sun'] },
  spectrum: { load: () => import('./widgets/spectrum.js'), types: ['spectrum'] },
  stack: { load: () => import('./widgets/stack.js'), types: ['stack'] },
  'steam-library': { load: () => import('./widgets/steam-library.js'), types: ['steam-library'] },
  time: { load: () => import('./widgets/time.js'), types: ['analog', 'breathe', 'checklist', 'counter', 'progress', 'quote', 'stopwatch', 'timer', 'water-intake', 'wordclock'] },
  web: { load: () => import('./widgets/web.js'), types: ['crypto', 'exchange', 'feeds', 'guba', 'hackernews', 'image', 'stocks', 'vikunja'] },
};
