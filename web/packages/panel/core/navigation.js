// Navigation: swipe, dots, overview and the volume keys.
// Moved out of main.js as it was (V2b of android-legacy/docs/plano-vite.md); main.js re-exports its names.
import { h, haptic, rich } from '../core/helpers.js';
import { $, PREVIEW, assignLastTouch, assignNavQueue, cfg, curPage, fitPageBar, mounted, navQueue, onScroll, openOverview, pager, pages, pump, t } from '../main.js';

// ---------------------------------------------------------------- navigation: swipe, dots, overview, volume keys, agent events
export let pagePaused = false;
export function assignPagePaused(v) { return (pagePaused = v); }
export let pausedPageId = null;
export function assignPausedPageId(v) { return (pausedPageId = v); }
let pagePauseBtn = null;
let pageAllBtn = null;
export let scrubFrom = null, scrubbed = false; // { x, id, at }: a press on the dots that may turn into a slide along them
export function assignScrubFrom(v) { return (scrubFrom = v); }
export function assignScrubbed(v) { return (scrubbed = v); }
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
  assignPagePaused(val);
  assignPausedPageId(pagePaused ? (pages[curPage]?.id ?? null) : null);
  assignLastTouch(Date.now());
  syncPagePauseUi();
  if (feedback) {
    haptic();
    showPagePauseFeedback(pagePaused);
  }
  if (pagePaused && navQueue.length) assignNavQueue(navQueue.filter((r) => r.kind !== 'home'));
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
    if (scrubbed) { assignScrubbed(false); return; } // the touch that opened the page bar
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
    if (scrubbed) { assignScrubbed(false); return; } // the touch that opened the page bar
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
export const pageWidth = () => pager.clientWidth || window.innerWidth;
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
  assignLastTouch(Date.now());
  goPage(n, Math.abs(n - curPage) > 1);
  return n;
}

/** The next or previous page from the computer (/api/goto/next, /api/goto/prev): the panel alone knows which page it
 *  shows, so the request carries no position of its own (#616). Like a swipe or an arrow key: it does not queue. */
export function stepPage(dir) {
  if (PREVIEW || pages.length < 2) return;
  assignLastTouch(Date.now());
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

