// vikunja: moved out of widgets/web.js as it was (V2c of android-legacy/docs/plano-vite.md).
import { W } from '../../registry.js';
import { API, PANEL_HEADERS, api, h, haptic, icon, shortDur, t, toast } from '../../main.js';
import { every } from '../helpers.js';
import { vikunjaShown } from '../web.js';

// ---------------------------------------------------------------- Vikunja tasks (the agent reads the server)
const VK_PRIORITY = ['', '#94a3b8', '#60a5fa', '#f59e0b', '#f97316', '#ef4444'];

W.vikunja = {
  needs: ['tick'],
  create(box, { o }) {
    const list = h('div', 'fd-list', h('div', 'empty', t('w.loading')));
    const sub = h('span', 'w-sub', '');
    box.style.setProperty('--c', '#6366f1');
    if (o.title !== '') box.append(h('div', 'w-title', o.title || 'Vikunja', sub));
    box.append(list);
    let data = null, lastKey = '', armed = null, armTimer = 0, busy = null;
    const when = (due) => {
      if (due == null) return '';
      const d = due - Date.now();
      return Math.abs(d) < 60_000 ? t('time.now') : d > 0 ? t('time.inDur', { dur: shortDur(d) }) : t('time.ago', { dur: shortDur(-d) });
    };
    const disarm = () => { clearTimeout(armTimer); if (armed !== null) { armed = null; lastKey = ''; render(); } };
    const done = async (task) => {
      if (busy) return;
      // this widget's own option, not just whether some widget allows it (the agent checks the latter)
      if (o.control !== true || !data?.canDone) { toast(t('w.vikunja.doneOff'), 'err'); return; }
      // the first tap arms the row, a second one within 4 s marks it done
      if (armed !== task.id) { haptic(); armed = task.id; clearTimeout(armTimer); armTimer = setTimeout(disarm, 4000); lastKey = ''; render(); return; }
      clearTimeout(armTimer); armed = null; busy = task.id; lastKey = ''; render();
      const ctl = new AbortController();
      const timer = setTimeout(() => ctl.abort(), 20_000);
      try {
        const r = await fetch(`${API}/vikunja/done?id=${encodeURIComponent(task.id)}`, { method: 'POST', cache: 'no-store', headers: PANEL_HEADERS, signal: ctl.signal });
        const j = await r.json().catch(() => ({}));
        if (r.ok) { toast(t('w.vikunja.marked'), 'ok'); data = { ...data, tasks: (data.tasks || []).filter((k) => k.id !== task.id) }; }
        else toast(j.error || t('w.vikunja.doneFailed'), 'err');
      } catch (_) { toast(t('panel.pcNoAnswer'), 'err'); }
      finally { clearTimeout(timer); busy = null; lastKey = ''; render(); }
    };
    const render = () => {
      const tasks = vikunjaShown(data?.tasks, o);
      const canDone = o.control === true && !!data?.canDone;
      const key = JSON.stringify([!!data, data?.configured, canDone, tasks, data?.error, armed, busy, Math.floor(Date.now() / 60_000)]);
      if (key === lastKey) return;
      lastKey = key;
      sub.replaceChildren(...(data?.error ? [icon('warn')] : []));
      sub.title = data?.error || '';
      if (!data) return;
      if (!tasks.length) {
        list.replaceChildren(h('div', 'empty', !data.configured ? t('w.vikunja.setUp') : data.error && !data.updated ? data.error : t('w.vikunja.none')));
        return;
      }
      const top = list.scrollTop;
      list.replaceChildren(...tasks.map((k) => {
        const late = k.due != null && k.due < Date.now();
        const meta = armed === k.id ? t('w.vikunja.tapAgain') : busy === k.id ? t('w.vikunja.marking')
          : [k.project || '', when(k.due), k.percentDone > 0 ? Math.round(k.percentDone * 100) + '%' : ''].filter(Boolean).join(' · ');
        const dot = h('span', 'vk-dot');
        if (VK_PRIORITY[k.priority]) dot.style.background = VK_PRIORITY[k.priority];
        const row = h('div', 'fd-i vk-i' + (canDone ? ' link' : '') + (late ? ' late' : '') + (armed === k.id ? ' armed' : ''),
          dot, h('div', 'vk-x', h('div', 'fd-t', k.title), meta ? h('div', 'fd-m', meta) : null));
        row.onclick = () => done(k);
        return row;
      }));
      list.scrollTop = top;
    };
    const load = every(60_000, async () => {
      try { data = await api('/vikunja', 'GET', 5000); lastKey = ''; render(); }
      catch (_) { if (!data) list.replaceChildren(h('div', 'empty', t('w.offline'))); return false; }
    });
    return { update() { load(); render(); }, destroy: () => clearTimeout(armTimer) };
  },
};
