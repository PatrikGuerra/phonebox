// The clock tick and the night screen.
// Moved out of main.js as it was (V2b of android-legacy/docs/plano-vite.md); main.js re-exports its names.
import { isTouching } from '../core/page-bar.js';
import { D, PREVIEW, applyBrightness, assignNightOn, cfg, darkRoom, nightOn, online, t, wakeUntil } from '../main.js';

// ---------------------------------------------------------------- clock tick & night mode
export function parseHM(s) { const [hh, mm] = (s || '0:0').split(':').map(Number); return hh * 60 + (mm || 0); }
export function isNight(now) {
  const n = cfg.night || {};
  if (!n.enabled) return false;
  const t = now.getHours() * 60 + now.getMinutes();
  const a = parseHM(n.start), b = parseHM(n.end);
  return a <= b ? t >= a && t < b : t >= a || t < b;
}

export function setNight(on) {
  if (on === nightOn) return;
  assignNightOn(on);
  document.body.classList.toggle('night', on);
  applyBrightness(true);
}
export let unreachableSince = 0;
export function assignUnreachableSince(v) { return (unreachableSince = v); }

export function reconcileUnreachableNight(now = new Date()) {
  const enabled = !PREVIEW && cfg.display?.nightWhenUnreachable === true;
  if (!enabled) assignUnreachableSince(0);
  else if (online === false && unreachableSince === 0) assignUnreachableSince(Date.now());
  const delayMin = Math.max(1, Math.min(30, +cfg.display?.unreachableNightDelayMin || 5));
  const unreachable = enabled && unreachableSince > 0
    && Date.now() - unreachableSince >= delayMin * 60_000;
  const dark = darkRoom && cfg.display?.nightWhenDark === true;
  // a running rule can hold the night screen up (its "night" action): the agent's active list carries ids only, so match them against cfg.rules
  const ruleNight = (D.state?.rules || []).some((id) => (cfg.rules || []).some((r) => r.id === id && r.then === 'night'));
  setNight((isNight(now) || dark || unreachable || ruleNight) && Date.now() > wakeUntil && !isTouching());
}
/**
 * Before widgets are built: a timer that ran out while the panel was closed rings during the build, so the night
 * screen must already be on if the schedule says so (nightOn is null at start, and new settings may move the night).
 * Only ever turns night on; tick() keeps the state up to date as before, so the day is unchanged.
 */
export function nightBeforeBuild() { if (isNight(new Date()) && Date.now() > wakeUntil) setNight(true); }

