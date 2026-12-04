// Spectrum bars: a live spectrum analyzer of the sound the PC is playing (SpectrumAnalyzer.cs on the agent).
// Frames arrive as "spectrum" stream events (~30 per second, 48 bands of 0–100); this widget merges them into its
// own number of bars and animates the fall and the peak caps itself, so it stays smooth between frames.
import { api, D, emit, streaming, pages, curPage, idle } from '../main.js';

/**
 * "Album colours" (#745): the colour the panel takes from the song's cover (the one the background tint follows, and its
 * default teal when the tint is off), dark at the bottom, itself in the middle and light at the top.
 */
export function ambientStops(rgb) {
  const c = String(rgb || '').split(',').map((v) => Number(v.trim()));
  const [r, gg, b] = c.length === 3 && c.every((v) => Number.isFinite(v)) ? c : [45, 212, 191];
  const hex = (f) => '#' + [r, gg, b].map((v) => Math.round(Math.max(0, Math.min(255, f(v)))).toString(16).padStart(2, '0')).join('');
  return [[0, hex((v) => v * 0.45)], [0.6, hex((v) => v)], [1, hex((v) => v + (255 - v) * 0.6)]];
}

/** Called for every frame, from the live stream or the polling fallback below. */
function frame(d) {
  if (!d || !Array.isArray(d.b)) return;
  D.spectrum = d.b;
  D.spectrumAt = Date.now();
  emit('spectrum');
}
window.addEventListener('phonebox-spectrum', (e) => frame(e.detail));

// Every mounted Spectrum bars widget, with its page. A widget counts as on screen only while it is really visible:
// not under the night screen, on the current page, and not in a Smart Stack card that is not showing. Mounted is not
// enough: neighbouring pages and hidden stack cards stay mounted, and asking for them would keep the agent capturing.
// Nor is a panel nobody can see (idle(): screen off, another app in front, a hidden tab).
export const mountedBars = new Set();
export const shows = (m) => !idle() && !document.body.classList.contains('night')
  && m.box.isConnected && pages[curPage] === m.page && !m.box.closest('.stack-item:not(.active)');
const onScreen = () => [...mountedBars].some(shows);

// Keep the agent capturing while a visualizer is on screen (it stops by itself a few seconds after the last request),
// and poll the frames when there is no live stream (desktop live preview, or the stream is reconnecting).
// Fast only while polling frames; otherwise a slow check, so a panel without a visualizer barely notices this.
async function keepAlive() {
  let fast = false;
  for (const m of mountedBars) if (!m.box.isConnected) mountedBars.delete(m);
  if (onScreen()) {
    const stream = streaming();
    fast = !stream;
    if (!stream || Date.now() - (D.spectrumWantAt || 0) >= 2000) {
      try {
        const r = await api('/spectrum', 'GET', 1500);
        D.spectrumWantAt = Date.now();
        D.spectrumShown = r.shown !== false;
        D.spectrumOk = r.active !== false;
        if (!stream && r.b) frame(r);
      } catch (_) { /* offline, or an older agent without the endpoint: the widget shows the waiting hint */ }
    }
  }
  setTimeout(keepAlive, fast ? 40 : 250);
}
// not right away: main.js imports this module before its own exports (pages, curPage) are initialized
setTimeout(keepAlive, 250);

