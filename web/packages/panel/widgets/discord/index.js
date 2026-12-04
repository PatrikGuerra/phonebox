// discord: moved out of widgets/pc.js as it was (V2c of android-legacy/docs/plano-vite.md).
import { API, LOCALE, PANEL_HEADERS, PREVIEW, api, cfg, cfgVersion, configMark, configReadSince, curPage, emo, en, h, haptic, icon, labelled, loadConfig, localWriteStored, pages, rich, store, t, toast } from '../../main.js';
import { W } from '../../registry.js';
import { dcCall, dcIco, dcImg, dcPost, dcShareAct, dcTake, dcVisible } from '../pc.js';

const dcGid = (c) => c.guildId || c.guild || 'other';

// servers picked or joined lately, newest first: the focus layout shows them next to the server switcher
const dcRecent = (gid) => { if (gid) store.set('dc-recent', [gid, ...store.get('dc-recent', []).filter((g) => g !== gid)].slice(0, 6)); return store.get('dc-recent', []); };

const dcLive = () => h('span', 'dcf-badge', t('w.discord.live'));

// The Discord widget's "side by side" layout (layout: focus), sized for a tablet or a large widget: on the left the server switcher (with the
// servers used lately), the channel you are in with who is there, and round call buttons (mic, sound, screen share,
// chat, leave); on the right tabs for the chosen server's voice channels, the chat and the screen share. Uses the same
// agent endpoints as the list layout.
const dcFocus = {
  create(box, { o, page }) {
    box.classList.add('dcf');
    let data = null, lastKey = '', busy = null;
    let sel = null, picking = false, seenChannel = null, lastView = '';
    let tab = 'chan', share = null, shareBusy = null, shareWaiting = 0, shareNext = 0;
    let chat = null, chatPick = false, pickGuild = null, chatAsked = 0, chatWaiting = 0, chatNext = 0;
    const load = async () => { try { data = await api('/discord'); } catch (_) {} };
    const act = async (action, channel) => {
      if (busy) return; // one press at a time: a double tap must not toggle twice
      haptic();
      busy = action + (channel || ''); render(true);
      await dcPost(action + (channel ? '?channel=' + encodeURIComponent(channel) : ''));
      await new Promise((done) => setTimeout(done, 600));
      await load(); busy = null; render(true);
    };
    // The state is asked for beside the window list: an answer older than one already used is dropped, and a state-only
    // answer keeps the list it doesn't carry.
    let shareAsked = 0, shareUsed = 0;
    const loadShare = async (apps) => {
      const n = ++shareAsked;
      shareWaiting++;
      try {
        const r = await api('/discord/share' + (apps ? '?apps=true' : ''), undefined, 8000);
        if (n > shareUsed) {
          shareUsed = n;
          // an app list that comes back after the share tab was left keeps only the state: no name, no apps
          share = apps && tab === 'share' ? r : { ...r, name: apps ? null : r.name, apps: apps ? null : share?.apps ?? null };
        }
      } catch (_) {} finally { shareWaiting--; }
    };
    const loadChat = async () => {
      const n = ++chatAsked; // only the newest answer counts: an older one may be for another server or channel
      const forGuild = chatPick ? pickGuild : null;
      chatWaiting++;
      try {
        const c = await api('/discord/chat' + (chatPick ? '?picker=true' + (pickGuild ? '&guild=' + encodeURIComponent(pickGuild) : '') : ''), undefined, 8000);
        if (n === chatAsked) chat = { ...c, forGuild };
      } catch (_) {} finally { chatWaiting--; }
    };
    const openTab = (to) => {
      // leaving the share view: the shared app's name and the window list are not kept around
      if (tab === 'share' && to !== 'share' && share) share = { ...share, name: null, apps: null };
      tab = to; picking = false; chatPick = false; pickGuild = null;
      if (to === 'chat') { chat = null; loadChat().then(() => render(true)); }
      if (to === 'share') loadShare(true).then(() => render(true));
      render(true);
    };
    const shareAct = async (action, pid) => {
      if (shareBusy) return;
      haptic();
      shareBusy = action + (pid || ''); render(true);
      await dcShareAct(action, pid);
      shareBusy = null;
      // the window list only while the share tab is on screen; off screen the next visit asks for it
      await loadShare(tab === 'share' && visible());
      render(true);
    };
    const chooseChat = async (channel) => {
      haptic();
      chatPick = false; pickGuild = null;
      try { await api('/discord/chat/choose?channel=' + encodeURIComponent(channel), 'POST', 5000); } catch (_) { toast(t('w.discord.failed'), 'err'); }
      // reading marks the messages seen: only while the chat is on screen; otherwise the poll reads it on return
      if (tab === 'chat' && visible()) await loadChat();
      render(true);
    };
    const when = (ms) => {
      if (!ms) return '';
      const d = new Date(ms), now = new Date();
      const time = d.toLocaleTimeString(LOCALE, { hour: '2-digit', minute: '2-digit' });
      return d.toDateString() === now.toDateString() ? time : d.toLocaleDateString(LOCALE, { day: 'numeric', month: 'short' }) + ' ' + time;
    };
    const note = (text) => h('div', 'dcf-note', text);
    const visible = () => dcVisible(box, page);
    // Who is speaking changes several times a second: that only moves the ring on the chips already drawn.
    const rings = new Map();
    const ring = () => { for (const m of data?.snapshot?.members || []) rings.get(m.id)?.classList.toggle('speaking', !!m.speaking); };

    const chatPanel = () => {
      const c = chat;
      if (!c) return [note(t('w.loading'))];
      if (!c.enabled) return [note(t('w.discord.chatOff'))];
      if (!c.ready) return [note(c.error || t('w.discord.chatApprove'))];
      const head = h('button', 'dcf-pick' + (chatPick ? ' open' : ''), icon(c.voice ? 'volume-2' : 'hash'),
        h('span', null, c.channel ? (c.voice ? t('w.discord.voiceChat') + ' · ' : '') + (c.channel.name || '') : t('w.discord.pickChannel')), icon('chevron-down'));
      head.addEventListener('click', () => { haptic(); chatPick = !chatPick; pickGuild = null; loadChat().then(() => render(true)); render(true); });
      const bar = h('div', 'dcf-chatbar', head, h('span', 'dcf-ro', t('w.discord.readOnly')));
      if (data?.widgetControl && c.channel) {
        const open = labelled(h('button', 'dcf-open', icon('external-link'), h('span', null, t('w.discord.openInDiscord'))), t('w.discord.openInDiscord'));
        open.addEventListener('click', async () => { haptic(); try { await api('/discord/chat/open', 'POST', 5000); } catch (_) { toast(t('w.discord.failed'), 'err'); } });
        bar.append(open);
      }
      if (chatPick) {
        const rows = [];
        const dot = (on) => (on ? h('span', 'dcf-dot') : null);
        if (!pickGuild) {
          const v = h('button', 'dcf-prow' + (c.voice ? ' cur' : ''), icon('volume-2'), h('span', null, t('w.discord.voiceChat') + (c.callName ? ': ' + c.callName : '')));
          v.addEventListener('click', () => chooseChat('voice'));
          rows.push(v);
          for (const g of c.servers || []) {
            const b = h('button', 'dcf-prow', dcIco(g.icon && dcImg('guild', g.id, g.icon), g.name, 'dcf-av'), h('span', null, g.name), dot(g.unread), icon('chevron-right'));
            b.addEventListener('click', () => { haptic(); pickGuild = g.id; loadChat().then(() => render(true)); render(true); });
            rows.push(b);
          }
        } else {
          const back = h('button', 'dcf-prow back', icon('arrow-left'), h('span', null, (c.servers || []).find((g) => g.id === pickGuild)?.name || ''));
          back.addEventListener('click', () => { haptic(); pickGuild = null; render(true); });
          rows.push(back);
          // until the answer for this server is in, another server's channels must not show under its name
          const channels = c.forGuild === pickGuild ? c.channels : null;
          if (!channels) rows.push(note(t('w.loading')));
          for (const ch of channels || []) {
            const b = h('button', 'dcf-prow' + (!c.voice && c.channel?.id === ch.id ? ' cur' : ''), icon('hash'), h('span', null, ch.name), dot(ch.unread));
            b.addEventListener('click', () => chooseChat(ch.id));
            rows.push(b);
          }
        }
        return [bar, h('div', 'dcf-plist', ...rows)];
      }
      if (!c.channel) return [bar, note(t('w.discord.pickChannel'))];
      if (c.picker) return [bar, note(t('w.loading'))]; // the picker just closed: its answer holds no messages
      const msgs = c.messages || [];
      const list = h('div', 'dcf-msgs', ...msgs.map((m, i) => {
        const same = i > 0 && msgs[i - 1].authorId === m.authorId && m.ts - msgs[i - 1].ts < 5 * 60000;
        const name = h('b', null, m.author + (m.bot ? ' 🤖' : ''));
        if (m.color) name.style.color = m.color;
        const extra = [m.attachments ? '📎 ' + m.attachments : '', !m.text && m.embed ? '🔗 ' + m.embed : ''].filter(Boolean).join(' · ');
        return h('div', 'dcf-msg' + (same ? ' cont' : ''), same ? h('span', 'dcf-mgap') : dcIco(m.avatar && m.authorId && dcImg('user', m.authorId, m.avatar), m.author, 'dcf-mav'),
          h('div', 'dcf-mb', same ? null : h('div', 'dcf-who', name, h('small', null, when(m.ts))), m.text ? h('div', 'dcf-mt', m.text) : null, extra ? h('div', 'dcf-mx', extra) : null));
      }));
      if (!msgs.length) list.append(note(t('w.discord.noMessages')));
      return [bar, list];
    };

    const sharePanel = () => {
      const c = share;
      if (!c) return [note(t('w.loading'))];
      if (!c.enabled) return [note(t('w.discord.shareOff'))];
      if (!c.ready) return [note(c.refused ? t('w.discord.shareRefused') : c.error || t('w.discord.shareApprove'))];
      if (c.active === null) return [note(t('w.discord.shareUnknown'))];
      if (c.active) {
        const stop = h('button', 'dcf-stop' + (shareBusy === 'stop' ? ' busy' : ''), icon('screen-share-off'), h('span', null, t('w.discord.shareStop')));
        if (!shareBusy) stop.addEventListener('click', () => shareAct('stop')); else stop.disabled = true;
        return [h('div', 'dcf-livebox', dcLive(), h('div', 'dcf-lt', h('b', null, c.name ? t('w.discord.sharing', { name: c.name }) : t('w.discord.sharingNow'))), stop)];
      }
      const out = [];
      if (!c.inCall) out.push(note(t('w.discord.shareJoin')));
      const pick = h('button', 'dcf-pickpc' + (shareBusy === 'pick' ? ' busy' : ''), icon('monitor'), h('span', null, t('w.discord.sharePick')));
      if (c.inCall && !shareBusy) pick.addEventListener('click', () => shareAct('pick')); else pick.disabled = true;
      out.push(pick);
      if (c.apps?.length) {
        out.push(h('div', 'dcf-shint', t('w.discord.shareHint')));
        out.push(h('div', 'dcf-grid', ...c.apps.map((a) => {
          const b = h('button', 'dcf-app' + (shareBusy === 'app' + a.pid ? ' busy' : ''), h('span', 'dcf-appi', (a.name || '?').trim().charAt(0).toUpperCase()), h('span', null, a.name));
          if (c.inCall && !shareBusy) b.addEventListener('click', () => shareAct('app', a.pid)); else b.disabled = true;
          return b;
        })));
      }
      return out;
    };

    const renderFocus = (s, ctl) => {
      const joinControl = data.joinControl ?? ctl;
      // screen share switched off (or the Discord widget's Control): nothing of it is kept, the shared app's name included
      if (!data.share) share = null;
      const servers = new Map();
      for (const c of s.channels) { const g = dcGid(c); if (!servers.has(g)) servers.set(g, []); servers.get(g).push(c); }
      const here = s.channelId ? s.channels.find((c) => c.id === s.channelId) : null;
      // Discord lists the channels one server at a time: until the one you are in has come in, it is looked for again
      if (s.channelId !== seenChannel && (here || !s.channelId)) {
        seenChannel = s.channelId;
        if (here) { sel = dcGid(here); dcRecent(sel); store.set('dc-last', { id: here.id }); }
      }
      if (!sel || !servers.has(sel)) sel = dcRecent().find((g) => servers.has(g)) || servers.keys().next().value || null;
      const sname = (gid) => servers.get(gid)?.[0]?.guild || t('w.discord.otherServer');
      const gico = (gid) => { const c = servers.get(gid)?.[0]; return dcIco(c?.guildIcon && c?.guildId && dcImg('guild', c.guildId, c.guildIcon), sname(gid), 'dcf-sico'); };
      const pick = (gid) => { haptic(); sel = gid; picking = false; dcRecent(gid); render(true); };
      const switcher = h('button', 'dcf-switch' + (picking ? ' open' : ''), sel ? gico(sel) : null, h('span', 'dcf-sname', sel ? sname(sel) : t('w.discord.servers')), icon('chevron-down'));
      // through openTab, so leaving the share tab for the server list drops the shared app's name and the app list too
      switcher.addEventListener('click', () => { haptic(); const open = !picking; openTab('chan'); picking = open; render(true); });
      const recents = dcRecent().filter((g) => g !== sel && servers.has(g)).slice(0, 3).map((g) => {
        const b = labelled(h('button', 'dcf-recent', gico(g)), sname(g));
        b.addEventListener('click', () => pick(g));
        return b;
      });
      const live = !!(s.channelId && share?.active);
      // Push to talk without a key in Discord: nobody hears you. Say so, as the list layout does, with the way back to
      // voice activity when the widget may switch the input mode.
      const ptt = () => {
        if (s.inputMode !== 'PUSH_TO_TALK' || s.pttKey) return null;
        const fix = joinControl ? h('button', 'dcf-warnbtn' + (busy === 'inputmode' ? ' busy' : ''), t('w.a.useVoiceActivity')) : null;
        if (fix) { if (!busy) fix.addEventListener('click', () => act('inputmode')); else fix.disabled = true; }
        return h('div', 'dcf-warn', h('span', null, t('w.discord.pttNoKey')), fix);
      };
      let mid;
      if (s.channelId) {
        mid = h('div', 'dcf-now', h('span', 'dcf-label', t('w.discord.voiceChannel'), live ? dcLive() : null), h('div', 'dcf-name', s.channelName || ''),
          h('div', 'dcf-chips', ...s.members.map((m) => {
            const chip = h('span', 'dcf-chip' + (m.speaking ? ' speaking' : '') + (m.deafened ? ' deaf' : m.muted ? ' muted' : ''),
              dcIco(m.avatar && dcImg('user', m.id, m.avatar), m.name, 'dcf-av'), h('span', null, m.name));
            rings.set(m.id, chip);
            return chip;
          })),
          live ? h('div', 'dcf-hint', share.name ? t('w.discord.sharing', { name: share.name }) : t('w.discord.sharingNow')) : null,
          ptt());
      } else {
        // only the id is kept on the phone; the name comes from the list Discord sends. Like the channel tiles, the way
        // back follows the Channels option.
        const lastId = store.get('dc-last', null)?.id;
        const last = o.channels !== false && lastId ? s.channels.find((c) => c.id === lastId) : null;
        const back = last ? h('button', 'dcf-back', icon('rotate-ccw'), h('span', null, t('w.discord.backTo', { name: last.name + (last.guild ? ' · ' + last.guild : '') }))) : null;
        if (back) { if (joinControl && !busy) back.addEventListener('click', () => act('join', last.id)); else back.disabled = true; }
        mid = h('div', 'dcf-empty', h('span', 'dcf-eico', icon('volume-x')), h('div', 'dcf-name', t('w.discord.notInChannel')),
          h('div', 'dcf-hint', t('w.discord.tapToJoin')), back);
      }
      const call = (kind) => {
        const { on, ic, label } = dcCall(kind, s);
        const b = labelled(h('button', `dcf-call ${kind}` + (on ? ' on' : '') + (busy === kind ? ' busy' : ''), h('span', 'dcf-disc', icon(ic)), h('span', 'dcf-cl', label)), label);
        if (ctl && !busy && (kind !== 'leave' || s.channelId)) b.addEventListener('click', () => act(kind)); else b.disabled = true;
        return b;
      };
      // Screen and Chat open their tab on the right; a second tap goes back to the channels
      const tabCall = (kind) => {
        const on = kind === 'share' && live;
        const label = t(kind === 'share' ? (on ? 'w.discord.live' : 'w.discord.screen') : 'w.discord.chat');
        const b = labelled(h('button', `dcf-call ${kind}` + (tab === kind ? ' sel' : '') + (on ? ' live' : ''),
          h('span', 'dcf-disc', icon(kind === 'share' ? 'screen-share' : 'message-square')), h('span', 'dcf-cl', label),
          kind === 'chat' && data.chatUnread && tab !== 'chat' ? h('span', 'dcf-dot') : null), kind === 'share' ? t('w.discord.share') : label);
        b.addEventListener('click', () => { haptic(); openTab(tab === kind ? 'chan' : kind); });
        return b;
      };
      const hasShare = !!data.share, hasChat = !!data.chat;
      if ((tab === 'share' && !hasShare) || (tab === 'chat' && !hasChat)) tab = 'chan';
      const calls = [call('mute'), call('deafen'), hasShare ? tabCall('share') : null, hasChat ? tabCall('chat') : null, call('leave')].filter(Boolean);
      // with the Channels option off there are no servers to pick, as in the list layout
      const showChannels = o.channels !== false;
      if (!showChannels) picking = false;
      const left = h('div', 'dcf-left', showChannels ? h('div', 'dcf-top', switcher, ...recents) : null, mid,
        h('div', 'dcf-calls' + (calls.length > 3 ? ' many' : ''), ...calls));
      const tabs = hasShare || hasChat ? h('div', 'dcf-tabs', ...[['chan', 'w.discord.channelsTab'], hasChat && ['chat', 'w.discord.chat'], hasShare && ['share', 'w.discord.share']]
        .filter(Boolean).map(([k, key]) => {
          const b = h('button', 'dcf-tab' + (tab === k ? ' on' : ''), t(key),
            (k === 'chat' && data.chatUnread && tab !== 'chat') || (k === 'share' && live) ? h('span', 'dcf-dot') : null);
          b.addEventListener('click', () => { haptic(); openTab(k); });
          return b;
        })) : null;
      let right;
      if (tab === 'chat') right = h('div', 'dcf-right chat', tabs, ...chatPanel());
      else if (tab === 'share') right = h('div', 'dcf-right', tabs, ...sharePanel());
      else if (picking) {
        right = h('div', 'dcf-right', tabs, h('div', 'dcf-cap', t('w.discord.servers')), h('div', 'dcf-grid', ...[...servers.keys()].map((g) => {
          const b = h('button', 'dcf-srv' + (g === sel ? ' cur' : ''), gico(g), h('span', null, sname(g)));
          b.addEventListener('click', () => pick(g));
          return b;
        })));
      } else {
        // the channel you are in comes first
        const chans = showChannels ? [...(servers.get(sel) || [])].sort((a, b) => (b.id === s.channelId) - (a.id === s.channelId)) : [];
        right = h('div', 'dcf-right', tabs, showChannels ? h('div', 'dcf-cap', t('w.discord.channelsOf', { name: sel ? sname(sel) : '' })) : null,
          showChannels ? h('div', 'dcf-grid', ...chans.map((c) => {
            const b = h('button', 'dcf-chan' + (c.id === s.channelId ? ' cur' : '') + (busy === 'join' + c.id ? ' busy' : ''), icon('volume-2'), h('span', null, c.name));
            if (joinControl && !busy && c.id !== s.channelId) b.addEventListener('click', () => act('join', c.id));
            return b;
          })) : null);
        if (o.notifications !== false && s.notifications?.length) {
          right.append(h('div', 'dcf-notes', ...s.notifications.slice(0, 4).map((n) => h('div', 'dcf-ntf', h('b', null, n.title), h('span', null, n.body)))));
        }
      }
      // keep the chat's place: follow new messages only when it was showing the newest ones
      const oldList = box.querySelector('.dcf-msgs');
      const stick = !oldList || oldList.scrollHeight - oldList.scrollTop - oldList.clientHeight < 40;
      const oldTop = oldList?.scrollTop ?? 0;
      // Almost any change redraws (a member muting, a notification): the scrolled places stay where they were, as long
      // as the same view is shown (another tab, or the server list, starts at the top).
      const view = tab + (picking ? ':servers' : '') + (chatPick ? ':picker:' + (pickGuild || '') : '');
      const places = view === lastView ? ['.dcf-wrap', '.dcf-right', '.dcf-plist'].map((q) => box.querySelector(q)?.scrollTop ?? 0) : [0, 0, 0];
      lastView = view;
      const wrap = h('div', 'dcf-wrap', left, right);
      box.replaceChildren(wrap);
      ['.dcf-wrap', '.dcf-right', '.dcf-plist'].forEach((q, i) => { const el = box.querySelector(q); if (el) el.scrollTop = places[i]; });
      const list = box.querySelector('.dcf-msgs');
      if (list) list.scrollTop = stick ? list.scrollHeight : oldTop;
    };

    const render = (force = false) => {
      const s0 = data?.snapshot;
      const quiet = s0?.members ? { ...data, snapshot: { ...s0, members: s0.members.map(({ speaking, ...m }) => m) } } : data;
      const key = JSON.stringify([quiet, busy, box.clientHeight, box.clientWidth, sel, picking, tab, share, shareBusy, tab === 'chat' ? chat : null, chatPick, pickGuild]);
      if (!force && key === lastKey) { ring(); return; }
      lastKey = key;
      rings.clear();
      if (!data) { box.replaceChildren(h('div', 'empty', t('w.loading'))); return; }
      if (!data.enabled) { box.replaceChildren(h('div', 'empty', t('w.discord.turnOn'))); return; }
      const s = data.snapshot;
      if (!s.connected) { box.replaceChildren(h('div', 'empty', s.error || t('panel.connecting'))); return; }
      renderFocus(s, data.control);
    };
    // In a channel the widget asks every 500 ms so the speaking ring follows the voice; otherwise every 2 s. Off screen
    // it doesn't ask at all, and catches up within 250 ms of showing.
    let next = 0, asking = false, shown = false;
    const poll = () => {
      const now = visible();
      if (now && !shown) next = 0;
      shown = now;
      if (asking || !now || Date.now() < next) return;
      asking = true;
      load().then(() => { asking = false; next = Date.now() + (data?.snapshot?.channelId ? 500 : 2000); render(); });
    };
    // the share state every 4 s while in a call (the Live badge), every 2 s with the window list while its tab is open
    const pollShare = () => {
      if (!data?.share || shareWaiting || shareBusy || !visible() || Date.now() < shareNext) return;
      if (tab !== 'share' && !data.snapshot?.channelId) { if (share?.active) { share = null; render(); } return; }
      shareNext = Date.now() + (tab === 'share' ? 2000 : 4000);
      loadShare(tab === 'share').then(() => render());
    };
    // the open chat every 2 s, only while its tab is on screen
    const pollChat = () => {
      if (tab !== 'chat' || chatWaiting || !visible() || Date.now() < chatNext) return;
      chatNext = Date.now() + 2000;
      loadChat().then(() => render());
    };
    // 'fast' (every 250 ms) drives the asking; 'tick' (every second) also redraws when the widget's size changes
    return { update: (kind) => {
      poll(); pollShare(); pollChat();
      if (kind !== 'fast') render();
      if (!data?.snapshot?.connected) return;
      // the request is for a Discord widget on the page itself, not a Smart Stack card (as in the list layout)
      const to = box.closest('.stack-item') ? null : dcTake(page, visible());
      if ((to === 'share' && data.share) || (to === 'chat' && data.chat)) openTab(to);
    } };

  },
};

// Discord through the desktop app on the PC: the voice channel / call you are in, who is there, mute / deafen / leave,
// voice channels to join and recent notifications. Buttons only work when the widget allows control.
W.discord = {
  needs: ['tick', 'fast'],
  create(box, ctx) {
    // "focus" (Side by side, a choice) is its own body above; "list", the default, is below
    if (ctx.o.layout === 'focus') return dcFocus.create(box, ctx);
    const { o, page, w } = ctx;
    let data = null, lastKey = '', busy = null;
    const open = new Set(); // servers whose channels are unfolded
    // Favourite servers and voice channels, picked on the phone (★): saved in this widget's options on the computer.
    // A widget inside a Smart Stack or a preview has no saved place of its own to write to.
    let editing = false;
    const canEdit = !PREVIEW && !!w && !String(w.id).includes(':') && !!page?.id;
    // like the agent (DiscordFavorites.Read): text only, each id once, at most 30
    const favs = (key) => (Array.isArray(o[key]) ? [...new Set(o[key].filter((x) => typeof x === 'string' && x))].slice(0, 30) : []);
    let saving = false; // one save at a time: each one carries the settings version the previous one produced
    const fav = async (kind, id, on) => {
      if (saving) return;
      // without a settings version from the computer, what is on screen may be an old copy: nothing is written over it
      if (cfgVersion == null) { toast(t('w.discord.favFailed'), 'err'); return; }
      saving = true;
      const key = kind === 'guild' ? 'favGuilds' : 'favChannels';
      haptic(); render(true);
      try {
        const mark = configMark();
        const r = await api('/widget/' + encodeURIComponent(page.id) + '/' + encodeURIComponent(w.id) + '/discord-favorite?kind=' + kind
          + '&id=' + encodeURIComponent(id) + '&on=' + on + '&version=' + encodeURIComponent(cfgVersion), 'POST', 8000);
        const list = favs(key).filter((x) => x !== id);
        o[key] = on ? [...list, id] : list;
        // keep the panel's own copy of the settings in step, so the saved version doesn't rebuild the page (as Note does)
        if (!configReadSince(mark)) {
          const saved = (cfg.pages || []).find((p) => p.id === page.id)?.widgets?.find((x) => x.id === w.id);
          if (saved) { saved.options = { ...(saved.options || {}), [key]: o[key] }; store.set('cfg', cfg); }
          localWriteStored(r?.version);
        } else await loadConfig(); // a read applied during the save may be from before it: the next save needs the version of this one
      } catch (e) { toast(t(e?.status === 409 ? 'w.discord.favChanged' : 'w.discord.favFailed'), 'err'); }
      saving = false; render(true);
    };
    // a round logo: the image once it has loaded, the first letter until then (and when there is no image)
    const ico = (src, name) => {
      const w = h('span', 'dc-ico', (name || '?').trim().charAt(0).toUpperCase() || '?');
      if (src) { const im = new Image(); im.alt = ''; im.onload = () => w.replaceChildren(im); im.src = src; }
      return w;
    };
    const load = async () => { try { data = await api('/discord'); } catch (_) {} };
    // Chat (read-only, Settings › General › Discord): the widget switches between its usual view and the chat (💬).
    // The agent reads a channel only while the chat is open on screen here; the text is drawn with textContent.
    // With the channel picker open it asks for no messages, so none count as seen while the picker hides them.
    let chatOpen = false, chat = null, picking = false, pickGuild = null, chatAsked = 0, chatWaiting = 0;
    const loadChat = async () => {
      const n = ++chatAsked; // only the newest answer counts: an older one may be for another server or channel
      const forGuild = picking ? pickGuild : null; // the server whose channels the answer lists
      chatWaiting++;
      try {
        const c = await api('/discord/chat' + (picking ? '?picker=true' + (pickGuild ? '&guild=' + encodeURIComponent(pickGuild) : '') : ''), undefined, 8000);
        if (n === chatAsked) chat = { ...c, forGuild };
      } catch (_) {} finally { chatWaiting--; }
    };
    const chooseChat = async (channel) => {
      haptic();
      picking = false; pickGuild = null;
      try { await api('/discord/chat/choose?channel=' + encodeURIComponent(channel), 'POST', 5000); } catch (_) { toast(t('w.discord.failed'), 'err'); }
      // the share view may have taken its place meanwhile: then the poll reads the chosen chat when it shows again
      if (chatOpen && visible()) await loadChat();
      render(true);
    };
    const openInDiscord = async () => {
      haptic();
      try { await api('/discord/chat/open', 'POST', 5000); } catch (_) { toast(t('w.discord.failed'), 'err'); }
    };
    const when = (ms) => {
      if (!ms) return '';
      const d = new Date(ms), now = new Date();
      const time = d.toLocaleTimeString(LOCALE, { hour: '2-digit', minute: '2-digit' });
      return d.toDateString() === now.toDateString() ? time : d.toLocaleDateString(LOCALE, { day: 'numeric', month: 'short' }) + ' ' + time;
    };
    const chatView = () => {
      const c = chat;
      if (!c) return [h('div', 'empty', t('w.loading'))];
      if (!c.enabled) return [h('div', 'empty', t('w.discord.chatOff'))];
      if (!c.ready) return [h('div', 'empty', c.error || t('w.discord.chatApprove'))];
      const head = h('button', 'dc-pick', (picking ? '▾ ' : '▸ ') + (c.channel ? (c.voice ? '🔊 ' : '# ') + (c.channel.name || '') : t('w.discord.pickChannel')),
        c.channel?.guild ? h('small', null, c.channel.guild) : null);
      head.addEventListener('click', () => { haptic(); picking = !picking; pickGuild = null; loadChat().then(() => render(true)); });
      const bar = [head];
      if (data?.widgetControl && c.channel) {
        const open = labelled(h('button', 'dc-open', '↗'), t('w.discord.openInDiscord'));
        open.addEventListener('click', openInDiscord);
        bar.push(open);
      }
      const out = [h('div', 'dc-chatbar', ...bar)];
      if (picking) {
        const rows = [];
        const dot = (on) => (on ? h('span', 'dc-dot') : null);
        if (!pickGuild) {
          const v = h('button', 'dc-pickrow' + (c.voice ? ' cur' : ''), '🔊 ' + t('w.discord.voiceChat') + (c.callName ? ': ' + c.callName : ''));
          v.addEventListener('click', () => chooseChat('voice'));
          rows.push(v);
          for (const g of c.servers || []) {
            const b = h('button', 'dc-pickrow srv', ico(g.icon && img('guild', g.id, g.icon), g.name), h('span', 'dc-pname', g.name), dot(g.unread), h('small', null, '›'));
            b.addEventListener('click', () => { haptic(); pickGuild = g.id; loadChat().then(() => render(true)); });
            rows.push(b);
          }
        } else {
          const back = h('button', 'dc-pickrow back', '‹ ' + ((c.servers || []).find((g) => g.id === pickGuild)?.name || ''));
          back.addEventListener('click', () => { haptic(); pickGuild = null; render(true); });
          rows.push(back);
          // until the answer for this server is in, another server's channels must not show under its name
          const channels = c.forGuild === pickGuild ? c.channels : null;
          if (!channels) rows.push(h('div', 'empty', t('w.loading')));
          for (const ch of channels || []) {
            const b = h('button', 'dc-pickrow' + (!c.voice && c.channel?.id === ch.id ? ' cur' : ''), h('span', 'dc-pname', '# ' + ch.name), dot(ch.unread));
            b.addEventListener('click', () => chooseChat(ch.id));
            rows.push(b);
          }
        }
        out.push(h('div', 'dc-picklist', ...rows));
        return out;
      }
      if (!c.channel) { out.push(h('div', 'empty', t('w.discord.notInChannel'))); return out; }
      if (c.picker) { out.push(h('div', 'empty', t('w.loading'))); return out; } // the picker just closed: its answer holds no messages
      const list = h('div', 'dc-msgs', ...(c.messages || []).map((m, i, all) => {
        const same = i > 0 && all[i - 1].authorId === m.authorId && m.ts - all[i - 1].ts < 5 * 60000;
        const who = h('div', 'dc-who', m.author + (m.bot ? ' 🤖' : ''), h('small', null, when(m.ts)));
        if (m.color) who.style.color = m.color;
        const extra = [m.attachments ? '📎 ' + m.attachments : '', !m.text && m.embed ? '🔗 ' + m.embed : ''].filter(Boolean).join(' · ');
        return h('div', 'dc-msg' + (same ? ' cont' : ''), same ? h('span', 'dc-msgav') : ico(m.avatar && m.authorId && img('user', m.authorId, m.avatar), m.author),
          h('div', 'dc-msgb', same ? null : who, m.text ? h('div', 'dc-msgtext', m.text) : null, extra ? h('div', 'dc-extra', extra) : null));
      }));
      if (!(c.messages || []).length) list.append(h('div', 'empty', t('w.discord.noMessages')));
      out.push(list);
      return out;
    };
    const img = (kind, id, hash) => `${API}/discord/img?kind=${kind}&id=${encodeURIComponent(id)}&hash=${encodeURIComponent(hash)}`;
    const act = async (action, channel) => {
      if (busy) return; // one press at a time: a double tap must not toggle twice
      haptic();
      busy = action + (channel || ''); render(true);
      try {
        const r = await fetch(`${API}/discord/${action}` + (channel ? '?channel=' + encodeURIComponent(channel) : ''), { method: 'POST', cache: 'no-store', headers: PANEL_HEADERS });
        if (!r.ok) toast((await r.json().catch(() => ({}))).error || t('w.discord.failed'), 'err');
      } catch (_) { toast(t('panel.pcNoAnswer'), 'err'); }
      await new Promise((done) => setTimeout(done, 600));
      await load(); busy = null; render(true);
    };
    // Screen share (its own switch in Settings › General › Discord, and control): 🖥️ switches to the share view. The
    // running apps (names only) are asked for only while that view is open on screen.
    let shareOpen = false, share = null, shareBusy = null;
    let shareWaiting = 0;
    const loadShare = async () => {
      shareWaiting++;
      try { share = await api('/discord/share?apps=true', undefined, 8000); } catch (_) {} finally { shareWaiting--; }
    };
    // what the agent answers (DiscordShareError.Code), in the panel's language; anything else is "Discord didn't do it"
    const SHARE_ERRORS = { off: 'w.discord.shareOff', notAllowed: 'w.discord.shareApprove', unknown: 'w.discord.shareUnknown', noCall: 'w.discord.shareJoin',
      sharing: 'w.discord.shareAlready', gone: 'w.discord.shareGone', notDirect: 'w.discord.shareNotDirect' };
    const shareAct = async (action, pid) => {
      if (shareBusy) return;
      haptic();
      shareBusy = action + (pid || ''); render(true);
      // Longer than the agent waits for a share to start. Never sent again by itself: the same command starts and stops.
      const ctl = new AbortController();
      let timer;
      const deadline = new Promise((_, fail) => { timer = setTimeout(() => { ctl.abort(); fail(new Error('timeout')); }, 12000); });
      try {
        await Promise.race([deadline, (async () => {
          const r = await fetch(`${API}/discord/share/${action}` + (pid ? '?pid=' + pid : ''), { method: 'POST', cache: 'no-store', headers: PANEL_HEADERS, signal: ctl.signal });
          if (r.ok) return;
          const { code } = await r.json().catch(() => ({}));
          toast(t(SHARE_ERRORS[code] || 'w.discord.failed'), 'err');
        })()]);
      } catch (_) { toast(t('panel.pcNoAnswer'), 'err'); } finally { clearTimeout(timer); shareBusy = null; }
      if (shareOpen && visible()) await loadShare(); // closed or off screen meanwhile: the apps are not asked for
      render(true);
    };
    const shareView = () => {
      const c = share;
      if (!c) return [h('div', 'empty', t('w.loading'))];
      if (!c.enabled) return [h('div', 'empty', t('w.discord.shareOff'))];
      if (!c.ready) return [h('div', 'empty', c.refused ? t('w.discord.shareRefused') : c.error || t('w.discord.shareApprove'))];
      if (c.active === null) return [h('div', 'empty', t('w.discord.shareUnknown'))];
      const out = [];
      if (c.active) {
        const stop = h('button', 'dc-share stop' + (shareBusy === 'stop' ? ' busy' : ''), emo('⏹️'), ' ', t('w.discord.shareStop'));
        if (!shareBusy) stop.addEventListener('click', () => shareAct('stop')); else stop.disabled = true;
        out.push(h('div', 'dc-sharing', h('span', null, c.name ? t('w.discord.sharing', { name: c.name }) : t('w.discord.sharingNow'))), stop);
        return out;
      }
      if (!c.inCall) out.push(h('div', 'dc-hint', t('w.discord.shareJoin')));
      const pick = h('button', 'dc-share' + (shareBusy === 'pick' ? ' busy' : ''), emo('🖥️'), ' ', t('w.discord.sharePick'));
      if (c.inCall && !shareBusy) pick.addEventListener('click', () => shareAct('pick')); else pick.disabled = true;
      out.push(pick);
      if (c.apps?.length) {
        out.push(h('div', 'dc-hint', t('w.discord.shareHint')));
        out.push(h('div', 'dc-apps', ...c.apps.map((a) => {
          const b = h('button', 'dc-app' + (shareBusy === 'app' + a.pid ? ' busy' : ''), a.name);
          if (c.inCall && !shareBusy) b.addEventListener('click', () => shareAct('app', a.pid)); else b.disabled = true;
          return b;
        })));
      }
      return out;
    };
    // Who is speaking changes several times a second: that only moves the ring on the chips already drawn, since a full
    // redraw recreates every avatar and server icon and they flash while they load again.
    const rings = new Map();
    const ring = () => { for (const m of data?.snapshot?.members || []) rings.get(m.id)?.classList.toggle('speaking', !!m.speaking); };
    const render = (force = false) => {
      const s0 = data?.snapshot;
      const quiet = s0?.members ? { ...data, snapshot: { ...s0, members: s0.members.map(({ speaking, ...m }) => m) } } : data;
      const key = JSON.stringify([quiet, busy, [...open], box.clientHeight, editing, saving, o.favGuilds, o.favChannels, shareOpen, shareBusy, shareOpen ? share : null, chatOpen, picking, pickGuild, chatOpen ? chat : null]);
      if (!force && key === lastKey) { ring(); return; }
      lastKey = key;
      rings.clear();
      // keep the chat's place: follow new messages only when it was showing the newest ones
      const oldList = box.querySelector('.dc-msgs');
      const stick = !oldList || oldList.scrollHeight - oldList.scrollTop - oldList.clientHeight < 40;
      const oldTop = oldList?.scrollTop ?? 0;
      queueMicrotask(() => {
        const list = box.querySelector('.dc-msgs');
        if (list) list.scrollTop = stick ? list.scrollHeight : oldTop;
      });
      if (!data) { box.replaceChildren(h('div', 'empty', t('w.loading'))); return; }
      if (!data.enabled) { box.replaceChildren(h('div', 'w-title', en('Discord')), h('div', 'empty', t('w.discord.turnOn'))); return; }
      const s = data.snapshot;
      if (!s.connected) { box.replaceChildren(h('div', 'w-title', en('Discord')), h('div', 'empty', s.error || t('panel.connecting'))); return; }
      const ctl = data.control;
      // Push to talk counts as "on" for the input mode button: it is the mode where you are silent until you press a key.
      const ptt = s.inputMode === 'PUSH_TO_TALK';
      const shareBtn = () => {
        if (!data.share) { shareOpen = false; return null; }
        const b = labelled(h('button', 'dc-btn share' + (shareOpen ? ' on' : ''), emo('🖥️')), t(shareOpen ? 'w.discord.closeShare' : 'w.discord.share'));
        b.addEventListener('click', () => {
          haptic(); shareOpen = !shareOpen;
          // one view at a time: a chat hidden under the share view would still be read and marked as seen
          if (shareOpen) { chatOpen = false; picking = false; pickGuild = null; share = null; loadShare().then(() => render(true)); }
          render(true);
        });
        return b;
      };
      const btn = (cls, label, on, action) => {
        const b = labelled(h('button', 'dc-btn ' + cls + (on ? ' on' : '') + (busy === action ? ' busy' : ''), label),
          t({ mute: on ? 'w.a.unmuteMic' : 'w.a.muteMic', deafen: on ? 'w.a.undeafen' : 'w.a.deafen', leave: 'w.a.leave',
            inputmode: on ? 'w.a.useVoiceActivity' : 'w.a.usePushToTalk' }[action]));
        // joining and the input mode need more than the current-channel bar's option (mute, deafen and leave only)
        if ((action === 'inputmode' ? data.joinControl ?? ctl : ctl) && !busy) b.addEventListener('click', () => act(action)); else b.disabled = true;
        return b;
      };
      let chatBtn = null;
      if (data.chat) {
        // 💬 switches to the chat; the dot: a channel you opened here has a message you haven't seen
        chatBtn = labelled(h('button', 'dc-btn chat' + (chatOpen ? ' on' : ''), emo('💬'), data.chatUnread && !chatOpen ? h('span', 'dc-dot') : null),
          t(chatOpen ? 'w.discord.closeChat' : 'w.discord.chat'));
        chatBtn.addEventListener('click', () => {
          haptic(); chatOpen = !chatOpen; picking = false; pickGuild = null;
          if (chatOpen) { shareOpen = false; chat = null; loadChat().then(() => render(true)); }
          render(true);
        });
      } else chatOpen = false;
      const kids = [h('div', 'dc-top',
        h('span', 'dc-where', s.channelName ? `${s.channelName}` : t('w.discord.notInChannel')),
        s.channelKind ? h('span', 'dc-kind', s.channelKind) : null,
        btn('mute', emo(s.muted ? '🔇' : '🎙️'), s.muted, 'mute'), btn('deaf', emo(s.deafened ? '🔕' : '🎧'), s.deafened, 'deafen'),
        s.inputMode ? btn('mode', emo(ptt ? '✋' : '🗣️'), ptt, 'inputmode') : null,
        chatBtn,
        s.channelId ? btn('leave', emo('📞'), false, 'leave') : null,
        shareBtn())];
      // Push to talk without a key in Discord: nobody hears you, and nothing else on screen says so.
      if (ptt && !s.pttKey) kids.push(h('div', 'dc-warn', t('w.discord.pttNoKey')));
      if (shareOpen) { box.replaceChildren(...kids, ...shareView()); return; }
      if (chatOpen) { box.replaceChildren(...kids, ...chatView()); return; }
      if (s.channelId && s.members.length) {
        kids.push(h('div', 'dc-members', ...s.members.map((m) => {
          const chip = h('span', 'dc-member' + (m.deafened ? ' deaf' : m.muted ? ' muted' : '') + (m.speaking ? ' speaking' : ''), ico(m.avatar && img('user', m.id, m.avatar), m.name), rich((m.deafened ? '🔕 ' : m.muted ? '🔇 ' : '') + m.name));
          rings.set(m.id, chip);
          return chip;
        })));
      }
      if (o.channels !== false && s.channels.length) {
        // one block per server; tap it to unfold its voice channels (the server you are in starts unfolded)
        // grouped by server id, not by name: two servers can have the same name
        const favG = favs('favGuilds'), favC = favs('favChannels');
        // favourites Discord doesn't list (you left the server, or a hand-edited list) filter nothing: with only those, all show
        const filtered = !editing && s.channels.some((c) => favG.includes(c.guildId) || favC.includes(c.id));
        const servers = new Map();
        for (const c of s.channels) {
          const gid = c.guildId || c.guild || 'other';
          if (!servers.has(gid)) servers.set(gid, []);
          servers.get(gid).push(c);
        }
        // With favourites, only favourite servers (and servers holding a favourite channel, or the channel you are in)
        // show, and a server with favourite channels shows only those, plus the one you are in.
        const visibleServers = [...servers].filter(([gid, chans]) => !filtered || favG.includes(gid)
          || chans.some((c) => favC.includes(c.id) || c.id === s.channelId))
          .map(([gid, chans]) => {
            const starred = chans.filter((c) => favC.includes(c.id) || c.id === s.channelId);
            return [gid, filtered && chans.some((c) => favC.includes(c.id)) ? starred : chans];
          });
        if (canEdit) {
          const tgl = h('button', 'dc-favbtn' + (editing ? ' on' : ''), editing ? t('w.discord.done') : '★ ' + t('w.discord.favorites'));
          tgl.addEventListener('click', () => { haptic(); editing = !editing; render(true); });
          kids.push(h('div', 'dc-favbar', editing ? h('span', 'dc-favhint', t('w.discord.favHint')) : null, tgl));
        }
        const star = (kind, id, on) => {
          const b = labelled(h('button', 'dc-star' + (on ? ' on' : ''), on ? '★' : '☆'), t(on ? 'w.discord.removeFav' : 'w.discord.addFav'));
          if (saving) b.disabled = true;
          b.addEventListener('click', (e) => { e.stopPropagation(); fav(kind, id, !on); });
          return b;
        };
        // favourites Discord doesn't list right now have no row of their own below: here they can still be removed
        if (editing) {
          const gone = [...favG.filter((id) => s.channels.every((c) => c.guildId !== id)).map((id) => ['guild', id]),
            ...favC.filter((id) => s.channels.every((c) => c.id !== id)).map((id) => ['channel', id])];
          if (gone.length) {
            kids.push(h('div', 'dc-gone', ...gone.map(([kind, id]) =>
              h('div', 'dc-headrow', h('span', 'dc-goneid', id, h('small', null, t('w.discord.favMissing'))), star(kind, id, true)))));
          }
        }
        kids.push(h('div', 'dc-servers', ...visibleServers.map(([gid, chans]) => {
          const here = chans.some((c) => c.id === s.channelId);
          const isOpen = open.has(gid) || (here && !open.has('!' + gid));
          const g = chans[0];
          const name = g.guild || t('w.discord.otherServer');
          // everyone the agent reported for this server, whichever of its channels this widget shows
          const inVoice = servers.get(gid).reduce((n, c) => n + (c.people?.length || 0), 0);
          const head = h('button', 'dc-server' + (isOpen ? ' open' : '') + (here ? ' here' : ''), ico(g.guildIcon && g.guildId && img('guild', g.guildId, g.guildIcon), name),
            h('span', 'dc-stext', h('b', null, name), h('small', null, t(chans.length === 1 ? 'w.discord.channel' : 'w.discord.channels', { n: chans.length }),
              inVoice ? h('span', 'dc-invoice', ' · 🔊 ' + inVoice) : null)));
          head.addEventListener('click', () => {
            haptic();
            if (isOpen) { open.delete(gid); if (here) open.add('!' + gid); } else { open.add(gid); open.delete('!' + gid); }
            render(true);
          });
          // the star sits next to the server's button, not inside it (a button can't hold another one)
          const block = h('div', 'dc-block' + (isOpen ? ' open' : '') + (editing ? ' editing' : ''),
            editing && g.guildId ? h('div', 'dc-headrow', head, star('guild', g.guildId, favG.includes(g.guildId))) : head);
          if (isOpen) {
            block.append(h('div', 'dc-chans', ...chans.map((c) => {
              const b = h('button', 'dc-chan' + (c.id === s.channelId ? ' cur' : '') + (busy === 'join' + c.id ? ' busy' : ''), rich('🔊 ' + c.name));
              if (!editing && (data.joinControl ?? ctl) && !busy && c.id !== s.channelId) b.addEventListener('click', () => act('join', c.id));
              else if (editing) b.disabled = true;
              // who is in the channel (the agent reads it for favourites only)
              const people = c.people?.length ? h('div', 'dc-people', ...c.people.map((m) =>
                h('span', 'dc-person' + (m.deafened ? ' deaf' : m.muted ? ' muted' : ''), ico(m.avatar && img('user', m.id, m.avatar), m.name),
                  rich((m.deafened ? '🔕 ' : m.muted ? '🔇 ' : '') + m.name)))) : null;
              return h('div', 'dc-room', editing ? h('div', 'dc-headrow', b, star('channel', c.id, favC.includes(c.id))) : b, people);
            })));
          }
          return block;
        })));
      }
      if (o.notifications !== false && s.notifications.length) {
        kids.push(h('div', 'dc-notes', ...s.notifications.slice(0, 6).map((n) => h('div', 'dc-note', h('b', null, n.title), h('span', null, n.body)))));
      }
      box.replaceChildren(...kids);
    };
    // In a channel the widget asks every 500 ms so the speaking ring follows the voice (a local request, answered
    // from the agent's memory); otherwise every 2 s as before. Off screen (a neighbouring page, a Smart Stack card
    // that isn't showing, the app in the background) it doesn't ask at all, and catches up within 250 ms of showing.
    const visible = () => box.isConnected && !document.hidden && pages[curPage] === page && !box.closest('.stack-item:not(.active)');
    let next = 0, asking = false, shown = false;
    const poll = () => {
      const now = visible();
      if (now && !shown) next = 0; // shown again: catch up at once instead of waiting out the old pace
      shown = now;
      if (asking || !now || Date.now() < next) return; // a slow answer is never overtaken by the next request
      asking = true;
      // the pace follows the answer just received, so joining or leaving a channel changes it at once
      load().then(() => { asking = false; next = Date.now() + (data?.snapshot?.channelId ? 500 : 2000); render(); });
    };
    // the open share view is asked every 2 s, only while it is open and on screen, beside the poll above
    let shareNext = 0;
    const pollShare = () => {
      if (!shareOpen || shareWaiting || shareBusy || !visible() || Date.now() < shareNext) return;
      shareNext = Date.now() + 2000;
      loadShare().then(() => render());
    };
    // the open chat is asked every 2 s, only while it is open and on screen, and beside the poll above, so a slow answer
    // from Discord doesn't hold that up
    let chatNext = 0;
    const pollChat = () => {
      if (!chatOpen || chatWaiting || !visible() || Date.now() < chatNext) return;
      chatNext = Date.now() + 2000;
      loadChat().then(() => render());
    };
    // 'fast' (every 250 ms) drives the asking; 'tick' (every second) also redraws when the widget's size changes
    // the current-channel bar's Screen and Chat buttons: open that view, one at a time as the buttons above do
    const wanted = () => {
      if (box.closest('.stack-item')) return; // the request is for a Discord widget on the page itself, not a stack card
      const to = data && dcTake(page, visible());
      if (to === 'share' && data.share) { shareOpen = true; chatOpen = false; picking = false; pickGuild = null; share = null; loadShare().then(() => render(true)); render(true); }
      if (to === 'chat' && data.chat) { chatOpen = true; shareOpen = false; picking = false; pickGuild = null; chat = null; loadChat().then(() => render(true)); render(true); }
    };
    return { update: (kind) => { poll(); pollShare(); pollChat(); wanted(); if (kind !== 'fast') render(); } };
  },
};
