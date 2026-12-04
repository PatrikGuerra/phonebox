// Builds the panel (web/dist/panel) and copies the settings editor next to it (web/dist/editor).
// The agent, the APK, the iOS app and the web demo all take web/dist; nothing reads web/packages at run time.
import { defineConfig } from 'vite';
import { cpSync, mkdirSync, readdirSync, readFileSync } from 'node:fs';
import { resolve } from 'node:path';

const here = import.meta.dirname;
const panel = resolve(here, 'packages/panel');
const editor = resolve(here, 'packages/editor');
const dist = resolve(here, 'dist');

// Classic scripts stay classic and in the order index.html lists them: Vite does not touch them, so they are copied as they are.
// appearance.js is also a classic script for the editor (the panel imports it as a module, so it is in the bundle too).
const classic = ['compat.js', 'cq-units.js', 'locale-en.js', 'lang-boot.js', 'i18n.js', 'lucide.js', 'lucide.css', 'appearance.js', 'storage-move.html'];

// The UI tests (and the editor's `import('../panel/grid.js')`) load these files by name and need the same module
// instance the page uses, so each one is also an entry that keeps its exports: a small file that re-exports the bundle.
const widgets = readdirSync(resolve(panel, 'widgets')).filter((f) => f.endsWith('.js')).map((f) => 'widgets/' + f.slice(0, -3));
const named = ['main', 'registry', 'grid', 'widget-files', ...widgets];

// widgets/<name>/manifest.json lists the catalog entries (agent/PhoneBox.Agent/widgets.json) of the types
// widgets/<name>/index.js registers. The panel's widget-files.js gets { name: { load, types } } from here, so a page
// loads only the folders of the widgets it shows and the catalog text stays out of the panel.
const widgetDirs = () => readdirSync(resolve(panel, 'widgets'), { withFileTypes: true }).filter((d) => d.isDirectory()).map((d) => d.name).sort();
const widgetFilesModule = () => 'export const WIDGET_FILES = {\n' + widgetDirs().map((d) => {
  const types = JSON.parse(readFileSync(resolve(panel, 'widgets', d, 'manifest.json'), 'utf8')).map((w) => w.type);
  return `  ${JSON.stringify(d)}: { load: () => import(${JSON.stringify(resolve(panel, 'widgets', d, 'index.js').replace(/\\/g, '/'))}), types: ${JSON.stringify(types)} },`;
}).join('\n') + '\n};\n';

export default defineConfig({
  root: panel,
  base: './',
  publicDir: false,
  build: {
    outDir: resolve(dist, 'panel'),
    emptyOutDir: true,
    target: 'chrome83',
    cssTarget: 'chrome83',
    modulePreload: { polyfill: false },
    rollupOptions: {
      input: { index: resolve(panel, 'index.html'), 'editor/main': resolve(editor, 'main.js'), ...Object.fromEntries(named.map((n) => [n, resolve(panel, n + '.js')])) },
      preserveEntrySignatures: 'strict',
      output: {
        // function names stay: a UI test finds the wake button's timer by its function's source text ("wakeRender")
        minify: { mangle: { keepNames: true } },
        entryFileNames: '[name].js',
        // a widget folder's chunk is named after it (easier to read in the network panel and in stack traces)
        chunkFileNames: (c) => { const m = /widgets\/([\w-]+)\/index\.js$/.exec((c.facadeModuleId || '').replace(/\\/g, '/')); return m ? `assets/w-${m[1]}-[hash].js` : 'assets/[name]-[hash].js'; },
        // style.css and lucide.ttf keep their names: the editor links /panel/lucide.css (which points at lucide.ttf) and the tests open /panel/style.css
        assetFileNames: (a) => /\.(css|ttf)$/.test(a.names?.[0] ?? '') ? (a.names[0].endsWith('.css') ? 'style.css' : a.names[0]) : 'assets/[name]-[hash][extname]',
      },
    },
  },
  plugins: [{
    name: 'widget-files',
    resolveId: (id) => (id === 'virtual:widget-files' ? '\0virtual:widget-files' : null),
    load(id) {
      if (id !== '\0virtual:widget-files') return null;
      for (const d of widgetDirs()) this.addWatchFile(resolve(panel, 'widgets', d, 'manifest.json'));
      return widgetFilesModule();
    },
  }, {
    name: 'copy-classic-files',
    closeBundle() {
      const out = resolve(dist, 'panel');
      for (const f of classic) cpSync(resolve(panel, f), resolve(out, f));
      cpSync(resolve(panel, 'locales'), resolve(out, 'locales'), { recursive: true, filter: (f) => !f.endsWith('.md') });
      mkdirSync(resolve(dist, 'editor'), { recursive: true });
      cpSync(resolve(editor, 'index.html'), resolve(dist, 'editor/index.html'));
    },
  }],
});
