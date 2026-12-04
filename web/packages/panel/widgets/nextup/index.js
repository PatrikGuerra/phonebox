// nextup: moved out of widgets/pc.js as it was (V2c of android-legacy/docs/plano-vite.md).
import { W } from '../../registry.js';
import { D, LOCALE, en, fmtDur, fmtHM, h, t, tp } from '../../main.js';

// The next calendar event, big, with a countdown (or how much of the current one is left).
W.nextup = {
  needs: ['calendar', 'tick'],
  create(box, { o }) {
    const only = String(o.calendars || '').split(',').map((s) => s.trim().toLowerCase()).filter(Boolean);
    const when = h('div', 'nu-when'), title = h('div', 'nu-title'), meta = h('div', 'nu-meta'), bar = h('i'), track = h('div', 'track nu-track', bar);
    box.append(h('div', 'w-title', o.title || en('Next up')), when, title, meta, track);
    let key = '';
    const hm = (ms) => fmtHM(new Date(ms));
    return {
      update() {
        const cal = D.calendar, now = Date.now();
        const evs = (cal?.events || []).filter((e) => !e.allDay && e.end > now && (!only.length || only.includes(e.calendar.toLowerCase()))).sort((a, b) => a.start - b.start);
        const cur = evs.find((e) => e.start <= now), next = evs.find((e) => e.start > now);
        const ev = cur || next;
        const k = JSON.stringify([ev?.start, ev?.title, Math.floor(now / 15000), !!cal]);
        if (k === key) return;
        key = k;
        box.classList.toggle('now', !!cur);
        track.hidden = !cur;
        if (!ev) {
          when.textContent = ''; meta.textContent = '';
          title.textContent = !cal ? t('w.loading') : cal.updated || evs.length ? t('w.noEvents') : tp('Add a calendar in Settings › General');
          return;
        }
        const left = Math.round(((cur ? ev.end : ev.start) - now) / 60000);
        const dur = left < 60 ? t('time.min', { m: Math.max(1, left) }) : fmtDur((cur ? ev.end : ev.start) - now);
        const sameDay = new Date(ev.start).toDateString() === new Date().toDateString();
        when.textContent = cur ? t('w.nowLeft', { dur }) : sameDay || left < 12 * 60 ? t('time.inDur', { dur }) : new Date(ev.start).toLocaleDateString(LOCALE, { weekday: 'long' });
        title.textContent = ev.title;
        meta.textContent = [`${hm(ev.start)}–${hm(ev.end)}`, ev.location, cur && next ? `then ${next.title} at ${hm(next.start)}` : ''].filter(Boolean).join(' · ');
        if (cur) bar.style.width = Math.min(100, ((now - ev.start) / (ev.end - ev.start)) * 100) + '%';
        box.style.setProperty('--nu', ev.color || 'rgb(var(--ambient))');
      },
    };
  },
};
