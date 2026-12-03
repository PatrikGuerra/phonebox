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
export let cfgVersion = null;
export function setCfgVersion(v) { if (v != null) cfgVersion = v; }
let configRequest = 0;
let appliedConfigRequest = 0;
let writeBarrier = 0; // config reads numbered below this started before the panel's own last write
export let online = null;
export let lastTouch = Date.now();
export let lastUserTouch = 0;     // last real touch or key (rules wait a while after it)
export let wakeUntil = 0;
export let rulesPaused = null;    // unix ms until which the agent's rules are paused
export let nightOn = null;
export let evSeq = null;          // last event seq the agent reported in a state (notifications, page switches…)
let evReplay = false;             // the agent restarted: the next poll replays the events it kept (from 0)
let evGen = 0;                    // bumped when a restart arms evReplay, so an answer already in flight cannot disarm a newer one
let stateTs = 0;                  // server ts of the newest state applied (a late response must not reset the events)
let stateTsAt = 0;                // when (on this phone's clock) the state carrying stateTs arrived
/** The computer's clock now, from the newest state's ts and the time since it arrived: an age taken against it does
 * not depend on the phone's clock being set right. Falls back to the phone's clock before the first state. */
export const agentClock = () => (stateTs && stateTsAt ? stateTs + (Date.now() - stateTsAt) : Date.now());
const evSeen = new Set();         // event seqs already handled in this agent run (the stream and a poll can repeat one)
const evMark = (s) => { evSeen.add(s); if (evSeen.size > 400) evSeen.delete(evSeen.values().next().value); };
let evQueue = [];                 // live events held while a replay is armed — the backlog must apply before them
let evDrop = 0;                   // highest seq pushed out of a full evQueue (0 = none lost) — replay covers them or retries
const evDrain = () => {           // the backlog applied: release the held events in seq order
  for (const e of evQueue.sort((a, b) => a.seq - b.seq)) if (!evSeen.has(e.seq)) { evMark(e.seq); handleEvent(e); }
  evQueue = [];
};
let evPre = null;                 // stream events before the first state of a connection — that state picks the run first
const evOffer = (e) => {          // one event from the stream or a state answer: dedupe, then hold or dispatch
  if (typeof e.seq !== 'number' || evSeen.has(e.seq)) return;
  // a replay is armed: hold it so the backlog applies first — the drain sorts held and replayed events together
  if (evReplay) {
    if (!evQueue.some((q) => q.seq === e.seq)) evQueue.push(e);
    if (evQueue.length > 100) evDrop = Math.max(evDrop, evQueue.shift().seq);
  } else { evMark(e.seq); handleEvent(e); }
};
export let pushVersion = null;

/** Latest data from the agent and the web; widgets read from here. */
export const D = { state: null, quotas: null, llamaswap: null, work: null, procs: null, push: {}, weather: null, calendar: null, notes: store.get('notes', []) };

export const HIST = 90;
export const hist = { cpu: [], gpu: [], ram: [], vram: [], down: [], up: [], ping: [], gputemp: [], cputemp: [], hotspot: [], gpupower: [], gpuclock: [], cpupower: [] };
export const pushHist = (k, v) => { const a = hist[k]; a.push(v ?? 0); if (a.length > HIST) a.shift(); };
// the agent numbers its samples (pc.seq); a state sent again for a media or volume change carries the same one and
// adds no point, so the charts move once per sample. Agents before seq send none: every state adds a point, as before
let histSeq = null;
let histRunId = null;

// ---------------------------------------------------------------- charts
export function sizeCanvas(c) {
  const dpr = window.devicePixelRatio || 1;
  const w = Math.max(1, Math.round(c.clientWidth * dpr)), hh = Math.max(1, Math.round(c.clientHeight * dpr));
  if (c.width !== w || c.height !== hh) { c.width = w; c.height = hh; }
  return [c.getContext('2d'), w, hh, dpr];
}

/** Draws series as area charts. series: [{ data, color, max }] */
export function chart(canvas, series, opts = {}) {
  if (!canvas.clientWidth) return;
  const [g, w, hh, dpr] = sizeCanvas(canvas);
  g.clearRect(0, 0, w, hh);
  if (opts.grid) {
    g.strokeStyle = 'rgba(255,255,255,0.06)';
    g.lineWidth = 1;
    for (let i = 1; i < 4; i++) { const y = Math.round((hh * i) / 4) + 0.5; g.beginPath(); g.moveTo(0, y); g.lineTo(w, y); g.stroke(); }
  }
  const top = 4 * dpr, step = w / (HIST - 1);
  const visible = series.filter(s => s.data.length >= 2);
  const trace = ({ data, max = 1 }) => {
    max = max || 1;
    const x0 = w - (data.length - 1) * step;
    const y = v => hh - (Math.min(v, max) / max) * (hh - top);
    g.beginPath();
    g.moveTo(x0, y(data[0]));
    for (let i = 1; i < data.length; i++) g.lineTo(x0 + i * step, y(data[i]));
    return x0;
  };
  // Draw all shading first so a higher series cannot paint over a different series' line.
  for (const s of visible) {
    const x0 = trace(s);
    g.lineTo(w, hh);
    g.lineTo(x0, hh);
    g.closePath();
    const grad = g.createLinearGradient(0, 0, 0, hh);
    grad.addColorStop(0, s.color + '55');
    grad.addColorStop(1, s.color + '00');
    g.fillStyle = grad;
    g.fill();
  }
  g.lineWidth = 1.6 * dpr;
  g.lineJoin = 'round';
  for (const s of visible) {
    trace(s);
    g.strokeStyle = s.color;
    g.stroke();
  }
}

export function ringSvg(pct, elapsed) {
  const r = 42, c = 2 * Math.PI * r;
  const off = c * (1 - Math.max(0, Math.min(100, pct)) / 100);
  let tick = '';
  if (elapsed != null) {
    const a = elapsed * 2 * Math.PI;
    const p = (rad) => [50 + Math.cos(a) * rad, 50 + Math.sin(a) * rad].map((v) => v.toFixed(1));
    const [x1, y1] = p(35), [x2, y2] = p(49);
    tick = `<line class="pace" x1="${x1}" y1="${y1}" x2="${x2}" y2="${y2}"/>`;
  }
  return `<svg viewBox="0 0 100 100"><circle class="bg" cx="50" cy="50" r="${r}"/>` +
    `<circle class="fg" cx="50" cy="50" r="${r}" stroke-dasharray="${c.toFixed(1)}" stroke-dashoffset="${off.toFixed(1)}"/>${tick}</svg>`;
}

// ---------------------------------------------------------------- metrics (stat, gauge, chart widgets)
export const shortCpu = (n) => (n || '').replace(/^(AMD|Intel\(R\))\s*/, '').split(' ').slice(0, 4).join(' ');
export const gpuOf = (s) => s?.pc?.gpu;
/** All GPUs, main one first (older agents only send pc.gpu). */
export const gpusOf = (s) => (s?.pc?.gpus?.length ? s.pc.gpus : s?.pc?.gpu ? [s.pc.gpu] : []);
export const shortGpu = (n) => (n || 'GPU').replace(/^(NVIDIA|AMD|Intel\(R\))\s+/i, '').replace(/\((TM|R)\)/gi, '').replace(/\s+/g, ' ').trim();
/**
 * The memory a GPU works with. A graphics card: its own VRAM. An integrated GPU has only a small carve-out and lives
 * on shared system memory, so dedicated + shared is what counts (Task Manager's "GPU memory").
 */
export function gpuMem(g) {
  if (!g) return null;
  if (g.integrated && g.sharedTotal) {
    return { label: 'GPU memory', used: (g.vramUsed || 0) + (g.sharedUsed || 0), total: (g.vramTotal || 0) + g.sharedTotal };
  }
  return g.vramTotal ? { label: 'VRAM', used: g.vramUsed || 0, total: g.vramTotal } : null;
}
const memText = (m) => `${r1(m.used)} / ${Math.round(m.total)} ${tp('GB')}`;
/** Board power: watts when a sensor gives them, otherwise the share of the power limit Windows reports. */
export const gpuPower = (g) => (g?.power != null ? `${Math.round(g.power)} ${tp("W")}` : g?.powerPct != null ? tpv('{n}% power', { n: Math.round(g.powerPct) }) : null);
export const netMax = () => Math.max(1, ...hist.down, ...hist.up) * 1.15;

export const METRICS = {
  cpu: { label: 'CPU', name: 'Processor', color: '--cpu', unit: '%', max: () => 100, val: (s) => s.pc?.cpu,
    sub: (s) => {
      const parts = [s.pc?.cpuTemp != null ? `${Math.round(s.pc.cpuTemp)}°C` : null, s.pc?.cpuPower != null ? `${Math.round(s.pc.cpuPower)} ${tp("W")}` : null].filter(Boolean);
      return parts.length ? parts.join(' · ') : shortCpu(s.pc?.cpuName);
    }, title: (s) => s.pc?.cpuName },
  gpu: { label: 'GPU', name: 'Graphics', color: '--gpu', unit: '%', max: () => 100, val: (s) => gpuOf(s)?.util,
    sub: (s) => {
      const g = gpuOf(s);
      if (!g) return tp('No GPU data');
      const parts = [g.temp != null ? `${Math.round(g.temp)}°C` : null, gpuPower(g)].filter(Boolean);
      if (parts.length) return parts.join(' · ');
      const mem = gpuMem(g);
      if (mem) return tpv('{mem} memory', { mem: memText(mem) }); // no sensors (Apple GPU)
      return shortGpu(g.name) || tp('Active');
    }, title: (s) => gpuOf(s)?.name },
  ram: { label: 'RAM', name: 'Memory', color: '--ram', unit: 'GB', max: (s) => s.pc?.ramTotalGb || 1, val: (s) => s.pc?.ramUsedGb, fmt: r1,
    pct: (s) => (s.pc ? (s.pc.ramUsedGb / s.pc.ramTotalGb) * 100 : null), sub: (s) => (s.pc && s.pc.ramTotalGb ? `${r1(s.pc.ramUsedGb)} / ${Math.round(s.pc.ramTotalGb)} ${tp('GB')}` : '') },
  vram: { label: 'VRAM', name: 'Video memory', color: '--gpu', unit: '%', max: () => 100,
    val: (s) => { const m = gpuMem(gpuOf(s)); return m ? (m.used / m.total) * 100 : null; },
    sub: (s) => { const m = gpuMem(gpuOf(s)); return m ? memText(m) : tp('No GPU data'); } },
  net: { label: 'NETWORK', name: 'Network', color: '--net', rate: true, hist: 'down', max: netMax, val: (s) => s.pc?.netDownBps,
    sub: (s) => '↑ ' + rateStr(s.pc?.netUpBps) + (s.ping?.ms != null ? ` · ${Math.round(s.ping.ms)} ms` : '') },
  down: { label: 'DOWNLOAD', name: 'Download', color: '--net', rate: true, max: netMax, val: (s) => s.pc?.netDownBps },
  up: { label: 'UPLOAD', name: 'Upload', color: '--up', rate: true, max: netMax, val: (s) => s.pc?.netUpBps },
  ping: { label: 'PING', name: 'Ping', color: '#38bdf8', unit: 'ms', max: () => Math.max(50, ...hist.ping) * 1.2, val: (s) => s.ping?.ms,
    sub: (s) => (s.ping ? tpv('avg {avg} ms · loss {loss}%', { avg: s.ping.avgMs ?? '—', loss: s.ping.lossPct }) : '') },
  gputemp: { label: 'GPU TEMP', name: 'GPU temperature', color: '#f97316', unit: '°C', max: () => 100, hot: [75, 85], val: (s) => gpuOf(s)?.temp,
    sub: (s) => {
      const g = gpuOf(s);
      if (!g) return tp('No GPU data');
      const detail = [g.hotSpot != null ? tpv('Hot spot {n}°', { n: Math.round(g.hotSpot) }) : null,
        g.fan != null ? tpv('Fan {n}%', { n: Math.round(g.fan) }) : g.fanRpm != null ? tpv('Fan {n} rpm', { n: Math.round(g.fanRpm) }) : null,
        g.clock != null ? `${Math.round(g.clock)} MHz` : null].filter(Boolean);
      return detail.length ? detail.join(' · ') : (g.temp != null ? tp('Temperature') : tp('No GPU data'));
    } },
  hotspot: { label: 'HOT SPOT', name: 'GPU hot spot', color: '#ef4444', unit: '°C', max: () => 110, hot: [90, 100], val: (s) => gpuOf(s)?.hotSpot,
    sub: (s) => {
      const g = gpuOf(s);
      if (g?.hotSpot == null) return tp('needs LibreHardwareMonitor');
      return [g.temp != null ? tpv('Edge {n}°', { n: Math.round(g.temp) }) : null, g.memTemp != null ? tpv('Memory {n}°', { n: Math.round(g.memTemp) }) : null].filter(Boolean).join(' · ');
    } },
  gpupower: { label: 'GPU POWER', name: 'GPU power', color: '#facc15', unit: (s) => (gpuOf(s)?.power != null ? 'W' : '%'),
    max: (s) => { const g = gpuOf(s); return g?.power != null ? Math.max(g.powerLimit || 0, ...hist.gpupower, 50) : 100; },
    val: (s) => { const g = gpuOf(s); return g?.power ?? g?.powerPct; },
    sub: (s) => {
      const g = gpuOf(s);
      if (!g || (g.power == null && g.powerPct == null)) return tp('No power data');
      if (g.power != null && g.powerLimit) return tpv('of {n} W limit', { n: Math.round(g.powerLimit) });
      return g.power != null ? shortGpu(g.name) : tp('of the power limit');
    } },
  gpuclock: { label: 'GPU CLOCK', name: 'GPU clock', color: '#a78bfa', unit: 'MHz', max: () => Math.max(1000, ...hist.gpuclock) * 1.1, val: (s) => gpuOf(s)?.clock,
    sub: (s) => { const g = gpuOf(s); return g?.memClock != null ? tpv('Memory {n} MHz', { n: Math.round(g.memClock) }) : g?.clock == null ? tp('No clock data') : ''; } },
  cputemp: { label: 'CPU TEMP', name: 'CPU temperature', color: '#fb7185', unit: '°C', max: () => 100, hot: [75, 85], val: (s) => s.pc?.cpuTemp,
    sub: (s) => (s.pc?.cpuTemp == null ? tp('needs LibreHardwareMonitor') : shortCpu(s.pc?.cpuName)) },
  cpupower: { label: 'CPU POWER', name: 'CPU power', color: '#a3e635', unit: 'W', max: () => Math.max(...hist.cpupower, 50), val: (s) => s.pc?.cpuPower,
    sub: (s) => (s.pc?.cpuPower != null ? shortCpu(s.pc?.cpuName) : s.os === 'windows' ? tp('needs LibreHardwareMonitor') : tp('No power data')) },
};

export function metricText(m, s) {
  const v = m.val(s);
  if (m.rate) return fmtRate(v);
  const unit = tp((typeof m.unit === 'function' ? m.unit(s) : m.unit) || '');
  if (v == null) return ['—', unit];
  return [m.fmt ? m.fmt(v) : String(Math.round(v)), unit];
}

// ---------------------------------------------------------------- weather (Open-Meteo, straight from the phone)
// The condition names are i18n keys: they are translated when the line is drawn, not when this table is built, so a
// language change applies without reloading the panel.
export const WX = {
  0: ['wx.clear', '☀️', '🌙'], 1: ['wx.mostlyClear', '🌤️', '🌙'], 2: ['wx.partlyCloudy', '⛅', '☁️'], 3: ['wx.overcast', '☁️', '☁️'],
  45: ['wx.fog', '🌫️'], 48: ['wx.rimeFog', '🌫️'],
  51: ['wx.lightDrizzle', '🌦️'], 53: ['wx.drizzle', '🌦️'], 55: ['wx.heavyDrizzle', '🌧️'], 56: ['wx.freezingDrizzle', '🌧️'], 57: ['wx.freezingDrizzle', '🌧️'],
  61: ['wx.lightRain', '🌦️'], 63: ['wx.rain', '🌧️'], 65: ['wx.heavyRain', '🌧️'], 66: ['wx.freezingRain', '🌧️'], 67: ['wx.freezingRain', '🌧️'],
  71: ['wx.lightSnow', '🌨️'], 73: ['wx.snow', '🌨️'], 75: ['wx.heavySnow', '❄️'], 77: ['wx.snowGrains', '🌨️'],
  80: ['wx.lightShowers', '🌦️'], 81: ['wx.showers', '🌧️'], 82: ['wx.heavyShowers', '⛈️'], 85: ['wx.snowShowers', '🌨️'], 86: ['wx.heavySnowShowers', '❄️'],
  95: ['wx.thunderstorm', '⛈️'], 96: ['wx.thunderstormHail', '⛈️'], 99: ['wx.severeHail', '⛈️'],
};
export const wxIcon = (code, day = 1) => { const x = WX[code] || [null, '🌡️']; return day === 0 && x[2] ? x[2] : x[1]; };
/** The condition in the panel's language, or an em dash for a code Open-Meteo does not list. */
export const wxText = (code) => { const x = WX[code]; return x ? t(x[0]) : '—'; };
/** A temperature from Open-Meteo (always °C) rounded in the configured unit; the raw forecast stays in °C. */
export const wxDeg = (c) => Math.round(cfg.weather?.unit === 'fahrenheit' ? c * 9 / 5 + 32 : c);

let weatherRetry = 0;
let weatherFor = ''; // the location the forecast in D.weather belongs to
let unitShown = ''; // the unit the widgets last drew: a settings change redraws the cached forecast, no new request
// the model is part of the key: another model is another forecast, fetched now rather than in up to 14 minutes
const weatherKey = () => { const { lat, lon } = cfg.weather || DEFAULT_CFG.weather; const model = wxModel(); return `v3:${lat},${lon}${model ? ':' + model : ''}`; };
// the agent passes only known model names; this guard keeps a hand-edited cached config out of the URL as well
const wxModel = () => (/^[a-z0-9_]{1,40}$/.test(cfg.weather?.model || '') ? cfg.weather.model : '');
export async function loadWeather(force = false) {
  const { lat, lon, unit } = cfg.weather || DEFAULT_CFG.weather;
  const key = weatherKey();
  const cached = store.get('wx', null);
  // a new place starts from its own cache or from "Loading…", never from the previous place's forecast
  if (D.weather && weatherFor !== key) { D.weather = null; emit('weather'); }
  if (cached && cached.key === key && !D.weather) { D.weather = cached.data; weatherFor = key; emit('weather'); }
  // buildLayout keeps the widgets when the pages did not change, so a new unit must be drawn from here
  else if (D.weather && unit !== unitShown) emit('weather');
  unitShown = unit;
  if (!force && cached && cached.key === key && Date.now() - cached.at < 14 * 60_000) return;
  // only while a page shows the weather (PRIVACY.md): no widget, no request with the location;
  // also wait for the first agent config when no cached config exists, so FALLBACK_PAGES never leaks default coordinates
  if (!anyNeeds('weather') || (!PREVIEW && cfgVersion === null && !store.get('cfg', null))) return;
  try {
    const url = `https://api.open-meteo.com/v1/forecast?latitude=${lat}&longitude=${lon}` +
      '&current=temperature_2m,apparent_temperature,weather_code,is_day' +
      '&hourly=temperature_2m,weather_code,precipitation_probability,is_day' +
      '&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,sunrise,sunset,daylight_duration,uv_index_max' +
      '&timezone=auto&forecast_days=7' + (wxModel() ? '&models=' + wxModel() : '');
    const ctl = new AbortController();
    setTimeout(() => ctl.abort(), 8000);
    const r = await safeFetch(url, { signal: ctl.signal });
    if (!r.ok) throw new Error('HTTP ' + r.status);
    const data = await r.json();
    // an error answer (from Open-Meteo or the agent's fallback) must not be kept as the forecast for 14 minutes
    if (!data || !data.current) throw new Error('no forecast');
    if (weatherKey() !== key) return; // the place changed while this was on its way
    store.set('wx', { key, at: Date.now(), data });
    D.weather = data;
    weatherFor = key;
    emit('weather');
  } catch (_) {
    // false, not null: the widgets say "Weather unavailable" instead of "Loading…" for good, and try again soon
    if (!D.weather) { D.weather = false; emit('weather'); }
    if (!weatherRetry) weatherRetry = setTimeout(() => { weatherRetry = 0; loadWeather(); }, 2 * 60_000);
  }
}

export function wxLines() {
  const w = D.weather;
  if (!w || !w.current) return null;
  const c = w.current, d = w.daily || {};
  const desc = wxText(c.weather_code);
  const hi = d.temperature_2m_max ? wxDeg(d.temperature_2m_max[0]) : null;
  const lo = d.temperature_2m_min ? wxDeg(d.temperature_2m_min[0]) : null;
  // Isolate signed temperatures and arrows without changing the Arabic description.
  const rtl = document.documentElement.dir === 'rtl';
  const isolate = (value) => rtl ? '\u2066' + value + '\u2069' : value;
  const apparent = wxDeg(c.apparent_temperature);
  const feelsLike = t('wx.feelsLike', { deg: apparent })
    .replace(`\u2068${apparent}\u2069°`, () => isolate(apparent + '°'));
  return {
    icon: wxIcon(c.weather_code, c.is_day),
    temp: wxDeg(c.temperature_2m) + '°',
    desc: `${desc} · ${cfg.weather?.city || ''}`,
    range: (hi != null ? isolate(`↑${hi}° ↓${lo}°`) + ' · ' : '') + feelsLike,
  };
}

export function wxBlock() {
  const e = h('div', 'wx', h('span', 'wx-icon', '·'), h('span', 'wx-temp', '--°'),
    h('div', 'wx-meta', h('span', 'wx-desc', t('w.loading')), h('span', 'wx-range muted')));
  e.update = () => {
    const l = wxLines();
    if (!l) {
      // no forecast: clear the last one too, so an old temperature never sits next to the new message
      e.querySelector('.wx-icon').textContent = '·';
      e.querySelector('.wx-temp').textContent = '--°';
      e.querySelector('.wx-range').textContent = '';
      e.querySelector('.wx-desc').textContent = D.weather === null ? t('w.loading') : t('w.weatherUnavailable');
      return;
    }
    e.querySelector('.wx-icon').replaceChildren(emo(l.icon));
    e.querySelector('.wx-temp').textContent = l.temp;
    e.querySelector('.wx-desc').textContent = l.desc;
    e.querySelector('.wx-range').textContent = l.range;
  };
  return e;
}

// ---------------------------------------------------------------- status line (clock widget)
export function phoneBattery() {
  if (!bridge) return '';
  try { const b = JSON.parse(bridge.battery()); return rich(`📱 ${b.level}%${b.plugged ? ' ⚡' : ''}`); } catch (_) { return ''; }
}

export function quotaProviders() { return D.quotas?.providers || []; }
// An extra account's card is `claude@<label>`: a widget set to `claude` shows every Claude account, or it names one.
export const quotaWanted = (want, id) => want.includes(id) || want.includes(String(id).split('@')[0]);
export const ALL_PROVIDERS = ['claude', 'codex', 'antigravity', 'grok'];
/**
 * The providers a widget shows (#351): its own Providers list, or else the shared one in Settings › AI quotas ("Tracked
 * AI services"), which is all four by default. A widget without a list (new ones, and templates) follows the shared one.
 */
export function providersFor(o = {}) {
  if (Array.isArray(o.providers)) return o.providers;
  return Array.isArray(cfg.codexBar?.providers) ? cfg.codexBar.providers : ALL_PROVIDERS;
}

export function renderStatus(el, o = {}) {
  const via = transport();
  const name = online ? (D.state?.host || 'PC') + (via === 'wifi' ? ' · ' + t('status.wiFi') : via === 'usb' ? ' · ' + t('status.usb') : '') : online === false ? t('panel.pcNotConnected') : t('panel.connecting');
  const kids = [h('span', 'dot ' + (online ? 'on' : online === false ? 'off' : '')), h('span', null, name)];
  const bat = phoneBattery();
  if (bat) kids.push(h('span', 'sep', '·'), h('span', null, bat));
  for (const p of quotaProviders()) {
    const l = p.limits?.[0];
    if (!l || !quotaWanted(providersFor(o), p.id)) continue;
    const s = h('span', 'qm', h('span', 'sep', '·'), p.name + ' ', h('b', null, Math.round(l.percent) + '%'));
    if (l.percent >= 95) s.style.color = '#f87171'; else if (l.percent >= 80) s.style.color = '#fbbf24';
    kids.push(s);
  }
  const waiting = (D.work?.sessions || []).filter((s) => s.status === 'waiting').length;
  if (waiting) kids.push(h('span', 'sep', '·'), h('span', 'smini', t('status.waitingCount', { n: waiting })));
  const u = D.state?.update;
  if (u) kids.push(h('span', 'sep', '·'), h('span', 'upd', rich(u.app && via !== 'usb' ? t('status.updateUsb', { version: u.latest }) : t('status.updateAvailable', { version: u.latest }))));
  el.replaceChildren(...kids);
  // Too long for the widget: drop the quota summaries, the most dispensable part.
  while (el.scrollWidth > el.clientWidth + 1 && el.querySelector('.qm')) [...el.querySelectorAll('.qm')].pop().remove();
}

// ---------------------------------------------------------------- shortcuts
export async function runShortcut(btn, id, hold = false) {
  haptic();
  btn.classList.remove('ok', 'err');
  btn.classList.add('busy');
  let ok = false;
  // hold: the agent runs the key's own long-press shortcut; the phone still sends only this key's id
  try { await api('/run/' + encodeURIComponent(id) + (hold ? '?hold=true' : ''), 'POST', 5000); ok = true; } catch (_) {}
  btn.classList.remove('busy');
  btn.classList.add(ok ? 'ok' : 'err');
  setTimeout(() => btn.classList.remove('ok', 'err'), 900);
}

const ICON_SIZES = new Set(['m', 'l', 'max']); // the agent only sends these; anything else is ignored, never a bad class token
const ICON_SIZE_CLASSES = [...ICON_SIZES].map((z) => 'k-isz-' + z);

/** A shortcut key. The Big button's options: with `cover`, a picture the user uploaded becomes the key's background
 *  instead of the centred icon; without `label`, the key shows no name (screen readers still get it). */
export function keyButton(s, { cover = false, label = true } = {}) {
  const icon = h('span', 'k-icon', s.icon ? rich(s.icon) : '•');
  const b = h('button', 'key' + (s.toggle ? ' toggle' : '') + (s.cycle ? ' cycle' : '') + (label ? '' : ' k-nolabel'), icon, h('span', 'k-label', s.label));
  // The agent accepts a blank label, and a filled key hides its icon, so the id keeps the button named when no text
  // is shown; visible text names it otherwise.
  const name = String(s.label || '').trim();
  if (!label || !name) b.setAttribute('aria-label', name || s.id);
  b.style.setProperty('--k', s.color || '#6b7280');
  if (ICON_SIZES.has(s.iconSize)) b.classList.add('k-isz-' + s.iconSize);
  b.dataset.id = s.id;
  b._cover = cover;
  if (s.hold) holdToRun(b, s.id);
  else b.addEventListener('click', () => runShortcut(b, s.id));
  // Only an upload fills the key: a program's own icon is 32 px on Windows, 64 px on macOS, and on Linux whatever logo
  // the icon theme has, none of them a picture the user chose for the button. The agent says which is which, since the
  // picture's size cannot tell (an SVG reports a default size, often 24 px from an icon set). The same goes for the
  // icon size: only an upload is sized by it, a program's own icon keeps its size.
  if (s.iconRev != null) applyShortcutIcon(b, icon, s.id, cover && s.iconUpload === true, s.iconUpload === true);
  return b;
}

const HOLD_MS = 500, HOLD_SLOP = 12;
/** A key with a long press: a tap runs the key, holding it for half a second runs its long-press shortcut instead (and
 *  the tap that ends the hold does nothing). Moving the finger more than a few pixels turns it into a scroll, not a hold.
 *  Only the pointer that started the press counts (a second finger, or a mouse's right button, never starts or ends one). */
function holdToRun(b, id) {
  let timer = 0, held = false, owner = null, x0 = 0, y0 = 0;
  const cancel = () => { clearTimeout(timer); timer = 0; };
  b.addEventListener('pointerdown', (e) => {
    if (owner !== null || (e.pointerType === 'mouse' && e.button !== 0)) return;
    owner = e.pointerId; held = false; x0 = e.clientX; y0 = e.clientY; cancel();
    timer = setTimeout(() => { timer = 0; held = true; runShortcut(b, id, true); }, HOLD_MS);
  });
  b.addEventListener('pointermove', (e) => { if (timer && e.pointerId === owner && Math.hypot(e.clientX - x0, e.clientY - y0) > HOLD_SLOP) cancel(); });
  // the press is over when its own pointer lifts or is taken over (a scroll); `held` stays set until the click that follows
  for (const ev of ['pointerup', 'pointercancel', 'pointerleave']) b.addEventListener(ev, (e) => { if (e.pointerId === owner) { cancel(); owner = null; } });
  b.addEventListener('contextmenu', (e) => e.preventDefault()); // Android's WebView opens a menu on a long press
  b.addEventListener('click', () => { if (held) held = false; else runShortcut(b, id); });
}

/** Shows another shortcut's face on a key: a cycle key shows the key that ran last, with its icon (emoji, program icon or
 *  upload) and name; the key's own picture is taken off. Shown with the key's own shortcut it restores the key's face. */
export function setKeyFace(b, s, cover = false) {
  b.dataset.face = s.id === b.dataset.id ? '' : s.id;
  b.querySelectorAll('.k-bg, .k-shade').forEach((n) => n.remove());
  b.classList.remove('k-cover', ...ICON_SIZE_CLASSES);
  if (ICON_SIZES.has(s.iconSize)) b.classList.add('k-isz-' + s.iconSize);
  const icon = b.querySelector('.k-icon');
  icon.classList.remove('k-icon-img', 'k-icon-up');
  icon.replaceChildren(s.icon ? rich(s.icon) : '•');
  b.querySelector('.k-label').textContent = s.label;
  // a key that had no visible name is named by its id; the name follows the face
  if (b.hasAttribute('aria-label')) b.setAttribute('aria-label', String(s.label || '').trim() || s.id);
  if (s.iconRev != null) applyShortcutIcon(b, icon, s.id, cover && s.iconUpload === true, s.iconUpload === true);
}

/** `cover`: ask for the upload only and fill the key with it. `upload`: the picture the agent serves is an upload, so the
 *  key's icon size applies to it (k-icon-up); a program's own icon is not resized. */
function applyShortcutIcon(b, icon, id, cover, upload) {
  // a picture that arrives after the key changed face (a cycle key) is not the face any more: it is dropped
  const current = () => (b.dataset.face || b.dataset.id) === id;
  const url = `${API}/shortcuts/icon?id=${encodeURIComponent(id)}`;
  const img = new Image();
  if (cover) {
    // the upload only: if it was removed since the config was read, the key falls back to the centred icon (the
    // program's own, or the emoji) instead of the agent's next choice stretched across it
    img.onload = () => {
      if (!current()) return;
      img.className = 'k-bg';
      img.alt = '';
      b.prepend(img, h('span', 'k-shade'));
      b.classList.add('k-cover');
    };
    img.onerror = () => applyShortcutIcon(b, icon, id, false, false); // the upload is gone: what is served now is not one
    img.src = url + '&upload=true'; // "true", not "1": the agent binds it as a bool and answers 400 to "1"
    return;
  }
  img.onload = () => { if (!current()) return; icon.replaceChildren(img); icon.classList.add('k-icon-img'); icon.classList.toggle('k-icon-up', upload === true); };
  img.src = url;
}

// ---------------------------------------------------------------- media (shared state, any number of widgets)
export let media = null;          // last media state + the time it was received
export let volDragging = null;
export function setVolDragging(control, dragging) {
  if (dragging) volDragging = control;
  else if (volDragging === control) volDragging = null;
}
// the agent says how old the position was when it sent it (it was read up to a second before the 1 s tick sent it);
// counting from "that long before it arrived" keeps the bar from running behind. Capped: a bogus age must not jump it.
const mediaSampleAt = (m) => performance.now() - Math.min(Math.max(Number(m?.ageMs) || 0, 0), 5000);
export const mediaRate = (m) => {
  const r = Number(m?.playbackRate);
  return Number.isFinite(r) && r > 0 ? r : 1;
};
export const mediaPosMs = (m, now = performance.now()) => {
  if (!m) return 0;
  const elapsed = m.playing ? Math.max(0, now - m.at) * mediaRate(m) : 0;
  const pos = (Number(m.posMs) || 0) + elapsed;
  return m.durMs > 0 ? Math.min(m.durMs, Math.max(0, pos)) : Math.max(0, pos);
};
// The next sample of the same track is not trusted blindly: the bar is counted on the phone between samples, and each
// sample is a second old and read at a slightly different moment, so taking it as is makes the time stutter. A bar
// within 0.3 s of the sample stays as it is, up to 1.5 s off it moves 30 % of the way, and anything bigger (a seek, a
// pause, a new track, a different source) snaps.
export function mediaFrom(prev, m) {
  if (!m) return null;
  const next = { ...m, at: mediaSampleAt(m) };
  const now = performance.now();
  // just after the user moved the position bar the agent's samples still hold the old position for a moment: keep the
  // chosen one until a sample agrees with it (or the hold runs out)
  if (prev?.hold > now && prev.title === m.title && prev.app === m.app) {
    const target = mediaPosMs(prev, now);
    if (Math.abs(mediaPosMs(next, now) - target) >= 1500) {
      return mediaRate(prev) === mediaRate(next)
        ? { ...next, posMs: prev.posMs, at: prev.at, hold: prev.hold }
        : { ...next, posMs: target, at: now, hold: prev.hold };
    }
  }
  if (!prev || !prev.playing || !m.playing || prev.title !== m.title || prev.app !== m.app || prev.durMs !== m.durMs || mediaRate(prev) !== mediaRate(next)) return next;
  const shown = mediaPosMs(prev, now);
  const off = mediaPosMs(next, now) - shown;
  if (Math.abs(off) < 300) return { ...next, posMs: prev.posMs, at: prev.at };
  if (Math.abs(off) < 1500) return { ...next, posMs: shown + off * 0.3, at: now };
  return next;
}
// The phone's own music (Android's media sessions, read by the app; it never leaves the phone). It is shown only while the
// computer plays nothing, so a song on the computer always wins; its buttons then go to the phone, not the agent.
// D.state.media stays the agent's own reading: the whole of D.state is handed to Custom HTML widgets, and the phone's song must
// not reach their scripts. The widgets read the merged song from `media` (below), which is only for the panel's own code.
let agentMedia = null;   // what the agent said last
let agentAt = 0;         // when that was true (its age counted in), so it can be counted on without taking it for a new reading
let phoneMedia = null;   // what the phone plays (the app's media object, with phone: true), or null
let phoneAt = 0;         // when it arrived: its position was true then, and is counted on from there
let phoneJson = 'null';  // the last message from the phone, to tell a repeat from a change
let phoneMediaRead = false;
// the phone's song with its position counted up to now, so every state frame (each second) restates it without a jump back
const phoneNow = (both) => ({ ...phoneMedia, posMs: mediaPosMs({ ...phoneMedia, at: phoneAt }), ageMs: 0, both });
// the agent's last song counted up to now: used when the phone changed and the agent has said nothing new (not a fresh sample)
const agentNow = (both) => (agentMedia ? { ...agentMedia, posMs: mediaPosMs({ ...agentMedia, at: agentAt }), ageMs: 0, both } : null);
// While the phone has a song the widget offers a switch (computer | phone), so one can look at, or go back to, the computer even
// when it plays nothing. Without a choice the one that plays is shown (the computer's first when both play); when neither plays
// the one that was shown stays shown (Play then starts that one). A tap picks one and keeps it until the phone has no song
// left, and then the next time it has one the widget starts by itself again.
let mediaChoice = null; // 'phone' | 'mac' | null
let lastShown = 'mac';  // which side the widget showed last
export let swapOn = false;    // the switch is shown
export let swapPhone = false; // and it points at the phone's side
export const setMediaChoice = (choice) => { mediaChoice = choice === 'phone' ? 'phone' : 'mac'; setMediaState(agentMedia, false); };
/** The song the widgets show. [fresh]: [fromAgentState] is a new reading of the agent's; else the last one is counted on. */
export function effectiveMedia(fromAgentState, fresh = true) {
  if (fresh) {
    agentMedia = fromAgentState || null;
    if (agentMedia) agentAt = mediaSampleAt(agentMedia);
  }
  if (!phoneMediaRead) {
    phoneMediaRead = true;
    try { const j = bridge?.phoneMedia?.(); if (j && j !== 'null') { phoneMedia = JSON.parse(j); phoneAt = performance.now(); phoneJson = j; } } catch (_) {}
  }
  if (!phoneMedia) mediaChoice = null;
  const both = !!(phoneMedia && agentMedia);
  const computers = () => (fresh ? (both ? { ...agentMedia, both: true } : agentMedia) : agentNow(both));
  let out;
  if (phoneMedia && mediaChoice) out = mediaChoice === 'phone' ? phoneNow(true) : computers();
  else if (agentMedia?.playing) out = computers();
  else if (phoneMedia?.playing) out = phoneNow(both);
  else if (both) out = lastShown === 'phone' ? phoneNow(true) : computers(); // neither plays: what was shown stays
  else out = phoneMedia ? phoneNow(false) : computers();
  if (out) lastShown = out.phone ? 'phone' : 'mac';
  swapOn = !!phoneMedia;
  swapPhone = !!out?.phone;
  return out;
}
export const phoneMediaControl = (action, ms) => { try { return !!bridge?.phoneMediaControl?.(action, ms || 0); } catch (_) { return false; } };
// the volume row follows the song shown: the phone's own media volume for the phone's song, the computer's otherwise
// a bridge call every second the widget redraws would be wasteful: the reading is kept for a few seconds, and dropped when the panel changes it
let audioAt = -1e9, audioNow = null;
export const phoneAudio = () => {
  const now = performance.now();
  if (now - audioAt < 3000 && now >= audioAt) return audioNow;
  try { const j = bridge?.phoneAudio?.(); audioNow = j && j !== 'null' ? JSON.parse(j) : null; } catch (_) { audioNow = null; }
  audioAt = now;
  return audioNow;
};
export const phoneVolume = (percent) => { audioAt = -1e9; try { return !!bridge?.phoneVolume?.(percent); } catch (_) { return false; } };
export const phoneMute = () => { audioAt = -1e9; try { return !!bridge?.phoneMute?.(); } catch (_) { return false; } };
export const phoneMediaArt = (id) => { try { return bridge?.phoneMediaArt?.(id) || ''; } catch (_) { return ''; } };
window.onPhoneMedia = (json) => {
  const next = json && json !== 'null' ? json : 'null';
  if (phoneMediaRead && next === phoneJson) return; // the same message again (null after null, with the switch off): nothing to do
  phoneJson = next;
  try { phoneMedia = next === 'null' ? null : JSON.parse(next); } catch (_) { phoneMedia = null; }
  phoneAt = performance.now();
  phoneMediaRead = true;
  const wasPhone = !!media?.phone, wasSwap = swapOn;
  const shown = effectiveMedia(agentMedia, false);
  // the computer's song stays what is shown and nothing about the switch changed: no redraw, and no old agent sample taken for a new one
  if (!shown?.phone && !wasPhone && swapOn === wasSwap) return;
  media = mediaFrom(media, shown);
  emit('state');
};
export const setMediaState = (m, fresh = true) => {
  if (fresh && D.state) D.state.media = m || null; // the agent's own reading, never the phone's
  media = mediaFrom(media, effectiveMedia(m, fresh));
  emit('state');
};
// The state frame carries the agent's last media reading; it reads the players every second only while someone asks.
// A Now playing or Synced lyrics widget on the page on screen asks every few seconds (#523: on macOS each reading
// starts a process, so a panel that is merely on screen must not keep it reading).
let mediaAsked = 0;
async function watchMedia(now = false) {
  if (!online || idle() || nightOn || !pageOf('media')) return;
  if (!now && Date.now() - mediaAsked < 4000) return;
  mediaAsked = Date.now();
  try {
    const res = await api('/media');
    if (res && typeof res === 'object' && 'media' in res) setMediaState(res.media);
  } catch (_) {}
}
// The background glow: the accent colour (Settings › Display), or the album art's colour while music plays.
export let DEFAULT_AMBIENT = '45, 212, 191';
export let artTint = true;
export let currentArtColor = null;
export const setArtColor = (c) => { currentArtColor = c; setAmbient(c); };
export const hexToRgb = (hex) => { const m = /^#?([0-9a-f]{6})$/i.exec(hex || ''); if (!m) return null; const n = parseInt(m[1], 16); return `${n >> 16}, ${(n >> 8) & 255}, ${n & 255}`; };

export function averageColor(img) {
  try {
    const c = document.createElement('canvas');
    c.width = c.height = 16;
    const g = c.getContext('2d');
    g.drawImage(img, 0, 0, 16, 16);
    const d = g.getImageData(0, 0, 16, 16).data;
    let r = 0, gg = 0, b = 0, n = 0;
    for (let i = 0; i < d.length; i += 4) {
      const mx = Math.max(d[i], d[i + 1], d[i + 2]), mn = Math.min(d[i], d[i + 1], d[i + 2]);
      if (mx < 30 || mx - mn < 20) continue; // skip very dark / grey pixels
      r += d[i]; gg += d[i + 1]; b += d[i + 2]; n++;
    }
    if (!n) return null;
    const [R, G, B] = [r / n, gg / n, b / n];
    const k = 220 / (Math.max(R, G, B) || 1); // normalise brightness
    return [R, G, B].map((v) => Math.round(Math.min(255, v * k))).join(', ');
  } catch (_) { return null; }
}
export const setAmbient = (rgb) => document.documentElement.style.setProperty('--ambient', (artTint && rgb) || DEFAULT_AMBIENT);

/** The empty media card. A function, not a constant: its texts are translated when the widget is built. */
export const mediaHtml = () => `
  <button class="m-swap" hidden aria-label="${t('w.mediaSwitch')}" title="${t('w.mediaSwitch')}" data-i18n-aria="w.mediaSwitch" data-i18n-title="w.mediaSwitch"><svg class="sw-pc" viewBox="0 0 24 24" aria-hidden="true"><path d="M3 5h18v11H3zm5 13h8v2H8z"/></svg><svg class="sw-ph" viewBox="0 0 24 24" aria-hidden="true"><path d="M8 2h8a2 2 0 0 1 2 2v16a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2zm4 17a1 1 0 1 0 0-2 1 1 0 0 0 0 2z"/></svg></button>
  <div class="m-top">
    <div class="art-wrap"><img class="art" alt=""><div class="art-ph">♪</div></div>
    <div class="m-text"><div class="m-app"><span class="m-source-icon" aria-hidden="true"></span><span class="m-app-name">Media</span></div><div class="m-title">${t('w.nothingPlaying')}</div><div class="m-artist">${t('w.startOnPc')}</div></div>
  </div>
  <div class="m-progress"><div class="bar" role="slider" tabindex="0" aria-label="Position" aria-valuemin="0"><div class="fill"></div><div class="scrub-tip" aria-hidden="true">0:00</div></div><div class="times"><span class="m-pos">0:00</span><span class="m-dur">0:00</span></div></div>
  <div class="m-controls">
    <button class="ic" data-media="prev" aria-label="Previous"><svg viewBox="0 0 24 24"><path d="M6 5h2v14H6zM20 5v14L9.5 12z"/></svg></button>
    <button class="ic play" data-media="playpause" aria-label="Play/Pause">
      <svg class="i-play" viewBox="0 0 24 24"><path d="M8 5v14l11-7z"/></svg>
      <svg class="i-pause" viewBox="0 0 24 24"><path d="M7 5h4v14H7zM13 5h4v14h-4z"/></svg>
    </button>
    <button class="ic" data-media="next" aria-label="Next"><svg viewBox="0 0 24 24"><path d="M16 5h2v14h-2zM4 5v14l10.5-7z"/></svg></button>
    <div class="vol">
      <button class="ic sm mute" aria-label="Mute">
        <svg class="i-vol" viewBox="0 0 24 24"><path d="M4 9v6h4l5 4V5L8 9zm11.5 3a4.5 4.5 0 0 0-2.5-4v8a4.5 4.5 0 0 0 2.5-4z"/></svg>
        <svg class="i-mute" viewBox="0 0 24 24"><path d="M4 9v6h4l5 4V5L8 9zm12.6 3 2.2-2.2-1.4-1.4-2.2 2.2-2.2-2.2-1.4 1.4 2.2 2.2-2.2 2.2 1.4 1.4 2.2-2.2 2.2 2.2 1.4-1.4z"/></svg>
      </button>
      <input type="range" class="volr" min="0" max="100" step="1" value="50"><span class="vol-val">--</span>
    </div>
  </div>
  <div class="offline-msg"><b data-i18n="panel.computerNotConnected">${t('panel.computerNotConnected')}</b>
    <span data-i18n="panel.offlineHelp">${t('panel.offlineHelp')}</span></div>`;

// ---------------------------------------------------------------- quotas
export const Q_STYLE = { antigravity: { color: '#38bdf8', logo: '✦' }, claude: { color: '#d97757', logo: '✳' }, codex: { color: '#e5e7eb', logo: '◎' }, cursor: { color: '#67e8f9', logo: '◆' }, grok: { color: '#f8fafc', logo: '✶' } };

export function fmtReset(ts) {
  if (!ts) return '';
  const d = new Date(ts);
  const hm = fmtHM(d);
  const day = d.toDateString() === new Date().toDateString() ? hm : d.toLocaleDateString(LOCALE, { weekday: 'short' }) + ' ' + hm;
  return `${day} · ${t('time.inDur', { dur: fmtDur(ts - Date.now()) })}`;
}

/** Compares the share of the quota used with the share of the window elapsed. */
export function paceInfo(l) {
  if (!l.resetsAt || !l.windowSec) return null;
  const win = l.windowSec * 1000;
  const left = l.resetsAt - Date.now();
  const elapsed = Math.min(1, Math.max(0, 1 - left / win));
  if (l.percent >= 100) return { elapsed, cls: 'over', text: t('pace.limitReached') };
  if (elapsed < 0.04 || l.percent < 1) return { elapsed, cls: 'calm', text: t('pace.plentyLeft') };
  const rate = l.percent / (elapsed * win);          // % per ms
  const msTo100 = (100 - l.percent) / rate;
  if (msTo100 < left) return { elapsed, cls: 'over', text: t('pace.fullIn', { dur: fmtDur(msTo100) }) };
  const diff = l.percent - elapsed * 100;
  if (diff > 10) return { elapsed, cls: 'fast', text: t('pace.ahead') };
  if (diff < -10) return { elapsed, cls: 'calm', text: t('pace.plentyLeft') };
  return { elapsed, cls: '', text: t('pace.onPace') };
}

// ---------------------------------------------------------------- sessions & GitHub
export const S_ORDER = { waiting: 0, failed: 1, busy: 2, shell: 3, completed: 4, stopped: 4, idle: 5, unknown: 6 };
export const prevStatus = new Map();
export let workLoaded = false;

/** Vibrates and shows a toast when a session finishes or starts waiting for input; the finish toast can be turned off. */
export function notifyTransitions(sessions) {
  let finished = 0;
  for (const s of sessions) {
    const before = prevStatus.get(s.id);
    if (workLoaded && before && before !== s.status) {
      if (s.status === 'waiting') {
        buzz('0,90,90,90,90,160');
        toast(s.waitingFor || t('panel.needsInput'), 'err', s.name);
      } else if (s.status === 'idle' && (before === 'busy' || before === 'shell')) {
        buzz('0,70,110,70');
        if (cfg.display?.finishToast !== false) toast(t('panel.sessionFinished', { name: s.name }), 'ok');
        finished++;
      }
      // WorkBuddy has no idle: its busy turn ends as completed, stopped or failed. A failed turn
      // reads as a failure (the error buzz and toast, shown like a waiting prompt even with the
      // finish toast off), and a feed that went quiet (unknown) says nothing: the row's STALE badge
      // shows it, and a lost feed is not a finished turn.
      else if (s.tool === 'workbuddy' && before === 'busy' && s.status === 'failed') {
        buzz('0,90,90,90,90,160');
        toast(t('sess.failed'), 'err', s.name);
      } else if (s.tool === 'workbuddy' && before === 'busy' && (s.status === 'completed' || s.status === 'stopped')) {
        buzz('0,70,110,70');
        if (cfg.display?.finishToast !== false) toast(t('panel.sessionFinished', { name: s.name }), 'ok');
        finished++;
      }
    }
    prevStatus.set(s.id, s.status);
  }
  if (finished > 0 && cfg.display?.finishSound) chime(cfg.display.finishSoundVolume ?? 70, true);
  workLoaded = true;
}

export function prRow(p, mine) {
  const row = h('div', 'gh-pr' + (p.draft ? ' draft' : ''));
  if (mine) {
    const ciMap = { SUCCESS: '✓', FAILURE: '✗', ERROR: '✗', PENDING: '●', EXPECTED: '●' };
    row.appendChild(h('span', 'ci ' + (p.ci || 'none'), ciMap[p.ci] || '–'));
  } else {
    row.appendChild(h('span', 'ci none', '◇'));
  }
  row.append(h('span', 'rp', `${p.repo.split('/')[1]}#${p.number}`), h('span', 'tt', p.title));
  if (mine && (p.review === 'APPROVED' || p.review === 'CHANGES_REQUESTED'))
    row.appendChild(h('span', 'rv ' + p.review, p.review === 'APPROVED' ? 'approved' : 'changes'));
  // a tap opens the pull request on the phone; only the app can (a browser panel has no bridge), and the address is
  // built by the app from the repository and number
  if (bridge?.openGitHubPullRequest && !PREVIEW && p.repo && p.number > 0) {
    const open = () => { haptic(); bridge.openGitHubPullRequest(p.repo, p.number); };
    row.classList.add('link');
    row.tabIndex = 0;
    row.setAttribute('role', 'button');
    row.addEventListener('click', open);
    row.addEventListener('keydown', (e) => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); open(); } });
  }
  return row;
}

// ---------------------------------------------------------------- processes: instance sheet
export function monogramColor(name) {
  let x = 0;
  for (const ch of name) x = (x * 31 + ch.charCodeAt(0)) % 360;
  return `hsl(${x} 70% 65%)`;
}

const ICON_CACHE = new Map();
const MAX_ICON_CACHE = 200;

/** Fills an icon box with the app icon, falling back to a coloured monogram. */
export function fillIcon(box, g) {
  box.replaceChildren();
  const cached = ICON_CACHE.get(g.name);
  if (cached) {
    box.textContent = '';
    box.style.background = 'transparent';
    box.appendChild(cached.cloneNode(true));
    return;
  }
  box.style.background = monogramColor(g.name);
  box.textContent = (g.title || g.name).charAt(0).toUpperCase();
  if (g.hasIcon !== false) {
    const img = new Image();
    img.onload = () => {
      if (ICON_CACHE.size >= MAX_ICON_CACHE) {
        const oldest = ICON_CACHE.keys().next().value;
        if (oldest !== undefined) {
          URL.revokeObjectURL(ICON_CACHE.get(oldest).src);
          ICON_CACHE.delete(oldest);
        }
      }
      // a second load of the same name may finish first: drop the entry it replaces with its blob URL
      const replaced = ICON_CACHE.get(g.name);
      if (replaced && replaced !== img) URL.revokeObjectURL(replaced.src);
      ICON_CACHE.set(g.name, img);
      box.textContent = '';
      box.style.background = 'transparent';
      box.appendChild(img);
    };
    img.onerror = () => { if (img.src.startsWith('blob:')) URL.revokeObjectURL(img.src); };
    // fetched with the panel header rather than as a plain <img>: otherwise any page in a widget's frame could load
    // the icon and tell from load or error whether a program runs on the computer
    fetch(`${API}/procs/icon?name=${encodeURIComponent(g.name)}`, { headers: PANEL_HEADERS })
      .then((r) => (r.ok ? r.blob() : null))
      .then((blob) => { if (blob) img.src = URL.createObjectURL(blob); })
      .catch(() => {});
  }
}

export let sheet = null;   // { group, detail, canKill }

/** Two-tap confirmation: the first tap arms the button, the second one runs the action. */
export function armButton(btn, armedText, action) {
  btn.addEventListener('click', (ev) => {
    ev.stopPropagation();
    if (btn.disabled) return;
    if (!btn.classList.contains('armed')) {
      haptic();
      btn.dataset.text = btn.textContent;
      btn.textContent = armedText;
      btn.classList.add('armed');
      clearTimeout(btn._t);
      btn._t = setTimeout(() => { btn.classList.remove('armed'); btn.textContent = btn.dataset.text; }, 3500);
      return;
    }
    clearTimeout(btn._t);
    btn.classList.remove('armed');
    action();
  });
}

export function openSheet(g, canKill) {
  sheet = { group: g, detail: null, canKill };
  fillIcon($('psIco'), g);
  $('psTitle').textContent = g.title;
  $('psSub').textContent = t('w.loading');
  $('psList').replaceChildren();
  $('pSheet').hidden = false;
  loadSheet();
}

export function closeSheet() {
  sheet = null;
  $('pSheet').hidden = true;
  closeSessionDetails();
}

/** The session details dialog (Sessions widget) closes like the other overlays: Back, idle return, page change. */
function closeSessionDetails() {
  const backdrop = document.querySelector('.session-backdrop');
  if (backdrop) backdrop.click(); // a click on the backdrop itself runs the dialog's own dismiss
  return !!backdrop;
}

export async function loadSheet() {
  if (!sheet) return;
  try {
    const d = await api('/procs/detail?name=' + encodeURIComponent(sheet.group.name));
    if (!sheet || d.name !== sheet.group.name) return;
    sheet.detail = d;
    renderSheet();
  } catch (_) {}
}

export function renderSheet() {
  const d = sheet.detail, canKill = sheet.canKill;
  const totalCpu = d.instances.reduce((a, i) => a + i.cpu, 0), totalMem = d.instances.reduce((a, i) => a + i.memMb, 0);
  const instLabel = t(d.instances.length === 1 ? 'panel.instanceOne' : 'panel.instanceMany', { n: d.instances.length });
  $('psSub').textContent = `${instLabel} · CPU ${totalCpu.toFixed(1)}% · ${fmtMem(totalMem)}` +
    (d.locked ? ` · ${t('panel.systemProcess')}` : !canKill ? ` · ${t('panel.endingDisabled')}` : '');
  const all = $('psAll');
  if (!all.classList.contains('armed')) all.textContent = d.instances.length > 1 ? t('panel.endAllN', { n: d.instances.length }) : t('panel.end');
  all.disabled = d.locked || !canKill || !d.instances.length;

  const list = $('psList');
  list.replaceChildren();
  if (!d.instances.length) { list.appendChild(h('div', 'empty', t('panel.noInstances'))); return; }
  for (const i of d.instances) {
    const primary = i.session ? '✳ ' + i.session : i.window || i.args || d.title;
    const secondary = [i.session ? i.args : i.window ? i.args : null,
      i.startedAt ? (Date.now() - i.startedAt < 60_000 ? t('panel.justStarted') : t('panel.startedAgo', { dur: shortDur(Date.now() - i.startedAt) })) : null]
      .filter(Boolean).join(' · ');
    const btn = h('button', 'ps-btn danger', t('panel.end'));
    btn.disabled = i.locked || !canKill;
    armButton(btn, t('panel.confirm'), () => killInstance(i, primary));
    list.appendChild(h('div', 'pi', h('span', 'pid', 'PID ' + i.pid),
      h('div', 'lbl', h('b', i.session ? 'sess' : '', primary), h('small', null, secondary)),
      h('div', 'num', h('b', null, i.cpu.toFixed(1) + '%'), h('br'), fmtMem(i.memMb)), btn));
  }
}

export async function postKill(query) {
  const r = await fetch(`${API}/procs/kill?${query}`, { method: 'POST', cache: 'no-store', headers: PANEL_HEADERS });
  return { ok: r.ok, body: await r.json().catch(() => ({})) };
}

export async function killInstance(i, label) {
  try {
    const { ok, body } = await postKill('pid=' + i.pid);
    ok ? toast(t('panel.endedPid', { label, pid: i.pid }), 'ok') : toast(body.error || t('panel.couldNotEnd'), 'err');
  } catch (_) { toast(t('panel.pcUnreachable'), 'err'); }
  setTimeout(() => { loadSheet(); loadProcs(); }, 500);
}

armButton($('psAll'), t('panel.tapToConfirm'), async () => {
  const g = sheet?.group;
  if (!g) return;
  try {
    const { ok, body } = await postKill('name=' + encodeURIComponent(g.name));
    if (ok) { toast(t('panel.endedGroup', { killed: body.killed, title: g.title }) + (body.failed ? t('panel.failedCount', { n: body.failed }) : ''), 'ok'); closeSheet(); }
    else toast(body.error || t('panel.couldNotEndThem'), 'err');
  } catch (_) { toast(t('panel.pcUnreachable'), 'err'); }
  setTimeout(loadProcs, 500);
});
$('psClose').addEventListener('click', () => { haptic(); closeSheet(); });

// ---------------------------------------------------------------- pushed data (webhook API)
export function applyPushChange(d) {
  if (!d || typeof d.version !== 'number') return;
  if (pushVersion !== null && d.version <= pushVersion) return;
  if (pushVersion === null || d.baseVersion !== pushVersion) { loadPush(); return; }
  if (d.clear === true) D.push = {};
  if (Array.isArray(d.remove)) for (const key of d.remove) if (typeof key === 'string') delete D.push[key];
  if (typeof d.key === 'string') {
    // an own entry even for "__proto__", which a plain assignment would turn into the object's prototype
    if (d.item && typeof d.item === 'object') Object.defineProperty(D.push, d.key, { value: d.item, enumerable: true, writable: true, configurable: true });
    else delete D.push[d.key];
  }
  pushVersion = d.version;
  emit('push');
}

/** Normalises whatever was pushed into { value, title, sub, unit, color, icon, progress, items, level }. */
export function pushView(item) {
  const d = item.data;
  const v = { at: item.at };
  if (Array.isArray(d)) v.items = d;
  else if (d !== null && typeof d === 'object') {
    v.value = d.value ?? d.state ?? d.status;
    v.title = d.title ?? d.label ?? d.name;
    v.sub = d.sub ?? d.subtitle ?? d.text ?? d.message;
    v.unit = d.unit;
    v.color = d.color;
    v.icon = d.icon;
    v.items = Array.isArray(d.items) ? d.items : undefined;
    v.level = d.level;
    if (typeof d.progress === 'number') v.progress = d.progress > 1 ? d.progress / 100 : d.progress;
    if (typeof d.min === 'number') v.min = d.min;
    if (typeof d.max === 'number') v.max = d.max;
    if (v.value === undefined && !v.items && v.sub === undefined) v.value = JSON.stringify(d);
  } else v.value = d;
  return v;
}

export function fmtValue(x) {
  if (typeof x === 'number') return Math.abs(x) >= 100 ? String(Math.round(x)) : String(Math.round(x * 10) / 10);
  if (typeof x === 'boolean') return x ? tp('On') : tp('Off');
  return x == null ? '—' : String(x);
}
export const LEVEL_COLOR = { ok: '#22c55e', success: '#22c55e', warn: '#f59e0b', warning: '#f59e0b', error: '#ef4444', fail: '#ef4444', failure: '#ef4444', info: '#60a5fa' };
export const levelOf = (v) => v.level || (typeof v.value === 'string' ? (/^(ok|pass(ed)?|success|green|up|online)$/i.test(v.value) ? 'ok'
  : /^(fail(ed|ure)?|error|red|down|offline|broken)$/i.test(v.value) ? 'error' : /^(running|pending|building|warn(ing)?|yellow)$/i.test(v.value) ? 'warn' : '') : '');

// ---------------------------------------------------------------- notifications (POST /api/notify)
export function handleNotify(d) {
  const level = d.level === 'error' ? 'err' : d.level === 'ok' || d.level === 'success' ? 'ok' : d.level === 'warn' ? 'warn' : '';
  if (d.wake && nightOn) { wakeUntil = Date.now() + 30_000; setNight(false); }
  undim();
  toast(d.text || '', level, d.title || '', d.seconds || 5);
  if (d.vibrate !== false) buzz(level === 'err' ? '0,90,90,90,90,160' : '0,70,110,70');
  D.notes.unshift({ title: d.title || '', text: d.text || '', level: d.level || 'info', at: Date.now() });
  D.notes = D.notes.slice(0, 30);
  store.set('notes', D.notes);
  emit('notes');
  // the webhook body is passed through as sent; like every other countdown, this one is 0-30 s (or the default)
  // only a number or a numeric string: Number() of an object such as {"toString":null} throws, which would stop the
  // events after this one from being handled
  const raw = d.countdown;
  const countdown = typeof raw === 'number' ? raw : typeof raw === 'string' && raw.trim() !== '' ? Number(raw) : NaN;
  if (d.page != null) requestPage({ page: d.page, name: d.title || null, countdown: Number.isFinite(countdown) ? Math.min(30, Math.max(0, countdown)) : undefined });
}

// ---------------------------------------------------------------- permission prompts (AI coding-agent hook → phone)
export let approvals = [];
export let approvalShown = null;

// A list request sent before the answer can land after it and hand back the already answered prompt, which would
// pop the card up again on its own and buzz. Ids answered from this phone are dropped from every later list.
const answered = new Set();
const answeredCap = 50;

// Ids whose answer is on its way to the agent. Tracked per id rather than as one flag because a list request can
// put a different prompt on screen while this one is still posting, and neither may unlock the other's buttons.
const submitting = new Set();

function stillOpen(items) {
  // a list request sent before a card expired can answer after the card was taken off: it must not come back
  return items.filter((x) => !answered.has(x.id) && !(typeof x.expiresAt === 'number' && x.expiresAt <= approvalNow()));
}

// The card's expiresAt is a timestamp of the agent's clock, so the countdown and the lock
// read the agent's now, not the phone's: the offset (agent now − phone now) from each list
// request turns the phone's own Date.now() into the agent's. A phone clock a minute fast
// would otherwise lock a card the agent still accepts, and one too slow would ring a card
// back that the agent has already let go.
let agentOffset = 0;
const approvalNow = () => Date.now() + agentOffset;

let approvalBusy = false;

export async function loadApprovals() {
  if (PREVIEW || approvalBusy) return; // a slow answer must not stack up with the next tick
  approvalBusy = true;
  try {
    // api() gives up after 2.5s by default: plenty for a tap, too little for a list request on a phone that
    // dozes, and the abort then looked exactly like a broken connection.
    // The offset is taken against the midpoint of send and receive: the
    // response's now is stamped on the agent somewhere in between, so
    // comparing it against the receive time alone would blame the whole
    // round trip on the phone's clock.
    const sentAt = Date.now();
    const res = await api('/approvals', 'GET', 8000);
    if (typeof res.now === 'number') agentOffset = res.now - (sentAt + Date.now()) / 2;
    approvals = stillOpen(res.items || []);
  } catch (e) {
    const msg = (e && e.message) || String(e);
    // Logged, never shown. The boot panel is for faults that need a new build; a list request that fails is
    // routine, and an agent that goes away stays unreachable until it is back, so a banner here would outlive the
    // outage it describes and teach the reader to ignore the box. The next tick and the live stream both retry.
    if (!/abort|timeout/i.test(msg)) console.warn('approvals: list request failed:', msg);
    return;
  } finally { approvalBusy = false; }
  renderApproval();
}

// Whether the approval card's detail is fully shown; the clamp resets with every new card.
let detailExpanded = false;

export function renderApproval() {
  const a = approvals[0];
  const box = $('approval');
  if (!a) { box.hidden = true; approvalShown = null; detailExpanded = false; stopAlwaysCountdown(); return; }
  if (approvalShown !== a.id) {
    approvalShown = a.id;
    // a high-risk card opens with the full command on screen: the
    // truncated text is exactly where a dangerous tail would hide
    detailExpanded = !!a.highRisk;
    clearConfirmAllow();
    $('apAllow').textContent = t('panel.allow');
    lastTouch = Date.now();
    undim();
    // before the night screen wakes: chime() keeps quiet at night, like the finish sound
    if (cfg.display?.approvalSound) chime(cfg.display.finishSoundVolume ?? 70);
    if (nightOn) { wakeUntil = Date.now() + 60_000; setNight(false); }
    buzz('0,120,80,120,80,240');
    // A prompt whose answer is still in flight comes back locked: it can be shown again while its own post runs.
    // The Send button and the typed draft belong to the previous question: this one starts clean.
    $('apAllow').disabled = $('apDeny').disabled = $('apAlways').disabled = $('apSkip').disabled = $('apCustomSend').disabled = submitting.has(a.id);
    $('apCustomText').value = '';
    renderChoices(a);
    // Allow always saves a pattern for the whole project: give the thumb ten seconds (as configured) before it can
    // be pressed by accident.
    const countdown = Math.max(0, Math.min(60, cfg.opencode?.alwaysCountdownSec ?? 10));
    if (countdown > 0 && a.kind !== 'question' && a.always) startAlwaysCountdown(countdown); else stopAlwaysCountdown();
  }
  // A question from Claude is answered at the PC (the terminal shows it); the phone only tells you it is waiting.
  // OpenCode questions carry their answers, so the phone can send the pick — or a typed answer when allowed.
  const asking = a.kind === 'question';
  const options = asking && Array.isArray(a.options) ? a.options : [];
  $('apAllow').hidden = $('apDeny').hidden = asking;
  // "Got it" is for questions answered at the PC (Claude's, or OpenCode forms with nothing to tap); a card that
  // carries its own answers answers them right here, so the extra button would only crowd the row.
  // A reply card (a finished Claude Code turn) keeps its text field and offers Done next to it, which ends the turn
  // at once instead of at the end of the countdown.
  const reply = asking && !!a.reply;
  $('apSkip').hidden = !asking || (!reply && (options.length > 0 || !!a.custom));
  // the key too, so a language change while the card is up keeps the right label
  $('apSkip').dataset.i18n = reply ? 'panel.done' : 'panel.gotIt';
  $('apSkip').textContent = t($('apSkip').dataset.i18n);
  // "Always allow" comes with OpenCode prompts (OpenCode saves the pattern for the project); the other agents have no
  // such answer and keep their two buttons. Three buttons are tighter: the countdown steps aside while the third shows.
  $('apAlways').hidden = asking || !a.always;
  box.classList.toggle('with-always', !asking && !!a.always);
  box.classList.toggle('with-choices', options.length > 0 || (asking && !!a.custom));
  $('apChoices').hidden = options.length === 0;
  $('apCustom').hidden = !(asking && a.custom);
  if (asking && a.custom) $('apCustomText').placeholder = t('panel.answerCustom');
  const source = a.source || 'AI agent';
  const sourceKind = /opencode/i.test(source) ? 'opencode' : /codex/i.test(source) ? 'codex' : /claude/i.test(source) ? 'claude' : 'agent';
  // the card wears the agent's own glyph: OpenCode's diamond (as on the sessions widget), Codex's circle, Claude's asterisk
  $('apLogo').textContent = sourceKind === 'opencode' ? '◈' : sourceKind === 'codex' ? '◎' : sourceKind === 'claude' ? '✳' : '◆';
  $('apLogo').className = `ap-logo ${sourceKind}`;
  $('apSource').textContent = source;
  $('apProject').textContent = a.project || a.session || '';
  // a long path keeps its end, which tells projects apart; the whole path is in the title
  $('apCwd').textContent = (a.cwd || '').length > 140 ? '…' + a.cwd.slice(-139) : (a.cwd || '');
  $('apCwd').title = a.cwd || '';
  $('apContextSep').hidden = !(a.cwd && (a.project || a.session));
  $('apCount').textContent = approvals.length > 1 ? t('panel.oneOfN', { n: approvals.length }) : '';
  $('apTool').textContent = a.tool;
  $('apDesc').textContent = a.description || '';
  // the agent judged this a high-risk write; the card says so before any
  // button is touched, so the second tap is a decision, not a surprise
  const risk = !a.kind || a.kind === 'permission' ? !!a.highRisk : false;
  $('apRisk').textContent = risk ? t('panel.highRisk') : '';
  $('apRisk').hidden = !risk;
  // the detail collapses to its first lines when it is long: the whole text is
  // already in a.detail, so expanding never calls the agent again. The cut ends with
  // "…", so a truncated command never reads as if it were the whole one.
  const detail = a.detail || '';
  const CLAMP_CHARS = 400;
  const longDetail = detail.length > CLAMP_CHARS || detail.split('\n').length > 6;
  const shown = detailExpanded ? detail : longDetail && !detailExpanded
    ? detail.split('\n').slice(0, 6).join('\n').slice(0, CLAMP_CHARS) + '…' : detail;
  $('apDetail').textContent = shown;
  $('apDetail').hidden = !a.detail;
  const toggle = $('apDetailToggle');
  toggle.hidden = !longDetail;
  if (!toggle.hidden) toggle.textContent = detailExpanded ? t('panel.showLess') : t('panel.showMore');
  // what Allow always would save for the project, so the card says what it agrees to from then on
  const pattern = !asking && a.always && a.alwaysPattern ? t('panel.alwaysSaves', { pattern: a.alwaysPattern }) : '';
  $('apPattern').textContent = pattern;
  $('apPattern').hidden = !pattern;
  box.hidden = false;
  tickApproval();
}

// Agent questions (OpenCode forms): one button per answer. Built only when the card changes, so the five-second list
// poll never rebuilds the buttons mid-tap or disturbs the typed answer.
function renderChoices(a) {
  const wrap = $('apChoices');
  const options = a.kind === 'question' && Array.isArray(a.options) ? a.options : [];
  wrap.replaceChildren(...options.map((o) => {
    const b = document.createElement('button');
    b.type = 'button';
    b.className = 'ap-opt';
    b.disabled = submitting.has(a.id);
    const label = document.createElement('b');
    label.textContent = o.label || o.value || '';
    b.appendChild(label);
    if (o.description) { const d = document.createElement('small'); d.textContent = o.description; b.appendChild(d); }
    b.addEventListener('click', () => decide('answer', o.value, o.label || o.value));
    return b;
  }));
}

// Allow always arms after the configured seconds (Settings › General › OpenCode prompts); the seconds show on the
// button itself. A stale countdown never unlocks a newer card (or one whose answer is on its way): every step
// re-checks which card is current.
let alwaysCountdown = null;

function startAlwaysCountdown(seconds) {
  stopAlwaysCountdown();
  const b = $('apAlways');
  const id = approvalShown;
  let left = seconds;
  b.disabled = true;
  b.textContent = `${t('panel.allowAlways')} · ${left}`;
  alwaysCountdown = setInterval(() => {
    left -= 1;
    if (left > 0 && approvalShown === id) { b.textContent = `${t('panel.allowAlways')} · ${left}`; return; }
    stopAlwaysCountdown();
    // an expired card stays locked: the card's own countdown has locked the
    // decisions, and this one must not re-enable its button after that
    if (approvals[0] && approvals[0].expiresAt <= approvalNow()) return;
    if (approvalShown === id && approvals[0] && approvals[0].id === id && !submitting.has(id)) {
      b.disabled = false;
      b.textContent = t('panel.allowAlways');
    }
  }, 1000);
}

function stopAlwaysCountdown() {
  if (alwaysCountdown !== null) { clearInterval(alwaysCountdown); alwaysCountdown = null; }
}

export function tickApproval() {
  const a = approvals[0];
  if (!a || $('approval').hidden) return;
  const left = a.expiresAt - approvalNow();
  // the seconds left on the card as mm:ss while the countdown runs; a prompt
  // that expires stops at 0:00 instead of counting into the negative
  const mmss = (ms) => {
    const s = Math.max(0, Math.ceil(ms / 1000));
    return Math.floor(s / 60) + ':' + String(s % 60).padStart(2, '0');
  };
  $('apTime').textContent = a.kind === 'question' ? (a.reply ? '' : t('panel.answerInTerminal'))
    : left > 0 ? t('panel.askedInTerminalIn', { time: mmss(left) })
    : t('panel.askingInTerminal');
  if (left <= 0 && !lockedCard()) {
    // expired: every button locks at once — an expired prompt must not be
    // answerable here, not even in the seconds before the card goes away
    lockApprovalCard();
    $('apTime').textContent = t('panel.askingInTerminal');
    // three seconds to read why the card went dark, then it leaves. The id is
    // captured: a newer card that arrives in those seconds must not be the
    // one shifted out, and the expired card must leave even if a newer one
    // now sits on top of the list.
    const expiredId = a.id;
    setTimeout(() => {
      const i = approvals.findIndex((x) => x.id === expiredId && x.expiresAt <= approvalNow());
      if (i >= 0) { approvals.splice(i, 1); renderApproval(); }
    }, 3000);
  }
}
setInterval(tickApproval, 1000);

// The card just expired: its buttons are locked by lockApprovalCard(), and a
// newer prompt (or a fresh list) must not stay locked because of it.
function lockedCard() {
  const b = $('apAllow');
  return b.disabled;
}

function lockApprovalCard() {
  $('apAllow').disabled = $('apDeny').disabled = $('apAlways').disabled = $('apSkip').disabled = $('apCustomSend').disabled = true;
  document.querySelectorAll('#apChoices .ap-opt').forEach((b) => { b.disabled = true; });
}

// The live stream reconnects every minute on Wi-Fi and starts at the agent's current sequence, so anything emitted
// while it was down is never replayed. An approval lost that way leaves the command waiting in the dark with nothing
// on screen, so ask for the list outright as well instead of relying on the event alone. Only while the panel is on
// screen: the answer is needed when someone is looking, and a phone in a pocket should not poll all night.
setInterval(() => { if (!PREVIEW && !idle()) loadApprovals(); }, 5000);

export async function decide(decision, value, label) {
  const a = approvals[0];
  if (!a || submitting.has(a.id)) return;
  haptic();
  submitting.add(a.id);
  $('apAllow').disabled = $('apDeny').disabled = $('apAlways').disabled = $('apSkip').disabled = $('apCustomSend').disabled = true;
  document.querySelectorAll('#apChoices .ap-opt').forEach((b) => { b.disabled = true; });
  let accepted = false;
  try {
    // an answer carries its value as a second parameter; allow / always / deny / skip are plain flags
    const q = value === undefined ? `decision=${decision}` : `decision=answer&value=${encodeURIComponent(value)}`;
    await api(`/approvals/${encodeURIComponent(a.id)}?${q}`, 'POST', 4000);
    accepted = true;
    if (decision === 'skip') { if (!a.reply) toast(t('panel.questionWaiting'), 'warn'); }
    else if (decision === 'answer') toast(t('panel.answered', { answer: label || value || '' }), 'ok');
    else toast(t(decision === 'allow' ? 'panel.allowedTool' : decision === 'always' ? 'panel.allowedAlways' : 'panel.deniedTool', { tool: a.tool }), decision === 'deny' ? 'err' : 'ok');
  } catch (_) { toast(t('panel.alreadyAnswered'), 'warn'); }
  finally { submitting.delete(a.id); }
  if (!accepted) {
    // The agent never took the answer, so the prompt is still live and the command is still blocked. Hiding it
    // here would leave nothing on screen while the computer waits; the buttons come back and the next list
    // request settles whether the prompt really is gone. Only for this prompt though: a list request may have
    // moved on to another approval while this one was in flight, and unlocking that one would let a second
    // answer go out for a prompt whose own post is still running. Allow always stays locked while its own
    // countdown for this card is still running — a failed post does not arm it early.
    if (approvals[0] && approvals[0].id === a.id) {
      const stillCounting = approvalShown === a.id && alwaysCountdown !== null;
      clearConfirmAllow();
      // an expired card stays dark: the agent refuses its answers, so
      // a failed post must not light the buttons back up. It still
      // schedules its own exit: tickApproval skips locked cards, so
      // without this the dark card would sit here until the next
      // successful list request lets it go.
      if (approvals[0].expiresAt <= approvalNow()) {
        const expiredId = a.id;
        setTimeout(() => {
          const i = approvals.findIndex((x) => x.id === expiredId && x.expiresAt <= approvalNow());
          if (i >= 0) { approvals.splice(i, 1); renderApproval(); }
        }, 3000);
        return;
      }
      $('apAllow').disabled = $('apDeny').disabled = $('apSkip').disabled = $('apCustomSend').disabled = false;
      $('apAllow').textContent = t('panel.allow');
      $('apAlways').disabled = stillCounting;
      document.querySelectorAll('#apChoices .ap-opt').forEach((b) => { b.disabled = false; });
    }
    return;
  }
  // The typed draft is cleared only while this card is still the one on screen: a late success (the post landed
  // after the user had moved on) must not wipe the next question's draft. A card change clears it in renderApproval.
  if (decision === 'answer' && approvals[0] && approvals[0].id === a.id) $('apCustomText').value = '';
  // the armed confirm belongs to the card on screen too: a late success must not cancel
  // the next card's timer and leave it armed with no way to fire
  if (approvalShown === a.id) clearConfirmAllow();
  answered.add(a.id);
  if (answered.size > answeredCap) answered.delete(answered.values().next().value);
  approvals = approvals.filter((x) => x.id !== a.id);
  renderApproval();
}
// A high-risk write (judged by the agent, the card only carries the flag) does
// not allow on the first tap: the tapped button becomes a "tap again to
// confirm" for a few seconds, and only a second tap on it sends the answer.
// The gate covers Allow and Always alike — a permanent rule deserves the same
// second look. Deny is never held back. The arm resets with every new card.
let confirmAllow = null; // the id of the button that is armed, or null

function armConfirmAllow(btnId) {
  clearConfirmAllow();
  const b = $(btnId);
  const id = approvalShown;
  let left = 5;
  b.textContent = `${t('panel.confirmAllow')} · ${left}`;
  confirmAllow = btnId;
  confirmAllowTimer = setInterval(() => {
    left -= 1;
    if (left > 0 && approvalShown === id) { b.textContent = `${t('panel.confirmAllow')} · ${left}`; return; }
    clearConfirmAllow(); // puts the plain label back on the button too
  }, 1000);
}

let confirmAllowTimer = null;

function clearConfirmAllow() {
  if (confirmAllowTimer !== null) { clearInterval(confirmAllowTimer); confirmAllowTimer = null; }
  // the plain label goes back on the armed button: the buttons are shared
  // between cards, and renderApproval only relabels Allow, so an armed
  // Always must not carry its "tap again" text over to the next card
  if (confirmAllow !== null)
    $(confirmAllow).textContent = t(confirmAllow === 'apAlways' ? 'panel.allowAlways' : 'panel.allow');
  confirmAllow = null;
}

// The tap that armed the confirm, so a double-tap cannot ride through it: two taps under
// 400 ms apart are one accidental double-click, not "tap, read, tap to confirm". The card
// stays armed and the second tap is ignored; a deliberate confirm comes after a pause.
let armedAt = 0;

// The second-tap gate for the two yes buttons: a high-risk card arms the
// tapped button on the first tap, and the second tap (after the pause)
// sends the decision. Decisions that are not held back pass straight through.
function confirmGate(btnId, decision) {
  const a = approvals[0];
  const risk = a && (a.kind === 'permission' || !a.kind) && !!a.highRisk;
  if (a && risk && confirmAllow === null && !submitting.has(a.id)) {
    armedAt = Date.now();
    armConfirmAllow(btnId);
    return;
  }
  if (a && risk && confirmAllow !== null && Date.now() - armedAt < 400) return; // a double-tap keeps the arm
  // armed on the other button: this tap starts its own gate cleanly
  if (a && risk && confirmAllow !== null && confirmAllow !== btnId) {
    clearConfirmAllow();
    armedAt = Date.now();
    armConfirmAllow(btnId);
    return;
  }
  decide(decision);
}

$('apAllow').addEventListener('click', () => confirmGate('apAllow', 'allow'));
$('apAlways').addEventListener('click', () => confirmGate('apAlways', 'always'));
$('apDeny').addEventListener('click', () => decide('deny'));
$('apSkip').addEventListener('click', () => decide('skip'));
// Expanding the detail only re-renders with what the card already carries.
$('apDetailToggle').addEventListener('click', () => { detailExpanded = !detailExpanded; haptic(); renderApproval(); });

function sendCustomAnswer() {
  const v = $('apCustomText').value.trim();
  if (v) decide('answer', v, v);
}
$('apCustomSend').addEventListener('click', sendCustomAnswer);
$('apCustomText').addEventListener('keydown', (e) => { if (e.key === 'Enter') { e.preventDefault(); sendCustomAnswer(); } });

export function handleEvent(e) {
  if (PREVIEW && (e.kind === 'goto' || e.kind === 'back' || e.kind === 'reload')) return; // the editor picks the page
  if (e.kind === 'approval' || e.kind === 'approval-done') loadApprovals();
  else if (e.kind === 'push' && e.data) applyPushChange(e.data);
  else if (e.kind === 'notify' && e.data) handleNotify(e.data);
  else if (e.kind === 'goto' && e.data) {
    // "next" and "prev" are relative: the panel alone knows which page it shows, so they step without a queue (#616).
    // They carry e.data.step, not e.data.page: a page id called "next" or "prev" must keep working through the queue.
    if (e.data.step === 'next' || e.data.step === 'prev') stepPage(e.data.step);
    else requestPage(e.data);
  }
  else if (e.kind === 'back' && e.data) requestBack(e.data.rule);
  else if (e.kind === 'refresh') { loadConfig(); loadQuotas(); loadLlamaSwap(); loadWork(); loadPush(); loadWeather(true); loadCalendar(); }
  else if (e.kind === 'reload') location.reload();
}

export const WIDGET_ICONS = { camera: '📹', dictate: '🎙️', spectrum: '📶', 'app-console': '🎛️', discord: '💬', 'discord-bar': '🔊', steam: '👥', 'steam-activity': '🔔', rules: '⚡', chargecare: '🔋', nextup: '⏭️', moon: '🌙', wordclock: '🔤', clock: '🕒', weather: '⛅', forecast: '🌦️', media: '🎵', lyrics: '🎤', stat: '📈', gauge: '⏲️', chart: '📊', meters: '💾', gpu: '🎮', quotas: '✳️', sessions: '🤖', 'llama-swap': '🦙',
  github: '🐙', processes: '⚙️', shortcuts: '🎛️', button: '🔘', worldclock: '🌍', calendar: '📅', pomodoro: '🍅', focushistory: '📈', countdown: '⏳', note: '📝', command: '💻',
  push: '📡', mqtt: '🛰️', inbox: '📬', label: '🔤', analog: '🕰️', progress: '📆', stopwatch: '⏱️', timer: '⏲️', counter: '🔢', breathe: '🫁', quote: '💬',
  checklist: '✅', battery: '🔋', topprocs: '🔥', quotaring: '🎯', volume: '🔊', sun: '🌅', air: '🍃', hackernews: '📰', hadash: '🏡', feeds: '🗞️', vikunja: '📋', glucose: '💧', photos: '🖼️', exchange: '💱', crypto: '🪙', image: '🖼️', pcswitch: '🖥️', pagebuttons: '🧭', 'plex-queue': '🎛️', 'plex-playlists': '🎶' };

// ================================================================= pages
export const pager = $('pager');
export let pages = [];       // enabled pages
export let mounted = [];     // { pi, def, inst, ctx, dirty }
export let layoutKey = '';
export let curPage = 0;
let lastHour12 = null;

export const isPortrait = () => window.innerHeight > window.innerWidth * 1.05;

// Settings › Display › More rows on a tablet. Off by default, so an arranged tablet keeps its 12 × 6 pages.
const gridOptions = () => ({ tabletRows: cfg.display?.tabletRows === true });

// ---- widgets load on demand: a page brings only the files of the widgets it shows (widget-files.js)
const widgetFileOf = new Map(Object.values(WIDGET_FILES).flatMap((f) => f.types.map((type) => [type, f])));
const widgetLoads = new Map(); // file -> its import; a file is asked for once, a failed one is not asked again
const widgetDone = new Set();  // files whose import finished, loaded or not
function loadWidgetFile(f) {
  if (!widgetLoads.has(f)) {
    widgetLoads.set(f, f.load().catch((e) => console.warn('a widget file did not load', e)).finally(() => widgetDone.add(f)));
  }
  return widgetLoads.get(f);
}
// the files still to load for these pages: their widgets and the cards inside their Smart Stacks
function widgetFilesFor(list) {
  const files = new Set();
  const want = (type) => { const f = widgetFileOf.get(type); if (f && !W[type] && !widgetDone.has(f)) files.add(f); };
  for (const p of list || []) for (const w of p.widgets || []) {
    want(w.type);
    if (w.type === 'stack') for (const item of parseWidgets(w.options?.widgets)) want(item.type);
  }
  return [...files];
}
/** Resolves once the widget files these pages need have loaded (or failed to). */
export const whenWidgetsReady = (list) => Promise.all(widgetFilesFor(list).map(loadWidgetFile));
/** Loads every widget file: for tests and tools that use W.<type> directly. */
export const loadAllWidgets = () => Promise.all(Object.values(WIDGET_FILES).map(loadWidgetFile));

function shownPages() {
  const enabled = (cfg.pages || []).filter((p) => p.enabled !== false && Array.isArray(p.widgets));
  return enabled.length ? enabled : FALLBACK_PAGES;
}

export function buildLayout() {
  const next = shownPages();
  // a widget whose file has not arrived yet would be left out: draw once the files are here (they are local, so it is quick)
  const need = widgetFilesFor(next);
  if (need.length) { Promise.all(need.map(loadWidgetFile)).then(() => buildLayout()); return; }
  const viewport = gridForViewport(window.innerWidth, window.innerHeight, gridOptions());
  const portrait = viewport.portrait;
  const designed = designGrid(window.innerWidth, window.innerHeight, gridOptions());
  document.documentElement.style.setProperty('--pb-cols', String(designed.cols));
  document.documentElement.style.setProperty('--pb-rows', String(designed.rows));
  const h12 = hour12();
  // the active language belongs in the key: the widgets render their texts once, when they are created; so does the
  // Home Assistant address, which the dashboard widget reads once
  const key = JSON.stringify([next, cfg.shortcuts, cfg.homeAssistant, cfg.display?.showSeconds, cfg.display?.hour12, h12, cfg.display?.appearance, viewport.cols, viewport.rows, designed.cols, designed.rows, portrait, I18n?.getLang()]);
  if (key === layoutKey) return;
  layoutKey = key;
  lastHour12 = h12;
  const prevId = pages[curPage]?.id;
  pages = next;
  for (const m of mounted) { try { m.inst.destroy?.(); } catch (_) {} }
  mounted = [];
  closeSheet();
  pager.replaceChildren();
  // the old layout's backgrounds are gone: release their pictures and stop their requests
  for (const bg of photoBg.values()) {
    for (const u of bg.urls) URL.revokeObjectURL(u);
    bg.inflight?.abort();
  }
  photoBg.clear();
  pages.forEach((p, pi) => {
    const grid = h('div', 'grid');
    const pageAppearance = PhoneBoxAppearance.resolve(cfg.display?.appearance, p.appearance);
    // Upright, pack only the widgets this screen's landscape grid shows, so a phone leaves out tablet-only rows
    // while a tablet held upright keeps them.
    // A page arranged for upright in the editor (Settings › Pages › Upright) keeps its own places there. One whose
    // widgets have no usable upright place (replaced from a template, say) packs automatically instead of drawing nothing.
    const own = portrait && p.upright === true && p.widgets.some((w) => W[w.type] && uprightPlace(w));
    const pl = portrait && !own ? portraitLayout(widgetsOnGrid(p.widgets, designed.cols, designed.rows), viewport.cols) : null;
    if (pl) { grid.style.gridTemplateColumns = `repeat(${viewport.cols}, minmax(0, 1fr))`; grid.style.gridTemplateRows = `repeat(${pl.rows}, minmax(0, 1fr))`; }
    if (own) { grid.style.gridTemplateColumns = `repeat(${UPRIGHT_COLS}, minmax(0, 1fr))`; grid.style.gridTemplateRows = `repeat(${UPRIGHT_ROWS}, minmax(0, 1fr))`; }
    let glass = false;
    for (const w of p.widgets) {
      const def = W[w.type];
      if (!def) continue;
      // not upright: the grid the CSS draws (--pb-rows), which on a nearly square screen can differ from the viewport's
      const at = own ? uprightPlace(w) : pl ? pl.pos.get(w) : placeWidget(w, designed.cols, designed.rows);
      if (!at) continue; // a widget on a tablet-only row stays off a phone, one left off the upright layout off that
      const box = h('div', `w w-${w.type}${def.bare ? ' bare' : ' card'}`);
      const appearance = PhoneBoxAppearance.resolve(cfg.display?.appearance, p.appearance, w.appearance);
      box.style.gridArea = `${at.y + 1} / ${at.x + 1} / span ${at.h} / span ${at.w}`;
      grid.appendChild(box);
      const ctx = { page: p, w, o: w.options || {}, box, appearance, at, reflow: () => reflowPage(pi) };
      let inst;
      try { inst = def.create(box, ctx) || {}; } catch (e) { box.replaceChildren(h('div', 'empty', `${w.type}: ${e.message}`)); inst = {}; }
      PhoneBoxAppearance.widget(box, appearance);
      if (appearance.style === 'glass') glass = true;
      mounted.push({ pi, def: inst.needs ? { ...def, needs: inst.needs, always: inst.always ?? def.always } : def, inst, ctx, dirty: true });
    }
    const sec = h('section', 'page', grid);
    // a page with a glass widget draws the glass mesh behind it (appearance.css); the other pages keep their background
    sec.classList.toggle('has-glass', glass);
    // a page's photo background (Settings › Pages): a dimmed picture from the Photo frame's folder behind the
    // widgets; the layers crossfade like the Photo frame widget does
    if (p.photoBg?.enabled) {
      const dim = Math.max(0, Math.min(90, +p.photoBg.dim ?? 45));
      const bg = h('div', 'page-bg');
      const imgs = [h('img', 'page-bg-img'), h('img', 'page-bg-img')];
      for (const im of imgs) { im.alt = ''; im.decoding = 'async'; }
      const shade = h('div', 'page-bg-dim');
      shade.style.setProperty('--pb-dim', String(dim / 100));
      bg.append(...imgs, shade);
      sec.prepend(bg);
      // the tick drives the slideshow: fetch the list, then a new picture every minute on this page only
      photoBg.set(p.id, { id: p.id, layer: imgs, front: 0, inflight: null, order: [], pos: 0, listAt: 0, nextAt: 0, every: 60_000, urls: new Set(), alive: true });
    }
    PhoneBoxAppearance.page(sec, grid, pageAppearance);
    PhoneBoxAppearance.pagePalette(sec, p.palette);
    sec.dataset.id = p.id;
    pager.appendChild(sec);
  });
  const idx = Math.max(0, pages.findIndex((p) => p.id === prevId));
  if (pagePaused && (pages.length < 2 || (pausedPageId && pages[idx]?.id !== pausedPageId))) {
    pagePaused = false;
    pausedPageId = null;
  }
  buildDots();
  curPage = -1;
  goPage(idx, true);
  requestAnimationFrame(() => setActive(true));
}

export function activeSet() { return new Set([curPage - 1, curPage, curPage + 1]); }
export const pageOf = (kind) => mounted.filter((m) => m.pi === curPage && m.def.needs.includes(kind)).length > 0;
export const anyNeeds = (kind) => mounted.some((m) => m.def.needs.includes(kind));

export function runUpdate(m, kind, background = false) {
  try { m.inst.update?.(kind, background); } catch (e) { console.warn(m.ctx.w.type, e); }
}

/** Delivers fresh data to the widgets on the visible pages; the others catch up when they come into view. */
export function emit(kind) {
  const act = activeSet();
  for (const m of mounted) {
    if (!m.def.needs.includes(kind)) continue;
    // alarms (timer, pomodoro) must go off on whatever page is showing, so those widgets get every tick
    if (act.has(m.pi)) runUpdate(m, kind);
    else if (m.def.always && kind === 'tick') runUpdate(m, kind, true);
    else m.dirty = true;
  }
}

export function setActive(all = false) {
  const act = activeSet();
  for (const m of mounted) {
    if ((m.dirty || all) && act.has(m.pi)) {
      m.dirty = false;
      for (const k of m.def.needs) runUpdate(m, k);
    }
  }
}

// ---------------------------------------------------------------- a page's photo background (Settings › Pages)
// One dimmed picture from the Photo frame's folder behind a page's widgets. Like the Photo frame widget it keeps
// its two layers crossfading and asks for the next picture on a timer; the only difference is that it is a layer of
// the page itself, so the tick drives it directly instead of a widget emitter.
const photoBg = new Map(); // page id -> { layer, front, inflight, nextAt, urls, alive }

function bgVisible(id) {
  // a neighbour page and the night screen keep ticking too: only the shown page may change its background
  return !nightOn && pages[curPage]?.id === id;
}

async function bgNext(st) {
  if (st.inflight || !st.order.length) return;
  const id = st.order[st.pos];
  st.pos = (st.pos + 1) % st.order.length;
  const ctl = new AbortController();
  const timer = setTimeout(() => ctl.abort(), 20_000);
  // aborting doesn't always settle a body that stalled half-way, so the read itself has a deadline that rejects
  let late;
  const deadline = new Promise((_, fail) => { late = setTimeout(() => fail(new Error('timeout')), 20_000); });
  deadline.catch(() => {});
  st.inflight = ctl;
  try {
    const r = await Promise.race([fetch(`${API}/photos/${encodeURIComponent(id)}`, { cache: 'no-store', headers: PANEL_HEADERS, signal: ctl.signal }), deadline]);
    if (!r.ok) throw new Error('HTTP ' + r.status);
    const url = URL.createObjectURL(await Promise.race([r.blob(), deadline]));
    if (!st.alive || ctl.signal.aborted) { URL.revokeObjectURL(url); return; }
    st.urls.add(url);
    const next = st.layer[1 - st.front], prev = st.layer[st.front];
    // the request stays in flight until the image has decoded, so a slow photo is never overtaken
    const ok = await new Promise((done) => {
      next.onload = () => done(true);
      next.onerror = () => done(false);
      ctl.signal.addEventListener('abort', () => done(false));
      next.src = url;
    });
    next.onload = next.onerror = null;
    // hidden while it loaded (another page or the night screen): drop it rather than change a hidden page
    if (!ok || !st.alive || ctl.signal.aborted || !bgVisible(st.id)) {
      if (next.src === url) next.removeAttribute('src');
      URL.revokeObjectURL(url); st.urls.delete(url);
      if (!ok) st.nextAt = Date.now() + 5000;
      return;
    }
    next.classList.add('on'); prev.classList.remove('on');
    st.front = 1 - st.front;
    const old = st.shown; st.shown = url;
    // the old image is released once the crossfade is over
    if (old) setTimeout(() => { if (st.urls.delete(old)) URL.revokeObjectURL(old); }, 1200);
  } catch (_) {
    st.nextAt = Date.now() + 5000; // a missing or slow photo: try the next one soon
  } finally { clearTimeout(timer); clearTimeout(late); st.inflight = null; }
}

function updatePhotoBg() {
  if (nightOn) return;
  for (const [id, st] of photoBg) {
    if (!st.alive || !bgVisible(id)) continue;
    const now = Date.now();
    if (!st.listAt || now - st.listAt > 10 * 60_000) st.listAt = now, st.order = [], st.pos = 0, bgLoadList(st);
    if (st.order.length && now >= st.nextAt) { st.nextAt = now + st.every; bgNext(st); }
  }
}

async function bgLoadList(st) {
  st.listAt = Date.now();
  try {
    const r = await api('/photos', 'GET', 10_000);
    if (!st.alive) return;
    if (r.scanning) { st.listAt = Date.now() - 9 * 60_000; return; } // ask again in a minute
    const list = Array.isArray(r.ids) ? r.ids : [];
    st.order = list; st.pos = 0;
    if (!list.length) st.listAt = Date.now() - 9 * 60_000; // nothing to show: ask again in a minute
  } catch (_) {
    st.listAt = Date.now() - 9 * 60_000; // offline: ask again in a minute
  }
}

// ---------------------------------------------------------------- navigation: swipe, dots, overview, volume keys, agent events
export let pagePaused = false;
let pausedPageId = null;
let pagePauseBtn = null;
let pageAllBtn = null;
let scrubFrom = null, scrubbed = false; // { x, id, at }: a press on the dots that may turn into a slide along them
let pageOverlayTimer = 0;

/** Builds an inline SVG element for the page pause toggle and center overlay. */
function makeSvg(cls, d) {
  const ns = 'http://www.w3.org/2000/svg';
  const svg = document.createElementNS(ns, 'svg');
  if (cls) svg.setAttribute('class', cls);
  svg.setAttribute('viewBox', '0 0 24 24');
  svg.setAttribute('aria-hidden', 'true');
  const path = document.createElementNS(ns, 'path');
  path.setAttribute('d', d);
  svg.appendChild(path);
  return svg;
}

/** Shows a 2-second centered pause or play overlay when page switching is toggled. */
export function showPagePauseFeedback(paused) {
  const overlay = $('pagePauseOverlay');
  if (!overlay) return;
  if (pageOverlayTimer) { clearTimeout(pageOverlayTimer); pageOverlayTimer = 0; }
  overlay.replaceChildren(h('div', 'rot-overlay-icon',
    makeSvg('', paused ? 'M6 5h4v14H6zM14 5h4v14h-4z' : 'M8 5v14l11-7z')));
  overlay.classList.remove('show');
  void overlay.offsetWidth;
  overlay.classList.add('show');
  pageOverlayTimer = setTimeout(() => {
    overlay.classList.remove('show');
    pageOverlayTimer = 0;
  }, 2000);
}

/** Syncs the #dots bar and .page-pause button state with `pagePaused`. */
export function syncPagePauseUi() {
  const dots = $('dots');
  if (dots) dots.classList.toggle('paused', pagePaused);
  if (pagePauseBtn) {
    pagePauseBtn.classList.toggle('on', pagePaused);
    pagePauseBtn.setAttribute('aria-label', t('panel.pagePause'));
    pagePauseBtn.setAttribute('aria-pressed', String(pagePaused));
    pagePauseBtn.title = pagePaused ? t('panel.pagePaused') : t('panel.pagePause');
  }
}

/** Sets whether automatic page switching (idle return and rules) is paused. */
export function setPagePaused(next, { feedback = false, resume = true } = {}) {
  const val = !!(next && pages.length >= 2);
  if (val === pagePaused) return pagePaused;
  pagePaused = val;
  pausedPageId = pagePaused ? (pages[curPage]?.id ?? null) : null;
  lastTouch = Date.now();
  syncPagePauseUi();
  if (feedback) {
    haptic();
    showPagePauseFeedback(pagePaused);
  }
  if (pagePaused && navQueue.length) navQueue = navQueue.filter((r) => r.kind !== 'home');
  // leaving the page by hand ends the pause, but a waiting rule moves only after that page change has landed: the
  // queue's own 250 ms timer picks it up, so a held rule records the page the user went to as the one to return to
  if (resume) pump();
  return pagePaused;
}

/** Toggles page-level switching pause with haptic and visual feedback. */
export function togglePagePaused() {
  if (pages.length < 2) return false;
  return setPagePaused(!pagePaused, { feedback: true });
}

export function buildDots() {
  const dots = $('dots');
  if (pages.length < 2) {
    pagePauseBtn = pageAllBtn = null;
    dots.replaceChildren();
    dots.classList.remove('paused');
    dots.hidden = true;
    return;
  }
  pagePauseBtn = h('button', 'page-pause',
    makeSvg('i-pause', 'M7 5h4v14H7zM13 5h4v14h-4z'),
    makeSvg('i-play', 'M8 5v14l11-7z'));
  pagePauseBtn.type = 'button';
  pagePauseBtn.addEventListener('click', (e) => {
    e.stopPropagation();
    if (scrubbed) { scrubbed = false; return; } // the touch that opened the page bar
    togglePagePaused();
  });
  // each dot is a finger-sized button that goes to its page; the dot itself stays the small <i> inside
  const dot = (p, i) => {
    const b = h('button', 'dot', h('i'), p.icon ? h('span', 'dot-ic', rich(p.icon)) : null, h('span', 'dot-nm', p.title || `${i + 1}`));
    b.type = 'button';
    b.dataset.i = i;
    b.setAttribute('aria-label', `${i + 1} · ${`${p.icon || ''} ${p.title || ''}`.trim()}`);
    return b;
  };
  pageAllBtn = h('button', 'page-all', makeSvg('i-all', 'M4 4h7v7H4zM13 4h7v7h-7zM4 13h7v7H4zM13 13h7v7h-7z'));
  pageAllBtn.type = 'button';
  pageAllBtn.title = t('panel.allPages');
  pageAllBtn.setAttribute('aria-label', t('panel.allPages'));
  pageAllBtn.addEventListener('click', (e) => {
    e.stopPropagation();
    if (scrubbed) { scrubbed = false; return; } // the touch that opened the page bar
    openOverview();
  });
  dots.style.setProperty('--n', pages.length);
  dots.replaceChildren(...pages.map(dot), pageAllBtn, pagePauseBtn);
  dots.hidden = false;
  syncPagePauseUi();
  fitPageBar();
}

/** A widget that hides itself (box.hidden, like the Discord bar outside a voice channel) gives its cells away: the
 *  widgets right below it whose columns lie within its own grow up into its rows; with none below, the ones right above
 *  grow down. Shown again, all go back to their own cells (every call starts again from each widget's own place). */
export function reflowPage(pi) {
  const items = mounted.filter((m) => m.pi === pi);
  const area = new Map(items.map((m) => [m, { ...m.ctx.at }]));
  const shown = items.filter((m) => !m.ctx.box.hidden);
  // A neighbour that grows can reach the next hidden widget (two hidden bars stacked above a widget), so the hidden
  // widgets are tried again until none is left or none moves.
  let left = items.filter((m) => m.ctx.box.hidden);
  for (let moved = true; moved && left.length;) {
    moved = false;
    left = left.filter((gone) => {
      const g = gone.ctx.at;
      const inside = (a) => a.x >= g.x && a.x + a.w <= g.x + g.w;
      const below = shown.filter((m) => inside(area.get(m)) && area.get(m).y === g.y + g.h);
      const above = shown.filter((m) => inside(area.get(m)) && area.get(m).y + area.get(m).h === g.y);
      for (const m of below.length ? below : above) {
        const a = area.get(m);
        if (below.length) a.y = g.y;
        a.h += g.h;
      }
      if (below.length || above.length) { moved = true; return false; }
      return true;
    });
  }
  for (const m of items) { const a = area.get(m); m.ctx.box.style.gridArea = `${a.y + 1} / ${a.x + 1} / span ${a.h} / span ${a.w}`; }
}

export function updateDots() {
  $('dots').querySelectorAll('i').forEach((d, i) => d.classList.toggle('on', i === curPage));
  $('dots').querySelectorAll('.dot').forEach((d, i) => d.classList.toggle('on', i === curPage));
}

export let snapTimer = 0;
/** The width of one page: the pager's, which a docked side page bar makes narrower than the window. */
const pageWidth = () => pager.clientWidth || window.innerWidth;
export function goPage(i, instant = false) {
  i = Math.max(0, Math.min(pages.length - 1, i));
  if (curPage >= 0 && i !== curPage && pagePaused) setPagePaused(false, { feedback: false, resume: false });
  if (!instant) { pager.scrollTo({ left: i * pageWidth(), behavior: 'smooth' }); return; }
  // scroll-snap-stop: always would stop a programmatic jump at the next page, so snapping is paused for the jump.
  pager.style.scrollSnapType = 'none';
  pager.scrollLeft = i * pageWidth();
  onScroll();
  clearTimeout(snapTimer);
  snapTimer = setTimeout(() => (pager.style.scrollSnapType = ''), 120);
}

export function gotoPageRef(ref) {
  const n = resolvePage(ref);
  if (n < 0) return -1;
  lastTouch = Date.now();
  goPage(n, Math.abs(n - curPage) > 1);
  return n;
}

/** The next or previous page from the computer (/api/goto/next, /api/goto/prev): the panel alone knows which page it
 *  shows, so the request carries no position of its own (#616). Like a swipe or an arrow key: it does not queue. */
export function stepPage(dir) {
  if (PREVIEW || pages.length < 2) return;
  lastTouch = Date.now();
  goPage(curPage + (dir === 'prev' ? -1 : 1), true);
}

let procsSort = 'cpu';
let procsSorter = null;

export function registerProcessesSorter(fn) {
  procsSorter = typeof fn === 'function' ? fn : null;
  if (procsSorter) procsSorter(procsSort);
}

export function currentProcessesSort() {
  return procsSort;
}

export function hasProcessesPage() {
  return resolvePage('procs') >= 0 || resolvePage('processes') >= 0
    || pages.some((p) => (p.widgets || []).some((w) => w.type === 'processes'));
}

export function gotoProcesses(sortTarget = 'cpu') {
  procsSort = sortTarget === 'mem' ? 'mem' : 'cpu';
  let idx = resolvePage('procs');
  if (idx < 0) idx = resolvePage('processes');
  if (idx < 0) idx = pages.findIndex((p) => (p.widgets || []).some((w) => w.type === 'processes'));
  if (idx >= 0) gotoPageRef(idx + 1);
  if (procsSorter) procsSorter(procsSort);
}

export const resolvePage = (ref) => {
  const n = typeof ref === 'number' ? ref - 1 : /^\d+$/.test(String(ref)) ? +ref - 1 : pages.findIndex((p) => p.id === ref || p.title.toLowerCase() === String(ref).toLowerCase());
  return n >= 0 && n < pages.length ? n : -1;
};
// this device's own home page (Settings › Phones) comes before the global one
export const homeIndex = () => { const id = cfg.homePage || cfg.display?.homePage; const i = id ? pages.findIndex((p) => p.id === id) : -1; return i >= 0 ? i : 0; };

// ================================================================= calm page switching
// Rules, webhooks and the idle return ask for a page instead of jumping to it. A request waits while you are using the
// panel and while the last automatic switch is recent, then counts down on screen ("Switching to AI in 3…") so it can be
// stopped, and fades over. Requests that come one after another are merged: the highest priority goes first, a rule
// that ends before its turn is dropped, and a page that a rule holds is not taken over by a lower rule while it lasts.
// A rule that holds its page "while active" keeps it (no idle return, up to display.holdMaxMin); when the rule ends the
// panel goes back to the page it came from, unless you moved on yourself in the meantime.
export let ruleHold = null;   // { rule, name, page, from, at, priority }
export let navQueue = [];     // { kind: 'goto' | 'back' | 'home', rule, name, detail, page, hold, priority, countdown, at }
let navCount = null;          // { req, until, total }
let navTimer = 0;
let lastAutoSwitch = 0;
let lastNav = 0;              // last automatic switch (for the idle timer)
const dsp = () => cfg.display || {};
const pageLabel = (i) => { const p = pages[i]; return p ? `${p.icon || ''} ${p.title}`.trim() : ''; };

export function requestPage(d) {
  if (PREVIEW) return;
  const page = resolvePage(d.page);
  if (page < 0) return;
  const rule = d.rule || null;
  if (rule) {
    // the rule ended and came back before its "back" ran: just stay
    const back = navQueue.find((r) => r.kind === 'back' && r.rule === rule);
    navQueue = navQueue.filter((r) => r.rule !== rule);
    if (back && ruleHold?.rule === rule && curPage === ruleHold.page) { ruleHold.at = Date.now(); return pump(); }
  }
  navQueue.push({ kind: 'goto', rule, name: d.name || null, detail: d.detail || '', page, hold: !!(d.hold && rule),
    priority: d.priority ?? 5, countdown: d.countdown, at: Date.now() });
  soon();
}

// events that arrive together (several rules at once) are looked at together, a moment later
function soon() { if (!navTimer) navTimer = setInterval(pump, 250); }

export function requestBack(rule) {
  if (PREVIEW || !rule) return;
  // the rule ended before its turn: nothing to undo
  const queued = navQueue.findIndex((r) => r.kind === 'goto' && r.rule === rule);
  if (queued >= 0) { navQueue.splice(queued, 1); return pump(); }
  if (!ruleHold || ruleHold.rule !== rule || navQueue.some((r) => r.kind === 'back' && r.rule === rule)) return;
  navQueue.push({ kind: 'back', rule, name: ruleHold.name, page: ruleHold.from, priority: ruleHold.priority, at: Date.now() });
  soon();
}

/** Seconds of no touch after which this page goes home (0 = stay). */
const idleLimit = () => pages[curPage]?.idleSec ?? dsp().idleReturnSec ?? 90;
function idleDue() {
  if (pagePaused) return false;
  const idle = idleLimit();
  if (!(idle > 0)) return false;
  const maxHold = (dsp().holdMaxMin ?? 30) * 60_000;
  const held = ruleHold && curPage === ruleHold.page && (!maxHold || Date.now() - ruleHold.at < maxHold);
  return !held && Date.now() - Math.max(lastTouch, lastNav) > idle * 1000
    && (curPage !== homeIndex() || !!sheet || !$('overview').hidden);
}

function softGo(i) {
  if (i === curPage) return;
  if (Math.abs(i - curPage) === 1) { goPage(i); return; }
  pager.classList.add('fade');
  const pausedBefore = pagePaused; // the Back key goes home through here while paused, and that must still work
  setTimeout(() => {
    pager.classList.remove('fade');
    if (pagePaused && !pausedBefore) return; // paused during the fade: this automatic switch is dropped
    goPage(i, true);
  }, 320);
}

function perform(req) {
  navQueue = navQueue.filter((r) => r !== req);
  navCount = null;
  if (req.kind === 'goto') {
    // a rule taking over another rule's page inherits where that one came from
    const from = ruleHold && curPage === ruleHold.page ? ruleHold.from : curPage;
    navQueue = navQueue.filter((r) => r.kind !== 'back'); // whatever was going back is replaced by this
    if (req.hold) ruleHold = { rule: req.rule, name: req.name, page: req.page, from, at: Date.now(), priority: req.priority };
    else if (ruleHold && req.page !== ruleHold.page) ruleHold = null;
    softGo(req.page);
  } else if (req.kind === 'back') {
    const h = ruleHold;
    ruleHold = null;
    if (h && curPage === h.page && h.from !== h.page) softGo(h.from);
  } else {
    ruleHold = null;
    closeSheet(); closeOverview();
    softGo(homeIndex());
  }
  if (req.kind !== 'home') lastAutoSwitch = Date.now();
  lastNav = Date.now();
  renderNav();
  if (navQueue.length) setTimeout(pump, 0);
}

/** Drops a request (the Stay button). A dropped rule page also gives up its "back". */
function dismiss(req) {
  haptic();
  navQueue = navQueue.filter((r) => r !== req);
  if (req.kind === 'home') lastTouch = Date.now();
  // staying after a rule ended ends its hold, or the list of active rules (applyState) would ask to go back again
  if (req.kind === 'back' && ruleHold?.rule === req.rule) ruleHold = null;
  navCount = null;
  pump();
}

function nextRequest() {
  const hold = ruleHold && curPage === ruleHold.page ? ruleHold : null;
  // the rule ended after you moved on: its hold is over, so coming back to that page later does not undo it
  if (ruleHold && !hold && navQueue.some((r) => r.kind === 'back' && r.rule === ruleHold.rule)) ruleHold = null;
  navQueue = navQueue.filter((r) => (r.kind === 'back' ? hold && hold.rule === r.rule : r.kind === 'home' ? idleDue() : true));
  // already there: a rule just takes the page over
  for (const r of navQueue.filter((r) => r.kind === 'goto' && r.page === curPage)) {
    if (r.hold && (!hold || r.priority >= hold.priority)) ruleHold = { rule: r.rule, name: r.name, page: r.page, from: hold ? hold.from : curPage, at: Date.now(), priority: r.priority };
    navQueue = navQueue.filter((x) => x !== r);
  }
  const ending = hold && navQueue.some((r) => r.kind === 'back' && r.rule === hold.rule);
  const blocked = (r) => r.kind === 'goto' && hold && !ending && r.priority < hold.priority;
  const order = { goto: 0, back: 1, home: 2 };
  return navQueue.filter((r) => !blocked(r)).sort((a, b) => order[a.kind] - order[b.kind] || b.priority - a.priority || a.at - b.at)[0] || null;
}

/** Why a request has to wait, or '' when it may go. */
function waitReason(req) {
  if (!$('approval').hidden) return 'after the permission prompt';
  if (req.kind === 'home') return '';
  if (pagePaused) return t('panel.pagePausedWait');
  const grace = (dsp().touchGraceSec ?? 20) * 1000;
  if (Date.now() - lastUserTouch < grace) return 'waits until you are done';
  if (sheet || !$('overview').hidden) return 'waits until you are done';
  const dwell = (dsp().minDwellSec ?? 15) * 1000 - (Date.now() - lastAutoSwitch);
  if (dwell > 0) return `in ${Math.ceil(dwell / 1000)} s`;
  return '';
}

export function pump() {
  const req = nextRequest();
  if (!req) { navCount = null; renderNav(); clearInterval(navTimer); navTimer = 0; return; }
  if (!navTimer) navTimer = setInterval(pump, 250);
  const why = waitReason(req);
  if (why) { navCount = null; renderNav(req, why); return; }
  const seconds = nightOn ? 0 : req.countdown ?? dsp().switchCountdownSec ?? 3;
  if (!navCount || navCount.req !== req) {
    if (seconds <= 0) return perform(req);
    navCount = { req, until: Date.now() + seconds * 1000, total: seconds };
    buzz('0,40');
  }
  if (Date.now() >= navCount.until) return perform(req);
  renderNav(req);
}

let navShown = null;
let navWoken = null; // the waiting request or the countdown that last brightened a dimmed panel
function renderNav(req = null, why = '') {
  const card = $('navCard'), chip = $('navChip');
  if (!req) { card.classList.remove('on'); chip.classList.remove('on'); navShown = null; navWoken = null; return; }
  // a new waiting request or countdown must not be hidden under the dark layer; this runs every 250 ms while one
  // waits, so only its first appearance counts, or the panel would never dim behind a request that keeps waiting
  const wakeKey = why ? req : navCount;
  if (wakeKey !== navWoken) { navWoken = wakeKey; undim(); }
  const name = req.name || (req.kind === 'home' ? t('panel.nobodyAround') : req.kind === 'back' ? t('panel.done') : t('panel.pageSwitch'));
  const target = req.kind === 'home' ? pageLabel(homeIndex()) : pageLabel(req.page);
  const more = navQueue.length > 1 ? ` +${navQueue.length - 1}` : '';
  if (why) {
    card.classList.remove('on');
    chip.classList.add('on');
    navShown = null;
    $('ncText').replaceChildren(rich(`${name} → ${target}${more}`));
    $('ncWhy').textContent = why;
    $('ncGo').onclick = () => { haptic(); perform(req); };
    $('ncX').onclick = () => dismiss(req);
    return;
  }
  chip.classList.remove('on');
  if (navShown !== navCount) {
    navShown = navCount;
    $('nvName').textContent = name;
    $('nvLine').replaceChildren(rich(req.kind === 'goto' ? t('panel.switchingTo', { target }) : t('panel.backTo', { target })));
    $('nvDetail').textContent = req.detail && req.detail !== 'test' ? req.detail : more ? t('panel.moreWaiting', { n: navQueue.length - 1 }) : '';
    const ring = $('nvRing');
    ring.style.animation = 'none';
    void ring.getBoundingClientRect();
    ring.style.animation = `nav-ring ${Math.max(0.1, (navCount.until - Date.now()) / 1000)}s linear forwards`;
    $('nvStay').onclick = () => dismiss(req);
    $('nvGo').onclick = () => { haptic(); perform(req); };
    card.classList.add('on');
  }
  $('nvNum').textContent = Math.max(1, Math.ceil((navCount.until - Date.now()) / 1000));
}

/** Overview: pause the agent's rules for an hour, or resume them. */
export async function toggleRulesPause() {
  haptic();
  const paused = rulesPaused && rulesPaused > Date.now();
  try {
    const r = await api(`/rules/pause?minutes=${paused ? 0 : 60}`, 'POST', 4000);
    rulesPaused = r.pausedUntil || null;
    if (rulesPaused) navQueue = navQueue.filter((x) => x.kind !== 'goto' || !x.rule);
    toast(rulesPaused ? t('panel.rulesPausedToast') : t('panel.rulesResumedToast'), 'ok');
  } catch (_) { toast(t('panel.pcNoAnswer'), 'warn'); }
  renderRulesBtn();
}
export function renderRulesBtn() {
  const b = $('ovRules');
  if (!b) return;
  const paused = rulesPaused && rulesPaused > Date.now();
  b.hidden = PREVIEW || !online;
  b.classList.toggle('on', !!paused);
  b.replaceChildren(icon(paused ? 'play' : 'pause', 'm'), paused ? t('panel.rulesPausedUntil', { time: fmtHM(new Date(rulesPaused)) }) : t('panel.pauseRules1h'));
}

export let titleTimer = 0;
/** Shows page i's number, icon and title at the top: until hidden (hold) or for 900 ms. -1 hides it. */
function showPageName(i, hold = false) {
  const el = $('ptitle');
  clearTimeout(titleTimer);
  const p = pages[i];
  if (!p || pages.length < 2) { el.classList.remove('on'); return; }
  el.replaceChildren(rich(`${p.icon || ''} ${p.title}`.trim()));
  el.classList.add('on');
  if (!hold) titleTimer = setTimeout(() => el.classList.remove('on'), 900);
}
export function flashTitle() {
  if (scrubFrom?.at != null) return; // the slide along the dots names the page under the finger
  showPageName(curPage);
}

export function onScroll() {
  const p = Math.round(pager.scrollLeft / pageWidth());
  if (p === curPage) return;
  const prev = curPage;
  curPage = p;
  const palette = pages[p]?.palette || {};
  const safeColor = value => typeof value === 'string' && /^#[0-9a-f]{6}$/i.test(value) ? value : '';
  for (const id of ['dots', 'ptitle']) {
    const el = $(id); if (!el) continue;
    el.style.backgroundColor = safeColor(palette.headerBackground);
    el.style.color = safeColor(palette.text);
  }
  if (prev >= 0 && pagePaused) setPagePaused(false, { feedback: false, resume: false });
  updateDots();
  flashTitle();
  setActive();
  if (sheet) closeSheet();
  if (pageOf('procs')) loadProcs();
  watchMedia(true);
}
pager.addEventListener('scroll', onScroll, { passive: true });

export function openOverview() {
  haptic();
  const ov = $('overview');
  const tile = (p, i) => {
    const g = designGrid(window.innerWidth, window.innerHeight, gridOptions());
    const map = h('div', 'ov-map', p.widgets.flatMap((w) => {
      const at = placeWidget(w, g.cols, g.rows);
      if (!at) return [];
      const b = h('span', null, emo(WIDGET_ICONS[w.type] || '◻'));
      b.style.gridArea = `${at.y + 1} / ${at.x + 1} / span ${at.h} / span ${at.w}`;
      return [b];
    }));
    // Tracks follow the same grid as the icons, even when the page layout was not rebuilt after a resize.
    map.style.gridTemplateColumns = `repeat(${g.cols}, 1fr)`;
    map.style.gridTemplateRows = `repeat(${g.rows}, 1fr)`;
    const t = h('button', 'ov-tile' + (i === curPage ? ' on' : ''), map, h('div', 'ov-name', h('b', null, `${i + 1}`), rich(` ${p.icon || ''} ${p.title}`)));
    t.addEventListener('click', (e) => { e.stopPropagation(); haptic(); closeOverview(); goPage(i, true); });
    return t;
  };
  $('ovGrid').replaceChildren(...pages.map(tile));
  renderRulesBtn();
  // the phone's own Phone bridge screen (clipboard sharing with a Mac): only inside the Android app, and only when the agent
  // says it has a bridge (macOS). A Windows or Linux agent, or one from before the bridge, sends no such flag: no button.
  const ob = $('ovBridge');
  ob.hidden = PREVIEW || !bridge?.openBridge || cfg.bridge?.supported !== true;
  ob.replaceChildren(icon('smartphone', 'm'), t('s.bridge.title'));
  // several paired computers: switch between them here (a USB cable always wins)
  const pcs = pairedPcs();
  $('ovPcs').replaceChildren(...(pcs.length > 1 ? pcs.map((pc) => {
    const b = h('button', 'ov-pc' + (pc.active ? ' on' : ''), icon('monitor', 'm'), pc.name || t('panel.computer'));
    b.addEventListener('click', (e) => { e.stopPropagation(); switchPc(pc); });
    return b;
  }) : []));
  $('ovGrid').style.setProperty('--n', Math.min(4, Math.ceil(Math.sqrt(pages.length * 1.6))));
  ov.hidden = false;
}
window.openOverview = openOverview;

/** The computers this phone is paired with over Wi-Fi: [{ id, name, active }] (empty outside the app). */
export function pairedPcs() {
  try { return bridge?.pcs ? JSON.parse(bridge.pcs()) : []; } catch (_) { return []; }
}
/** Makes another paired computer the one used over Wi-Fi; the app then reloads the panel from it. */
export function switchPc(pc) {
  if (!pc || pc.active || !bridge?.selectPc) return;
  haptic(); toast(t('panel.switchingPc', { name: pc.name || t('panel.otherComputer') }));
  setTimeout(() => bridge.selectPc(pc.id), 300);
}
export function closeOverview() { $('overview').hidden = true; }
$('overview').addEventListener('click', closeOverview);
$('ovRules').addEventListener('click', (e) => { e.stopPropagation(); toggleRulesPause(); });
$('ovBridge').addEventListener('click', (e) => { e.stopPropagation(); haptic(); closeOverview(); bridge?.openBridge?.(); });

let dotsHoldTimer = 0, dotsHoldStart = null, heldDots = false;
// ---- the page bar: the dots shown as buttons with each page's icon and name (Settings › Display › Page navigation)
/** dots (default), auto (a bar while the dots are being used), bar (always, with its own space) or hidden (none). */
export const pageBarMode = () => (['auto', 'bar', 'hidden'].includes(cfg.display?.pageBar) ? cfg.display.pageBar : 'dots');
const pageBarSide = () => (['left', 'right'].includes(cfg.display?.pageBarSide) ? cfg.display.pageBarSide : 'bottom');
let pageBarKey = '', pageBarTimer = 0, pageBarOpen = false;
/** In "auto" mode, opens the bar and closes it again 5 s after the last touch on it. */
function showPageBar() {
  pageBarOpen = true;
  applyPageBar();
  clearTimeout(pageBarTimer);
  const close = () => {
    if (scrubFrom) { pageBarTimer = setTimeout(close, 1000); return; } // not while a finger slides along it
    pageBarOpen = false;
    applyPageBar();
  };
  pageBarTimer = setTimeout(close, 5000);
}
export function applyPageBar() {
  const mode = pageBarMode(), side = pageBarSide();
  const docked = mode === 'bar' && pages.length > 1;
  const shown = docked || (mode === 'auto' && pageBarOpen);
  const key = `${mode}|${side}|${docked}|${shown}`;
  if (key === pageBarKey) return;
  const [wasMode, wasSide, wasDocked] = pageBarKey.split('|');
  const reflow = (wasDocked === 'true') !== docked || (docked && (wasMode !== mode || wasSide !== side));
  pageBarKey = key;
  const b = document.body.classList;
  b.toggle('pagebar-docked', docked);
  b.toggle('dots-hidden', mode === 'hidden'); // swipes, the volume keys and a long press on an empty spot still work (#475)
  b.toggle('pagebar-left', side === 'left');
  b.toggle('pagebar-right', side === 'right');
  $('dots').classList.toggle('pagebar', shown);
  $('dots').classList.toggle('pb-vertical', shown && side !== 'bottom');
  // a docked bar changes the size of the pages: keep the current one in place
  if (reflow) requestAnimationFrame(() => goPage(curPage, true));
  fitPageBar();
}
/** Adds .pb-tight when a bottom/top page bar does not fit the screen, so only the current page keeps its name (#553). */
export function fitPageBar() {
  const d = $('dots');
  d.classList.remove('pb-tight'); // measure with every name showing
  if (!d.classList.contains('pagebar') || d.classList.contains('pb-vertical')) return;
  // the buttons shrink before the bar overflows, so a name cut short ("首", "播…") is the sign that it does not fit
  const cut = [...d.querySelectorAll('.dot-nm')].some((n) => n.scrollWidth > n.clientWidth);
  if (cut || d.scrollWidth > d.clientWidth) d.classList.add('pb-tight');
}
/** Whether the dots show as a page bar down the left or right edge (slides then go up and down). */
const barVertical = () => $('dots').classList.contains('pagebar') && $('dots').classList.contains('pb-vertical');
/** Where a pointer is along the bar, and across it. */
const along = (e) => (barVertical() ? e.clientY : e.clientX);
const across = (e) => (barVertical() ? e.clientX : e.clientY);
/** The page whose dot is nearest to position a along the bar. */
function dotAt(a) {
  const v = barVertical();
  let best = 0, gap = Infinity;
  $('dots').querySelectorAll('.dot').forEach((d, i) => {
    const r = d.getBoundingClientRect();
    const dist = v ? Math.abs(a - (r.top + r.height / 2)) : Math.abs(a - (r.left + r.width / 2));
    if (dist < gap) { gap = dist; best = i; }
  });
  return best;
}
/** Ends a slide along the dots: no dot is aimed at any more, and the page name fades. */
function endScrub() {
  if (!scrubFrom) return;
  const was = scrubFrom.at;
  scrubFrom = null;
  $('dots').querySelectorAll('.dot.aim').forEach((d) => d.classList.remove('aim'));
  if (was !== null) showPageName(-1);
}
/** Cancels any pending long-press hold timer on the #dots bar. */
function clearDotsHold() {
  if (dotsHoldTimer) { clearTimeout(dotsHoldTimer); dotsHoldTimer = 0; }
  dotsHoldStart = null;
}
$('dots').addEventListener('pointerdown', (e) => {
  heldDots = false;
  scrubbed = false;
  clearDotsHold();
  if (pages.length < 2 || dimmed || document.body.classList.contains('waking')) return;
  if (pageBarMode() === 'auto') {
    const opening = !$('dots').classList.contains('pagebar');
    showPageBar();
    if (opening) { scrubbed = true; return; } // this touch only opens the bar
  }
  if (e.pointerType === 'mouse' && e.button !== 0) return;
  if (e.target.closest('.page-pause, .page-all')) return;
  dotsHoldStart = [e.clientX, e.clientY];
  scrubFrom = { a: along(e), c: across(e), id: e.pointerId, at: null };
  dotsHoldTimer = setTimeout(() => {
    dotsHoldTimer = 0;
    dotsHoldStart = null;
    heldDots = true;
    togglePagePaused();
  }, 450);
});
$('dots').addEventListener('pointermove', (e) => {
  if (dotsHoldStart && Math.hypot(e.clientX - dotsHoldStart[0], e.clientY - dotsHoldStart[1]) > 10) clearDotsHold();
  // sliding along the dots scrubs through the pages: the page under the finger is named, and opened on release
  if (!scrubFrom || e.pointerId !== scrubFrom.id) return;
  if (e.pointerType === 'mouse' && e.buttons === 0) { endScrub(); return; } // released outside the bar
  if (scrubFrom.at === null) {
    // a touch keeps its target while it moves, so a press that went up or down off the bar is ended here
    if (Math.abs(across(e) - scrubFrom.c) > 24) { scrubFrom = null; return; }
    if (Math.abs(along(e) - scrubFrom.a) <= 10) return;
    try { $('dots').setPointerCapture(e.pointerId); } catch (_) {}
  }
  // a slide that wanders far up or down off the bar is called off: nothing opens when the finger lifts
  if (Math.abs(across(e) - scrubFrom.c) > 60) { endScrub(); scrubbed = true; return; }
  const at = dotAt(along(e));
  if (at === scrubFrom.at) return;
  scrubFrom.at = at;
  $('dots').querySelectorAll('.dot').forEach((d, i) => d.classList.toggle('aim', i === at));
  $('dots').querySelectorAll('.dot')[at]?.scrollIntoView?.({ block: 'nearest', inline: 'nearest' }); // a bar with more pages than fit
  showPageName(at, true);
  haptic();
});
$('dots').addEventListener('pointerup', (e) => {
  if (!scrubFrom || e.pointerId !== scrubFrom.id) return;
  const at = scrubFrom.at;
  endScrub();
  if (at === null) return;
  scrubbed = true; // the click that follows a scrub opens nothing
  setTimeout(() => { scrubbed = false; }, 0);
  if (at !== curPage) goPage(at, true);
  else flashTitle();
});
$('dots').addEventListener('pointercancel', endScrub);
// a press that leaves the bar before it became a slide is over (its release happens elsewhere)
$('dots').addEventListener('pointerleave', (e) => { if (scrubFrom && e.pointerId === scrubFrom.id && scrubFrom.at === null) scrubFrom = null; });
['pointerup', 'pointercancel', 'pointerleave'].forEach((ev) => $('dots').addEventListener(ev, clearDotsHold));
window.addEventListener('blur', clearDotsHold);
$('dots').addEventListener('click', (e) => {
  if (heldDots) {
    heldDots = false;
    if (!e.target.closest('.page-pause')) {
      e.preventDefault();
      e.stopPropagation();
      return;
    }
  }
  if (scrubbed) { scrubbed = false; e.preventDefault(); e.stopPropagation(); return; }
  if (e.target.closest('.page-pause, .page-all')) return;
  const dot = e.target.closest('.dot');
  const i = dot ? +dot.dataset.i : -1;
  if (i >= 0 && i !== curPage && i < pages.length) { haptic(); goPage(i, Math.abs(i - curPage) > 1); return; }
  openOverview();
});

// Long press on an empty part of a page opens the overview too.
export let pressTimer = 0;
export let pressAt = null;
pager.addEventListener('pointerdown', (e) => {
  if (!e.target.classList.contains('grid') && !e.target.classList.contains('page')) return;
  pressAt = [e.clientX, e.clientY];
  pressTimer = setTimeout(() => { pressAt = null; openOverview(); }, 550);
});
pager.addEventListener('pointermove', (e) => { if (pressAt && Math.hypot(e.clientX - pressAt[0], e.clientY - pressAt[1]) > 12) { clearTimeout(pressTimer); pressAt = null; } });
['pointerup', 'pointercancel'].forEach((ev) => pager.addEventListener(ev, () => { clearTimeout(pressTimer); pressAt = null; }));

// Edge swipe wrap-around: swiping left on the last page wraps to the first page,
// and swiping right on the first page wraps to the last page.
let swipeStartX = 0;
let swipeStartY = 0;
let swipeStartPage = 0;
let swipeStartTime = 0;
let swipeTracking = false;
let swipeLastX = 0, swipeLastY = 0;

/**
 * Whether a sideways swipe that starts on el turns the page, as the browser decides it from touch-action: the wrap at
 * either end follows the same rule as an ordinary page turn. A button or a card turns the page; the page dots, a
 * slider or anything else that keeps sideways moves for itself does not (#487).
 */
function swipeTurnsPage(el) {
  for (let n = el; n && n !== pager; n = n.parentElement) {
    const ta = getComputedStyle(n).touchAction;
    if (ta !== 'auto' && ta !== 'manipulation' && !/pan-(x|left|right)/.test(ta)) return false;
  }
  return true;
}

pager.addEventListener('touchstart', (e) => {
  swipeTracking = false;
  if (e.touches.length !== 1 || pages.length < 2) return;
  // Dragging a slider, the volume bar, a list or the station carousel must never flip (or wrap) the page.
  if (volDragging || e.target.closest?.('input, textarea, select, [contenteditable], .s-list, .vb, .bar, .radio-carousel-track, .ac-dial')
    || !swipeTurnsPage(e.target)) return;
  swipeStartX = e.touches[0].clientX;
  swipeStartY = e.touches[0].clientY;
  swipeStartPage = curPage;
  swipeStartTime = Date.now();
  swipeLastX = swipeStartX; swipeLastY = swipeStartY;
  swipeTracking = true;
}, { passive: true });

// the last place the finger was seen, for a swipe whose end comes as a touchcancel (#651)
pager.addEventListener('touchmove', (e) => {
  if (!swipeTracking || e.touches.length !== 1) return;
  swipeLastX = e.touches[0].clientX; swipeLastY = e.touches[0].clientY;
}, { passive: true });

/** Wraps to the other end when a quick sideways swipe that began on the first or last page ended at (x, y). */
function finishSwipe(x, y) {
  swipeTracking = false;
  if (pages.length < 2) return;
  const dx = x - swipeStartX;
  const dy = y - swipeStartY;
  const dt = Date.now() - swipeStartTime;

  if (dt < 700 && Math.abs(dx) >= 40 && Math.abs(dx) > Math.abs(dy) * 1.3) {
    if (dx < 0 && swipeStartPage === pages.length - 1 && curPage === pages.length - 1) {
      haptic();
      goPage(0, true);
    } else if (dx > 0 && swipeStartPage === 0 && curPage === 0) {
      haptic();
      goPage(pages.length - 1, true);
    }
  }
}

pager.addEventListener('touchend', (e) => {
  if (!swipeTracking || !e.changedTouches || e.changedTouches.length !== 1) { swipeTracking = false; return; }
  finishSwipe(e.changedTouches[0].clientX, e.changedTouches[0].clientY);
}, { passive: true });

// Some WebViews (a Galaxy M52 on Android 13, #651) hand a swipe at the first or last page to their own overscroll and
// end it with a touchcancel instead of a touchend: the swipe is judged by where the finger was last seen.
// A touch that began at the screen's very edge is left alone: Android's back gesture ends with a touchcancel too.
pager.addEventListener('touchcancel', (e) => {
  if (!swipeTracking) return;
  if (swipeStartX < 24 || swipeStartX > window.innerWidth - 24) { swipeTracking = false; return; }
  // the cancelled touch's own last position when the event has it, else the last move seen
  const t = e.changedTouches?.length === 1 ? e.changedTouches[0] : null;
  if (t && Number.isFinite(t.clientX) && Number.isFinite(t.clientY)) finishSwipe(t.clientX, t.clientY);
  else finishSwipe(swipeLastX, swipeLastY);
}, { passive: true });

const WAKE_MS = 30_000;
// Cap a contact without any move or release so a missed WebView up/cancel cannot hold the screen awake indefinitely.
const TOUCH_STALE_MS = 120_000;
const activePointers = new Map();
const ignoredPointers = new Set();
const activeTouchMap = new Map();
const ignoredTouches = new Set();
const isNavControl = (e) => !!e.target?.closest?.('#navCard, #navChip');
function clearActiveInput() {
  activePointers.clear();
  ignoredPointers.clear();
  activeTouchMap.clear();
  ignoredTouches.clear();
}
function clearMousePointers() {
  for (const [id, p] of activePointers) if (p.mouse) activePointers.delete(id);
}
function isTouching(now = Date.now()) {
  for (const [id, p] of activePointers) if (now - p.at >= TOUCH_STALE_MS) activePointers.delete(id);
  for (const [id, at] of activeTouchMap) if (now - at >= TOUCH_STALE_MS) activeTouchMap.delete(id);
  return activePointers.size > 0 || activeTouchMap.size > 0;
}
const extendWake = (now = Date.now()) => { wakeUntil = Math.max(wakeUntil, now + WAKE_MS); };

function wakeFromNight(now = Date.now()) {
  extendWake(now);
  if (darkRoom) {
    darkRoom = false;
    darkSince = lux !== null && lux < 3 ? now : 0;
  }
  setNight(false);
}

function recordInteraction(now = Date.now()) {
  lastTouch = lastUserTouch = now;
  if (nightOn) wakeFromNight(now);
  else extendWake(now);
}

/** Called by the Android shell (volume keys) and by arrow keys in a desktop browser. */
window.onAndroidKey = (k) => {
  const wasNight = nightOn;
  recordInteraction();
  if (wasNight) return;
  if (!$('overview').hidden) closeOverview();
  if (k === 'next') goPage(curPage + 1 >= pages.length ? 0 : curPage + 1, true);
  else if (k === 'prev') goPage(curPage - 1 < 0 ? pages.length - 1 : curPage - 1, true);
};
document.addEventListener('keydown', (e) => {
  if (e.key === 'Escape') {
    const noteEdit = document.querySelector('.note-edit');
    if (noteEdit) { e.preventDefault(); noteEdit.remove(); return; }
    if (closeSessionDetails()) { e.preventDefault(); return; }
    if (sheet) { e.preventDefault(); closeSheet(); return; }
    $('overview').hidden ? openOverview() : closeOverview();
    return;
  }
  if (e.altKey || e.ctrlKey || e.metaKey) return;
  if (e.target?.closest?.('input, textarea, select, [contenteditable=""], [contenteditable="true"]') || document.querySelector('.note-edit')) return;
  if (e.key === 'ArrowRight') window.onAndroidKey('next');
  else if (e.key === 'ArrowLeft') window.onAndroidKey('prev');
  else if (e.key === 'o') ($('overview').hidden ? openOverview() : closeOverview());
});
window.onAndroidBack = () => {
  if (!$('approval').hidden) return; // answer it (or let it time out); Back must not dismiss a permission prompt
  const noteEdit = document.querySelector('.note-edit');
  if (noteEdit) { noteEdit.remove(); return; }
  if (closeSessionDetails()) return;
  if (!$('overview').hidden) closeOverview();
  else if (sheet) closeSheet();
  else if (curPage !== homeIndex()) goPage(homeIndex(), true);
  else openOverview();
};
window.addEventListener('resize', () => { buildLayout(); goPage(curPage, true); fitPageBar(); });

let lastMoveTouch = 0;
function noteMove() {
  if (nightOn || dimmed) return;
  const now = Date.now();
  if (Math.abs(now - lastMoveTouch) < 1000) return;
  lastMoveTouch = now;
  recordInteraction(now);
}
function onTouchBegin(e) {
  if (navQueue.length) { navQueue = navQueue.filter((r) => r.kind !== 'home'); pump(); }
  recordInteraction();
}
window.addEventListener('pointerdown', (e) => {
  if (dimmed) wakeFromDim();
  const id = e.pointerId ?? 0;
  if (isNavControl(e)) { ignoredPointers.add(id); return; }
  ignoredPointers.delete(id);
  activePointers.set(id, { at: Date.now(), mouse: e.pointerType === 'mouse' });
  onTouchBegin(e);
}, { passive: true, capture: true });
window.addEventListener('touchstart', (e) => {
  if (dimmed) wakeFromDim();
  const list = e.changedTouches?.length ? e.changedTouches : e.touches;
  const nav = isNavControl(e);
  const now = Date.now();
  let nonNav = false;
  for (let i = 0; list && i < list.length; i++) {
    const t = list[i];
    const id = t.identifier ?? i;
    if (nav || t.target?.closest?.('#navCard, #navChip')) {
      ignoredTouches.add(id);
      activeTouchMap.delete(id);
    } else {
      ignoredTouches.delete(id);
      activeTouchMap.set(id, now);
      nonNav = true;
    }
  }
  if (!nonNav) return;
  onTouchBegin(e);
}, { passive: true, capture: true });
window.addEventListener('pointermove', (e) => {
  if (e.pointerType === 'mouse' && e.buttons === 0) { clearMousePointers(); return; }
  if (e.buttons === 0 && e.pointerType !== 'touch' && e.pointerType !== 'pen') return;
  const id = e.pointerId ?? 0;
  if (ignoredPointers.has(id) || isNavControl(e)) return;
  if (activePointers.has(id)) activePointers.set(id, { at: Date.now(), mouse: e.pointerType === 'mouse' });
  noteMove();
}, { passive: true, capture: true });
document.documentElement.addEventListener('pointerleave', clearMousePointers, { passive: true });
window.addEventListener('touchmove', (e) => {
  const list = e.changedTouches?.length ? e.changedTouches : e.touches;
  const nav = isNavControl(e);
  const now = Date.now();
  let movedNonNav = false;
  for (let i = 0; list && i < list.length; i++) {
    const id = list[i].identifier ?? i;
    if (ignoredTouches.has(id)) continue;
    if (activeTouchMap.has(id) || !nav) {
      activeTouchMap.set(id, now);
      movedNonNav = true;
    }
  }
  if (movedNonNav) noteMove();
}, { passive: true, capture: true });
['pointerup', 'pointercancel'].forEach((ev) => window.addEventListener(ev, (e) => {
  const id = e.pointerId ?? 0;
  const ignored = ignoredPointers.delete(id);
  const tracked = activePointers.delete(id);
  if (ignored || isNavControl(e) || !tracked) return;
  if (!nightOn) recordInteraction();
}, { passive: true, capture: true }));
['touchend', 'touchcancel'].forEach((ev) => window.addEventListener(ev, (e) => {
  const ended = e.changedTouches?.length ? e.changedTouches : null;
  let releasedNonNav = false;
  if (ended) {
    for (let i = 0; i < ended.length; i++) {
      const id = ended[i].identifier ?? i;
      const ignored = ignoredTouches.delete(id);
      const tracked = activeTouchMap.delete(id);
      if (!ignored && tracked && !isNavControl(e)) releasedNonNav = true;
    }
  } else if ((e.touches?.length ?? 0) === 0) {
    releasedNonNav = activeTouchMap.size > 0 && !isNavControl(e);
    activeTouchMap.clear();
    ignoredTouches.clear();
  }
  if (e.touches && e.touches.length === 0) { activeTouchMap.clear(); ignoredTouches.clear(); }
  if (releasedNonNav && !nightOn) recordInteraction();
}, { passive: true, capture: true }));
window.addEventListener('blur', clearActiveInput);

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
  nightOn = on;
  document.body.classList.toggle('night', on);
  applyBrightness(true);
}
let unreachableSince = 0;

function reconcileUnreachableNight(now = new Date()) {
  const enabled = !PREVIEW && cfg.display?.nightWhenUnreachable === true;
  if (!enabled) unreachableSince = 0;
  else if (online === false && unreachableSince === 0) unreachableSince = Date.now();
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
export let darkRoom = false;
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
    if (lux < 3) { darkSince = darkSince || Date.now(); } else darkSince = 0;
    if (darkRoom && lux > 15) darkRoom = false;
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
let dimmed = false;

/** Something happened that the user should see: brighten a dimmed panel and restart its idle time. */
export function undim() {
  lastWake = Date.now();
  if (!dimmed) return;
  dimmed = false;
  document.body.classList.remove('dimmed');
}

// The dark layer keeps catching this touch until the finger lifts, so the widget under it is not pressed.
function wakeFromDim() {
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
  if (touching) { lastTouch = lastUserTouch = nowMs; extendWake(nowMs); }
  if (darkSince && !touching && nowMs - Math.max(darkSince, lastUserTouch) > 30_000) darkRoom = true;
  reconcileUnreachableNight(now);
  if (!PREVIEW && idleDue() && !navQueue.some((r) => r.kind === 'home')) {
    if (curPage === homeIndex()) { closeSheet(); closeOverview(); lastNav = Date.now(); } // only a sheet to close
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
  LOCALE = I18n ? I18n.getLocale() : 'en-GB';
  I18n?.applyDom();
  // theme and accent apply in the preview and the browser too
  document.body.dataset.theme = ['amoled', 'midnight', 'warm', 'graphite'].includes(d.theme) ? d.theme : 'default';
  const accent = hexToRgb(d.accent);
  const before = DEFAULT_AMBIENT;
  DEFAULT_AMBIENT = accent || '45, 212, 191';
  document.documentElement.style.setProperty('--accent', `rgb(${DEFAULT_AMBIENT})`);
  artTint = d.artTint !== false;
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
  if (v != null) cfgVersion = v;
  writeBarrier = configRequest + 1;
}

export async function loadConfig() {
  if (PREVIEW) return;
  const request = ++configRequest;
  try {
    const r = await api('/config');
    if (request < appliedConfigRequest || request < writeBarrier) return;
    const before = JSON.stringify(cfg);
    const first = cfgVersion === null;
    cfg = { ...DEFAULT_CFG, ...r.config };
    cfgVersion = r.version;
    appliedConfigRequest = request;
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
    pushVersion = r.version;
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
  if (!on && changed) unreachableSince = unreachableSince || Date.now();
  if (on && changed) unreachableSince = 0;
  online = on;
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
  media = mediaFrom(media, shownMedia);
  setOnline(true);
  if (s.cfgVersion !== undefined && cfgVersion !== null && s.cfgVersion !== cfgVersion) loadConfig();
  if (s.pushVersion !== undefined && s.pushVersion !== pushVersion) loadPush();
  if (fresh) {
    if (s.ts != null) { stateTs = s.ts; stateTsAt = Date.now(); }
    // the agent restarted: it counts events from 0 again — forget what was handled and replay its backlog once
    if (evSeq != null && s.evSeq != null && s.evSeq < evSeq) { evSeen.clear(); evQueue = []; evDrop = 0; evReplay = true; evGen++; evSeq = 0; }
    evSeq = Math.max(evSeq ?? 0, s.evSeq ?? 0);
  }
  // the "back" event can be missed while offline; the list of active rules settles it
  if (ruleHold && Array.isArray(s.rules) && !s.rules.includes(ruleHold.rule) && Date.now() - ruleHold.at > 8000) requestBack(ruleHold.rule);
  rulesPaused = s.rulesPaused || null;
  if (!$('overview').hidden) renderRulesBtn();
  {
    const pc = s.pc;
    if (pc && (pc.seq == null || pc.seq !== histSeq || (pc.runId ?? null) !== histRunId)) {
      histSeq = pc.seq ?? null;
      histRunId = pc.runId ?? null;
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
  if (event === 'open') { streamOn = true; evPre = []; return; }
  if (event === 'close') { streamOn = false; return; }
  let d;
  try { d = JSON.parse(data); } catch (_) { return; }
  if (event === 'state') { applyState(d); for (const e of evPre || []) evOffer(e); evPre = null; }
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
      if (applyState(s, replay ? gen : null) && replay && gen === evGen) { evReplay = s.evSeq != null && s.evSeq < evDrop; evDrop = 0; if (!evReplay) evDrain(); }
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
    cfg = { ...DEFAULT_CFG, ...c, night: { ...(c.night || {}), enabled: false }, display: { ...(c.display || {}), idleReturnSec: 0 } };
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
