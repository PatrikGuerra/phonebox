// Notifications sent to the panel (POST /api/notify).
// Moved out of main.js as it was (V2b of android-legacy/docs/plano-vite.md); main.js re-exports its names.
import { buzz, toast } from '../core/helpers.js';
import { D, assignWakeUntil, emit, nightOn, requestPage, setNight, store, undim } from '../main.js';

// ---------------------------------------------------------------- notifications (POST /api/notify)
export function handleNotify(d) {
  const level = d.level === 'error' ? 'err' : d.level === 'ok' || d.level === 'success' ? 'ok' : d.level === 'warn' ? 'warn' : '';
  if (d.wake && nightOn) { assignWakeUntil(Date.now() + 30_000); setNight(false); }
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

