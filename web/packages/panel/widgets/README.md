# widgets/

One folder per widget: `<name>/index.js` registers it in `../../registry.js` (`W[type] = { needs, create(box, ctx) -> { update(kind), destroy() } }`) and `<name>/manifest.json` holds its catalog entry, the same as in `agent/PhoneBox.Agent/widgets.json`. A few folders register more than one type (`deck/` holds the audio and system deck widgets).
The panel loads a folder only when a page shows one of its widgets. `../widget-files.js` gets the list from the manifests (built by `web/vite.config.js`), and `tools/ui-tests/widget-files.spec.js` checks the manifests against the catalog and what the folders register.
The `<family>.js` files hold what several widgets of a family share (`basic.js`, `controls.js`, `pc.js`...); a folder imports from them.
A new widget needs its folder, its entry in `widgets.json` and the same entry in its `manifest.json`, a tile in the settings page and its texts in all 23 languages.
