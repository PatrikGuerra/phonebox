// steam-library: moved out of widgets/steam-library.js as it was (V2c of android-legacy/docs/plano-vite.md).
import { API, PANEL_HEADERS, api, cfg, h, haptic, t, toast } from '../../main.js';
import { W } from '../../registry.js';
import { every } from '../helpers.js';
import { foundTwins, gameCover, gameStatus, otherGames, ownGames, pickGames } from '../steam-library.js';

const LAUNCH_ERRORS = {
  off: () => t('w.steamlib.launchOff'),
  othersoff: () => t('w.steamlib.launchOthersOff'),
  nosteam: () => t('w.steamlib.notFound'),
  notinstalled: (game) => t('w.steamlib.notInstalled', { game }),
};

// The installed Steam games: the favorites picked in the widget's options first, then the most recently played, with
// their covers and update progress. Starting a game from
// the phone is off by default and decided per widget (its "Let the phone start games"): the agent checks the option of
// the widget named in the request, not of any other. With it on, a tap starts the game through Steam, and with "ask
// first" on (the default) the first tap only arms the tile. Nothing needs a Steam account key.
W['steam-library'] = {
  needs: ['tick'],
  create(box, { o, page, w }) {
    // this widget's own option; the agent checks it again for this widget when it starts a Steam game or one found
    // outside Steam (your own games are shortcuts: the agent runs them like their keys, without this option)
    const canLaunch = o.allowLaunch === true;
    // the games found outside Steam start a program on the computer, not Steam: an option of their own, off by default,
    // on top of the Steam one (with "Let the phone start games" off, no game starts)
    const canLaunchOthers = canLaunch && o.allowLaunchOthers === true;
    const isFound = (g) => String(g.id).startsWith('x:');
    const wq = 'widget=' + encodeURIComponent(`${page.id}/${w.id}`);
    const confirm = o.confirm !== false;
    const limit = Math.max(1, Math.min(60, Math.round(+o.limit || 8)));
    const favorites = new Set((Array.isArray(o.favorites) ? o.favorites : []).map(String));
    let data = null, failed = false, armed = null, armTimer = 0, busy = null, lastKey = '';
    // the tiles marked as favorites: the favorites, and your own game shown in the place of a favorite found game
    let favShown = favorites;
    const own = ownGames(o.games, cfg.shortcuts); // the layout is rebuilt when the shortcuts change
    const count = h('span', 'sl-count');
    const grid = h('div', 'sl-grid');
    const title = h('div', 'w-title', o.title || t('w.steamlib.title'), count);
    box.append(title, grid);

    const load = async () => {
      try { data = await api('/steam/library', 'GET', 10_000); failed = false; return true; }
      catch (_) { failed = true; return false; }
    };
    const disarm = () => { clearTimeout(armTimer); if (armed) { armed = null; render(true); } };
    const launch = async (g) => {
      haptic();
      busy = g.id; render(true);
      // your own game is its shortcut: the agent runs it like the key would
      if (g.shortcut) {
        try { await api('/run/' + encodeURIComponent(g.shortcut), 'POST', 5000); toast(t('w.steamlib.starting', { game: g.name }), 'ok'); }
        catch (_) { toast(t('w.steamlib.startFailed', { game: g.name }), 'err'); }
        busy = null; render(true);
        return;
      }
      try {
        const r = await fetch(`${API}/steam/launch?id=${encodeURIComponent(g.id)}&${wq}`, { method: 'POST', cache: 'no-store', headers: PANEL_HEADERS });
        const j = await r.json().catch(() => ({}));
        if (r.ok) toast(t('w.steamlib.starting', { game: g.name }), 'ok');
        else toast((LAUNCH_ERRORS[j.code] || (() => t('w.steamlib.startFailed', { game: g.name })))(g.name), 'err');
      } catch (_) { toast(t('w.unavailable'), 'err'); }
      busy = null; render(true);
    };
    const tile = (g) => {
      const running = data?.running === g.id;
      const isArmed = armed === g.id;
      const status = isArmed ? t('w.steamlib.tapAgain') : gameStatus(g, running);
      const b = h('button', 'sl-tile' + (running ? ' running' : '') + (favShown.has(g.id) ? ' fav' : '') + (g.shortcut || (g.source && !g.art) ? ' own' : '') + (isArmed ? ' armed' : '') + (busy === g.id ? ' busy' : '')
        + (g.state !== 'ready' ? ' sl-' + g.state : ''), gameCover(g),
        h('span', 'sl-name', g.name), status ? h('span', 'sl-status', status) : null);
      b.type = 'button';
      b.title = g.name;
      b.dataset.id = g.id;
      b.setAttribute('aria-label', status ? `${g.name}, ${status}` : g.name);
      if (g.progress != null && g.state !== 'ready') {
        const bar = h('i', 'sl-progress');
        bar.style.width = Math.round(g.progress * 100) + '%';
        b.append(bar);
      }
      b.addEventListener('click', () => {
        if (isFound(g) ? !canLaunchOthers : !canLaunch) { toast(t(canLaunch ? 'w.steamlib.launchOthersOff' : 'w.steamlib.launchOff')); return; }
        if (running) { toast(t('w.steamlib.alreadyRunning', { game: g.name })); return; }
        if (!confirm || armed === g.id) { clearTimeout(armTimer); armed = null; launch(g); return; }
        haptic();
        armed = g.id;
        clearTimeout(armTimer);
        armTimer = setTimeout(disarm, 4000);
        render(true);
      });
      return b;
    };
    const message = (text) => grid.replaceChildren(h('div', 'empty', text));
    const render = (force = false) => {
      // without Steam (not installed, not read yet, unreadable) your own games are still shown; the games found on this
      // computer outside Steam (other launchers, the drives) come after Steam's, except one that is already one of yours
      const others = otherGames(data?.others, own);
      const steam = [...(data?.enabled && data?.found ? data.games : []), ...others];
      const twins = foundTwins(data?.others, own);
      const games = pickGames(steam, o.favorites, o.onlyFavorites === true, limit, own, twins);
      favShown = new Set(favorites);
      for (const [id, twin] of twins) if (favorites.has(id)) favShown.add(twin.id);
      // how many are installed: also when the tiles shown stay the same (a game found beyond the ones shown)
      const n = steam.length + own.length;
      count.textContent = n ? ' ' + n : '';
      // the count is in the key too: the empty message depends on it (no games at all, or none of your favorites)
      const key = JSON.stringify([games, n, [...favShown], data?.running, data?.enabled, data?.found, data?.error, failed, armed, busy]);
      if (!force && key === lastKey) return;
      lastKey = key;
      box.classList.toggle('sl-can-launch', canLaunch);
      if (!own.length && !others.length) {
        if (!data) { message(t(failed ? 'w.unavailable' : 'w.loading')); return; }
        if (!data.enabled) { message(t('w.steamlib.off')); return; }
        if (!data.found) { message(t('w.steamlib.notFound')); return; }
        if (data.error && !games.length) { message(t('w.steamlib.unreadable')); return; }
      }
      // nothing shown although games are installed (Steam's, or only ones found outside it): none of them is a favorite
      if (!games.length) { message(t(n ? 'w.steamlib.noFavorites' : 'w.steamlib.empty')); return; }
      // a tile that had the focus (a keyboard or switch user) keeps it in its new copy, so a second Enter confirms
      const focused = grid.contains(document.activeElement) ? document.activeElement.dataset?.id : null;
      grid.replaceChildren(...games.map(tile));
      if (focused) grid.querySelector(`.sl-tile[data-id="${CSS.escape(focused)}"]`)?.focus();
    };
    // an update under way is followed every 5 s; otherwise the list changes rarely and is read every 30 s
    let fast = false;
    const tick = every(5000, async () => {
      const ok = await load();
      render();
      fast = !!data?.games?.some((g) => g.state === 'updating');
      return ok;
    }, 5000);
    const slow = every(30_000, () => tick(), 5000);
    return { update: () => { (fast || !data ? tick : slow)(); render(); }, destroy: () => clearTimeout(armTimer) };
  },
};
