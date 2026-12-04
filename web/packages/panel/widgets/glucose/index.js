// glucose: moved out of widgets/glucose.js as it was (V2c of android-legacy/docs/plano-vite.md).
import { api, h, t, tp } from '../../main.js';
import { W } from '../../registry.js';
import { every } from '../helpers.js';

const directions = { DoubleUp: '⇈', SingleUp: '↑', FortyFiveUp: '↗', Flat: '→', FortyFiveDown: '↘', SingleDown: '↓', DoubleDown: '⇊' };

const number = (v) => typeof v === 'number' && Number.isFinite(v);

const hours = (o) => Math.max(1, Math.min(6, Number(o.hours) || 3));

const units = (o, v) => o.units === 'mmol/L' ? (v / 18).toFixed(1) : String(Math.round(v));

function graph(data, o, low, high) {
  const ns = 'http://www.w3.org/2000/svg', svg = document.createElementNS(ns, 'svg');
  svg.setAttribute('viewBox', '0 0 300 90'); svg.setAttribute('preserveAspectRatio', 'none'); svg.setAttribute('role', 'img');
  svg.setAttribute('aria-label', tp('Glucose history'));
  const now = Date.now(), start = now - hours(o) * 3600000;
  const pts = (Array.isArray(data.history) ? data.history : []).filter(p => number(p.t) && number(p.v) && p.t >= start && p.t <= now + 300000).sort((a, b) => a.t - b.t);
  if (!pts.length) return svg;
  const min = Math.max(0, Math.min(40, low - 20, ...pts.map(p => p.v))), max = Math.max(250, high + 20, ...pts.map(p => p.v));
  const y = v => 88 - 86 * Math.max(0, Math.min(1, (v - min) / (max - min)));
  const band = document.createElementNS(ns, 'rect'); band.setAttribute('x', '0'); band.setAttribute('width', '300'); band.setAttribute('y', String(y(high))); band.setAttribute('height', String(Math.max(0, y(low) - y(high)))); band.setAttribute('fill', 'rgba(34,197,94,.13)'); svg.appendChild(band);
  const xy = p => [Math.max(0, Math.min(300, (p.t - start) / (now - start) * 300)), y(p.v)];
  let segment = [];
  const flush = () => {
    if (!segment.length) return;
    if (segment.length === 1) { const point = document.createElementNS(ns, 'circle'); const [x, yy] = xy(segment[0]); point.setAttribute('cx', x); point.setAttribute('cy', yy); point.setAttribute('r', '2'); point.setAttribute('fill', '#9dcff4'); svg.appendChild(point); }
    else { const line = document.createElementNS(ns, 'polyline'); line.setAttribute('fill', 'none'); line.setAttribute('stroke', '#9dcff4'); line.setAttribute('stroke-width', '2'); line.setAttribute('vector-effect', 'non-scaling-stroke'); line.setAttribute('points', segment.map(p => xy(p).join(',')).join(' ')); svg.appendChild(line); }
    segment = [];
  };
  for (const p of pts) { if (segment.length && p.t - segment[segment.length - 1].t > 900000) flush(); segment.push(p); } flush();
  return svg;
}

W.glucose = {
  needs: ['tick'],
  create(box, { o }) {
    box.classList.add('w-glucose');
    let data = null, error = false, last = '';
    const render = () => {
      const reading = data?.now, age = number(reading?.time) ? Math.floor(Math.max(0, Date.now() - reading.time) / 60000) : null;
      const key = JSON.stringify([data, error, age]); if (key === last) return; last = key;
      const title = h('div', 'w-title', o.title || tp('Glucose'));
      if (!reading || !number(reading.value) || age === null || reading.time > Date.now() + 300000) { box.replaceChildren(title, h('div', 'empty', t('w.glucose.unavailable'))); return; }
      const low = number(o.low) && o.low >= 20 ? o.low : data.targets?.low ?? 70, high = number(o.high) && o.high > low ? o.high : data.targets?.high ?? 180;
      const stale = age >= 15 || reading.stale === true, color = stale ? '#9aa3ab' : reading.value < low ? '#fb7185' : reading.value > high ? '#ffbe68' : '#54dfbd';
      const metric = h('div', 'glucose-main', h('strong', 'glucose-value', units(o, reading.value)), h('span', 'glucose-direction', directions[reading.direction] || ''));
      metric.style.color = color;
      metric.querySelector('.glucose-direction').style.color = stale ? '#9aa3ab' : '#b8c6d4';
      const delta = number(reading.delta) ? `${reading.delta > 0 ? '+' : ''}${units(o, reading.delta)}` : '—';
      const detail = h('div', 'glucose-detail', `${o.units === 'mmol/L' ? 'mmol/L' : 'mg/dL'} · ${delta} · ${t('w.glucose.ago', { n: age })}${stale ? ' · ' + t('w.glucose.stale') : ''}`);
      const chart = h('div', 'glucose-chart', graph(data, o, low, high));
      const chips = [];
      if (number(data.iob)) chips.push(`IOB ${data.iob.toFixed(1)} U`);
      if (number(data.cob)) chips.push(`COB ${Math.round(data.cob)} g`);
      if (number(data.timeInRange?.in)) chips.push(`${t('w.glucose.range')}: ${Math.round(data.timeInRange.in)}% (${data.timeInRange.samples} ${t('w.glucose.samples')})`);
      if (number(data.pump?.reservoir)) chips.push(`${t('w.glucose.reservoir')} ${data.pump.reservoir} U`);
      if (number(data.pump?.battery)) chips.push(`${t('w.glucose.battery')} ${data.pump.battery}%`);
      if (data.loop) chips.push(`Loop ${data.loop}`);
      if (data.extras?.sensorAge) chips.push(`Sensor ${data.extras.sensorAge}`);
      if (data.extras?.cannulaAge) chips.push(`${t('w.glucose.cannula')} ${data.extras.cannulaAge}`);
      if (data.extras?.brief) chips.push(`${t('w.glucose.brief')}: ${data.extras.brief}`);
      const extra = h('div', 'glucose-extra', ...(o.showExtras === false ? [] : chips.map(c => h('span', 'glucose-chip', c))));
      box.replaceChildren(title, metric, detail, chart, extra);
      if (error || data.errors?.length) box.append(h('div', 'glucose-error', t('w.glucose.offline')));
    };
    const load = every(60000, async () => { try { data = await api('/glucose', 'GET', 5000); error = false; } catch (_) { error = true; } last = ''; render(); });
    return { update() { load(); render(); } };
  },
};
