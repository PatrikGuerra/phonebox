// Calm page switching: a countdown before a rule or the idle return changes the page.
// Moved out of main.js as it was (V2b of android-legacy/docs/plano-vite.md); main.js re-exports its names.
import { WIDGET_ICONS } from '../core/approval.js';
import { api, buzz, emo, fmtHM, h, haptic, icon, rich, toast } from '../core/helpers.js';
import { closeSheet, sheet } from '../core/process-sheet.js';
import { designGrid, placeWidget } from '../grid.js';
import { goPage, homeIndex, pagePaused, pageWidth, resolvePage, scrubFrom, setPagePaused, updateDots } from '../core/navigation.js';
import { pageOf, setActive } from '../core/layout.js';
import { watchMedia } from '../core/media.js';
import { $, PREVIEW, assignCurPage, assignLastTouch, assignRulesPaused, bridge, cfg, curPage, gridOptions, idle, lastTouch, lastUserTouch, loadProcs, nightOn, online, pager, pages, rulesPaused, t, undim } from '../main.js';

// ================================================================= calm page switching
// Rules, webhooks and the idle return ask for a page instead of jumping to it. A request waits while you are using the
// panel and while the last automatic switch is recent, then counts down on screen ("Switching to AI in 3…") so it can be
// stopped, and fades over. Requests that come one after another are merged: the highest priority goes first, a rule
// that ends before its turn is dropped, and a page that a rule holds is not taken over by a lower rule while it lasts.
// A rule that holds its page "while active" keeps it (no idle return, up to display.holdMaxMin); when the rule ends the
// panel goes back to the page it came from, unless you moved on yourself in the meantime.
export let ruleHold = null;   // { rule, name, page, from, at, priority }
export let navQueue = [];     // { kind: 'goto' | 'back' | 'home', rule, name, detail, page, hold, priority, countdown, at }
export function assignNavQueue(v) { return (navQueue = v); }
let navCount = null;          // { req, until, total }
let navTimer = 0;
let lastAutoSwitch = 0;
export let lastNav = 0;              // last automatic switch (for the idle timer)
export function assignLastNav(v) { return (lastNav = v); }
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
    assignNavQueue(navQueue.filter((r) => r.rule !== rule));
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
export function idleDue() {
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
  assignNavQueue(navQueue.filter((r) => r !== req));
  navCount = null;
  if (req.kind === 'goto') {
    // a rule taking over another rule's page inherits where that one came from
    const from = ruleHold && curPage === ruleHold.page ? ruleHold.from : curPage;
    assignNavQueue(navQueue.filter((r) => r.kind !== 'back')); // whatever was going back is replaced by this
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
  assignLastNav(Date.now());
  renderNav();
  if (navQueue.length) setTimeout(pump, 0);
}

/** Drops a request (the Stay button). A dropped rule page also gives up its "back". */
function dismiss(req) {
  haptic();
  assignNavQueue(navQueue.filter((r) => r !== req));
  if (req.kind === 'home') assignLastTouch(Date.now());
  // staying after a rule ended ends its hold, or the list of active rules (applyState) would ask to go back again
  if (req.kind === 'back' && ruleHold?.rule === req.rule) ruleHold = null;
  navCount = null;
  pump();
}

function nextRequest() {
  const hold = ruleHold && curPage === ruleHold.page ? ruleHold : null;
  // the rule ended after you moved on: its hold is over, so coming back to that page later does not undo it
  if (ruleHold && !hold && navQueue.some((r) => r.kind === 'back' && r.rule === ruleHold.rule)) ruleHold = null;
  assignNavQueue(navQueue.filter((r) => (r.kind === 'back' ? hold && hold.rule === r.rule : r.kind === 'home' ? idleDue() : true)));
  // already there: a rule just takes the page over
  for (const r of navQueue.filter((r) => r.kind === 'goto' && r.page === curPage)) {
    if (r.hold && (!hold || r.priority >= hold.priority)) ruleHold = { rule: r.rule, name: r.name, page: r.page, from: hold ? hold.from : curPage, at: Date.now(), priority: r.priority };
    assignNavQueue(navQueue.filter((x) => x !== r));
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
    assignRulesPaused(r.pausedUntil || null);
    if (rulesPaused) assignNavQueue(navQueue.filter((x) => x.kind !== 'goto' || !x.rule));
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
export function showPageName(i, hold = false) {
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
  assignCurPage(p);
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

export let dotsHoldTimer = 0, dotsHoldStart = null, heldDots = false;
export function assignDotsHoldStart(v) { return (dotsHoldStart = v); }
export function assignDotsHoldTimer(v) { return (dotsHoldTimer = v); }
export function assignHeldDots(v) { return (heldDots = v); }

/** Runs what this section ran while main.js loaded; main.js calls it at the same place. */
export function initCalmSwitching() {
  pager.addEventListener('scroll', onScroll, { passive: true });
  window.openOverview = openOverview;
  $('overview').addEventListener('click', closeOverview);
  $('ovRules').addEventListener('click', (e) => { e.stopPropagation(); toggleRulesPause(); });
  $('ovBridge').addEventListener('click', (e) => { e.stopPropagation(); haptic(); closeOverview(); bridge?.openBridge?.(); });
}
