// PhoneBox desk panel: core, pages, navigation and data from the agent. The widgets live in widgets/*.js;
// they import what they need from here, so this module must not run code that needs them while it loads
// (the start section at the end runs after every module has loaded).
import { designGrid, gridForViewport, placeWidget, portraitLayout, uprightPlace, UPRIGHT_COLS, UPRIGHT_ROWS, widgetsOnGrid } from './grid.js';
import { W } from './registry.js';
import './appearance.js';
import { cached } from './widgets/helpers.js';
// the Smart Stack stays loaded up front: its card list says which other widget files a page needs (see buildLayout)
import { parseWidgets } from './widgets/stack.js';
import { WIDGET_FILES } from './widget-files.js';
import { api, buzz, chime, emo, fmtDur, fmtHM, fmtMem, fmtNightClock, fmtRate, h, haptic, hour12, icon, r1, rateStr, rich, safeFetch, shortDur, toast, transport } from './core/helpers.js';
import { notifyTransitions } from './core/sessions.js';
import { photoBg, updatePhotoBg } from './core/page-photos.js';
import { gpuMem } from './core/metrics.js';
import { closeSessionDetails, closeSheet, initProcessSheet, loadSheet, sheet } from './core/process-sheet.js';
import { loadWeather, weatherKey } from './core/weather.js';
import { DEFAULT_AMBIENT, artTint, assignArtTint, assignDEFAULT_AMBIENT, assignMedia, currentArtColor, effectiveMedia, hexToRgb, initMedia, media, mediaFrom, setAmbient, volDragging, watchMedia } from './core/media.js';
import { applyPushChange } from './core/pushed.js';
import { handleNotify } from './core/notifications.js';
import { WIDGET_ICONS, handleEvent, initApproval, loadApprovals, renderApproval } from './core/approval.js';
import { anyNeeds, buildLayout, emit, pageOf, setActive, shownPages, whenWidgetsReady } from './core/layout.js';
import { assignScrubFrom, assignScrubbed, goPage, homeIndex, pagePaused, pageWidth, resolvePage, scrubFrom, scrubbed, setPagePaused, togglePagePaused, updateDots } from './core/navigation.js';
import { assignDotsHoldStart, assignDotsHoldTimer, assignHeldDots, assignLastNav, assignNavQueue, closeOverview, dotsHoldStart, dotsHoldTimer, flashTitle, heldDots, idleDue, initCalmSwitching, lastNav, navQueue, openOverview, pairedPcs, pump, renderRulesBtn, requestBack, ruleHold, showPageName } from './core/calm-switching.js';
import { applyPageBar, clearActiveInput, extendWake, initPageBar, isTouching, wakeFromNight } from './core/page-bar.js';
export { applyPageBar, fitPageBar, pageBarMode, pressAt, pressTimer } from './core/page-bar.js';
export { assignDotsHoldStart, assignDotsHoldTimer, assignHeldDots, assignLastNav, assignNavQueue, closeOverview, flashTitle, navQueue, onScroll, openOverview, pairedPcs, pump, renderRulesBtn, requestBack, requestPage, ruleHold, switchPc, titleTimer, toggleRulesPause } from './core/calm-switching.js';
export { assignPagePaused, assignPausedPageId, assignScrubFrom, assignScrubbed, buildDots, currentProcessesSort, goPage, gotoPageRef, gotoProcesses, hasProcessesPage, homeIndex, pagePaused, pausedPageId, reflowPage, registerProcessesSorter, resolvePage, setPagePaused, showPagePauseFeedback, snapTimer, stepPage, syncPagePauseUi, togglePagePaused, updateDots } from './core/navigation.js';
export { activeSet, anyNeeds, buildLayout, emit, loadAllWidgets, pageOf, runUpdate, setActive, whenWidgetsReady } from './core/layout.js';
export { WIDGET_ICONS, approvalShown, approvals, decide, handleEvent, loadApprovals, renderApproval, tickApproval } from './core/approval.js';
export { handleNotify } from './core/notifications.js';
export { LEVEL_COLOR, applyPushChange, fmtValue, levelOf, pushView } from './core/pushed.js';
export { DEFAULT_AMBIENT, artTint, assignArtTint, assignDEFAULT_AMBIENT, assignMedia, averageColor, currentArtColor, effectiveMedia, hexToRgb, media, mediaFrom, mediaHtml, mediaPosMs, mediaRate, phoneAudio, phoneMediaArt, phoneMediaControl, phoneMute, phoneVolume, setAmbient, setArtColor, setMediaChoice, setMediaState, setVolDragging, swapOn, swapPhone, volDragging } from './core/media.js';
export { WX, loadWeather, wxBlock, wxDeg, wxIcon, wxLines, wxText } from './core/weather.js';
export { chart, ringSvg, sizeCanvas } from './core/charts.js';
export { armButton, closeSheet, fillIcon, killInstance, loadSheet, monogramColor, openSheet, postKill, renderSheet, sheet } from './core/process-sheet.js';
export { METRICS, gpuMem, gpuOf, gpuPower, gpusOf, metricText, netMax, shortCpu, shortGpu } from './core/metrics.js';
export { S_ORDER, notifyTransitions, prRow, prevStatus, workLoaded } from './core/sessions.js';
export { Q_STYLE, fmtReset, paceInfo } from './core/quotas.js';
export { keyButton, runShortcut, setKeyFace } from './core/shortcuts.js';
export { ALL_PROVIDERS, phoneBattery, providersFor, quotaProviders, quotaWanted, renderStatus } from './core/status-line.js';
export { ago, api, buzz, chime, clockPeriod, color, cssVar, emo, emojiIcon, en, fmtClock, fmtDur, fmtHM, fmtMem, fmtRate, fmtTime, h, haptic, hour12, icon, labelled, pad, r1, rateStr, rich, safeFetch, shortDur, toast, toastTimer, transport } from './core/helpers.js';

// PhoneBox desk panel. Pages are grids of widgets, designed in the agent's settings page.
// A phone is 12 × 6. A tablet keeps the 12 columns and adds rows, so the page holds more widgets.
// The panel talks to the PhoneBox agent through "/agent/*", which the Android shell proxies over USB
// (adb reverse) or Wi-Fi to the computer.

export const API = '/agent/api';
// The phone's native proxy only forwards requests that carry this header (or image GETs), so script in a sandboxed
// Custom HTML widget cannot reach the agent: adding the header to a cross-origin request needs a CORS preflight,
// which the proxy refuses. See MainActivity.fromPanel.
// A panel in a browser can stand for a device of its own (/panel/?device=monitor): the agent then gives it that device's
// pages and home page from Settings › Phones, as it does for each phone (the app sends its id itself). Same rule as the
// agent's for device ids: letters and digits, up to 32.
const DEVICE = (() => {
  try { const d = new URLSearchParams(location.search).get('device') || ''; return /^[A-Za-z0-9]{1,32}$/.test(d) ? d : ''; } catch (_) { return ''; }
})();
export const PANEL_HEADERS = { 'X-PhoneBox-Panel': '1', ...(DEVICE ? { 'X-PhoneBox-Device': DEVICE, 'X-PhoneBox-Model': 'Browser' } : {}) };
export const I18n = window.PhoneBoxI18n;
export const t = (key, vars) => (I18n ? I18n.t(key, vars) : key);
/** A panel literal translated by its English text (i18n.js PANEL); English when the language has no entry. */
export const tp = (text) => (I18n && I18n.tp ? I18n.tp(text) : text);
/** tp() with {name} placeholders filled in after the lookup, so the English text with its placeholders is the key. */
export const tpv = (text, vars) => Object.entries(vars).reduce((s, [k, v]) => s.split(`{${k}}`).join(String(v)), tp(text));
/** A quota label or note the agent sends in English ("5-hour session", "Weekly · Opus", "Credits: 1,250"), in the panel
 *  language where it has the words; a model or group name in it stays as it is. */
export function quotaText(s) {
  if (!s || typeof s !== 'string') return s;
  const exact = tp(s);
  if (exact !== s) return exact;
  let m;
  if ((m = /^(.*?) · (.*)$/.exec(s))) return `${quotaText(m[1])} · ${m[2]}`;
  if ((m = /^(.*?) \((.*)\)$/.exec(s))) return `${quotaText(m[1])} (${m[2]})`;
  if ((m = /^(\d+(?:\.\d+)?)-hour$/.exec(s))) return tpv('{n}-hour', { n: m[1] });
  if ((m = /^(\d+)-day$/.exec(s))) return tpv('{n}-day', { n: m[1] });
  if ((m = /^Credits: (.*)$/.exec(s))) return tpv('Credits: {n}', { n: m[1] === 'unlimited' ? tp('unlimited') : m[1] });
  return s;
}
export let LOCALE = I18n ? I18n.getLocale() : 'en-GB';
export function assignLOCALE(v) { return (LOCALE = v); }
export const COLS = 12;
export const ROWS = 6;
export const $ = (id) => document.getElementById(id);
// The native bridge (window.Android) is in every frame, sandboxed widgets included, so each call carries a key that only
// the panel's own frames receive (MainActivity.bridgeKey). This wrapper adds it.
const BRIDGE = ['battery', 'buzz', 'haptic', 'is24Hour', 'pcs', 'selectPc', 'forgetPc', 'setBrightness', 'setHomeScreen', 'setOrientation',
  'setPinned', 'setVolumeKeys', 'setStandby', 'setLanguage', 'transport', 'sensors', 'version', 'canListen', 'listen', 'stopListening', 'cancelListening', 'trackpad', 'canWake', 'wakePc', 'openBridge', 'phoneMedia', 'phoneMediaArt', 'phoneMediaControl', 'phoneAudio', 'phoneVolume', 'phoneMute', 'openGitHubPullRequest'];
export const bridge = typeof Android === 'undefined' ? null : Object.fromEntries(BRIDGE.filter((m) => typeof Android[m] === 'function')
  .map((m) => [m, (...args) => Android[m](window.__phoneboxKey || '', ...args)]));
// Live preview inside the agent's layout editor: the layout comes from the editor (unsaved), not from the agent.
export const PREVIEW = new URLSearchParams(location.search).has('preview') && window.parent !== window;

/** Used until the agent has sent its settings once (first start without a connection). */
export const FALLBACK_PAGES = [{
  id: 'home', title: 'Home', icon: '🏠', enabled: true, widgets: [
    { id: 'clock', type: 'clock', x: 0, y: 0, w: 6, h: 4, options: {} },
    { id: 'media', type: 'media', x: 6, y: 0, w: 6, h: 4, options: {} },
    { id: 'cpu', type: 'stat', x: 0, y: 4, w: 3, h: 2, options: { metric: 'cpu' } },
    { id: 'gpu', type: 'stat', x: 3, y: 4, w: 3, h: 2, options: { metric: 'gpu' } },
    { id: 'ram', type: 'stat', x: 6, y: 4, w: 3, h: 2, options: { metric: 'ram' } },
    { id: 'net', type: 'stat', x: 9, y: 4, w: 3, h: 2, options: { metric: 'net' } },
  ],
}];

export const DEFAULT_CFG = {
  weather: { city: 'Tallinn', lat: 59.437, lon: 24.745, unit: 'celsius', model: '' },
  night: { enabled: true, start: '00:30', end: '07:30', brightness: 0.02 },
  display: { showSeconds: true, idleReturnSec: 90, vibrate: true, finishToast: true, finishSound: false, approvalSound: false, finishSoundVolume: 70, volumeKeys: true, nightWhenUnreachable: false, unreachableNightDelayMin: 5, pageBar: 'dots', pageBarSide: 'bottom' },
  opencode: { alwaysCountdownSec: 10 },
  pages: FALLBACK_PAGES,
  shortcuts: [],
};

export const store = {
  get(k, d) { try { const v = localStorage.getItem(k); return v ? JSON.parse(v) : d; } catch (_) { return d; } },
  set(k, v) { try { localStorage.setItem(k, JSON.stringify(v)); } catch (_) {} },
};

export let cfg = PREVIEW ? { ...DEFAULT_CFG, pages: [] } : { ...DEFAULT_CFG, ...store.get('cfg', {}) };
export function assignCfg(v) { return (cfg = v); }
export let cfgVersion = null;
export function assignCfgVersion(v) { return (cfgVersion = v); }
export function setCfgVersion(v) { if (v != null) assignCfgVersion(v); }
let configRequest = 0;
export function assignConfigRequest(v) { return (configRequest = v); }
let appliedConfigRequest = 0;
export function assignAppliedConfigRequest(v) { return (appliedConfigRequest = v); }
let writeBarrier = 0; // config reads numbered below this started before the panel's own last write
export function assignWriteBarrier(v) { return (writeBarrier = v); }
export let online = null;
export function assignOnline(v) { return (online = v); }
export let lastTouch = Date.now();
export function assignLastTouch(v) { return (lastTouch = v); }
export let lastUserTouch = 0;     // last real touch or key (rules wait a while after it)
export function assignLastUserTouch(v) { return (lastUserTouch = v); }
export let wakeUntil = 0;
export function assignWakeUntil(v) { return (wakeUntil = v); }
export let rulesPaused = null;    // unix ms until which the agent's rules are paused
export function assignRulesPaused(v) { return (rulesPaused = v); }
export let nightOn = null;
export function assignNightOn(v) { return (nightOn = v); }
export let evSeq = null;          // last event seq the agent reported in a state (notifications, page switches…)
export function assignEvSeq(v) { return (evSeq = v); }
let evReplay = false;             // the agent restarted: the next poll replays the events it kept (from 0)
export function assignEvReplay(v) { return (evReplay = v); }
let evGen = 0;                    // bumped when a restart arms evReplay, so an answer already in flight cannot disarm a newer one
export function assignEvGen(v) { return (evGen = v); }
let stateTs = 0;                  // server ts of the newest state applied (a late response must not reset the events)
export function assignStateTs(v) { return (stateTs = v); }
let stateTsAt = 0;                // when (on this phone's clock) the state carrying stateTs arrived
export function assignStateTsAt(v) { return (stateTsAt = v); }
/** The computer's clock now, from the newest state's ts and the time since it arrived: an age taken against it does
 * not depend on the phone's clock being set right. Falls back to the phone's clock before the first state. */
export const agentClock = () => (stateTs && stateTsAt ? stateTs + (Date.now() - stateTsAt) : Date.now());
const evSeen = new Set();         // event seqs already handled in this agent run (the stream and a poll can repeat one)
const evMark = (s) => { evSeen.add(s); if (evSeen.size > 400) evSeen.delete(evSeen.values().next().value); };
let evQueue = [];                 // live events held while a replay is armed — the backlog must apply before them
export function assignEvQueue(v) { return (evQueue = v); }
let evDrop = 0;                   // highest seq pushed out of a full evQueue (0 = none lost) — replay covers them or retries
export function assignEvDrop(v) { return (evDrop = v); }
const evDrain = () => {           // the backlog applied: release the held events in seq order
  for (const e of evQueue.sort((a, b) => a.seq - b.seq)) if (!evSeen.has(e.seq)) { evMark(e.seq); handleEvent(e); }
  assignEvQueue([]);
};
let evPre = null;                 // stream events before the first state of a connection — that state picks the run first
export function assignEvPre(v) { return (evPre = v); }
const evOffer = (e) => {          // one event from the stream or a state answer: dedupe, then hold or dispatch
  if (typeof e.seq !== 'number' || evSeen.has(e.seq)) return;
  // a replay is armed: hold it so the backlog applies first — the drain sorts held and replayed events together
  if (evReplay) {
    if (!evQueue.some((q) => q.seq === e.seq)) evQueue.push(e);
    if (evQueue.length > 100) assignEvDrop(Math.max(evDrop, evQueue.shift().seq));
  } else { evMark(e.seq); handleEvent(e); }
};
export let pushVersion = null;
export function assignPushVersion(v) { return (pushVersion = v); }

/** Latest data from the agent and the web; widgets read from here. */
export const D = { state: null, quotas: null, llamaswap: null, work: null, procs: null, push: {}, weather: null, calendar: null, notes: store.get('notes', []) };

export const HIST = 90;
export const hist = { cpu: [], gpu: [], ram: [], vram: [], down: [], up: [], ping: [], gputemp: [], cputemp: [], hotspot: [], gpupower: [], gpuclock: [], cpupower: [] };
export const pushHist = (k, v) => { const a = hist[k]; a.push(v ?? 0); if (a.length > HIST) a.shift(); };
// the agent numbers its samples (pc.seq); a state sent again for a media or volume change carries the same one and
// adds no point, so the charts move once per sample. Agents before seq send none: every state adds a point, as before
let histSeq = null;
export function assignHistSeq(v) { return (histSeq = v); }
let histRunId = null;
export function assignHistRunId(v) { return (histRunId = v); }

initMedia(); // core/media.js
initApproval(); // core/approval.js
// ================================================================= pages
export const pager = $('pager');
export let pages = [];       // enabled pages
export function assignPages(v) { return (pages = v); }
export let mounted = [];     // { pi, def, inst, ctx, dirty }
export function assignMounted(v) { return (mounted = v); }
export let layoutKey = '';
export function assignLayoutKey(v) { return (layoutKey = v); }
export let curPage = 0;
export function assignCurPage(v) { return (curPage = v); }
let lastHour12 = null;
export function assignLastHour12(v) { return (lastHour12 = v); }

export const isPortrait = () => window.innerHeight > window.innerWidth * 1.05;

// Settings › Display › More rows on a tablet. Off by default, so an arranged tablet keeps its 12 × 6 pages.
export const gridOptions = () => ({ tabletRows: cfg.display?.tabletRows === true });

initCalmSwitching(); // core/calm-switching.js
initPageBar(); // core/page-bar.js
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
let unreachableSince = 0;
export function assignUnreachableSince(v) { return (unreachableSince = v); }

function reconcileUnreachableNight(now = new Date()) {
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
function nightBeforeBuild() { if (isNight(new Date()) && Date.now() > wakeUntil) setNight(true); }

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

// ---------------------------------------------------------------- OLED burn-in protection
// Pixel shift (display.pixelShift): every 2 minutes the panel steps along a small loop, at most 2 px from its place, so
// edges and text don't sit on the same pixels all day; the night clock, the most static thing on screen, drifts further.
// Idle dim (display.idleDimMin): after that many minutes without a touch, page switch, notification or prompt, a dark
// layer covers the panel. Like waking the night screen, the touch that brightens it does nothing else.
const SHIFT = [[0, 0], [1, 0], [2, 1], [1, 2], [0, 2], [-1, 1], [-2, 0], [-1, -1], [0, -2], [1, -1]];
const NIGHT_SHIFT = [[0, 0], [4, -3], [-4, 3], [3, 4], [-4, -2], [2, -4], [-2, 2], [4, 1], [-3, -4], [1, 3]]; // vmin
const SHIFT_MS = 120_000;
let shiftStep = -1;
let lastWake = Date.now();
export let dimmed = false;

/** Something happened that the user should see: brighten a dimmed panel and restart its idle time. */
export function undim() {
  lastWake = Date.now();
  if (!dimmed) return;
  dimmed = false;
  document.body.classList.remove('dimmed');
}

// The dark layer keeps catching this touch until the finger lifts, so the widget under it is not pressed.
export function wakeFromDim() {
  const body = document.body.classList;
  body.add('waking');
  undim();
  const done = () => {
    clearTimeout(fallback);
    ['pointerup', 'pointercancel'].forEach((t) => document.removeEventListener(t, done, true));
    setTimeout(() => body.remove('waking'), 300);
  };
  const fallback = setTimeout(done, 3000);
  ['pointerup', 'pointercancel'].forEach((t) => document.addEventListener(t, done, true));
}

export function applyBurnIn() {
  const d = cfg.display || {};
  const shift = d.pixelShift === true && !PREVIEW;
  document.body.classList.toggle('shifted', shift);
  const step = shift ? Math.floor(Date.now() / SHIFT_MS) % SHIFT.length : -1;
  if (step !== shiftStep) {
    shiftStep = step;
    const [x, y] = step < 0 ? [0, 0] : SHIFT[step];
    const [nx, ny] = step < 0 ? [0, 0] : NIGHT_SHIFT[step];
    const root = document.documentElement.style;
    root.setProperty('--shift-x', `${x}px`);
    root.setProperty('--shift-y', `${y}px`);
    root.setProperty('--night-x', `${nx}vmin`);
    root.setProperty('--night-y', `${ny}vmin`);
  }
  const after = Math.max(0, Math.floor(+d.idleDimMin || 0)) * 60_000;
  const dim = after > 0 && !PREVIEW && !nightOn && $('approval').hidden
    && Date.now() - Math.max(lastTouch, lastNav, lastWake) > after;
  if (dim !== dimmed) {
    dimmed = dim;
    document.body.classList.toggle('dimmed', dim);
  }
}

document.addEventListener('visibilitychange', () => { if (!document.hidden) undim(); }); // woken on plug-in, back from another app

export function tick() {
  if (lastHour12 !== null && hour12() !== lastHour12) { buildLayout(); renderRulesBtn(); }
  const now = new Date();
  $('nClock').textContent = fmtNightClock(now);
  $('nDate').textContent = now.toLocaleDateString(LOCALE, { weekday: 'long', day: 'numeric', month: 'long' });
  const nowMs = now.getTime();
  const touching = isTouching(nowMs);
  if (touching) { assignLastTouch(assignLastUserTouch(nowMs)); extendWake(nowMs); }
  if (darkSince && !touching && nowMs - Math.max(darkSince, lastUserTouch) > 30_000) assignDarkRoom(true);
  reconcileUnreachableNight(now);
  if (!PREVIEW && idleDue() && !navQueue.some((r) => r.kind === 'home')) {
    if (curPage === homeIndex()) { closeSheet(); closeOverview(); assignLastNav(Date.now()); } // only a sheet to close
    else { navQueue.push({ kind: 'home', at: Date.now(), priority: -1 }); pump(); }
  }
  applyBurnIn();
  document.body.classList.toggle('controls-top', cfg.display?.controlsTop === true);
  applyPageBar();
  if (!nightOn) { emit('tick'); updatePhotoBg(); }
  setTimeout(tick, 1000 - (Date.now() % 1000) + 5);
}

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

// a language picked after startup is fetched on demand; draw again when its file arrives
I18n?.onChange(() => applyDisplay());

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

// ---------------------------------------------------------------- Wake-on-LAN
// While the PC is unreachable the app (which holds the PC's MAC addresses) can wake it. The page only ever passes the
// computer's id to the bridge. One tap sends one burst; the button waits 10 s before it can send again and reports
// "didn't wake" after 3 minutes. The agent answering again (setOnline(true)) resets everything.
const WAKE_COOLDOWN_MS = 10_000, WAKE_WINDOW_MS = 180_000;
let wakeAt = 0, wakeTicker = 0, canWakeAt = 0, canWakeNow = false;
// canWake() looks at the phone's network interfaces: asked at most every 5 s, since a PC that sleeps all night keeps
// this panel offline (and calling it on every failed poll) for hours
function wakeAvailable() {
  if (Date.now() - canWakeAt > 5000) { canWakeAt = Date.now(); canWakeNow = !!bridge?.canWake?.(); }
  return canWakeNow;
}
function wakeRender() {
  const box = $('wake');
  if (!box) return;
  const waited = wakeAt ? Date.now() - wakeAt : Infinity;
  const waking = waited < WAKE_WINDOW_MS;
  // the 1 s timer only runs while a wake is in progress (the cooldown and the 3 minutes), not for the whole outage;
  // stopped before the hidden check below, because the phone may have left the network and hidden the button meanwhile
  if (!waking && wakeTicker) { clearInterval(wakeTicker); wakeTicker = 0; }
  const offline = document.body.classList.contains('offline');
  box.hidden = !(offline && wakeAvailable());
  if (box.hidden) return;
  const btn = box.querySelector('button');
  btn.textContent = t(waking ? 'panel.waking' : 'panel.wake');
  btn.disabled = waited < WAKE_COOLDOWN_MS;
  box.querySelector('.note').textContent = wakeAt && !waking ? t('panel.wakeFailed') : '';
}
$('wake')?.querySelector('button').addEventListener('click', () => {
  if (Date.now() - wakeAt < WAKE_COOLDOWN_MS) return;
  const pc = pairedPcs().find((p) => p.active);
  if (!pc || !bridge?.wakePc) return;
  haptic();
  if (bridge.wakePc(pc.id)) {
    wakeAt = Date.now();
    if (!wakeTicker) wakeTicker = setInterval(wakeRender, 1000);
  } else toast(t('panel.wakeFailed'), 'err');
  wakeRender();
});

export function setOnline(on) {
  document.body.classList.toggle('offline', !on);
  if (on) { wakeAt = 0; clearInterval(wakeTicker); wakeTicker = 0; }
  wakeRender();
  if (on && online !== true) { loadConfig(); loadQuotas(); loadLlamaSwap(); loadWork(); loadPush(); loadApprovals(); loadCalendar(); }
  const changed = online !== on;
  if (!on && changed) assignUnreachableSince(unreachableSince || Date.now());
  if (on && changed) assignUnreachableSince(0);
  assignOnline(on);
  reconcileUnreachableNight();
  if (changed) emit('state');
}

export function applyState(s, replayGen = null) {
  lastStateAt = Date.now();
  // compares the agent's wall clock across responses: if the PC's clock steps back (NTP), polled events are
  // ignored until it catches up — the stream still delivers them meanwhile
  // a late answer is at most a few seconds old (the request deadline), so a bigger step back is the clock itself
  const fresh = s.ts == null || s.ts >= stateTs || stateTs - s.ts > 10_000;
  // the answer to a ?ev=0 replay can be overtaken by streamed states on the way; its events are still the backlog.
  // they go through evOffer like live ones: while a replay is armed the queue merges them before dispatch
  if (fresh || replayGen === evGen) for (const e of s.events || []) evOffer(e);
  if (!fresh) return replayGen === evGen;
  const shownMedia = effectiveMedia(s.media); // s.media stays the agent's own reading (see above)
  D.state = s;
  assignMedia(mediaFrom(media, shownMedia));
  setOnline(true);
  if (s.cfgVersion !== undefined && cfgVersion !== null && s.cfgVersion !== cfgVersion) loadConfig();
  if (s.pushVersion !== undefined && s.pushVersion !== pushVersion) loadPush();
  if (fresh) {
    if (s.ts != null) { assignStateTs(s.ts); assignStateTsAt(Date.now()); }
    // the agent restarted: it counts events from 0 again — forget what was handled and replay its backlog once
    if (evSeq != null && s.evSeq != null && s.evSeq < evSeq) { evSeen.clear(); assignEvQueue([]); assignEvDrop(0); assignEvReplay(true); assignEvGen(evGen + 1); assignEvSeq(0); }
    assignEvSeq(Math.max(evSeq ?? 0, s.evSeq ?? 0));
  }
  // the "back" event can be missed while offline; the list of active rules settles it
  if (ruleHold && Array.isArray(s.rules) && !s.rules.includes(ruleHold.rule) && Date.now() - ruleHold.at > 8000) requestBack(ruleHold.rule);
  assignRulesPaused(s.rulesPaused || null);
  if (!$('overview').hidden) renderRulesBtn();
  {
    const pc = s.pc;
    if (pc && (pc.seq == null || pc.seq !== histSeq || (pc.runId ?? null) !== histRunId)) {
      assignHistSeq(pc.seq ?? null);
      assignHistRunId(pc.runId ?? null);
      pushHist('cpu', pc.cpu);
      pushHist('gpu', pc.gpu?.util);
      pushHist('ram', pc.ramUsedGb);
      const mem = gpuMem(pc.gpu);
      pushHist('vram', mem ? (mem.used / mem.total) * 100 : 0);
      pushHist('down', pc.netDownBps);
      pushHist('up', pc.netUpBps);
      pushHist('ping', s.ping?.ms);
      pushHist('gputemp', pc.gpu?.temp);
      pushHist('cputemp', pc.cpuTemp);
      pushHist('hotspot', pc.gpu?.hotSpot);
      pushHist('gpupower', pc.gpu?.power ?? pc.gpu?.powerPct);
      pushHist('gpuclock', pc.gpu?.clock);
      pushHist('cpupower', pc.cpuPower);
    }
  }
  emit('state');
  return fresh || replayGen === evGen;
}

// Live stream from the Android shell (see AgentStream.kt); polling below is the fallback when it is not running.
export let streamOn = false;
export let lastStateAt = 0;
window.onAgentStream = (event, data) => {
  // the stream can send events before its first state (Program.cs sends the backlog first): an event that is only
  // new to this run would dispatch now and again when the replay delivers it — hold them until the state decides
  if (event === 'open') { streamOn = true; assignEvPre([]); return; }
  if (event === 'close') { streamOn = false; return; }
  let d;
  try { d = JSON.parse(data); } catch (_) { return; }
  if (event === 'state') { applyState(d); for (const e of evPre || []) evOffer(e); assignEvPre(null); }
  else if (event === 'work') applyWork(d);
  else if (event === 'spectrum') window.dispatchEvent(new CustomEvent('phonebox-spectrum', { detail: d }));
  else if (event === 'event') { if (evPre) { evPre.push(d); if (evPre.length > 100) evPre.shift(); } else evOffer(d); }
};
export const streaming = () => streamOn && Date.now() - lastStateAt < 3000;

// Nobody can see the panel: the screen is off or another app is in front (the shell tells us — WebView.onPause() does not
// stop JavaScript — and a browser tab reports it as hidden). The shell closes the stream then, and the polling that
// would take over, the 250 ms refresh and the periodic loads below all wait. Clocks, timers and alarms keep running.
let appPaused = false;
export const idle = () => appPaused || document.hidden;
window.onAppPause = (paused) => {
  const was = idle();
  appPaused = !!paused;
  if (appPaused) clearActiveInput();
  if (was && !idle()) wokeUp();
};
document.addEventListener('visibilitychange', () => {
  if (document.hidden) clearActiveInput();
  else if (!appPaused) wokeUp();
});
// what the paused panel skipped is fetched at once, not at the next interval
function wokeUp() {
  if (!online) return;
  loadConfig(); loadPush(); loadApprovals();
  watchMedia(true);
  if (anyNeeds('quotas')) loadQuotas();
  if (anyNeeds('llamaswap')) loadLlamaSwap();
  if (anyNeeds('calendar')) loadCalendar();
  if (anyNeeds('work') && !streaming()) loadWork();
}

export async function poll() {
  // a pending replay must go through even while the stream is live: the stream only sends events newer than
  // its own connect, so the poll is the only way to get the ones the restarted agent queued before it
  if (idle()) { setTimeout(poll, 2000); return; }
  if (!streaming() || evReplay) {
    const replay = evReplay, gen = evGen;
    try {
      const s = await api('/state' + (replay ? '?ev=0' : evSeq != null ? '?ev=' + evSeq : ''));
      // disarm only when this replay's own answer applied: a stale answer or a restart armed meanwhile keeps it
      // on, and so does an answer that ends before the seqs pushed out of the full buffer — the next pass gets them
      if (applyState(s, replay ? gen : null) && replay && gen === evGen) { assignEvReplay(s.evSeq != null && s.evSeq < evDrop); assignEvDrop(0); if (!evReplay) evDrain(); }
    }
    catch (_) { if (!streaming()) setOnline(false); }
  }
  setTimeout(poll, 1000);
}

// The status pulses (session dots, OBS LED, on-air sign, dictation mic, radio equalizer) are stepped here, not by CSS animations:
// an animation that never ends makes the browser draw a frame on every display refresh while it is on screen, and for these
// that cost the panel 50 to 100 percentage points of a core each on a 120 Hz phone. beat-N is on during every other run of N
// ticks of 250 ms (N = 2 is a half-second on, a half-second off). It only moves while something that pulses is on screen
// (every page is mounted, side by side, and a stack keeps its other cards in place at opacity 0, so being in the page is not enough), and the
// tick above is skipped when the panel is not visible or the night screen is up.
const PULSING = '.sess.busy, .sess.shell, .sess.waiting, .obs-pill.on, .w-onair.on, .dc-mic.on, .radio-card.is-playing, .ls-dot.on';
const pulseShown = (el) => { if (el.closest('.stack-item:not(.active)')) return false; const r = el.getBoundingClientRect(); return r.width > 0 && r.height > 0 && r.right > 0 && r.left < innerWidth && r.bottom > 0 && r.top < innerHeight; };
let beatN = 0;
function beat() {
  if (![...document.querySelectorAll(PULSING)].some(pulseShown)) return;
  beatN++;
  const cl = document.documentElement.classList;
  for (const n of [2, 3, 4]) cl.toggle('beat-' + n, Math.floor(beatN / n) % 2 === 1);
}

// ---------------------------------------------------------------- start
// The first page's widget files load first (local files, a few ms): the first layout, the weather request and the data
// polls below all look at the widgets that are on screen.
function start() {
nightBeforeBuild();
buildLayout();
applyDisplay();
tick();
loadWeather();
setInterval(loadWeather, 15 * 60_000);
setInterval(() => { if (!nightOn && !idle()) { emit('fast'); beat(); } }, 250);
setInterval(() => { if (online && !idle() && anyNeeds('quotas')) loadQuotas(); }, 30_000);
setInterval(() => { if (online && !idle() && anyNeeds('llamaswap')) loadLlamaSwap(); }, 30_000);
// while the router serves requests, their ages change fast: poll every 5 s instead of 30
setInterval(() => { if (online && !idle() && anyNeeds('llamaswap') && (D.llamaswap?.inflight || 0) > 0) loadLlamaSwap(); }, 5_000);
setInterval(() => { if (online && !idle() && anyNeeds('calendar')) loadCalendar(); }, 120_000);
setInterval(() => { if (online && !idle() && anyNeeds('work') && !streaming()) loadWork(); }, 3000);
setInterval(() => { if (idle()) return; if (online && pageOf('procs')) loadProcs(); if (online && sheet) loadSheet(); }, 2000);
setInterval(() => { if (online && !idle()) loadConfig(); }, 60_000);
setInterval(watchMedia, 5000);
document.addEventListener('visibilitychange', () => {
  if (!document.hidden && lastHour12 !== null && hour12() !== lastHour12) {
    buildLayout();
    renderRulesBtn();
    $('nClock').textContent = fmtNightClock(new Date());
  }
});
// the phone's song at once: with the computer off no state frame comes to ask for it, and the push from onResume runs before this
// page has loaded
window.onPhoneMedia(bridge?.phoneMedia?.() ?? 'null');
poll();
// index.html's boot watchdog waits for this: getting here means the panel got through its first render, so a throw
// anywhere above shows up as a message there instead of a black screen.
window.__pbUp = true;
// A slow module graph can still arrive after the watchdog spoke: with the boot warning left in place the panel would
// report a failure while working normally.
if (window.__pbClear) window.__pbClear('the panel did not finish booting');
}
whenWidgetsReady(shownPages()).then(start);

if (PREVIEW) {
  let weatherKey = '', previewSeq = 0;
  window.addEventListener('message', (e) => {
    if (e.origin !== location.origin || e.data?.type !== 'phonebox-preview') return;
    const c = e.data.config || {};
    // no night screen and no idle return in the preview
    assignCfg({ ...DEFAULT_CFG, ...c, night: { ...(c.night || {}), enabled: false }, display: { ...(c.display || {}), idleReturnSec: 0 } });
    // draw once the new widgets' files are here, so the page chosen in the editor is shown (only the newest message counts)
    const seq = ++previewSeq;
    whenWidgetsReady(cfg.pages).then(() => {
      if (seq !== previewSeq) return;
      buildLayout();
      applyDisplay();
      const wk = JSON.stringify(cfg.weather);
      if (wk !== weatherKey) { weatherKey = wk; loadWeather(); }
      // the editor's page index counts hidden pages too; the panel only has the shown ones
      const list = cfg.pages || [], sel = list[e.data.page];
      const shown = (p) => p.enabled !== false && Array.isArray(p.widgets);
      const i = sel && shown(sel) ? list.slice(0, e.data.page).filter(shown).length : -1;
      if (i >= 0 && i !== curPage) goPage(i, true);
    });
  });
  window.parent.postMessage({ type: 'phonebox-preview-ready' }, location.origin);
}

// ---------------------------------------------------------------- battery report (the agent's charge guard)
function reportBattery() {
  if (PREVIEW || !bridge?.battery || !online) return;
  try {
    const b = JSON.parse(bridge.battery());
    // the phone's view of its USB link lets the agent explain a cable that only charges (see UsbDoctor.cs)
    const usb = b.usb ? ['connected', 'configured', 'adb'].filter((k) => b.usb[k]).join(',') || 'none' : '';
    if (b.level >= 0) api(`/phone/battery?level=${b.level}&plugged=${!!b.plugged}&temp=${b.temp || 0}&source=${b.source || ''}&usb=${usb}&viewWidth=${window.innerWidth}&viewHeight=${window.innerHeight}`, 'POST', 4000).catch(() => {});
  } catch (_) {}
}
let resizeReportTimer;
window.addEventListener('resize', () => {
  clearTimeout(resizeReportTimer);
  resizeReportTimer = setTimeout(reportBattery, 300);
});
setInterval(reportBattery, 30_000);
setTimeout(reportBattery, 5000);
