// Settings > Cameras: the camera list and the Claude folders.
// Uses the page script's globals (cfg, $, h, t ...) by name until they move here too.
import { changed } from '../store.js';

// Ids are made here, not from the name: a widget points at its camera by id, so renaming one keeps its widgets.
const cameraId = () => Array.from({ length: 12 }, () => '0123456789abcdefghijklmnopqrstuvwxyz'[Math.floor(Math.random() * 36)]).join('');
function renderCameras() {
  cfg.cameras ??= { ffmpeg: '', sources: [] };
  cfg.cameras.sources ??= [];
  $('cameraList').replaceChildren(...cfg.cameras.sources.map((c, i) => h('div', { class: 'cal-row cam-row' },
    h('input', { type: 'text', value: c.name || '', maxlength: '60', placeholder: t('s.camera.name'), oninput: (e) => { c.name = e.target.value; changed(); } }),
    h('input', { type: 'text', class: 'cal-url', value: c.url || '', placeholder: 'rtsp://user:password@192.168.1.20:554/stream1', spellcheck: 'false', autocomplete: 'off',
      oninput: (e) => { c.url = e.target.value.trim(); changed(); } }),
    h('select', { title: 'Pictures a second', onchange: (e) => { c.fps = +e.target.value; changed(); } },
      ...[1, 2, 3, 4, 5, 6, 7, 8, 9, 10].map((n) => h('option', { value: n, selected: (c.fps || 5) === n }, tcv('{n} fps', { n })))),
    h('select', { title: 'RTSP transport', onchange: (e) => { c.transport = e.target.value; changed(); } },
      ...[['tcp', 'TCP'], ['udp', 'UDP']].map(([v, l]) => h('option', { value: v, selected: (c.transport || 'tcp') === v }, l))),
    h('button', { class: 'btn sm danger', onclick: () => { cfg.cameras.sources.splice(i, 1); renderCameras(); changed(); } }, t('s.js.remove')))));
}
$('cameraAdd').onclick = () => {
  cfg.cameras ??= { ffmpeg: '', sources: [] };
  cfg.cameras.sources ??= [];
  cfg.cameras.sources.push({ id: cameraId(), name: '', url: '', transport: 'tcp', fps: 5 });
  renderCameras(); changed();
};
// Which settings.json files Install / Remove hook write, shown before they do; only with other accounts set up
function renderClaudeHookTargets(targets) {
  const box = $('claudeHookTargets');
  box.hidden = targets.length < 2;
  if (box.hidden) return;
  const state = (x) => !x.exists ? t('s.claude.hookTargetMissing') : x.installed ? '✓' : t('s.claude.notInstalled');
  box.replaceChildren(h('div', {}, t('s.claude.hookTargets')),
    h('ul', { style: 'margin:4px 0 6px;padding-left:18px' }, ...targets.map((x) => h('li', {},
      x.label ? x.label + ' · ' : '', h('code', {}, x.path), ' — ', state(x)))),
    h('div', {}, t('s.claude.hookRemoveFirst')));
}
// Extra Claude Code accounts: blank rows are dropped by the agent when saving
function renderClaudeDirs() {
  const dirs = cfg.claude.extraCredentialDirs ??= [];
  $('claudeDirList').replaceChildren(...dirs.map((d, i) => h('div', { class: 'cdir-row' },
    h('input', { type: 'text', value: d.label || '', placeholder: 'work', maxlength: '20', oninput: (e) => { d.label = e.target.value; changed(); } }),
    h('input', { type: 'text', value: d.dir || '', placeholder: '~/.claude-work', spellcheck: 'false', oninput: (e) => { d.dir = e.target.value.trim(); changed(); } }),
    h('button', { class: 'btn sm danger', onclick: () => { dirs.splice(i, 1); renderClaudeDirs(); changed(); } }, t('s.js.remove')))));
  $('claudeDirAdd').hidden = dirs.length >= 10;
}
$('claudeDirAdd').onclick = () => {
  cfg.claude.extraCredentialDirs.push({ label: '', dir: '' });
  renderClaudeDirs(); changed();
  $('claudeDirList').querySelector('.cdir-row:last-child input')?.focus();
};
$('calAdd').onclick = () => {
  cfg.calendars ??= [];
  cfg.calendars.push({ name: '', url: '', color: CAL_COLORS[cfg.calendars.length % CAL_COLORS.length] });
  renderCalendars(); changed();
};

// the page script and the other parts call these by name
Object.assign(globalThis, { renderCameras, renderClaudeHookTargets, renderClaudeDirs });
