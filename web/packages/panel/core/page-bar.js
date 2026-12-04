// The page bar: the dots shown as buttons with each page's icon and name.
// Moved out of main.js as it was (V2b of android-legacy/docs/plano-vite.md); main.js re-exports its names.
import { assignDotsHoldStart, assignDotsHoldTimer, assignHeldDots, assignNavQueue, closeOverview, dotsHoldStart, dotsHoldTimer, flashTitle, heldDots, navQueue, openOverview, pump, showPageName } from '../core/calm-switching.js';
import { assignScrubFrom, assignScrubbed, goPage, homeIndex, scrubFrom, scrubbed, togglePagePaused } from '../core/navigation.js';
import { buildLayout } from '../core/layout.js';
import { closeSessionDetails, closeSheet, sheet } from '../core/process-sheet.js';
import { haptic } from '../core/helpers.js';
import { volDragging } from '../core/media.js';
import { $, assignDarkRoom, assignDarkSince, assignLastTouch, assignLastUserTouch, assignWakeUntil, cfg, curPage, darkRoom, dimmed, lux, nightOn, pager, pages, setNight, t, wakeFromDim, wakeUntil } from '../main.js';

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
  assignScrubFrom(null);
  $('dots').querySelectorAll('.dot.aim').forEach((d) => d.classList.remove('aim'));
  if (was !== null) showPageName(-1);
}
/** Cancels any pending long-press hold timer on the #dots bar. */
function clearDotsHold() {
  if (dotsHoldTimer) { clearTimeout(dotsHoldTimer); assignDotsHoldTimer(0); }
  assignDotsHoldStart(null);
}

// Long press on an empty part of a page opens the overview too.
export let pressTimer = 0;
export let pressAt = null;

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

const WAKE_MS = 30_000;
// Cap a contact without any move or release so a missed WebView up/cancel cannot hold the screen awake indefinitely.
const TOUCH_STALE_MS = 120_000;
const activePointers = new Map();
const ignoredPointers = new Set();
const activeTouchMap = new Map();
const ignoredTouches = new Set();
const isNavControl = (e) => !!e.target?.closest?.('#navCard, #navChip');
export function clearActiveInput() {
  activePointers.clear();
  ignoredPointers.clear();
  activeTouchMap.clear();
  ignoredTouches.clear();
}
function clearMousePointers() {
  for (const [id, p] of activePointers) if (p.mouse) activePointers.delete(id);
}
export function isTouching(now = Date.now()) {
  for (const [id, p] of activePointers) if (now - p.at >= TOUCH_STALE_MS) activePointers.delete(id);
  for (const [id, at] of activeTouchMap) if (now - at >= TOUCH_STALE_MS) activeTouchMap.delete(id);
  return activePointers.size > 0 || activeTouchMap.size > 0;
}
export const extendWake = (now = Date.now()) => { assignWakeUntil(Math.max(wakeUntil, now + WAKE_MS)); };

export function wakeFromNight(now = Date.now()) {
  extendWake(now);
  if (darkRoom) {
    assignDarkRoom(false);
    assignDarkSince(lux !== null && lux < 3 ? now : 0);
  }
  setNight(false);
}

function recordInteraction(now = Date.now()) {
  assignLastTouch(assignLastUserTouch(now));
  if (nightOn) wakeFromNight(now);
  else extendWake(now);
}

let lastMoveTouch = 0;
function noteMove() {
  if (nightOn || dimmed) return;
  const now = Date.now();
  if (Math.abs(now - lastMoveTouch) < 1000) return;
  lastMoveTouch = now;
  recordInteraction(now);
}
function onTouchBegin(e) {
  if (navQueue.length) { assignNavQueue(navQueue.filter((r) => r.kind !== 'home')); pump(); }
  recordInteraction();
}

/** Runs what this section ran while main.js loaded; main.js calls it at the same place. */
export function initPageBar() {
  $('dots').addEventListener('pointerdown', (e) => {
    assignHeldDots(false);
    assignScrubbed(false);
    clearDotsHold();
    if (pages.length < 2 || dimmed || document.body.classList.contains('waking')) return;
    if (pageBarMode() === 'auto') {
      const opening = !$('dots').classList.contains('pagebar');
      showPageBar();
      if (opening) { assignScrubbed(true); return; } // this touch only opens the bar
    }
    if (e.pointerType === 'mouse' && e.button !== 0) return;
    if (e.target.closest('.page-pause, .page-all')) return;
    assignDotsHoldStart([e.clientX, e.clientY]);
    assignScrubFrom({ a: along(e), c: across(e), id: e.pointerId, at: null });
    assignDotsHoldTimer(setTimeout(() => {
      assignDotsHoldTimer(0);
      assignDotsHoldStart(null);
      assignHeldDots(true);
      togglePagePaused();
    }, 450));
  });
  $('dots').addEventListener('pointermove', (e) => {
    if (dotsHoldStart && Math.hypot(e.clientX - dotsHoldStart[0], e.clientY - dotsHoldStart[1]) > 10) clearDotsHold();
    // sliding along the dots scrubs through the pages: the page under the finger is named, and opened on release
    if (!scrubFrom || e.pointerId !== scrubFrom.id) return;
    if (e.pointerType === 'mouse' && e.buttons === 0) { endScrub(); return; } // released outside the bar
    if (scrubFrom.at === null) {
      // a touch keeps its target while it moves, so a press that went up or down off the bar is ended here
      if (Math.abs(across(e) - scrubFrom.c) > 24) { assignScrubFrom(null); return; }
      if (Math.abs(along(e) - scrubFrom.a) <= 10) return;
      try { $('dots').setPointerCapture(e.pointerId); } catch (_) {}
    }
    // a slide that wanders far up or down off the bar is called off: nothing opens when the finger lifts
    if (Math.abs(across(e) - scrubFrom.c) > 60) { endScrub(); assignScrubbed(true); return; }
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
    assignScrubbed(true); // the click that follows a scrub opens nothing
    setTimeout(() => { assignScrubbed(false); }, 0);
    if (at !== curPage) goPage(at, true);
    else flashTitle();
  });
  $('dots').addEventListener('pointercancel', endScrub);
  // a press that leaves the bar before it became a slide is over (its release happens elsewhere)
  $('dots').addEventListener('pointerleave', (e) => { if (scrubFrom && e.pointerId === scrubFrom.id && scrubFrom.at === null) assignScrubFrom(null); });
  ['pointerup', 'pointercancel', 'pointerleave'].forEach((ev) => $('dots').addEventListener(ev, clearDotsHold));
  window.addEventListener('blur', clearDotsHold);
  $('dots').addEventListener('click', (e) => {
    if (heldDots) {
      assignHeldDots(false);
      if (!e.target.closest('.page-pause')) {
        e.preventDefault();
        e.stopPropagation();
        return;
      }
    }
    if (scrubbed) { assignScrubbed(false); e.preventDefault(); e.stopPropagation(); return; }
    if (e.target.closest('.page-pause, .page-all')) return;
    const dot = e.target.closest('.dot');
    const i = dot ? +dot.dataset.i : -1;
    if (i >= 0 && i !== curPage && i < pages.length) { haptic(); goPage(i, Math.abs(i - curPage) > 1); return; }
    openOverview();
  });
  pager.addEventListener('pointerdown', (e) => {
    if (!e.target.classList.contains('grid') && !e.target.classList.contains('page')) return;
    pressAt = [e.clientX, e.clientY];
    pressTimer = setTimeout(() => { pressAt = null; openOverview(); }, 550);
  });
  pager.addEventListener('pointermove', (e) => { if (pressAt && Math.hypot(e.clientX - pressAt[0], e.clientY - pressAt[1]) > 12) { clearTimeout(pressTimer); pressAt = null; } });
  ['pointerup', 'pointercancel'].forEach((ev) => pager.addEventListener(ev, () => { clearTimeout(pressTimer); pressAt = null; }));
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
}
