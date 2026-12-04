// Data from the agent: state, events, config and history.
// Moved out of main.js as it was (V2b of android-legacy/docs/plano-vite.md); main.js re-exports its names.
import { DEFAULT_AMBIENT, artTint, assignArtTint, assignDEFAULT_AMBIENT, currentArtColor, hexToRgb, setAmbient } from '../core/media.js';
import { api } from '../core/helpers.js';
import { applyBrightness } from '../core/sensors.js';
import { buildLayout, emit } from '../core/layout.js';
import { loadWeather } from '../core/weather.js';
import { nightBeforeBuild } from '../core/clock-night.js';
import { notifyTransitions } from '../core/sessions.js';
import { renderApproval } from '../core/approval.js';
import { renderRulesBtn } from '../core/calm-switching.js';
import { API, D, DEFAULT_CFG, I18n, PREVIEW, appliedConfigRequest, assignAppliedConfigRequest, assignCfg, assignCfgVersion, assignConfigRequest, assignLOCALE, assignPushVersion, assignWriteBarrier, bridge, cfg, cfgVersion, configRequest, pushVersion, store, writeBarrier } from '../main.js';

// ---------------------------------------------------------------- data from the agent
// The wallpaper (Settings › Display): one picture behind every page, darkened and optionally blurred so the widgets
// stay readable. Its revision is in the URL, so an unchanged picture comes from the cache and a new one is fetched.
let wallpaperRev = null;
function applyWallpaper(w = {}) {
  const rev = cfg.wallpaperRev ?? null;
  let el = document.getElementById('wallpaper');
  document.body.classList.toggle('has-wallpaper', rev != null);
  if (rev == null) { el?.remove(); wallpaperRev = null; return; }
  if (!el) {
    el = document.createElement('div');
    el.id = 'wallpaper';
    el.setAttribute('aria-hidden', 'true');
    document.body.prepend(el);
  }
  const num = (v, def, max) => (Number.isFinite(+v) && v !== null && v !== '' ? Math.min(max, Math.max(0, +v)) : def);
  el.style.setProperty('--wp-dim', String(num(w.dim, 45, 90) / 100));
  el.style.setProperty('--wp-blur', `${num(w.blur, 0, 20)}px`);
  if (rev !== wallpaperRev) {
    el.style.backgroundImage = `url("${API}/wallpaper?v=${encodeURIComponent(String(rev))}")`;
    wallpaperRev = rev;
  }
}

export function applyDisplay() {
  const d = cfg.display || {};
  const langChanged = I18n ? I18n.setLang(d.language || 'auto') : false;
  assignLOCALE(I18n ? I18n.getLocale() : 'en-GB');
  I18n?.applyDom();
  // theme and accent apply in the preview and the browser too
  document.body.dataset.theme = ['amoled', 'midnight', 'warm', 'graphite'].includes(d.theme) ? d.theme : 'default';
  const accent = hexToRgb(d.accent);
  const before = DEFAULT_AMBIENT;
  assignDEFAULT_AMBIENT(accent || '45, 212, 191');
  document.documentElement.style.setProperty('--accent', `rgb(${DEFAULT_AMBIENT})`);
  assignArtTint(d.artTint !== false);
  if (before !== DEFAULT_AMBIENT || !artTint) setAmbient(artTint ? currentArtColor : null);
  applyWallpaper(d.wallpaper);
  if (langChanged) { buildLayout(); renderApproval(); }
  renderRulesBtn();
  if (PREVIEW || !bridge) return;
  try { bridge.setLanguage?.(I18n?.getPref() || 'auto'); } catch (_) {}
  try { bridge.setVolumeKeys && bridge.setVolumeKeys(d.volumeKeys !== false); } catch (_) {}
  try { bridge.setPinned && bridge.setPinned(d.pin === true); } catch (_) {}
  try { bridge.setOrientation && bridge.setOrientation(['portrait', 'auto'].includes(d.orientation) ? d.orientation : 'landscape'); } catch (_) {}
  try { bridge.setHomeScreen && bridge.setHomeScreen(d.homeScreen === true); } catch (_) {}
  // standby is opt-in: an absent or older agent leaves the stock behaviour alone
  try { bridge.setStandby && bridge.setStandby(d.standby || 'off', +(d.standbyGraceSec ?? 30)); } catch (_) {}
  applyBrightness(true);
}

/** A mark taken before the panel writes the config itself (a note save). */
export function configMark() { return configRequest; }
/** Whether a config read that started after `mark` has been applied: it already shows the write, or a later one. */
export function configReadSince(mark) { return appliedConfigRequest > mark; }
/** The panel's own write was stored as version `v`: a config read that started before it must not apply over it. */
export function localWriteStored(v) {
  if (v != null) assignCfgVersion(v);
  assignWriteBarrier(configRequest + 1);
}

export async function loadConfig() {
  if (PREVIEW) return;
  const request = assignConfigRequest(configRequest + 1);
  try {
    const r = await api('/config');
    if (request < appliedConfigRequest || request < writeBarrier) return;
    const before = JSON.stringify(cfg);
    const first = cfgVersion === null;
    assignCfg({ ...DEFAULT_CFG, ...r.config });
    assignCfgVersion(r.version);
    assignAppliedConfigRequest(request);
    if (first || JSON.stringify(cfg) !== before) {
      store.set('cfg', cfg);
      if (JSON.stringify(cfg) !== before) {
        nightBeforeBuild();
        buildLayout();
        applyDisplay();
      }
      loadWeather();
    }
  } catch (_) {}
}

// All-day events have a date but no time zone: the agent sends the UTC midnight of that date. Show them on that date in
// the phone's own zone (west of UTC they would land a day early, east of UTC run into the next day).
const localDay = (ms) => { const d = new Date(ms); return new Date(d.getUTCFullYear(), d.getUTCMonth(), d.getUTCDate()).getTime(); };
export async function loadCalendar() {
  try {
    const cal = await api('/calendar');
    cal.events = (cal.events || []).map((e) => (e.allDay ? { ...e, start: localDay(e.start), end: localDay(e.end) } : e)).sort((a, b) => a.start - b.start);
    D.calendar = cal;
    emit('calendar');
  } catch (_) {}
}

export async function loadQuotas() {
  try { D.quotas = await api('/quotas'); emit('quotas'); } catch (_) {}
}

let llamaSwapEpoch = 0;
export async function loadLlamaSwap() {
  const mine = ++llamaSwapEpoch;
  try {
    const d = await api('/llamaswap');
    if (mine !== llamaSwapEpoch) return; // a newer request already owns the panel state
    D.llamaswap = d;
    emit('llamaswap');
  } catch (_) {
    if (mine !== llamaSwapEpoch) return; // a stale failure must not erase a newer success
    D.llamaswap = { connected: false, error: 'unreachable' };
    emit('llamaswap');
  }
}

let workEpoch = 0;
export function applyWork(w) {
  workEpoch++;
  D.work = w;
  notifyTransitions(w.sessions || []);
  emit('work');
}

export async function loadWork() {
  const stamp = ++workEpoch;
  try {
    const w = await api('/work');
    if (stamp !== workEpoch) return;
    D.work = w;
    notifyTransitions(w.sessions || []);
    emit('work');
  } catch (_) {}
}

export async function loadProcs() {
  try { D.procs = await api('/procs?top=150'); emit('procs'); } catch (_) {}
}

let pushRequest = 0, appliedPushRequest = 0;
export async function loadPush() {
  const req = ++pushRequest, startVersion = pushVersion;
  try {
    const r = await api('/push');
    if (req < appliedPushRequest) return;
    // an event applied while this request was out is newer than an answer with a lower version: the next state asks
    // again. A lower version alone is not stale (the agent restarted or its clock stepped back)
    if (pushVersion !== startVersion && r.version < pushVersion) return;
    appliedPushRequest = req;
    D.push = r.items || {};
    assignPushVersion(r.version);
    emit('push');
  } catch (_) {}
}

/** Runs what this section ran while main.js loaded; main.js calls it at the same place. */
export function initAgentData() {
  // a language picked after startup is fetched on demand; draw again when its file arrives
  I18n?.onChange(() => applyDisplay());
}
