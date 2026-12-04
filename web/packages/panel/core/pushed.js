// Data pushed to the panel through the webhook API.
// Moved out of main.js as it was (V2b of android-legacy/docs/plano-vite.md); main.js re-exports its names.
import { D, assignPushVersion, emit, loadPush, pushVersion, tp } from '../main.js';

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
  assignPushVersion(d.version);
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

