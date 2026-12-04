// Media state shared by every media widget: the song, its art, the controls and the phone's own player.
// Moved out of main.js as it was (V2b of android-legacy/docs/plano-vite.md); main.js re-exports its names.
import { api } from '../core/helpers.js';
import { initProcessSheet } from '../core/process-sheet.js';
import { D, bridge, emit, idle, nightOn, online, pageOf, t } from '../main.js';

// ---------------------------------------------------------------- media (shared state, any number of widgets)
export let media = null;          // last media state + the time it was received
export function assignMedia(v) { return (media = v); }
export let volDragging = null;
export function setVolDragging(control, dragging) {
  if (dragging) volDragging = control;
  else if (volDragging === control) volDragging = null;
}
// the agent says how old the position was when it sent it (it was read up to a second before the 1 s tick sent it);
// counting from "that long before it arrived" keeps the bar from running behind. Capped: a bogus age must not jump it.
const mediaSampleAt = (m) => performance.now() - Math.min(Math.max(Number(m?.ageMs) || 0, 0), 5000);
export const mediaRate = (m) => {
  const r = Number(m?.playbackRate);
  return Number.isFinite(r) && r > 0 ? r : 1;
};
export const mediaPosMs = (m, now = performance.now()) => {
  if (!m) return 0;
  const elapsed = m.playing ? Math.max(0, now - m.at) * mediaRate(m) : 0;
  const pos = (Number(m.posMs) || 0) + elapsed;
  return m.durMs > 0 ? Math.min(m.durMs, Math.max(0, pos)) : Math.max(0, pos);
};
// The next sample of the same track is not trusted blindly: the bar is counted on the phone between samples, and each
// sample is a second old and read at a slightly different moment, so taking it as is makes the time stutter. A bar
// within 0.3 s of the sample stays as it is, up to 1.5 s off it moves 30 % of the way, and anything bigger (a seek, a
// pause, a new track, a different source) snaps.
export function mediaFrom(prev, m) {
  if (!m) return null;
  const next = { ...m, at: mediaSampleAt(m) };
  const now = performance.now();
  // just after the user moved the position bar the agent's samples still hold the old position for a moment: keep the
  // chosen one until a sample agrees with it (or the hold runs out)
  if (prev?.hold > now && prev.title === m.title && prev.app === m.app) {
    const target = mediaPosMs(prev, now);
    if (Math.abs(mediaPosMs(next, now) - target) >= 1500) {
      return mediaRate(prev) === mediaRate(next)
        ? { ...next, posMs: prev.posMs, at: prev.at, hold: prev.hold }
        : { ...next, posMs: target, at: now, hold: prev.hold };
    }
  }
  if (!prev || !prev.playing || !m.playing || prev.title !== m.title || prev.app !== m.app || prev.durMs !== m.durMs || mediaRate(prev) !== mediaRate(next)) return next;
  const shown = mediaPosMs(prev, now);
  const off = mediaPosMs(next, now) - shown;
  if (Math.abs(off) < 300) return { ...next, posMs: prev.posMs, at: prev.at };
  if (Math.abs(off) < 1500) return { ...next, posMs: shown + off * 0.3, at: now };
  return next;
}
// The phone's own music (Android's media sessions, read by the app; it never leaves the phone). It is shown only while the
// computer plays nothing, so a song on the computer always wins; its buttons then go to the phone, not the agent.
// D.state.media stays the agent's own reading: the whole of D.state is handed to Custom HTML widgets, and the phone's song must
// not reach their scripts. The widgets read the merged song from `media` (below), which is only for the panel's own code.
let agentMedia = null;   // what the agent said last
let agentAt = 0;         // when that was true (its age counted in), so it can be counted on without taking it for a new reading
let phoneMedia = null;   // what the phone plays (the app's media object, with phone: true), or null
let phoneAt = 0;         // when it arrived: its position was true then, and is counted on from there
let phoneJson = 'null';  // the last message from the phone, to tell a repeat from a change
let phoneMediaRead = false;
// the phone's song with its position counted up to now, so every state frame (each second) restates it without a jump back
const phoneNow = (both) => ({ ...phoneMedia, posMs: mediaPosMs({ ...phoneMedia, at: phoneAt }), ageMs: 0, both });
// the agent's last song counted up to now: used when the phone changed and the agent has said nothing new (not a fresh sample)
const agentNow = (both) => (agentMedia ? { ...agentMedia, posMs: mediaPosMs({ ...agentMedia, at: agentAt }), ageMs: 0, both } : null);
// While the phone has a song the widget offers a switch (computer | phone), so one can look at, or go back to, the computer even
// when it plays nothing. Without a choice the one that plays is shown (the computer's first when both play); when neither plays
// the one that was shown stays shown (Play then starts that one). A tap picks one and keeps it until the phone has no song
// left, and then the next time it has one the widget starts by itself again.
let mediaChoice = null; // 'phone' | 'mac' | null
let lastShown = 'mac';  // which side the widget showed last
export let swapOn = false;    // the switch is shown
export let swapPhone = false; // and it points at the phone's side
export const setMediaChoice = (choice) => { mediaChoice = choice === 'phone' ? 'phone' : 'mac'; setMediaState(agentMedia, false); };
/** The song the widgets show. [fresh]: [fromAgentState] is a new reading of the agent's; else the last one is counted on. */
export function effectiveMedia(fromAgentState, fresh = true) {
  if (fresh) {
    agentMedia = fromAgentState || null;
    if (agentMedia) agentAt = mediaSampleAt(agentMedia);
  }
  if (!phoneMediaRead) {
    phoneMediaRead = true;
    try { const j = bridge?.phoneMedia?.(); if (j && j !== 'null') { phoneMedia = JSON.parse(j); phoneAt = performance.now(); phoneJson = j; } } catch (_) {}
  }
  if (!phoneMedia) mediaChoice = null;
  const both = !!(phoneMedia && agentMedia);
  const computers = () => (fresh ? (both ? { ...agentMedia, both: true } : agentMedia) : agentNow(both));
  let out;
  if (phoneMedia && mediaChoice) out = mediaChoice === 'phone' ? phoneNow(true) : computers();
  else if (agentMedia?.playing) out = computers();
  else if (phoneMedia?.playing) out = phoneNow(both);
  else if (both) out = lastShown === 'phone' ? phoneNow(true) : computers(); // neither plays: what was shown stays
  else out = phoneMedia ? phoneNow(false) : computers();
  if (out) lastShown = out.phone ? 'phone' : 'mac';
  swapOn = !!phoneMedia;
  swapPhone = !!out?.phone;
  return out;
}
export const phoneMediaControl = (action, ms) => { try { return !!bridge?.phoneMediaControl?.(action, ms || 0); } catch (_) { return false; } };
// the volume row follows the song shown: the phone's own media volume for the phone's song, the computer's otherwise
// a bridge call every second the widget redraws would be wasteful: the reading is kept for a few seconds, and dropped when the panel changes it
let audioAt = -1e9, audioNow = null;
export const phoneAudio = () => {
  const now = performance.now();
  if (now - audioAt < 3000 && now >= audioAt) return audioNow;
  try { const j = bridge?.phoneAudio?.(); audioNow = j && j !== 'null' ? JSON.parse(j) : null; } catch (_) { audioNow = null; }
  audioAt = now;
  return audioNow;
};
export const phoneVolume = (percent) => { audioAt = -1e9; try { return !!bridge?.phoneVolume?.(percent); } catch (_) { return false; } };
export const phoneMute = () => { audioAt = -1e9; try { return !!bridge?.phoneMute?.(); } catch (_) { return false; } };
export const phoneMediaArt = (id) => { try { return bridge?.phoneMediaArt?.(id) || ''; } catch (_) { return ''; } };
export const setMediaState = (m, fresh = true) => {
  if (fresh && D.state) D.state.media = m || null; // the agent's own reading, never the phone's
  assignMedia(mediaFrom(media, effectiveMedia(m, fresh)));
  emit('state');
};
// The state frame carries the agent's last media reading; it reads the players every second only while someone asks.
// A Now playing or Synced lyrics widget on the page on screen asks every few seconds (#523: on macOS each reading
// starts a process, so a panel that is merely on screen must not keep it reading).
let mediaAsked = 0;
export async function watchMedia(now = false) {
  if (!online || idle() || nightOn || !pageOf('media')) return;
  if (!now && Date.now() - mediaAsked < 4000) return;
  mediaAsked = Date.now();
  try {
    const res = await api('/media');
    if (res && typeof res === 'object' && 'media' in res) setMediaState(res.media);
  } catch (_) {}
}
// The background glow: the accent colour (Settings › Display), or the album art's colour while music plays.
export let DEFAULT_AMBIENT = '45, 212, 191';
export function assignDEFAULT_AMBIENT(v) { return (DEFAULT_AMBIENT = v); }
export let artTint = true;
export function assignArtTint(v) { return (artTint = v); }
export let currentArtColor = null;
export const setArtColor = (c) => { currentArtColor = c; setAmbient(c); };
export const hexToRgb = (hex) => { const m = /^#?([0-9a-f]{6})$/i.exec(hex || ''); if (!m) return null; const n = parseInt(m[1], 16); return `${n >> 16}, ${(n >> 8) & 255}, ${n & 255}`; };

export function averageColor(img) {
  try {
    const c = document.createElement('canvas');
    c.width = c.height = 16;
    const g = c.getContext('2d');
    g.drawImage(img, 0, 0, 16, 16);
    const d = g.getImageData(0, 0, 16, 16).data;
    let r = 0, gg = 0, b = 0, n = 0;
    for (let i = 0; i < d.length; i += 4) {
      const mx = Math.max(d[i], d[i + 1], d[i + 2]), mn = Math.min(d[i], d[i + 1], d[i + 2]);
      if (mx < 30 || mx - mn < 20) continue; // skip very dark / grey pixels
      r += d[i]; gg += d[i + 1]; b += d[i + 2]; n++;
    }
    if (!n) return null;
    const [R, G, B] = [r / n, gg / n, b / n];
    const k = 220 / (Math.max(R, G, B) || 1); // normalise brightness
    return [R, G, B].map((v) => Math.round(Math.min(255, v * k))).join(', ');
  } catch (_) { return null; }
}
export const setAmbient = (rgb) => document.documentElement.style.setProperty('--ambient', (artTint && rgb) || DEFAULT_AMBIENT);

/** The empty media card. A function, not a constant: its texts are translated when the widget is built. */
export const mediaHtml = () => `
  <button class="m-swap" hidden aria-label="${t('w.mediaSwitch')}" title="${t('w.mediaSwitch')}" data-i18n-aria="w.mediaSwitch" data-i18n-title="w.mediaSwitch"><svg class="sw-pc" viewBox="0 0 24 24" aria-hidden="true"><path d="M3 5h18v11H3zm5 13h8v2H8z"/></svg><svg class="sw-ph" viewBox="0 0 24 24" aria-hidden="true"><path d="M8 2h8a2 2 0 0 1 2 2v16a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2zm4 17a1 1 0 1 0 0-2 1 1 0 0 0 0 2z"/></svg></button>
  <div class="m-top">
    <div class="art-wrap"><img class="art" alt=""><div class="art-ph">♪</div></div>
    <div class="m-text"><div class="m-app"><span class="m-source-icon" aria-hidden="true"></span><span class="m-app-name">Media</span></div><div class="m-title">${t('w.nothingPlaying')}</div><div class="m-artist">${t('w.startOnPc')}</div></div>
  </div>
  <div class="m-progress"><div class="bar" role="slider" tabindex="0" aria-label="Position" aria-valuemin="0"><div class="fill"></div><div class="scrub-tip" aria-hidden="true">0:00</div></div><div class="times"><span class="m-pos">0:00</span><span class="m-dur">0:00</span></div></div>
  <div class="m-controls">
    <button class="ic" data-media="prev" aria-label="Previous"><svg viewBox="0 0 24 24"><path d="M6 5h2v14H6zM20 5v14L9.5 12z"/></svg></button>
    <button class="ic play" data-media="playpause" aria-label="Play/Pause">
      <svg class="i-play" viewBox="0 0 24 24"><path d="M8 5v14l11-7z"/></svg>
      <svg class="i-pause" viewBox="0 0 24 24"><path d="M7 5h4v14H7zM13 5h4v14h-4z"/></svg>
    </button>
    <button class="ic" data-media="next" aria-label="Next"><svg viewBox="0 0 24 24"><path d="M16 5h2v14h-2zM4 5v14l10.5-7z"/></svg></button>
    <div class="vol">
      <button class="ic sm mute" aria-label="Mute">
        <svg class="i-vol" viewBox="0 0 24 24"><path d="M4 9v6h4l5 4V5L8 9zm11.5 3a4.5 4.5 0 0 0-2.5-4v8a4.5 4.5 0 0 0 2.5-4z"/></svg>
        <svg class="i-mute" viewBox="0 0 24 24"><path d="M4 9v6h4l5 4V5L8 9zm12.6 3 2.2-2.2-1.4-1.4-2.2 2.2-2.2-2.2-1.4 1.4 2.2 2.2-2.2 2.2 1.4 1.4 2.2-2.2 2.2 2.2 1.4-1.4z"/></svg>
      </button>
      <input type="range" class="volr" min="0" max="100" step="1" value="50"><span class="vol-val">--</span>
    </div>
  </div>
  <div class="offline-msg"><b data-i18n="panel.computerNotConnected">${t('panel.computerNotConnected')}</b>
    <span data-i18n="panel.offlineHelp">${t('panel.offlineHelp')}</span></div>`; // core/process-sheet.js

/** Runs what this section ran while main.js loaded; main.js calls it at the same place. */
export function initMedia() {
  window.onPhoneMedia = (json) => {
    const next = json && json !== 'null' ? json : 'null';
    if (phoneMediaRead && next === phoneJson) return; // the same message again (null after null, with the switch off): nothing to do
    phoneJson = next;
    try { phoneMedia = next === 'null' ? null : JSON.parse(next); } catch (_) { phoneMedia = null; }
    phoneAt = performance.now();
    phoneMediaRead = true;
    const wasPhone = !!media?.phone, wasSwap = swapOn;
    const shown = effectiveMedia(agentMedia, false);
    // the computer's song stays what is shown and nothing about the switch changed: no redraw, and no old agent sample taken for a new one
    if (!shown?.phone && !wasPhone && swapOn === wasSwap) return;
    assignMedia(mediaFrom(media, shown));
    emit('state');
  };
  initProcessSheet();
}
