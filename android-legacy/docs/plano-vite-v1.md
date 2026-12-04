# V1: esqueleto e build do Vite (nota de plano)

Item V1 de `plano-vite.md`. Escrito antes do código. Branch `web/v1-skeleton`, em cima de `web/v0-vite-feasibility` (V0) e do conserto de testes `test/settings-load-race`.

## O que muda
1. `git mv` de `android/app/src/main/assets/www/` para `web/packages/panel/` e de `agent/PhoneBox.Agent/settings.html` para `web/packages/editor/index.html`. Nenhuma linha de produto muda.
2. `web/vite.config.js` com duas páginas (`panel/index.html`, `editor/index.html`), saída em `web/dist/panel` e `web/dist/editor`.
   - Scripts clássicos (`compat.js`, `cq-units.js`, `locale-en.js`, `lang-boot.js`, `i18n.js`, `lucide.js`) e `locales/` são copiados como estão (o Vite não os empacota).
   - `lucide.css`, `lucide.ttf` e `lucide.js` saem com nome fixo em `dist/panel/` (o editor os usa).
   - `main.js`, `registry.js`, `grid.js`, `appearance.js` e `widgets/*.js` saem também como arquivos de nome fixo que só reexportam o pacote. Os testes de navegador fazem `import('/panel/main.js')` e precisam do **mesmo** módulo que a página usa. `style.css` sai com nome fixo pelo mesmo motivo.
3. Quem lia `www/` passa a ler `web/dist/`: `PhoneBox.Agent.csproj` (com alvo MSBuild que roda o build), `Program.cs` (regex aceita `assets/`), `build.gradle.kts`, `ios/project.yml`, `tools/pages/build.py`, `tools/demo-server.py`.
4. Quem lia o código-fonte passa a ler `web/packages/`: `check-release.py`, `check-i18n.cjs`, `i18n-rules.cjs`, `sync-locales.py`, `sync-lucide.py`, `test-page-palette.cjs` e os testes que leem arquivos.
5. CI: um trabalho `web` faz `npm ci && npm run build` e guarda `web/dist`; os outros baixam.
6. `web/AGENTS.md`, um `README.md` curto por pasta grande, e `docs/DEVELOPMENT.md`.

## Como confiro
Os comandos da linha de base do plano. Esperado: mesmo número de testes (924), mesmos resultados.

## Não faço
Mudar código de produto, aparência ou comportamento; dividir `main.js` (V2) ou `settings.html` (V3).
