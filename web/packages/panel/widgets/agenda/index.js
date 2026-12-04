// agenda: moved out of widgets/pc.js as it was (V2c of android-legacy/docs/plano-vite.md).
import { W } from '../../registry.js';
import { D, LOCALE, en, fmtDur, fmtHM, h, icon, t, tp, tpv } from '../../main.js';

// Upcoming events from the calendars set up in the agent (ICS feeds). Small: the current / next event; larger: a
// list grouped by day, with the event that is happening now highlighted.
W.agenda = {
  needs: ['calendar', 'tick'],
  create(box, { o }) {
    const days = Math.max(1, Math.min(14, +o.days || 7));
    const only = String(o.calendars || '').split(',').map((s) => s.trim().toLowerCase()).filter(Boolean);
    let lastKey = '';
    const hm = (ms) => fmtHM(new Date(ms));
    const dayKey = (ms) => new Date(ms).toDateString();
    const dayName = (ms) => {
      const d = new Date(ms), now = new Date();
      const diff = Math.round((new Date(d.toDateString()) - new Date(now.toDateString())) / 864e5);
      return diff === 0 ? t('time.today') : diff === 1 ? t('time.tomorrow') : d.toLocaleDateString(LOCALE, { weekday: 'short', day: 'numeric', month: 'short' });
    };
    const inMin = (ms) => {
      const m = Math.round((ms - Date.now()) / 60000);
      return m < 1 ? t('time.now') : m < 60 ? t('time.inDur', { dur: t('time.min', { m }) }) : m < 24 * 60 ? t('time.inDur', { dur: fmtDur(ms - Date.now()) }) : '';
    };
    const render = () => {
      const cal = D.calendar;
      const now = Date.now();
      const today = new Date(now);
      // Whole days follow the local calendar even when the clocks change, also where a day starts at 01:00 because
      // its midnight is skipped (Santiago): the end is built from the date, not moved on from today's start.
      const wholeDays = Math.floor(days);
      const until = new Date(today.getFullYear(), today.getMonth(), today.getDate() + wholeDays).getTime() + (days - wholeDays) * 864e5;
      const list = (cal?.events || []).filter((e) => e.end > now && e.start < until && (!only.length || only.includes(e.calendar.toLowerCase())));
      const small = box.clientHeight < 110;
      const key = JSON.stringify([list.map((e) => e.start + e.title), Math.floor(now / 30000), small, box.clientHeight]);
      if (key === lastKey) return;
      lastKey = key;
      box.classList.toggle('small', small);
      if (!cal) { box.replaceChildren(h('div', 'empty', t('w.loading'))); return; }
      if (!cal.updated && !list.length) { box.replaceChildren(h('div', 'w-title', o.title || en('Agenda')), h('div', 'empty', tp('Add a calendar in Settings › General'))); return; }
      const timed = list.filter((e) => !e.allDay);
      const cur = timed.find((e) => e.start <= now);
      const next = timed.find((e) => e.start > now);
      if (small) {
        const e = cur || next || list[0];
        if (!e) { box.replaceChildren(h('div', 'ag-big-t', tp('No events')), h('div', 'ag-big-s', tpv('next {n} days', { n: days }))); return; }
        box.style.setProperty('--c', e.color);
        box.replaceChildren(
          h('div', 'ag-big-s', e === cur ? tpv('Now · until {time}', { time: hm(e.end) }) : e.allDay ? dayName(e.start) + tp(' · all day') : `${dayName(e.start) === t('time.today') ? inMin(e.start) || t('time.today') : dayName(e.start)} · ${hm(e.start)}`),
          h('div', 'ag-big-t', e.title));
        return;
      }
      const rows = [];
      let lastDay = '';
      for (const e of list) {
        // events that have already started (including today's all-day ones) belong to today
        const at = e.start < now ? now : e.start;
        const dk = dayKey(at);
        if (dk !== lastDay) { rows.push(h('div', 'ag-day', dayName(at))); lastDay = dk; }
        const isNow = e === cur;
        const row = h('div', 'ag-row' + (isNow ? ' now' : ''),
          h('span', 'ag-dot'),
          h('span', 'ag-time', e.allDay ? tp('all day') : hm(e.start)),
          h('span', 'ag-title', e.title, o.location !== false && e.location ? h('small', null, ' · ' + e.location) : null),
          h('span', 'ag-when', isNow ? `until ${hm(e.end)}` : e === next ? inMin(e.start) : ''));
        row.style.setProperty('--c', e.color);
        if (isNow) row.style.setProperty('--p', Math.min(1, (now - e.start) / Math.max(1, e.end - e.start)));
        rows.push(row);
      }
      const body = h('div', 'ag-list', ...(rows.length ? rows : [h('div', 'empty', tpv('Nothing in the next {n} days', { n: days }))]));
      box.replaceChildren(h('div', 'w-title', o.title || en('Agenda'), cal.errors?.length ? h('span', 'ag-err', ' ', icon('warn')) : null), body);
      // drop rows that do not fit, keeping the day headers tidy
      while (body.scrollHeight > body.clientHeight + 2 && body.childElementCount > 1) {
        body.lastElementChild.remove();
        if (body.lastElementChild?.classList.contains('ag-day')) body.lastElementChild.remove();
      }
    };
    return { update: render };
  },
};
