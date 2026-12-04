// discord-bar: moved out of widgets/pc.js as it was (V2c of android-legacy/docs/plano-vite.md).
import { W } from '../../registry.js';
import { PREVIEW, api, h, haptic, icon, labelled, t } from '../../main.js';
import { dcCall, dcIco, dcImg, dcOpen, dcPost, dcShareAct, dcVisible } from '../pc.js';

// The voice channel you are in as a bar any page can hold: the channel, who is there and mic / sound / screen / chat /
// leave. Its layout follows its size in the grid (style.css, container queries). Outside a voice channel it hides and
// the widgets next to it take its cells (reflowPage in main.js), unless "autoHide" is off. Screen and Chat open those
// tabs of the Discord widget; while you share, Screen stops the share.
W['discord-bar'] = {
  needs: ['tick', 'fast'],
  create(box, { o, page, reflow }) {
    let data = null, lastKey = '', busy = null;
    let share = null, shareBusy = false, shareWaiting = false, shareNext = 0;
    const rings = new Map();
    const load = async () => { try { data = await api('/discord'); } catch (_) {} };
    const loadShare = async () => {
      shareWaiting = true;
      try { share = await api('/discord/share', undefined, 8000); } catch (_) {} finally { shareWaiting = false; }
    };
    const act = async (action) => {
      if (busy) return;
      haptic();
      busy = action; render(true);
      await dcPost(action);
      await new Promise((done) => setTimeout(done, 600));
      await load(); busy = null; render(true);
    };
    // after a rebuild (a rotation, a settings save) a late answer must not reflow the old page
    let destroyed = false;
    const hide = (v) => { if (!destroyed && box.hidden !== v) { box.hidden = v; reflow?.(); } };
    // It hides only on a page grid that can give its rows away (a Smart Stack card has no reflow), never in the
    // settings' live preview, and only once the agent has answered, so it doesn't blink away while the page loads.
    const canHide = o.autoHide !== false && !!reflow && !PREVIEW;
    // Out of a channel it was showing (or Discord reconnecting for a moment) it waits a little before it hides, so the
    // widgets around it don't jump for a blip.
    const GRACE = 3000;
    let shownIn = false, awaySince = 0;
    // Start hidden where it may hide, so the widgets around it don't jump when the first answer says you are not in a
    // channel; the page gives its rows away once every widget is in place.
    if (canHide) { box.hidden = true; queueMicrotask(() => { if (!destroyed) reflow(); }); }
    const render = (force = false) => {
      const s = data?.snapshot;
      if (!s?.channelId || !data.enabled || !s.connected) {
        if (canHide) {
          if (!data) return; // still hidden until the agent answers
          if (!shownIn) { lastKey = ''; hide(true); return; }
          awaySince = awaySince || Date.now(); // not ||= : that is Chromium 85, and the panel runs from 80
          if (Date.now() - awaySince < GRACE) return; // keep what is drawn for now
          shownIn = false; lastKey = ''; hide(true); return;
        }
        lastKey = '';
        hide(false);
        box.replaceChildren(h('div', 'empty', !data ? t('w.loading') : !data.enabled ? t('w.discord.turnOn') : !s.connected ? (s.error || t('panel.connecting')) : t('w.discord.notInChannel')));
        return;
      }
      shownIn = true; awaySince = 0;
      hide(false);
      const live = !!share?.active;
      const quiet = { ...s, members: s.members.map(({ speaking, ...m }) => m), notifications: null };
      const key = JSON.stringify([quiet, data.control, data.share, data.shareState, data.chat, data.chatUnread, busy, live, share?.name, shareBusy]);
      if (!force && key === lastKey) { for (const m of s.members) rings.get(m.id)?.classList.toggle('speaking', !!m.speaking); return; }
      lastKey = key;
      rings.clear();
      const ctl = data.control;
      const here = s.channels.find((c) => c.id === s.channelId);
      const av = (m) => dcIco(m.avatar && dcImg('user', m.id, m.avatar), m.name, 'dcb-av');
      const chips = s.members.map((m) => h('span', 'dcb-chip' + (m.speaking ? ' speaking' : ''), av(m), h('span', null, m.name)));
      const stack = s.members.slice(0, 5).map((m) => { const a = av(m); if (m.speaking) a.classList.add('speaking'); return a; });
      // one ring entry per member: the chip (names shown) or the stacked avatar, whichever the size shows
      s.members.forEach((m, i) => rings.set(m.id, { classList: { toggle: (c, v) => { chips[i].classList.toggle(c, v); stack[i]?.classList.toggle(c, v); } } }));
      const btn = (kind) => {
        const { on, ic, label } = dcCall(kind, s);
        const b = labelled(h('button', `dcb-btn ${kind}` + (on ? ' on' : '') + (busy === kind ? ' busy' : ''), icon(ic), h('span', 'dcb-l', label)), label);
        if (ctl && !busy) b.addEventListener('click', () => act(kind)); else b.disabled = true;
        return b;
      };
      let screen = null;
      if (live) {
        screen = labelled(h('button', 'dcb-btn share live' + (shareBusy ? ' busy' : ''), icon('screen-share-off'), h('span', 'dcb-l', t('w.discord.shareStop'))), t('w.discord.shareStop'));
        if (!shareBusy) screen.addEventListener('click', async () => { haptic(); shareBusy = true; render(true); await dcShareAct('stop'); shareBusy = false; await loadShare(); render(true); });
        else screen.disabled = true;
      } else if (data.share) {
        screen = labelled(h('button', 'dcb-btn share', icon('screen-share'), h('span', 'dcb-l', t('w.discord.screen'))), t('w.discord.share'));
        screen.addEventListener('click', () => { haptic(); dcOpen('share'); });
      }
      let chatB = null;
      if (data.chat) {
        chatB = labelled(h('button', 'dcb-btn chat', icon('message-square'), h('span', 'dcb-l', t('w.discord.chat')), data.chatUnread ? h('span', 'dcb-dot') : null), t('w.discord.chat'));
        chatB.addEventListener('click', () => { haptic(); dcOpen('chat'); });
      }
      const btns = [btn('mute'), btn('deafen'), screen, chatB, btn('leave')].filter(Boolean);
      box.replaceChildren(h('div', 'dcb' + (live ? ' live' : ''),
        h('div', 'dcb-info',
          h('div', 'dcb-head', icon('volume-2', 'dcb-vi'), h('b', 'dcb-name', s.channelName || ''), live ? h('span', 'dcb-badge', t('w.discord.live')) : null, here?.guild ? h('span', 'dcb-guild', here.guild) : null),
          h('div', 'dcb-chips', ...chips),
          h('div', 'dcb-stack', ...stack, s.members.length > 5 ? h('span', 'dcb-av dcb-more', '+' + (s.members.length - 5)) : null)),
        h('div', 'dcb-btns n' + btns.length, ...btns)));
    };
    const visible = () => dcVisible(box, page);
    let next = 0, asking = false, shown = false;
    const poll = () => {
      const now = visible();
      if (now && !shown) next = 0;
      shown = now;
      if (asking || !now || Date.now() < next) return;
      asking = true;
      load().then(() => { asking = false; next = Date.now() + (data?.snapshot?.channelId ? 500 : 2000); render(); });
    };
    // the share state every 4 s while in a call, for the Live badge and the stop button
    const pollShare = () => {
      // shareState: the bar's own Control is enough to see whether you share and to stop it
      if (!(data?.shareState ?? data?.share) || !data.snapshot?.channelId) { share = null; return; }
      if (shareWaiting || shareBusy || !visible() || Date.now() < shareNext) return;
      shareNext = Date.now() + 4000;
      loadShare().then(() => render());
    };
    // 'fast' also counts down the grace period before hiding
    return { update: (kind) => { if (destroyed) return; poll(); pollShare(); if (kind !== 'fast' || awaySince) render(); }, destroy: () => { destroyed = true; } };
  },
};
