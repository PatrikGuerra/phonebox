# widgets/

Each file registers one or more widgets in `../registry.js` (`W[type] = { needs, create(box, ctx) -> { update(kind), destroy() } }`).
A new widget needs a tile in the settings page, an entry in `agent/PhoneBox.Agent/widgets.json` and its texts in all 23 languages.
Files import shared helpers from `../main.js` (to be moved to a shared folder in V2 of `android-legacy/docs/plano-vite.md`).
