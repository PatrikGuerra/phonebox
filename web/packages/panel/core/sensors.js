// Phone sensors: light and proximity.
// Moved out of main.js as it was (V2b of android-legacy/docs/plano-vite.md); main.js re-exports its names.
import { wakeFromNight } from '../core/page-bar.js';
import { bridge, cfg, dimmed, nightOn, undim } from '../main.js';

// ---------------------------------------------------------------- phone sensors
// Room light (lux) and proximity come from the Android shell. Brightness can follow the room, the night screen can
// come on when the room goes dark, and a hand near the phone wakes the night screen.
export let lux = null;
export let darkSince = 0;
export function assignDarkSince(v) { return (darkSince = v); }
export let darkRoom = false;
export function assignDarkRoom(v) { return (darkRoom = v); }
export let lastBrightness = null;

/** 1 lux → 5 %, 10 → 37 %, 100 → 68 %, 1000+ lux → 100 % (perceived brightness is roughly logarithmic). */
export const luxToBrightness = (l) => Math.max(0.05, Math.min(1, 0.05 + (0.95 * Math.log10(l + 1)) / 3));

export function applyBrightness(force = false) {
  if (!bridge) return;
  let v = -1; // the phone's own setting
  if (nightOn) v = cfg.night?.brightness ?? 0.02;
  else if (cfg.display?.autoBrightness && lux != null) v = luxToBrightness(lux);
  if (!force && lastBrightness != null && v >= 0 && lastBrightness >= 0 && Math.abs(v - lastBrightness) < 0.04) return;
  lastBrightness = v;
  try { bridge.setBrightness(v); } catch (_) {}
}

/** Runs what this section ran while main.js loaded; main.js calls it at the same place. */
export function initSensors() {
  window.onAndroidSensor = (kind, value) => {
    if (kind === 'light') {
      lux = +value;
      // dark room: below 3 lux for 30 s; light again above 15 lux
      if (lux < 3) { assignDarkSince(darkSince || Date.now()); } else assignDarkSince(0);
      if (darkRoom && lux > 15) assignDarkRoom(false);
      applyBrightness();
    } else if (kind === 'proximity' && value === true && cfg.display?.proximityWake !== false && (nightOn || dimmed)) {
      undim();
      if (!nightOn) return;
      wakeFromNight();
    }
  };
}
