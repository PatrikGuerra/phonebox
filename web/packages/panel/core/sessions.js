// AI coding sessions and GitHub pull request rows.
// Moved out of main.js as it was (V2b of android-legacy/docs/plano-vite.md); main.js re-exports its names.
import { buzz, chime, h, haptic, toast } from '../core/helpers.js';
import { PREVIEW, bridge, cfg, t } from '../main.js';

// ---------------------------------------------------------------- sessions & GitHub
export const S_ORDER = { waiting: 0, failed: 1, busy: 2, shell: 3, completed: 4, stopped: 4, idle: 5, unknown: 6 };
export const prevStatus = new Map();
export let workLoaded = false;

/** Vibrates and shows a toast when a session finishes or starts waiting for input; the finish toast can be turned off. */
export function notifyTransitions(sessions) {
  let finished = 0;
  for (const s of sessions) {
    const before = prevStatus.get(s.id);
    if (workLoaded && before && before !== s.status) {
      if (s.status === 'waiting') {
        buzz('0,90,90,90,90,160');
        toast(s.waitingFor || t('panel.needsInput'), 'err', s.name);
      } else if (s.status === 'idle' && (before === 'busy' || before === 'shell')) {
        buzz('0,70,110,70');
        if (cfg.display?.finishToast !== false) toast(t('panel.sessionFinished', { name: s.name }), 'ok');
        finished++;
      }
      // WorkBuddy has no idle: its busy turn ends as completed, stopped or failed. A failed turn
      // reads as a failure (the error buzz and toast, shown like a waiting prompt even with the
      // finish toast off), and a feed that went quiet (unknown) says nothing: the row's STALE badge
      // shows it, and a lost feed is not a finished turn.
      else if (s.tool === 'workbuddy' && before === 'busy' && s.status === 'failed') {
        buzz('0,90,90,90,90,160');
        toast(t('sess.failed'), 'err', s.name);
      } else if (s.tool === 'workbuddy' && before === 'busy' && (s.status === 'completed' || s.status === 'stopped')) {
        buzz('0,70,110,70');
        if (cfg.display?.finishToast !== false) toast(t('panel.sessionFinished', { name: s.name }), 'ok');
        finished++;
      }
    }
    prevStatus.set(s.id, s.status);
  }
  if (finished > 0 && cfg.display?.finishSound) chime(cfg.display.finishSoundVolume ?? 70, true);
  workLoaded = true;
}

export function prRow(p, mine) {
  const row = h('div', 'gh-pr' + (p.draft ? ' draft' : ''));
  if (mine) {
    const ciMap = { SUCCESS: '✓', FAILURE: '✗', ERROR: '✗', PENDING: '●', EXPECTED: '●' };
    row.appendChild(h('span', 'ci ' + (p.ci || 'none'), ciMap[p.ci] || '–'));
  } else {
    row.appendChild(h('span', 'ci none', '◇'));
  }
  row.append(h('span', 'rp', `${p.repo.split('/')[1]}#${p.number}`), h('span', 'tt', p.title));
  if (mine && (p.review === 'APPROVED' || p.review === 'CHANGES_REQUESTED'))
    row.appendChild(h('span', 'rv ' + p.review, p.review === 'APPROVED' ? 'approved' : 'changes'));
  // a tap opens the pull request on the phone; only the app can (a browser panel has no bridge), and the address is
  // built by the app from the repository and number
  if (bridge?.openGitHubPullRequest && !PREVIEW && p.repo && p.number > 0) {
    const open = () => { haptic(); bridge.openGitHubPullRequest(p.repo, p.number); };
    row.classList.add('link');
    row.tabIndex = 0;
    row.setAttribute('role', 'button');
    row.addEventListener('click', open);
    row.addEventListener('keydown', (e) => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); open(); } });
  }
  return row;
}

