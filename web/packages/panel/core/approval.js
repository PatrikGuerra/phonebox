// Permission prompts from AI coding agents: the card, its choices and the answer.
// Moved out of main.js as it was (V2b of android-legacy/docs/plano-vite.md); main.js re-exports its names.
import { api, buzz, chime, haptic, toast } from '../core/helpers.js';
import { applyPushChange } from '../core/pushed.js';
import { handleNotify } from '../core/notifications.js';
import { loadWeather } from '../core/weather.js';
import { $, PREVIEW, assignLastTouch, assignWakeUntil, cfg, idle, loadCalendar, loadConfig, loadLlamaSwap, loadPush, loadQuotas, loadWork, nightOn, requestBack, requestPage, setNight, stepPage, t, undim } from '../main.js';

// ---------------------------------------------------------------- permission prompts (AI coding-agent hook → phone)
export let approvals = [];
export let approvalShown = null;

// A list request sent before the answer can land after it and hand back the already answered prompt, which would
// pop the card up again on its own and buzz. Ids answered from this phone are dropped from every later list.
const answered = new Set();
const answeredCap = 50;

// Ids whose answer is on its way to the agent. Tracked per id rather than as one flag because a list request can
// put a different prompt on screen while this one is still posting, and neither may unlock the other's buttons.
const submitting = new Set();

function stillOpen(items) {
  // a list request sent before a card expired can answer after the card was taken off: it must not come back
  return items.filter((x) => !answered.has(x.id) && !(typeof x.expiresAt === 'number' && x.expiresAt <= approvalNow()));
}

// The card's expiresAt is a timestamp of the agent's clock, so the countdown and the lock
// read the agent's now, not the phone's: the offset (agent now − phone now) from each list
// request turns the phone's own Date.now() into the agent's. A phone clock a minute fast
// would otherwise lock a card the agent still accepts, and one too slow would ring a card
// back that the agent has already let go.
let agentOffset = 0;
const approvalNow = () => Date.now() + agentOffset;

let approvalBusy = false;

export async function loadApprovals() {
  if (PREVIEW || approvalBusy) return; // a slow answer must not stack up with the next tick
  approvalBusy = true;
  try {
    // api() gives up after 2.5s by default: plenty for a tap, too little for a list request on a phone that
    // dozes, and the abort then looked exactly like a broken connection.
    // The offset is taken against the midpoint of send and receive: the
    // response's now is stamped on the agent somewhere in between, so
    // comparing it against the receive time alone would blame the whole
    // round trip on the phone's clock.
    const sentAt = Date.now();
    const res = await api('/approvals', 'GET', 8000);
    if (typeof res.now === 'number') agentOffset = res.now - (sentAt + Date.now()) / 2;
    approvals = stillOpen(res.items || []);
  } catch (e) {
    const msg = (e && e.message) || String(e);
    // Logged, never shown. The boot panel is for faults that need a new build; a list request that fails is
    // routine, and an agent that goes away stays unreachable until it is back, so a banner here would outlive the
    // outage it describes and teach the reader to ignore the box. The next tick and the live stream both retry.
    if (!/abort|timeout/i.test(msg)) console.warn('approvals: list request failed:', msg);
    return;
  } finally { approvalBusy = false; }
  renderApproval();
}

// Whether the approval card's detail is fully shown; the clamp resets with every new card.
let detailExpanded = false;

export function renderApproval() {
  const a = approvals[0];
  const box = $('approval');
  if (!a) { box.hidden = true; approvalShown = null; detailExpanded = false; stopAlwaysCountdown(); return; }
  if (approvalShown !== a.id) {
    approvalShown = a.id;
    // a high-risk card opens with the full command on screen: the
    // truncated text is exactly where a dangerous tail would hide
    detailExpanded = !!a.highRisk;
    clearConfirmAllow();
    $('apAllow').textContent = t('panel.allow');
    assignLastTouch(Date.now());
    undim();
    // before the night screen wakes: chime() keeps quiet at night, like the finish sound
    if (cfg.display?.approvalSound) chime(cfg.display.finishSoundVolume ?? 70);
    if (nightOn) { assignWakeUntil(Date.now() + 60_000); setNight(false); }
    buzz('0,120,80,120,80,240');
    // A prompt whose answer is still in flight comes back locked: it can be shown again while its own post runs.
    // The Send button and the typed draft belong to the previous question: this one starts clean.
    $('apAllow').disabled = $('apDeny').disabled = $('apAlways').disabled = $('apSkip').disabled = $('apCustomSend').disabled = submitting.has(a.id);
    $('apCustomText').value = '';
    renderChoices(a);
    // Allow always saves a pattern for the whole project: give the thumb ten seconds (as configured) before it can
    // be pressed by accident.
    const countdown = Math.max(0, Math.min(60, cfg.opencode?.alwaysCountdownSec ?? 10));
    if (countdown > 0 && a.kind !== 'question' && a.always) startAlwaysCountdown(countdown); else stopAlwaysCountdown();
  }
  // A question from Claude is answered at the PC (the terminal shows it); the phone only tells you it is waiting.
  // OpenCode questions carry their answers, so the phone can send the pick — or a typed answer when allowed.
  const asking = a.kind === 'question';
  const options = asking && Array.isArray(a.options) ? a.options : [];
  $('apAllow').hidden = $('apDeny').hidden = asking;
  // "Got it" is for questions answered at the PC (Claude's, or OpenCode forms with nothing to tap); a card that
  // carries its own answers answers them right here, so the extra button would only crowd the row.
  // A reply card (a finished Claude Code turn) keeps its text field and offers Done next to it, which ends the turn
  // at once instead of at the end of the countdown.
  const reply = asking && !!a.reply;
  $('apSkip').hidden = !asking || (!reply && (options.length > 0 || !!a.custom));
  // the key too, so a language change while the card is up keeps the right label
  $('apSkip').dataset.i18n = reply ? 'panel.done' : 'panel.gotIt';
  $('apSkip').textContent = t($('apSkip').dataset.i18n);
  // "Always allow" comes with OpenCode prompts (OpenCode saves the pattern for the project); the other agents have no
  // such answer and keep their two buttons. Three buttons are tighter: the countdown steps aside while the third shows.
  $('apAlways').hidden = asking || !a.always;
  box.classList.toggle('with-always', !asking && !!a.always);
  box.classList.toggle('with-choices', options.length > 0 || (asking && !!a.custom));
  $('apChoices').hidden = options.length === 0;
  $('apCustom').hidden = !(asking && a.custom);
  if (asking && a.custom) $('apCustomText').placeholder = t('panel.answerCustom');
  const source = a.source || 'AI agent';
  const sourceKind = /opencode/i.test(source) ? 'opencode' : /codex/i.test(source) ? 'codex' : /claude/i.test(source) ? 'claude' : 'agent';
  // the card wears the agent's own glyph: OpenCode's diamond (as on the sessions widget), Codex's circle, Claude's asterisk
  $('apLogo').textContent = sourceKind === 'opencode' ? '◈' : sourceKind === 'codex' ? '◎' : sourceKind === 'claude' ? '✳' : '◆';
  $('apLogo').className = `ap-logo ${sourceKind}`;
  $('apSource').textContent = source;
  $('apProject').textContent = a.project || a.session || '';
  // a long path keeps its end, which tells projects apart; the whole path is in the title
  $('apCwd').textContent = (a.cwd || '').length > 140 ? '…' + a.cwd.slice(-139) : (a.cwd || '');
  $('apCwd').title = a.cwd || '';
  $('apContextSep').hidden = !(a.cwd && (a.project || a.session));
  $('apCount').textContent = approvals.length > 1 ? t('panel.oneOfN', { n: approvals.length }) : '';
  $('apTool').textContent = a.tool;
  $('apDesc').textContent = a.description || '';
  // the agent judged this a high-risk write; the card says so before any
  // button is touched, so the second tap is a decision, not a surprise
  const risk = !a.kind || a.kind === 'permission' ? !!a.highRisk : false;
  $('apRisk').textContent = risk ? t('panel.highRisk') : '';
  $('apRisk').hidden = !risk;
  // the detail collapses to its first lines when it is long: the whole text is
  // already in a.detail, so expanding never calls the agent again. The cut ends with
  // "…", so a truncated command never reads as if it were the whole one.
  const detail = a.detail || '';
  const CLAMP_CHARS = 400;
  const longDetail = detail.length > CLAMP_CHARS || detail.split('\n').length > 6;
  const shown = detailExpanded ? detail : longDetail && !detailExpanded
    ? detail.split('\n').slice(0, 6).join('\n').slice(0, CLAMP_CHARS) + '…' : detail;
  $('apDetail').textContent = shown;
  $('apDetail').hidden = !a.detail;
  const toggle = $('apDetailToggle');
  toggle.hidden = !longDetail;
  if (!toggle.hidden) toggle.textContent = detailExpanded ? t('panel.showLess') : t('panel.showMore');
  // what Allow always would save for the project, so the card says what it agrees to from then on
  const pattern = !asking && a.always && a.alwaysPattern ? t('panel.alwaysSaves', { pattern: a.alwaysPattern }) : '';
  $('apPattern').textContent = pattern;
  $('apPattern').hidden = !pattern;
  box.hidden = false;
  tickApproval();
}

// Agent questions (OpenCode forms): one button per answer. Built only when the card changes, so the five-second list
// poll never rebuilds the buttons mid-tap or disturbs the typed answer.
function renderChoices(a) {
  const wrap = $('apChoices');
  const options = a.kind === 'question' && Array.isArray(a.options) ? a.options : [];
  wrap.replaceChildren(...options.map((o) => {
    const b = document.createElement('button');
    b.type = 'button';
    b.className = 'ap-opt';
    b.disabled = submitting.has(a.id);
    const label = document.createElement('b');
    label.textContent = o.label || o.value || '';
    b.appendChild(label);
    if (o.description) { const d = document.createElement('small'); d.textContent = o.description; b.appendChild(d); }
    b.addEventListener('click', () => decide('answer', o.value, o.label || o.value));
    return b;
  }));
}

// Allow always arms after the configured seconds (Settings › General › OpenCode prompts); the seconds show on the
// button itself. A stale countdown never unlocks a newer card (or one whose answer is on its way): every step
// re-checks which card is current.
let alwaysCountdown = null;

function startAlwaysCountdown(seconds) {
  stopAlwaysCountdown();
  const b = $('apAlways');
  const id = approvalShown;
  let left = seconds;
  b.disabled = true;
  b.textContent = `${t('panel.allowAlways')} · ${left}`;
  alwaysCountdown = setInterval(() => {
    left -= 1;
    if (left > 0 && approvalShown === id) { b.textContent = `${t('panel.allowAlways')} · ${left}`; return; }
    stopAlwaysCountdown();
    // an expired card stays locked: the card's own countdown has locked the
    // decisions, and this one must not re-enable its button after that
    if (approvals[0] && approvals[0].expiresAt <= approvalNow()) return;
    if (approvalShown === id && approvals[0] && approvals[0].id === id && !submitting.has(id)) {
      b.disabled = false;
      b.textContent = t('panel.allowAlways');
    }
  }, 1000);
}

function stopAlwaysCountdown() {
  if (alwaysCountdown !== null) { clearInterval(alwaysCountdown); alwaysCountdown = null; }
}

export function tickApproval() {
  const a = approvals[0];
  if (!a || $('approval').hidden) return;
  const left = a.expiresAt - approvalNow();
  // the seconds left on the card as mm:ss while the countdown runs; a prompt
  // that expires stops at 0:00 instead of counting into the negative
  const mmss = (ms) => {
    const s = Math.max(0, Math.ceil(ms / 1000));
    return Math.floor(s / 60) + ':' + String(s % 60).padStart(2, '0');
  };
  $('apTime').textContent = a.kind === 'question' ? (a.reply ? '' : t('panel.answerInTerminal'))
    : left > 0 ? t('panel.askedInTerminalIn', { time: mmss(left) })
    : t('panel.askingInTerminal');
  if (left <= 0 && !lockedCard()) {
    // expired: every button locks at once — an expired prompt must not be
    // answerable here, not even in the seconds before the card goes away
    lockApprovalCard();
    $('apTime').textContent = t('panel.askingInTerminal');
    // three seconds to read why the card went dark, then it leaves. The id is
    // captured: a newer card that arrives in those seconds must not be the
    // one shifted out, and the expired card must leave even if a newer one
    // now sits on top of the list.
    const expiredId = a.id;
    setTimeout(() => {
      const i = approvals.findIndex((x) => x.id === expiredId && x.expiresAt <= approvalNow());
      if (i >= 0) { approvals.splice(i, 1); renderApproval(); }
    }, 3000);
  }
}

// The card just expired: its buttons are locked by lockApprovalCard(), and a
// newer prompt (or a fresh list) must not stay locked because of it.
function lockedCard() {
  const b = $('apAllow');
  return b.disabled;
}

function lockApprovalCard() {
  $('apAllow').disabled = $('apDeny').disabled = $('apAlways').disabled = $('apSkip').disabled = $('apCustomSend').disabled = true;
  document.querySelectorAll('#apChoices .ap-opt').forEach((b) => { b.disabled = true; });
}

export async function decide(decision, value, label) {
  const a = approvals[0];
  if (!a || submitting.has(a.id)) return;
  haptic();
  submitting.add(a.id);
  $('apAllow').disabled = $('apDeny').disabled = $('apAlways').disabled = $('apSkip').disabled = $('apCustomSend').disabled = true;
  document.querySelectorAll('#apChoices .ap-opt').forEach((b) => { b.disabled = true; });
  let accepted = false;
  try {
    // an answer carries its value as a second parameter; allow / always / deny / skip are plain flags
    const q = value === undefined ? `decision=${decision}` : `decision=answer&value=${encodeURIComponent(value)}`;
    await api(`/approvals/${encodeURIComponent(a.id)}?${q}`, 'POST', 4000);
    accepted = true;
    if (decision === 'skip') { if (!a.reply) toast(t('panel.questionWaiting'), 'warn'); }
    else if (decision === 'answer') toast(t('panel.answered', { answer: label || value || '' }), 'ok');
    else toast(t(decision === 'allow' ? 'panel.allowedTool' : decision === 'always' ? 'panel.allowedAlways' : 'panel.deniedTool', { tool: a.tool }), decision === 'deny' ? 'err' : 'ok');
  } catch (_) { toast(t('panel.alreadyAnswered'), 'warn'); }
  finally { submitting.delete(a.id); }
  if (!accepted) {
    // The agent never took the answer, so the prompt is still live and the command is still blocked. Hiding it
    // here would leave nothing on screen while the computer waits; the buttons come back and the next list
    // request settles whether the prompt really is gone. Only for this prompt though: a list request may have
    // moved on to another approval while this one was in flight, and unlocking that one would let a second
    // answer go out for a prompt whose own post is still running. Allow always stays locked while its own
    // countdown for this card is still running — a failed post does not arm it early.
    if (approvals[0] && approvals[0].id === a.id) {
      const stillCounting = approvalShown === a.id && alwaysCountdown !== null;
      clearConfirmAllow();
      // an expired card stays dark: the agent refuses its answers, so
      // a failed post must not light the buttons back up. It still
      // schedules its own exit: tickApproval skips locked cards, so
      // without this the dark card would sit here until the next
      // successful list request lets it go.
      if (approvals[0].expiresAt <= approvalNow()) {
        const expiredId = a.id;
        setTimeout(() => {
          const i = approvals.findIndex((x) => x.id === expiredId && x.expiresAt <= approvalNow());
          if (i >= 0) { approvals.splice(i, 1); renderApproval(); }
        }, 3000);
        return;
      }
      $('apAllow').disabled = $('apDeny').disabled = $('apSkip').disabled = $('apCustomSend').disabled = false;
      $('apAllow').textContent = t('panel.allow');
      $('apAlways').disabled = stillCounting;
      document.querySelectorAll('#apChoices .ap-opt').forEach((b) => { b.disabled = false; });
    }
    return;
  }
  // The typed draft is cleared only while this card is still the one on screen: a late success (the post landed
  // after the user had moved on) must not wipe the next question's draft. A card change clears it in renderApproval.
  if (decision === 'answer' && approvals[0] && approvals[0].id === a.id) $('apCustomText').value = '';
  // the armed confirm belongs to the card on screen too: a late success must not cancel
  // the next card's timer and leave it armed with no way to fire
  if (approvalShown === a.id) clearConfirmAllow();
  answered.add(a.id);
  if (answered.size > answeredCap) answered.delete(answered.values().next().value);
  approvals = approvals.filter((x) => x.id !== a.id);
  renderApproval();
}
// A high-risk write (judged by the agent, the card only carries the flag) does
// not allow on the first tap: the tapped button becomes a "tap again to
// confirm" for a few seconds, and only a second tap on it sends the answer.
// The gate covers Allow and Always alike — a permanent rule deserves the same
// second look. Deny is never held back. The arm resets with every new card.
let confirmAllow = null; // the id of the button that is armed, or null

function armConfirmAllow(btnId) {
  clearConfirmAllow();
  const b = $(btnId);
  const id = approvalShown;
  let left = 5;
  b.textContent = `${t('panel.confirmAllow')} · ${left}`;
  confirmAllow = btnId;
  confirmAllowTimer = setInterval(() => {
    left -= 1;
    if (left > 0 && approvalShown === id) { b.textContent = `${t('panel.confirmAllow')} · ${left}`; return; }
    clearConfirmAllow(); // puts the plain label back on the button too
  }, 1000);
}

let confirmAllowTimer = null;

function clearConfirmAllow() {
  if (confirmAllowTimer !== null) { clearInterval(confirmAllowTimer); confirmAllowTimer = null; }
  // the plain label goes back on the armed button: the buttons are shared
  // between cards, and renderApproval only relabels Allow, so an armed
  // Always must not carry its "tap again" text over to the next card
  if (confirmAllow !== null)
    $(confirmAllow).textContent = t(confirmAllow === 'apAlways' ? 'panel.allowAlways' : 'panel.allow');
  confirmAllow = null;
}

// The tap that armed the confirm, so a double-tap cannot ride through it: two taps under
// 400 ms apart are one accidental double-click, not "tap, read, tap to confirm". The card
// stays armed and the second tap is ignored; a deliberate confirm comes after a pause.
let armedAt = 0;

// The second-tap gate for the two yes buttons: a high-risk card arms the
// tapped button on the first tap, and the second tap (after the pause)
// sends the decision. Decisions that are not held back pass straight through.
function confirmGate(btnId, decision) {
  const a = approvals[0];
  const risk = a && (a.kind === 'permission' || !a.kind) && !!a.highRisk;
  if (a && risk && confirmAllow === null && !submitting.has(a.id)) {
    armedAt = Date.now();
    armConfirmAllow(btnId);
    return;
  }
  if (a && risk && confirmAllow !== null && Date.now() - armedAt < 400) return; // a double-tap keeps the arm
  // armed on the other button: this tap starts its own gate cleanly
  if (a && risk && confirmAllow !== null && confirmAllow !== btnId) {
    clearConfirmAllow();
    armedAt = Date.now();
    armConfirmAllow(btnId);
    return;
  }
  decide(decision);
}

function sendCustomAnswer() {
  const v = $('apCustomText').value.trim();
  if (v) decide('answer', v, v);
}

export function handleEvent(e) {
  if (PREVIEW && (e.kind === 'goto' || e.kind === 'back' || e.kind === 'reload')) return; // the editor picks the page
  if (e.kind === 'approval' || e.kind === 'approval-done') loadApprovals();
  else if (e.kind === 'push' && e.data) applyPushChange(e.data);
  else if (e.kind === 'notify' && e.data) handleNotify(e.data);
  else if (e.kind === 'goto' && e.data) {
    // "next" and "prev" are relative: the panel alone knows which page it shows, so they step without a queue (#616).
    // They carry e.data.step, not e.data.page: a page id called "next" or "prev" must keep working through the queue.
    if (e.data.step === 'next' || e.data.step === 'prev') stepPage(e.data.step);
    else requestPage(e.data);
  }
  else if (e.kind === 'back' && e.data) requestBack(e.data.rule);
  else if (e.kind === 'refresh') { loadConfig(); loadQuotas(); loadLlamaSwap(); loadWork(); loadPush(); loadWeather(true); loadCalendar(); }
  else if (e.kind === 'reload') location.reload();
}

export const WIDGET_ICONS = { camera: '📹', dictate: '🎙️', spectrum: '📶', 'app-console': '🎛️', discord: '💬', 'discord-bar': '🔊', steam: '👥', 'steam-activity': '🔔', rules: '⚡', chargecare: '🔋', nextup: '⏭️', moon: '🌙', wordclock: '🔤', clock: '🕒', weather: '⛅', forecast: '🌦️', media: '🎵', lyrics: '🎤', stat: '📈', gauge: '⏲️', chart: '📊', meters: '💾', gpu: '🎮', quotas: '✳️', sessions: '🤖', 'llama-swap': '🦙',
  github: '🐙', processes: '⚙️', shortcuts: '🎛️', button: '🔘', worldclock: '🌍', calendar: '📅', pomodoro: '🍅', focushistory: '📈', countdown: '⏳', note: '📝', command: '💻',
  push: '📡', mqtt: '🛰️', inbox: '📬', label: '🔤', analog: '🕰️', progress: '📆', stopwatch: '⏱️', timer: '⏲️', counter: '🔢', breathe: '🫁', quote: '💬',
  checklist: '✅', battery: '🔋', topprocs: '🔥', quotaring: '🎯', volume: '🔊', sun: '🌅', air: '🍃', hackernews: '📰', hadash: '🏡', feeds: '🗞️', vikunja: '📋', glucose: '💧', photos: '🖼️', exchange: '💱', crypto: '🪙', image: '🖼️', pcswitch: '🖥️', pagebuttons: '🧭', 'plex-queue': '🎛️', 'plex-playlists': '🎶' };

/** Runs what this section ran while main.js loaded; main.js calls it at the same place. */
export function initApproval() {
  setInterval(tickApproval, 1000);
  // The live stream reconnects every minute on Wi-Fi and starts at the agent's current sequence, so anything emitted
  // while it was down is never replayed. An approval lost that way leaves the command waiting in the dark with nothing
  // on screen, so ask for the list outright as well instead of relying on the event alone. Only while the panel is on
  // screen: the answer is needed when someone is looking, and a phone in a pocket should not poll all night.
  setInterval(() => { if (!PREVIEW && !idle()) loadApprovals(); }, 5000);
  $('apAllow').addEventListener('click', () => confirmGate('apAllow', 'allow'));
  $('apAlways').addEventListener('click', () => confirmGate('apAlways', 'always'));
  $('apDeny').addEventListener('click', () => decide('deny'));
  $('apSkip').addEventListener('click', () => decide('skip'));
  // Expanding the detail only re-renders with what the card already carries.
  $('apDetailToggle').addEventListener('click', () => { detailExpanded = !detailExpanded; haptic(); renderApproval(); });
  $('apCustomSend').addEventListener('click', sendCustomAnswer);
  $('apCustomText').addEventListener('keydown', (e) => { if (e.key === 'Enter') { e.preventDefault(); sendCustomAnswer(); } });
}
