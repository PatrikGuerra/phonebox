// Pages: the template picker, for a new page or to replace the widgets of a page.
// Uses the page script's globals (cfg, $, h, t ...) by name until they move here too.
import { changed } from '../store.js';

function miniMap(widgets) {
  return h('div', { class: 'mini' }, ...widgets.map((w) => {
    const b = h('span', {}, rich(widgetDef(w.type).icon));
    b.style.gridArea = `${w.y + 1} / ${w.x + 1} / span ${w.h} / span ${w.w}`;
    return b;
  }));
}

function openTemplates(index) {
  const pick = (t) => {
    const widgets = JSON.parse(JSON.stringify(t ? t.widgets : []));
    // a template lists only what differs from the defaults; the rest is written out like for a widget added by hand
    for (const w of widgets) w.options = { ...defaultOptions(w.type), ...(w.options || {}) };
    if (index == null) {
      cfg.pages.push({ id: '', title: t ? t.title : 'New page', icon: t ? t.icon : '◻', enabled: true, widgets });
      selPage = cfg.pages.length - 1;
    } else {
      // the new widgets have no upright places: the page goes back to the automatic upright layout
      cfg.pages[index].widgets = widgets;
      dropUpright(cfg.pages[index]);
    }
    selWidget = -1;
    closeModal(); renderPages(); changed();
  };
  $('modalBody').replaceChildren(
    h('h3', {}, index == null ? tc('New page') : tc('Replace the widgets of "{title}"').replace('{title}', () => cfg.pages[index].title)),
    h('div', { class: 'tpl-grid' },
      h('button', { class: 'tpl', onclick: () => pick(null) }, h('div', { class: 'mini empty-mini' }, icon('plus')), h('b', {}, t('s.js.blankPage')), h('small', {}, t('s.js.blankPageHint'))),
      ...catalog.templates.map((t) => h('button', { class: 'tpl', onclick: () => pick(t) }, miniMap(t.widgets), h('b', {}, rich(`${t.icon} ${t.title}`)), h('small', {}, t.desc)))));
  $('modal').hidden = false;
}

// the page script and the other parts call these by name
Object.assign(globalThis, { openTemplates });
