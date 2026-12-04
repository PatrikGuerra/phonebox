// Settings > General > Ping: the list of network adapters to ping from.
// Uses the page script's globals (cfg, $, h, t ...) by name until they move here too.
import { changed } from '../store.js';

async function renderNetAdapters() {
  cfg.ping ??= {};
  cfg.ping.adapters ??= [];
  let list = [];
  try { list = await (await fetch('/api/network/adapters')).json(); } catch (_) {}
  // a chosen adapter that isn't connected now stays in the list, so it isn't dropped by the next save
  for (const name of cfg.ping.adapters) if (!list.some((a) => a.name.toLowerCase() === name.toLowerCase())) list.push({ name, description: '', auto: false });
  $('netAdapters').replaceChildren(...list.map((a) => h('label', { class: 'check' },
    h('input', { type: 'checkbox', checked: cfg.ping.adapters.some((n) => n.toLowerCase() === a.name.toLowerCase()),
      onchange: (e) => {
        const rest = cfg.ping.adapters.filter((n) => n.toLowerCase() !== a.name.toLowerCase());
        cfg.ping.adapters = e.target.checked ? [...rest, a.name] : rest;
        changed();
      } }),
    ' ', h('span', {}, a.name), a.description ? h('small', { style: 'color:var(--muted)' }, ' · ' + a.description) : '',
    a.auto ? h('small', { style: 'color:var(--muted)' }, ' · ' + t('s.net.auto')) : '')));
}

// the page script calls it by name
globalThis.renderNetAdapters = renderNetAdapters;
