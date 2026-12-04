// Which widget folder registers which widget types: { <folder>: { load, types } }. The panel loads a folder only when
// a page shows one of its widgets. Built from widgets/<folder>/manifest.json by web/vite.config.js (plugin
// "widget-files"); tools/ui-tests/widget-files.spec.js checks the manifests against what the folders register.
export { WIDGET_FILES } from 'virtual:widget-files';
