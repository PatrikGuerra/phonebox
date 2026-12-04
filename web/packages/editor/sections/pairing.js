// Settings > Wi-Fi: pairing a phone over Wi-Fi (no USB), with a code shown in the dialog.
// Uses the page script's globals (cfg, $, h, t ...) by name until they move here too.
import { toast } from '../store.js';
import { setOnModalClose } from './modal.js';

let pairAttempt = 0; // the dialog's current attempt: late answers from an older one are ignored
async function pairOverWifi() {
  const mine = ++pairAttempt;
  let r;
  try { r = await (await fetch('/api/pair/start', { method: 'POST' })).json(); } catch (_) { toast(t('s.js.pairFailed'), true); return; }
  const cancel = () => fetch('/api/pair/cancel?attempt=' + encodeURIComponent(r.attempt), { method: 'POST' }).catch(() => {});
  if (mine !== pairAttempt) { if (r.enabled) cancel(); return; } // started again meanwhile
  if (!r.enabled) {
    toast(t(r.configured ? 's.wifi.restartFirst' : 's.wifi.turnOnFirst'), true);
    return;
  }
  const svg = (markup) => 'data:image/svg+xml;base64,' + btoa(unescape(encodeURIComponent(markup)));
  const left = h('b', {}, '');
  const pairBox = h('div', { class: 'pair-qr' },
    h('b', {}, t('s.wifi.step2')),
    h('img', { src: svg(r.qr), alt: t('s.pair.qr') }),
    h('small', { class: 'hint' }, t('s.wifi.step2Hint'), h('b', {}, r.check), '. ', left));
  $('modalBody').replaceChildren(
    h('h3', {}, t('s.pair.title', { pc: r.pc })),
    h('p', { class: 'hint', style: 'margin:0' }, t('s.wifi.noCableHint')),
    h('div', { class: 'pair-qrs' },
      h('div', { class: 'pair-qr' },
        h('b', {}, t('s.wifi.step1')),
        h('img', { src: svg(r.appQr), alt: t('s.pair.downloadQr') }),
        h('small', { class: 'hint' }, t('s.wifi.step1Hint'))),
      pairBox),
    h('p', { class: 'hint', style: 'margin:0' }, r.hosts.length
      ? t('s.pair.hosts', { hosts: r.hosts.join(', '), port: r.port })
      : t('s.pair.noHosts')),
    h('div', { class: 'row', style: 'margin-top:8px' },
      h('button', { class: 'btn sm', onclick: () => { navigator.clipboard?.writeText(r.link); toast(t('s.js.pairLinkCopied')); } }, t('s.pair.copy'))));
  const tick = async () => {
    try {
      const s = await (await fetch('/api/pair/status')).json();
      if (mine !== pairAttempt) return; // this dialog was closed (and maybe a new one opened) while waiting
      if (s.claims > r.claims) { setOnModalClose(() => { pairAttempt++; clearInterval(timer); }); closeModal(); toast(t('s.js.pairedWifi')); return; }
    } catch (_) { }
    if (mine !== pairAttempt) return;
    const ms = r.expiresAt - Date.now();
    if (ms <= 0) { left.textContent = t('s.pair.expired'); pairBox.classList.add('expired'); clearInterval(timer); return; }
    left.textContent = t('s.pair.expires', { time: `${Math.floor(ms / 60000)}:${String(Math.floor(ms / 1000) % 60).padStart(2, '0')}` });
  };
  const timer = setInterval(tick, 1000);
  tick();
  setOnModalClose(() => { pairAttempt++; clearInterval(timer); cancel(); });
  $('modal').hidden = false;
}


$('lanPair').onclick = pairOverWifi;
