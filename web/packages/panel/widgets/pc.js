import { API, curPage, pages, PANEL_HEADERS, gotoPageRef, h, shortDur, t, toast, tp } from '../main.js';

// ---------------------------------------------------------------- phone & PC
// Your own HTML / CSS / JavaScript in a sandboxed iframe (no access to the panel, the agent or the phone). It gets
// the panel's data through window.phonebox: phonebox.on('state' | 'push' | 'weather' | 'work' | 'quotas', fn),
// phonebox.data, and may ask for phonebox.run(shortcutId), phonebox.run(shortcutId, number) (for a key whose settings
// give a value range, #677) or phonebox.goto(page).
// A dragged slider calls run(id, value) for every move. The prelude sends one value per key at most every VALUE_GAP ms,
// always the newest, and the last one when the moves stop, so the key ends where the slider did. The agent itself
// refuses more than 4 values a second for one key (429). The pace runs on performance.now(), so a change of the wall
// clock cannot hold a value back; each value carries when it was asked for (timeOrigin + now, a time every frame
// shares, and never the same twice in one frame), so the panel can drop one that another widget has already overtaken. A value still held back when the
// widget goes away (the layout is rebuilt on a turn of the phone) is sent as the frame unloads.
export const VALUE_GAP = 300;
export const HTML_PRELUDE = `<!doctype html><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<meta name="color-scheme" content="dark"><style>:root{color-scheme:dark}html,body{margin:0;height:100%;background:transparent;color:#eef2f6;font-family:Roboto,"Segoe UI",system-ui,sans-serif;overflow:hidden}</style>
<script>(function(){var subs={},data={},vals=Object.create(null),last=0,post=function(m){m.frame='__PB_FRAME__';parent.postMessage(m,'*')};window.phonebox={data:data,
on:function(k,f){(subs[k]=subs[k]||[]).push(f);if(data[k]!==undefined)try{f(data[k])}catch(e){console.error(e)}},
run:function(id,v){id=String(id);if(v===undefined||v===null)return post({phonebox:'run',id:id});v=Number(v);if(!isFinite(v))return;
var now=performance.now(),q=vals[id]||(vals[id]={at:-1e9});q.v=v;q.asked=last=Math.max(performance.timeOrigin+now,last+0.001);if(q.timer)return;var wait=q.at+${VALUE_GAP}-now;
if(wait<=0){q.at=now;return post({phonebox:'run',id:id,value:v,asked:q.asked})}
q.timer=setTimeout(function(){q.timer=0;q.at=performance.now();post({phonebox:'run',id:id,value:q.v,asked:q.asked})},wait)},
goto:function(p){parent.postMessage({phonebox:'goto',page:p},'*')}};
addEventListener('pagehide',function(){for(var id in vals){var q=vals[id];if(q.timer){clearTimeout(q.timer);q.timer=0;post({phonebox:'run',id:id,value:q.v,asked:q.asked})}}});
addEventListener('message',function(e){var m=e.data;if(!m||m.phonebox!=='data')return;data[m.kind]=m.value;(subs[m.kind]||[]).forEach(function(f){try{f(m.value)}catch(err){console.error(err)}})});})();<\/script>`;
export const HTML_KINDS = ['state', 'push', 'weather', 'work', 'quotas'];

export const httpUrl = (v) => (typeof v === 'string' && /^https?:\/\/[^\s]+$/i.test(v.trim()) ? v.trim() : '');

// A web page by address (http or https), in a frame of its own: it loads in its own origin, so it keeps its storage and
// cookies (a sign-in) yet cannot reach the panel, and it may not navigate the panel away. No popups either: the app has
// no second window, so a link opening one would replace the panel.
// Android 5 and 6 do not read network_security_config, which keeps a redirect from bringing someone else's page to the
// panel's http address, so no web page is shown there.
const androidVersion = Number((/Android (\d+)/.exec(navigator.userAgent) || [])[1]);
export const webPagesAllowed = !(androidVersion < 7);

export function webFrame(box, url) {
  if (!webPagesAllowed) {
    box.append(h('div', 'empty', tp('A web page needs Android 7 or later')));
    return null;
  }
  const frame = h('iframe', 'html-frame');
  frame.setAttribute('sandbox', 'allow-scripts allow-same-origin allow-forms allow-modals allow-downloads');
  frame.setAttribute('allow', 'fullscreen; autoplay');
  frame.src = url;
  // Not clipped by the card's rounded corners: Android WebView then drops the page's own rounded clips (cards
  // of a Home Assistant dashboard draw their graphs and blurred art as plain rectangles).
  box.classList.add('url-html');
  box.append(frame);
  return frame;
}

// Battery levels of the PC's wireless devices (agent: BatteryMonitor) and, optionally, the panel phone itself.
export const BAT_ICONS = { headphones: '🎧', mouse: '🖱️', keyboard: '⌨️', controller: '🎮', laptop: '💻', pen: '🖊️', phone: '📱', other: '🔋' };

// ---- Discord "side by side" layout ----------------------------------------------------------------------------
export const dcImg = (kind, id, hash) => `${API}/discord/img?kind=${kind}&id=${encodeURIComponent(id)}&hash=${encodeURIComponent(hash)}`;
// a round logo: the image once it has loaded, the first letter until then (and when there is no image)
export const dcIco = (src, name, cls) => {
  const w = h('span', cls, (name || '?').trim().charAt(0).toUpperCase() || '?');
  if (src) { const im = new Image(); im.alt = ''; im.onload = () => w.replaceChildren(im); im.src = src; }
  return w;
};

// Discord mutes the microphone while you are deafened, so the mic shows off then too
export const dcCall = (kind, s) => {
  const on = kind === 'mute' ? s.muted || s.deafened : kind === 'deafen' ? s.deafened : false;
  const ic = kind === 'mute' ? (on ? 'mic-off' : 'mic') : kind === 'deafen' ? (on ? 'headphone-off' : 'headphones') : 'log-out';
  const label = t(kind === 'mute' ? (on ? 'w.discord.micOff' : 'w.discord.mic') : kind === 'deafen' ? (on ? 'w.discord.soundOff' : 'w.discord.sound') : 'w.discord.leave');
  return { on, ic, label };
};
// A voice action, with a deadline over the request and its answer: a stalled one must not leave the buttons busy. It is
// never sent again by itself (it toggles); the caller reads the state afresh instead.
export const dcPost = async (path) => {
  const ctl = new AbortController();
  let timer;
  const deadline = new Promise((_, fail) => { timer = setTimeout(() => { ctl.abort(); fail(new Error('timeout')); }, 8000); });
  try {
    await Promise.race([deadline, (async () => {
      const r = await fetch(`${API}/discord/${path}`, { method: 'POST', cache: 'no-store', headers: PANEL_HEADERS, signal: ctl.signal });
      if (!r.ok) toast((await r.json().catch(() => ({}))).error || t('w.discord.failed'), 'err');
    })()]);
  } catch (_) { toast(t('panel.pcNoAnswer'), 'err'); } finally { clearTimeout(timer); }
};
// what the agent's share error codes mean (DiscordShareError.Code)
const DC_SHARE_ERRORS = { off: 'w.discord.shareOff', notAllowed: 'w.discord.shareApprove', unknown: 'w.discord.shareUnknown', noCall: 'w.discord.shareJoin',
  sharing: 'w.discord.shareAlready', gone: 'w.discord.shareGone', notDirect: 'w.discord.shareNotDirect' };
// Start ("app" with a pid, "pick" for Discord's own picker on the computer) or stop a share. Never sent twice by
// itself: the same command starts and stops.
export const dcShareAct = async (action, pid) => {
  const ctl = new AbortController();
  let timer;
  const deadline = new Promise((_, fail) => { timer = setTimeout(() => { ctl.abort(); fail(new Error('timeout')); }, 12000); });
  try {
    await Promise.race([deadline, (async () => {
      const r = await fetch(`${API}/discord/share/${action}` + (pid ? '?pid=' + pid : ''), { method: 'POST', cache: 'no-store', headers: PANEL_HEADERS, signal: ctl.signal });
      if (r.ok) return;
      const { code } = await r.json().catch(() => ({}));
      toast(t(DC_SHARE_ERRORS[code] || 'w.discord.failed'), 'err');
    })()]);
  } catch (_) { toast(t('panel.pcNoAnswer'), 'err'); } finally { clearTimeout(timer); }
};

export const dcVisible = (box, page) => box.isConnected && !document.hidden && pages[curPage] === page && !box.closest('.stack-item:not(.active)');

// ---- Discord current-channel bar ---------------------------------------------------------------------------------
// The bar asks the Discord widget to open a tab: go to the first page that holds one; only a Discord widget on that
// page picks the request up, once it is on screen. A Discord widget inside a Smart Stack is not looked for: the stack
// shows one card at a time, so the request could not say which.
let dcWant = null;
export const dcOpen = (tab) => {
  // the first page whose own Discord widget is built on this screen: one on a tablet-only row is not built on a phone
  const sections = [...document.querySelectorAll('#pager > .page')];
  const target = pages[sections.findIndex((sec) => [...sec.querySelectorAll('.w-discord')].some((el) => !el.closest('.stack-item')))];
  if (!target) { toast(t('w.discord.addWidget'), 'err'); return; }
  dcWant = { tab, page: target };
  gotoPageRef(pages.indexOf(target) + 1);
};
/** The tab the bar asked this widget to open, taken once: only on the page the request was for, and only once it shows. */
export const dcTake = (page, shown) => {
  if (!dcWant || dcWant.page !== page || !shown) return null;
  const { tab } = dcWant;
  dcWant = null;
  return tab;
};

// Steam friends presence via the local agent's Web API connection. The API key never reaches the phone.
const steamAvatarUrls = new Map();
const steamAvatarPending = new Map();
const steamAvatarFailedUntil = new Map();
const steamAvatarTimers = new Map();
const STEAM_AVATAR_CACHE_LIMIT = 200;
const STEAM_AVATAR_REFRESH_MS = 24 * 60 * 60 * 1000;
const STEAM_AVATAR_RETRY_MS = 60_000;
let steamAvatarPortraitObserver = null;

function rememberSteamAvatar(id, url) {
  const previous = steamAvatarUrls.get(id);
  steamAvatarUrls.delete(id);
  steamAvatarUrls.set(id, { url, refreshedAt: Date.now() });
  while (steamAvatarUrls.size > STEAM_AVATAR_CACHE_LIMIT) {
    const [oldId, oldAvatar] = steamAvatarUrls.entries().next().value;
    steamAvatarUrls.delete(oldId);
    URL.revokeObjectURL(oldAvatar.url);
  }
  return previous;
}

function steamAvatarRoots(id) {
  return [...document.querySelectorAll('.st-portrait[data-steam-id]')]
    .filter((root) => root.dataset.steamId === id && root.isConnected);
}

function pruneSteamAvatarTimers() {
  const mounted = new Set([...document.querySelectorAll('.st-portrait[data-steam-id]')]
    .filter((root) => root.isConnected).map((root) => root.dataset.steamId));
  for (const [id, timer] of steamAvatarTimers) {
    if (mounted.has(id)) continue;
    clearTimeout(timer.handle);
    steamAvatarTimers.delete(id);
    steamAvatarFailedUntil.delete(id);
  }
  if (!steamAvatarTimers.size && steamAvatarPortraitObserver) {
    steamAvatarPortraitObserver.disconnect();
    steamAvatarPortraitObserver = null;
  }
}

function watchSteamAvatarPortraits() {
  if (steamAvatarPortraitObserver || !document.documentElement) return;
  steamAvatarPortraitObserver = new MutationObserver(pruneSteamAvatarTimers);
  steamAvatarPortraitObserver.observe(document.documentElement, { childList: true, subtree: true });
}

function scheduleSteamAvatarTimer(id, dueAt) {
  const existing = steamAvatarTimers.get(id);
  if (existing?.dueAt === dueAt) return;
  if (existing) clearTimeout(existing.handle);
  const timer = { dueAt, handle: setTimeout(() => {
    steamAvatarTimers.delete(id);
    if (steamAvatarRoots(id).length) loadSteamAvatar(id);
    else steamAvatarFailedUntil.delete(id);
  }, Math.max(0, dueAt - Date.now())) };
  steamAvatarTimers.set(id, timer);
  watchSteamAvatarPortraits();
  queueMicrotask(pruneSteamAvatarTimers);
}

function showSteamAvatar(root, url) {
  const image = root._steamAvatarImage;
  const fallback = root._steamAvatarFallback;
  const id = root.dataset.steamId;
  image.onerror = () => {
    if (steamAvatarUrls.get(id)?.url === url) {
      steamAvatarUrls.delete(id);
      URL.revokeObjectURL(url);
    }
    if (image.isConnected) image.replaceWith(fallback);
    const dueAt = Date.now() + STEAM_AVATAR_RETRY_MS;
    steamAvatarFailedUntil.set(id, dueAt);
    scheduleSteamAvatarTimer(id, dueAt);
  };
  image.src = url;
  if (fallback.parentNode === root) fallback.replaceWith(image);
  if (typeof image.decode === 'function') return image.decode().catch(() => {});
  if (image.complete) return Promise.resolve();
  return new Promise((resolve) => {
    image.addEventListener('load', resolve, { once: true });
    image.addEventListener('error', resolve, { once: true });
  });
}

function updateMountedSteamAvatars(id, url, previous) {
  const updates = steamAvatarRoots(id).map((root) => showSteamAvatar(root, url));
  Promise.all(updates).then(() => {
    if (previous && previous.url !== url) URL.revokeObjectURL(previous.url);
  });
}

function scheduleSteamAvatarRefresh(id, avatar) {
  const failedUntil = steamAvatarFailedUntil.get(id) || 0;
  const dueAt = failedUntil > Date.now() ? failedUntil : avatar.refreshedAt + STEAM_AVATAR_REFRESH_MS;
  scheduleSteamAvatarTimer(id, dueAt);
}

function loadSteamAvatar(id) {
  if (steamAvatarPending.has(id)) return steamAvatarPending.get(id);
  const failedUntil = steamAvatarFailedUntil.get(id) || 0;
  if (failedUntil > Date.now()) {
    scheduleSteamAvatarTimer(id, failedUntil);
    return Promise.resolve(null);
  }
  const pending = fetch(`${API}/steam/avatar?id=${encodeURIComponent(id)}`, { cache: 'no-store', headers: PANEL_HEADERS })
    .then((response) => { if (!response.ok) throw new Error('avatar unavailable'); return response.blob(); })
    .then((blob) => {
      const url = URL.createObjectURL(blob);
      const previous = rememberSteamAvatar(id, url);
      steamAvatarFailedUntil.delete(id);
      const timer = steamAvatarTimers.get(id);
      if (timer) { clearTimeout(timer.handle); steamAvatarTimers.delete(id); }
      updateMountedSteamAvatars(id, url, previous);
      scheduleSteamAvatarRefresh(id, steamAvatarUrls.get(id));
      return url;
    }).catch(() => {
      const dueAt = Date.now() + STEAM_AVATAR_RETRY_MS;
      steamAvatarFailedUntil.set(id, dueAt);
      scheduleSteamAvatarTimer(id, dueAt);
      return null;
    }).finally(() => steamAvatarPending.delete(id));
  steamAvatarPending.set(id, pending);
  return pending;
}

export function steamPortrait(friend) {
  const name = friend.name || t('w.steam.user');
  const fallback = h('span', 'st-avatar-fallback', [...name.trim()][0]?.toLocaleUpperCase() || '🎮');
  const portrait = h('span', 'st-portrait', fallback);
  if (friend.hasAvatar) {
    portrait.dataset.steamId = friend.id;
    const image = h('img', 'st-avatar');
    image.alt = '';
    image.loading = 'lazy';
    image.decoding = 'async';
    image.referrerPolicy = 'no-referrer';
    portrait._steamAvatarImage = image;
    portrait._steamAvatarFallback = fallback;
    const cached = steamAvatarUrls.get(friend.id);
    if (cached) {
      steamAvatarUrls.delete(friend.id);
      steamAvatarUrls.set(friend.id, cached);
      showSteamAvatar(portrait, cached.url);
      scheduleSteamAvatarRefresh(friend.id, cached);
    } else {
      loadSteamAvatar(friend.id);
    }
  }
  if (Number.isInteger(friend.state)) portrait.append(h('i', `st-dot state-${friend.state}`));
  return portrait;
}

export function refreshSteamTimes(box) {
  box.querySelectorAll('.st-sub[data-last-logoff]').forEach((label) => {
    const lastLogoff = Number(label.dataset.lastLogoff);
    if (lastLogoff > 0) label.textContent = t('w.steam.lastSeen', { time: shortDur(Date.now() - lastLogoff * 1000) });
  });
  box.querySelectorAll('.st-time[data-at]').forEach((label) => {
    const at = Number(label.dataset.at);
    const age = Math.max(0, Date.now() - at);
    label.textContent = age < 60_000 ? t('time.justNow') : t('time.ago', { dur: shortDur(age) });
  });
}

// Home Assistant entities through the agent (which holds the token). Tap a light, switch, scene… to switch it,
// when the widget allows it.
export const HA_ICONS = {
  light: '💡', switch: '🔌', fan: '🌀', cover: '🪟', media_player: '🎵', scene: '🎬', script: '📜', automation: '🤖',
  climate: '🌡️', person: '🧑', vacuum: '🧹', camera: '📷', input_boolean: '🔘', button: '🔘', input_button: '🔘', sun: '☀️', weather: '⛅',
};
export const HA_CLASS_ICONS = {
  temperature: '🌡️', humidity: '💧', power: '⚡', energy: '⚡', battery: '🔋', illuminance: '☀️', door: '🚪', garage_door: '🚪',
  window: '🪟', motion: '🏃', occupancy: '🧍', presence: '🧍', moisture: '💧', smoke: '🔥', gas: '🔥', co2: '🫧', carbon_dioxide: '🫧',
  pm25: '🌫️', connectivity: '📶', plug: '🔌', outlet: '🔌', lock: '🔒', sound: '🔊', vibration: '📳',
};
export const HA_SWITCHABLE = new Set(['light', 'switch', 'fan', 'input_boolean', 'automation', 'siren', 'humidifier', 'group', 'cover', 'media_player',
  'scene', 'script', 'button', 'input_button', 'lock', 'vacuum']);

export const HA_ACTIVE = new Set(['on', 'open', 'opening', 'unlocked', 'playing', 'home', 'cleaning', 'heat', 'cool', 'heat_cool', 'auto', 'detected']);

export function haState(e) {
  const s = e.state, dom = e.id.split('.')[0], dc = e.deviceClass;
  if (s === 'unavailable' || s === 'unknown') return s === 'unknown' ? '—' : t('w.unavailable');
  if (dom === 'binary_sensor') {
    const on = s === 'on';
    if (['door', 'window', 'garage_door', 'opening'].includes(dc)) return on ? tp('Open') : tp('Closed');
    if (['motion', 'occupancy', 'presence'].includes(dc)) return on ? tp('Detected') : tp('No detection');
    if (dc === 'moisture') return on ? tp('Wet') : tp('Dry');
    return on ? tp('On') : tp('Off');
  }
  if (dom === 'scene' || dom === 'script' || dom === 'button' || dom === 'input_button') return tp('Run');
  if (/^-?\d+(\.\d+)?$/.test(s)) { const n = +s; return (Math.abs(n) >= 100 ? Math.round(n) : Math.round(n * 10) / 10) + (e.unit ? ' ' + e.unit : ''); }
  return s.replace(/_/g, ' ').replace(/^./, (c) => c.toUpperCase());
}

