import { API, h, t } from '../main.js';

// ---------------------------------------------------------------- Steam library (read from Steam's files by the agent)

/** Up to two letters of a game's name, shown until (or instead of) its cover. */
export const gameInitials = (name) => String(name || '?').split(/[\s:._–-]+/).filter(Boolean).slice(0, 2)
  .map((w) => Array.from(w)[0]).join('').toUpperCase() || '?';

/** A game's cover over its initials: from Steam's library cache, or for one of your own games the picture uploaded
 *  for its shortcut. */
export function gameCover(game) {
  const wrap = h('div', 'sl-cover', h('span', 'sl-initials', gameInitials(game.name)));
  const src = game.shortcut ? `${API}/shortcuts/icon?id=${encodeURIComponent(game.shortcut)}&upload=true`
    : `${API}/steam/cover?id=${encodeURIComponent(game.id)}`;
  if (game.cover) {
    const img = h('img');
    img.alt = '';
    img.decoding = 'async';
    img.loading = 'lazy';
    img.addEventListener('load', () => wrap.classList.add('has-art'), { once: true });
    img.addEventListener('error', () => img.remove(), { once: true });
    img.src = src;
    wrap.append(img);
  }
  return wrap;
}

/** What a tile says under the name: playing now, an update and its progress, or nothing. */
export function gameStatus(game, running) {
  if (running) return t('w.steamlib.playing');
  const n = game.progress != null ? Math.round(game.progress * 100) : null;
  if (game.state === 'updating') return n != null ? t('w.steamlib.updatingPct', { n }) : t('w.steamlib.updating');
  if (game.state === 'paused') return n != null ? t('w.steamlib.pausedPct', { n }) : t('w.steamlib.paused');
  if (game.state === 'update') return t('w.steamlib.queued');
  return '';
}

/** The agent answers a refused start with a code; the phone says it in the panel language. */

/**
 * The games a widget shows: its favorites first, in the order they were picked, then your own games (picked by hand,
 * so they count as chosen too), then (unless "only favorites" is on) the rest, most recently played first as the agent
 * sends them; at most `limit`. `twins` (foundTwins) maps a found game left out as one of your own games to that game,
 * so a favorite found game is shown first as that game, and only there.
 */
export function pickGames(games, favorites, onlyFavorites, limit, own = [], twins = new Map()) {
  const favs = (Array.isArray(favorites) ? favorites : []).map(String);
  const byId = new Map((games || []).map((g) => [g.id, g]));
  // a favorite found game left out as one of your own games (twins) keeps its place, as that game
  const first = [...new Set(favs.map((id) => byId.get(id) || twins.get(id)).filter(Boolean))];
  const rest = onlyFavorites ? [] : (games || []).filter((g) => !favs.includes(g.id));
  return [...first, ...own.filter((g) => !first.includes(g)), ...rest].slice(0, limit);
}

/**
 * Your own games: the shortcuts ticked in the widget's "Other games" option, in the order of the shortcut list, as
 * tiles next to the Steam ones (a game Steam does not know, a mod, another launcher's game). The id starts with "sc:",
 * which no Steam app id does; a shortcut that was removed is skipped.
 */
export function ownGames(ids, shortcuts) {
  const want = new Set((Array.isArray(ids) ? ids : []).map(String));
  return (Array.isArray(shortcuts) ? shortcuts : []).filter((s) => s && want.has(String(s.id))).map((s) => ({
    id: 'sc:' + s.id, shortcut: String(s.id), name: String(s.label || '').trim() || String(s.id),
    state: 'ready', progress: null, cover: s.iconRev != null && s.iconUpload === true }));
}

/**
 * The games the agent found outside Steam, as tiles: their store art (portrait) or else their program's icon is
 * the cover. One that is already one of this widget's own games (a shortcut ticked in its "Other games" that
 * starts a program in the game's folder, or has the game's name) is left out, so a game is not shown twice.
 */
export function otherGames(found, own = []) {
  return (Array.isArray(found) ? found : []).filter((g) => g && typeof g.id === 'string' && g.id.startsWith('x:') && !twinOf(g, own))
    .map((g) => ({ id: g.id, name: String(g.name || ''), source: String(g.source || ''), state: 'ready', progress: null, cover: g.cover === true, art: g.art === true }));
}

/** The one of your own games that stands for a found game, or undefined: first one whose shortcut the agent names as
 *  starting a program in the game's folder (g.shortcuts), whatever its place among your own games; only without such a
 *  shortcut, one with the game's name. */
const twinOf = (g, own) => {
  const ids = Array.isArray(g.shortcuts) ? g.shortcuts.map(String) : [];
  const name = String(g.name || '').trim().toLowerCase();
  return own.find((o) => ids.includes(String(o.shortcut))) || own.find((o) => o.name.trim().toLowerCase() === name);
};

/** The found games that otherGames leaves out, each with the own game shown in its place: a favorite found game keeps
 *  its position as that game (pickGames). */
export function foundTwins(found, own = []) {
  const twins = new Map();
  for (const g of Array.isArray(found) ? found : []) {
    const twin = g && typeof g.id === 'string' && g.id.startsWith('x:') ? twinOf(g, own) : undefined;
    if (twin) twins.set(g.id, twin);
  }
  return twins;
}

