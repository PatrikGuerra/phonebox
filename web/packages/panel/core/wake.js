// Wake-on-LAN: the Wake button shown while the PC is off.
// Moved out of main.js as it was (V2b of android-legacy/docs/plano-vite.md); main.js re-exports its names.
import { anyNeeds, emit } from '../core/layout.js';
import { api, haptic, toast } from '../core/helpers.js';
import { applyWork, loadCalendar, loadConfig, loadLlamaSwap, loadPush, loadQuotas, loadWork } from '../core/agent-data.js';
import { assignMedia, effectiveMedia, media, mediaFrom, watchMedia } from '../core/media.js';
import { assignUnreachableSince, reconcileUnreachableNight, unreachableSince } from '../core/clock-night.js';
import { clearActiveInput } from '../core/page-bar.js';
import { gpuMem } from '../core/metrics.js';
import { loadApprovals } from '../core/approval.js';
import { pairedPcs, renderRulesBtn, requestBack, ruleHold } from '../core/calm-switching.js';
import { $, D, assignEvDrop, assignEvGen, assignEvPre, assignEvQueue, assignEvReplay, assignEvSeq, assignHistRunId, assignHistSeq, assignOnline, assignRulesPaused, assignStateTs, assignStateTsAt, bridge, cfgVersion, evDrain, evDrop, evGen, evOffer, evPre, evReplay, evSeen, evSeq, histRunId, histSeq, online, pushHist, pushVersion, stateTs, t } from '../main.js';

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
export const streaming = () => streamOn && Date.now() - lastStateAt < 3000;

// Nobody can see the panel: the screen is off or another app is in front (the shell tells us — WebView.onPause() does not
// stop JavaScript — and a browser tab reports it as hidden). The shell closes the stream then, and the polling that
// would take over, the 250 ms refresh and the periodic loads below all wait. Clocks, timers and alarms keep running.
let appPaused = false;
export const idle = () => appPaused || document.hidden;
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
export function beat() {
  if (![...document.querySelectorAll(PULSING)].some(pulseShown)) return;
  beatN++;
  const cl = document.documentElement.classList;
  for (const n of [2, 3, 4]) cl.toggle('beat-' + n, Math.floor(beatN / n) % 2 === 1);
}

/** Runs what this section ran while main.js loaded; main.js calls it at the same place. */
export function initWake() {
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
}
