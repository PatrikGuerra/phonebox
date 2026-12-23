# web/: the panel and the settings editor

Read this first if you edit the phone panel or the settings page. Everything here is plain HTML and JavaScript, built with Vite.

## Layout

| Path | What it is |
|---|---|
| `packages/panel/` | The phone panel: `index.html`, `main.js` (imports, the pages' state and the start; it re-exports every name of `core/`), `core/*.js` (one file per subject: media, weather, navigation, approval prompts, agent data...), `widgets/<name>/` (one folder per widget, see rule 3) and `widgets/<family>.js` (what a family of widgets shares), `locales/<code>.js` (one file per language), CSS. Runs on the phone, the tablet browser and the PC's live preview. |
| `packages/editor/` | The settings page and layout editor. `index.html` is the HTML, the CSS and the part of the script that is not yet a module. `main.js` imports `store.js` (the shared helpers: `toast`, `changed`, `getPath`, `setPath`, `tl`) and `sections/*.js`, one file per part of the page (V3 of `android-legacy/docs/plano-vite.md`; 15 parts so far). A section imports what it needs from `store.js`; the state (`cfg`, `saved`, `cfgVersion`, `catalogRaw`) and the big parts (pages, live preview, general, load and save) are still in `index.html`. The module tag at the end of `index.html` runs before `DOMContentLoaded`; `load()` fetches at once and draws only after it (`sectionsReady`). Opens only on the PC. |
| `vite.config.js` | Builds the panel and the editor's modules (`dist/panel/editor/main.js`, which the page loads with a module tag), and copies the editor's `index.html`. |
| `dist/` | The build output. **Not in git.** The agent, the APK, the iOS app and the web demo all take it from here. |

## Commands (run in `web/`)

```sh
npm ci            # once, installs Vite (versions are fixed by package-lock.json)
npm run build     # writes dist/panel and dist/editor (about 1 second)
```

The agent build (`dotnet build`), `tools/pages/build.py`, `tools/demo-server.py` and the Gradle build run this for you when `dist/` is missing or older than the sources (Gradle only checks that it exists). They need Node 22 or newer.

Browser tests: `cd tools/ui-tests && npx playwright test` (about 15 minutes; one file: `npx playwright test panel-strings`).

## Rules

1. One file, one job, under 500 lines. (`editor/index.html` breaks this today; V3 of `android-legacy/docs/plano-vite.md` splits it. So do `widgets/controls.js`, `widgets/discord/` and `widgets/trackpad/`, which are big single widgets or shared code.)
   A variable that another file must change has a setter next to it: `assignCurPage(i)`, not `curPage = i` (an imported binding cannot be assigned).
2. The panel does not import from the editor, and the editor does not import from the panel.
3. A widget is an isolated module, `packages/panel/widgets/<name>/index.js`, that registers itself in `registry.js`: `W[type] = { needs, create(box, ctx) -> { update(kind), destroy() } }`. Its `manifest.json` next to it holds its catalog entry (the same as in `agent/PhoneBox.Agent/widgets.json`). The panel loads a widget folder only when a page shows one of its widgets: `widget-files.js` gets the list from the manifests, and `tools/ui-tests/widget-files.spec.js` checks them. What several widgets share stays in `widgets/<family>.js`. Code that needs every widget calls `loadAllWidgets()` from `main.js`.
4. All code, names, routes and pages are in English. Every user-visible text goes through `t()`/`tp()` and has a translation in all 23 languages (`node tools/check-i18n.cjs`).

## Things that look odd, and why

- The scripts `compat.js`, `cq-units.js`, `locale-en.js`, `lang-boot.js`, `i18n.js`, `lucide.js` and `appearance.js` are **classic** scripts, not modules. They load in that order, before the panel, and the settings page loads some of them too. Vite does not bundle them: `vite.config.js` copies them as they are.
- `dist/panel/main.js`, `registry.js`, `grid.js` and `widgets/*.js` are tiny files that only re-export the bundle. The browser tests do `import('/panel/main.js')` and need the same module the page uses, and the settings page does `import('../panel/grid.js')`.
- `dist/panel/style.css` is all the panel CSS in one file; `lucide.ttf` keeps its name because `lucide.css` (used by the settings page) points at it.
- The APK and the iOS app keep the panel in a folder named `www` (`assets/www/`, `PhoneBox.app/www/`). Their code opens `.../www/index.html`.
- The settings page is copied, not bundled yet: it has inline scripts and absolute links (`/panel/lucide.css`) that must stay as written.
