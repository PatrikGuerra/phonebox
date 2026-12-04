// Pages on the screen: widget files loaded on demand, and the layout of the pages.
// Moved out of main.js as it was (V2b of android-legacy/docs/plano-vite.md); main.js re-exports its names.
import { UPRIGHT_COLS, UPRIGHT_ROWS, designGrid, gridForViewport, placeWidget, portraitLayout, uprightPlace, widgetsOnGrid } from '../grid.js';
import { W } from '../registry.js';
import { WIDGET_FILES } from '../widget-files.js';
import { closeSheet } from '../core/process-sheet.js';
import { h, hour12 } from '../core/helpers.js';
import { parseWidgets } from '../widgets/stack.js';
import { photoBg } from '../core/page-photos.js';
import { FALLBACK_PAGES, I18n, assignCurPage, assignLastHour12, assignLayoutKey, assignMounted, assignPagePaused, assignPages, assignPausedPageId, buildDots, cfg, curPage, goPage, gridOptions, layoutKey, mounted, pagePaused, pager, pages, pausedPageId, reflowPage } from '../main.js';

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

export function shownPages() {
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
  assignLayoutKey(key);
  assignLastHour12(h12);
  const prevId = pages[curPage]?.id;
  assignPages(next);
  for (const m of mounted) { try { m.inst.destroy?.(); } catch (_) {} }
  assignMounted([]);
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
    assignPagePaused(false);
    assignPausedPageId(null);
  }
  buildDots();
  assignCurPage(-1);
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

