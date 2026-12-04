// apps: moved out of widgets/pc.js as it was (V2c of android-legacy/docs/plano-vite.md).
import { W } from '../../registry.js';
import { API, PANEL_HEADERS, api, en, h, haptic, t, tick, toast, tp, tpv } from '../../main.js';
import { every } from '../helpers.js';

// The computer's installed applications (macOS): search, tap one to open it (or bring it forward) on the computer.
// The phone only sends the app's id; the agent opens apps from its own scan.
W.apps = {
  needs: ['tick'],
  create(box, { o }) {
    const pinned = String(o.pinned || '').split(',').map((s) => s.trim().toLowerCase()).filter(Boolean);
    const confirm = o.confirm !== false; // first tap selects, a second tap within a few seconds opens
    let data = null, q = '', busy = null, armed = null, armTimer = 0, lastKey = '';
    const disarm = () => { clearTimeout(armTimer); if (armed) { armed = null; render(true); } };
    const head = h('div', 'w-title', o.title || en('Apps'), h('span', 'ap-count'));
    const search = h('input', 'ap-search');
    search.type = 'search';
    search.placeholder = tp('Search apps');
    search.autocomplete = 'off';
    search.spellcheck = false;
    search.addEventListener('input', () => { q = search.value.trim().toLowerCase(); render(true); });
    const grid = h('div', 'ap-grid');
    box.append(head, ...(o.search === false ? [] : [search]), grid);

    const load = async () => { try { data = await api('/apps', 'GET', 10_000); } catch (_) { return false; } };
    const open = async (a) => {
      if (!data?.canOpen) { toast(tp('Opening apps needs an All apps widget saved on a page')); return; }
      haptic();
      busy = a.id; render(true);
      try {
        const r = await fetch(`${API}/apps/open?id=${encodeURIComponent(a.id)}`, { method: 'POST', cache: 'no-store', headers: PANEL_HEADERS });
        const j = await r.json().catch(() => ({}));
        if (r.ok) toast(tpv('Opening {name}', { name: a.name }), 'ok'); else toast(j.error || tpv('Could not open {name}', { name: a.name }), 'err');
      } catch (_) { toast(tp('The PC did not answer'), 'err'); }
      busy = null; render(true);
    };
    const rank = (a) => { const i = pinned.indexOf(a.name.toLowerCase()); return i < 0 ? pinned.length : i; };
    const tile = (a) => {
      const img = h('img', 'ap-ico');
      img.loading = 'lazy';
      img.decoding = 'async';
      img.alt = '';
      const src = `${API}/apps/icon?id=${encodeURIComponent(a.id)}`;
      img.src = src;
      // The first conversion of an icon can outlast the request on a busy computer; show the initial, try once more later.
      img.addEventListener('error', () => {
        const letter = h('span', 'ap-ico ap-letter', a.name.slice(0, 1).toUpperCase());
        img.replaceWith(letter);
        setTimeout(() => {
          if (!letter.isConnected) return;
          const again = h('img', 'ap-ico');
          again.alt = '';
          again.addEventListener('load', () => { if (letter.isConnected) letter.replaceWith(again); }, { once: true });
          again.src = src + '&retry=1';
        }, 15_000);
      }, { once: true });
      const isArmed = armed === a.id;
      const t = h('button', 'ap-tile' + (busy === a.id ? ' busy' : '') + (isArmed ? ' armed' : ''), img,
        h('span', 'ap-name', isArmed ? tp('Tap again to open') : a.name));
      t.title = a.name;
      t.addEventListener('click', () => {
        if (!confirm || armed === a.id) { clearTimeout(armTimer); armed = null; open(a); return; }
        haptic();
        armed = a.id;
        clearTimeout(armTimer);
        armTimer = setTimeout(disarm, 4000);
        render(true);
      });
      return t;
    };
    const render = (force = false) => {
      const all = data?.apps || [];
      const items = all.filter((a) => !q || a.name.toLowerCase().includes(q))
        .sort((x, y) => rank(x) - rank(y) || x.name.localeCompare(y.name));
      const key = JSON.stringify([items.map((a) => a.id), busy, armed, data?.supported, data?.canOpen]);
      if (!force && key === lastKey) return;
      lastKey = key;
      head.querySelector('.ap-count').textContent = all.length ? ` ${q ? items.length + '/' : ''}${all.length}` : '';
      if (!data) { grid.replaceChildren(h('div', 'empty', tp('Loading…'))); return; }
      if (!data.supported) { grid.replaceChildren(h('div', 'empty', tp('The apps list is available on macOS for now'))); return; }
      if (!items.length) { grid.replaceChildren(h('div', 'empty', q ? tpv('No apps match "{q}"', { q: search.value.trim() }) : tp('No apps found'))); return; }
      grid.replaceChildren(...items.map(tile));
    };
    const tick = every(60_000, async () => { const ok = await load(); render(); return ok; }, 5000);
    return { update: () => { tick(); render(); } };
  },
};
