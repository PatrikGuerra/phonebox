// Settings > Battery care: charge control shortcuts and the test buttons.
// Uses the page script's globals (cfg, $, h, t ...) by name until they move here too.
import { toast } from '../store.js';

function renderCharge() {
  cfg.charge ??= { enabled: false, min: 50, max: 80, method: 'ha' };
  const sc = cfg.charge.method === 'shortcuts';
  $('chargeHa').hidden = sc; $('chargeOn').hidden = $('chargeOff').hidden = !sc;
  for (const [id, key] of [['chargeOnSel', 'onShortcut'], ['chargeOffSel', 'offShortcut']])
    $(id).replaceChildren(h('option', { value: '' }, t('s.r.pickShortcut')), ...(cfg.shortcuts || []).map((s) => h('option', { value: s.id, selected: s.id === cfg.charge[key] }, plain(`${s.icon || ''} ${s.label}`) || s.id)));
}
// the code switch and the test button only mean something while the notification switch is on
function renderBridge() {
  const on = !!(cfg.bridge && cfg.bridge.notifications);
  $('bridgeCopyCodes').disabled = !on;
  $('bridgeTest').disabled = !on;
}
// the agent reads the saved settings, so a test of unsaved ones would test the old ones
async function bridgeTest() {
  if (JSON.stringify(cfg) !== saved) { toast(t('s.js.saveThenTest'), true); return; }
  const r = await fetch('/api/bridge/notification/test', { method: 'POST' });
  const j = await r.json().catch(() => ({}));
  toast(r.ok ? t('s.bridge.testSent') : j.error || 'Could not send', !r.ok);
}
async function chargeTest(action) {
  if (JSON.stringify(cfg) !== saved) { toast(t('s.js.saveThenTest'), true); return; }
  const r = await fetch(`/api/charge/test?action=${action}`, { method: 'POST' });
  const j = await r.json().catch(() => ({}));
  toast(r.ok ? tc(action === 'on' ? 'Power on' : 'Power off') : j.error || tc('Could not switch'), !r.ok);
  pollCharge();
}
async function pollCharge() {
  if (!$('general').classList.contains('on')) return;
  try {
    const s = await (await fetch('/api/charge')).json();
    const p = s.phone;
    const age = p ? Math.round((Date.now() - p.at) / 1000) : null;
    $('chargeState').replaceChildren(...(p
      ? [tcv('Phone: {n}% ', { n: p.level }), ...(p.plugged ? [icon('zap', 'm'), tc('charging')] : [tc('on battery')]), ` (${age < 90 ? tc('just now') : tcv('{n} min ago', { n: Math.round(age / 60) })})`]
      : [tc('No report from the phone yet')]),
      s.power ? ` · power ${s.power}` : '', s.error ? ` · ${s.error}` : '');
  } catch (_) {}
}
setInterval(pollCharge, 5000);

// the page script and the other parts call these by name
Object.assign(globalThis, { renderCharge, renderBridge, bridgeTest, chargeTest });
