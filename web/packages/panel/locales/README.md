# locales/

One file per language (`<code>.js`). `../lang-boot.js` loads the one in use before `../i18n.js` runs; `i18n.js` loads another on demand.
Edit the English text in `../locale-en.js` or in the code, then run `node tools/check-i18n.cjs`.
