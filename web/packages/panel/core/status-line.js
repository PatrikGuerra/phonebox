// The status line under the clock widget.
// Moved out of main.js as it was (V2b of android-legacy/docs/plano-vite.md); main.js re-exports its names.
import { h, rich, transport } from '../core/helpers.js';
import { D, bridge, cfg, online, t } from '../main.js';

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

