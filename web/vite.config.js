// V0 feasibility prototype: bundles the panel as it is today (no product code changes).
import { defineConfig } from 'vite';
import { cpSync, mkdirSync } from 'node:fs';
import { resolve } from 'node:path';

const www = resolve(import.meta.dirname, '../android/app/src/main/assets/www');
const out = resolve(import.meta.dirname, 'dist/panel');
// Classic scripts stay classic and in order: Vite does not touch them, so copy them as they are.
const classic = ['compat.js', 'cq-units.js', 'locale-en.js', 'lang-boot.js', 'i18n.js', 'lucide.js'];

export default defineConfig({
  root: www,
  base: './',
  publicDir: false,
  build: {
    outDir: out,
    emptyOutDir: true,
    target: 'chrome83',
    cssTarget: 'chrome83',
    modulePreload: { polyfill: false },
    // ~46 UI specs do `import('/panel/main.js')` to reach the panel's live module state (D, emit, ...): keep that file name and its exports.
    rollupOptions: { input: { index: resolve(www, 'index.html'), main: resolve(www, 'main.js') }, preserveEntrySignatures: 'strict', output: { entryFileNames: '[name].js' } },
  },
  plugins: [{
    name: 'copy-classic-scripts',
    closeBundle() {
      mkdirSync(out, { recursive: true });
      for (const f of classic) cpSync(resolve(www, f), resolve(out, f));
      cpSync(resolve(www, 'locales'), resolve(out, 'locales'), { recursive: true });
    },
  }],
});
