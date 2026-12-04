// topprocs: moved out of widgets/pc.js as it was (V2c of android-legacy/docs/plano-vite.md).
import { W } from '../../registry.js';
import { D, en, fillIcon, fmtMem, h, haptic, openSheet, t } from '../../main.js';
import { canKillAnywhere } from '../helpers.js';

W.topprocs = {
  needs: ['procs', 'state'],
  create(box, { o }) {
    const byMem = o.sort === 'mem';
    const list = h('div', 'tp-list');
    box.style.setProperty('--c', '#f472b6');
    const title = h('div', 'w-title', en(byMem ? 'Top memory' : 'Top CPU'));
    box.append(title, list);
    const rowMap = new Map();
    return {
      update() {
        const pc = D.state?.pc;
        if (byMem && pc?.ramTotalGb) {
          const pct = Math.round((pc.ramUsedGb / pc.ramTotalGb) * 100);
          title.replaceChildren(en('Top memory'), ` (${pct}% · ${Math.round(pc.ramUsedGb)}/${Math.round(pc.ramTotalGb)} GB)`);
        } else if (!byMem && pc?.cpu != null) {
          title.replaceChildren(en('Top CPU'), ` (${Math.round(pc.cpu)}%)`);
        }
        const data = D.procs;
        if (!data?.groups?.length) { rowMap.clear(); list.replaceChildren(h('div', 'empty', t('w.measuring'))); return; }
        if (list.querySelector('.empty')) list.replaceChildren();
        const n = Math.max(1, Math.floor((box.clientHeight - 30) / 24));
        const top = [...data.groups].sort((a, b) => (byMem ? b.memMb - a.memMb : b.cpu - a.cpu)).slice(0, n);
        const keep = new Set(top.map((g) => g.name));
        for (const [k, el] of rowMap) if (!keep.has(k)) { el.remove(); rowMap.delete(k); }
        for (const g of top) {
          let row = rowMap.get(g.name);
          if (!row) {
            const ico = h('div', 'p-ico');
            fillIcon(ico, g);
            row = h('div', 'tp-i', ico, h('span', 'tp-n'), h('b'));
            row.addEventListener('click', () => { haptic(); openSheet(row._g, canKillAnywhere()); });
            rowMap.set(g.name, row);
          }
          row._g = g;
          row.querySelector('.tp-n').textContent = g.title + (g.count > 1 ? ` ×${g.count}` : '');
          row.querySelector('b').textContent = byMem ? fmtMem(g.memMb) : g.cpu.toFixed(1) + '%';
          list.appendChild(row);
        }
      },
    };
  },
};
