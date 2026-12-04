// Battery report for the agent's charge guard.
// Moved out of main.js as it was (V2b of android-legacy/docs/plano-vite.md); main.js re-exports its names.
import { api } from '../core/helpers.js';
import { PREVIEW, bridge, online } from '../main.js';

// ---------------------------------------------------------------- battery report (the agent's charge guard)
function reportBattery() {
  if (PREVIEW || !bridge?.battery || !online) return;
  try {
    const b = JSON.parse(bridge.battery());
    // the phone's view of its USB link lets the agent explain a cable that only charges (see UsbDoctor.cs)
    const usb = b.usb ? ['connected', 'configured', 'adb'].filter((k) => b.usb[k]).join(',') || 'none' : '';
    if (b.level >= 0) api(`/phone/battery?level=${b.level}&plugged=${!!b.plugged}&temp=${b.temp || 0}&source=${b.source || ''}&usb=${usb}&viewWidth=${window.innerWidth}&viewHeight=${window.innerHeight}`, 'POST', 4000).catch(() => {});
  } catch (_) {}
}
let resizeReportTimer;

/** Runs what this section ran while main.js loaded; main.js calls it at the same place. */
export function initBatteryReport() {
  window.addEventListener('resize', () => {
    clearTimeout(resizeReportTimer);
    resizeReportTimer = setTimeout(reportBattery, 300);
  });
  setInterval(reportBattery, 30_000);
  setTimeout(reportBattery, 5000);
}
