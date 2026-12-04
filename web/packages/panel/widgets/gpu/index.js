// gpu: moved out of widgets/pc.js as it was (V2c of android-legacy/docs/plano-vite.md).
import { W } from '../../registry.js';
import { D, cssVar, gpuMem, gpusOf, h, r1, shortGpu, t, tp, tpv } from '../../main.js';

// One GPU in detail: load, memory, temperatures, power, clocks and fan. NVIDIA comes from nvidia-smi; AMD and Intel
// from Windows' own GPU counters (temperature, VRAM, load), richer with LibreHardwareMonitor (hot spot, watts, fan, clocks).
const GPU_VENDOR = { nvidia: 'NVIDIA', amd: 'AMD', intel: 'Intel', apple: 'Apple', qualcomm: 'Qualcomm' };

const GPU_SOURCE = { 'nvidia-smi': 'nvidia-smi', lhm: 'LibreHardwareMonitor', windows: 'Windows', sysfs: 'sysfs', ioreg: 'ioreg' };

W.gpu = {
  needs: ['state'],
  create(box, { o }) {
    const idx = Math.max(0, Math.min(3, Number(o.adapter) || 0));
    box.style.setProperty('--c', cssVar('--gpu'));
    const label = h('span', 's-label', 'GPU'), name = h('span', 's-name');
    const big = h('div', 'gd-big'), rows = h('div', 'meters gd-rows'), chips = h('div', 'chips gd-chips');
    box.append(h('div', 's-head', label, name), big, rows, chips);
    const meter = (title, txt, pct, c) => {
      const e = h('div', 'meter', h('div', 'm-row', h('span', null, title), h('span', null, txt)), h('div', 'track', h('i')));
      e.querySelector('i').style.width = Math.max(0, Math.min(100, pct || 0)) + '%';
      if (c) e.style.setProperty('--c', c);
      return e;
    };
    const heat = (t, max) => (t >= max - 5 ? '#ef4444' : t >= max - 15 ? '#f59e0b' : '#f97316');
    return {
      update() {
        const g = gpusOf(D.state)[idx];
        if (!g) {
          label.textContent = 'GPU';
          name.textContent = '';
          big.replaceChildren(h('div', 'empty', !D.state ? tp('Waiting…') : idx ? tp('No second GPU') : tp('No GPU data')));
          rows.replaceChildren();
          chips.replaceChildren();
          return;
        }
        label.textContent = (GPU_VENDOR[g.vendor] || 'GPU') + (g.integrated ? ' · iGPU' : '');
        name.textContent = shortGpu(g.name);
        name.title = g.name;

        const temps = [g.temp != null ? `${Math.round(g.temp)}°C` : null, g.hotSpot != null ? tpv('hot spot {n}°', { n: Math.round(g.hotSpot) }) : null,
          g.memTemp != null ? tpv('memory {n}°', { n: Math.round(g.memTemp) }) : null].filter(Boolean).join(' · ');
        big.replaceChildren(h('b', null, g.util != null ? String(Math.round(g.util)) : '—'), h('small', null, tp('% load')), h('span', 'gd-temp', temps));

        const list = [];
        const mem = gpuMem(g);
        if (mem) list.push(meter(mem.label === 'VRAM' ? 'VRAM' : tp('GPU memory'), `${r1(mem.used)} / ${Math.round(mem.total)} ${tp('GB')}`, (mem.used / mem.total) * 100));
        if (!g.integrated && g.sharedTotal && g.sharedUsed != null) list.push(meter(tp('Shared memory'), `${r1(g.sharedUsed)} ${tp('GB')}`, (g.sharedUsed / g.sharedTotal) * 100, '#64748b'));
        if (g.power != null) {
          list.push(meter(tp('Power'), g.powerLimit ? `${Math.round(g.power)} / ${Math.round(g.powerLimit)} ${tp("W")}` : `${Math.round(g.power)} ${tp("W")}`,
            g.powerLimit ? (g.power / g.powerLimit) * 100 : g.powerPct, '#facc15'));
        } else if (g.powerPct != null) list.push(meter(tp('Power'), tpv('{n}% of limit', { n: Math.round(g.powerPct) }), g.powerPct, '#facc15'));
        const hottest = Math.max(g.temp ?? -1, g.hotSpot ?? -1);
        if (hottest >= 0) {
          const max = g.tempMax || (g.hotSpot != null ? 110 : 100);
          list.push(meter(tp('Temperature'), `${Math.round(hottest)} / ${Math.round(max)}°C`, (hottest / max) * 100, heat(hottest, max)));
        }
        rows.replaceChildren(...list);

        chips.replaceChildren(...[
          g.clock != null ? tpv('Core {n} MHz', { n: Math.round(g.clock) }) : null,
          g.memClock != null ? tpv('Memory {n} MHz', { n: Math.round(g.memClock) }) : null,
          g.fan != null ? tpv('Fan {n}%', { n: Math.round(g.fan) }) + (g.fanRpm != null ? ' · ' + tpv('{n} rpm', { n: Math.round(g.fanRpm) }) : '')
            : g.fanRpm != null ? tpv('Fan {n} rpm', { n: Math.round(g.fanRpm) }) : null,
          g.driver ? `Driver ${g.driver}` : null,
          g.source ? g.source.split('+').map((x) => GPU_SOURCE[x] || x).join(' + ') : null,
        ].filter(Boolean).map((t) => h('span', 'chip', t)));
      },
    };
  },
};
