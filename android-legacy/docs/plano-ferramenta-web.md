# Plano da ferramenta web (painel web e editor de configurações)

Atualizado em 2026-12-02. "Ferramenta web" aqui quer dizer duas coisas que rodam no navegador e no WebView do celular: o **painel** (`android/app/src/main/assets/www/`, a tela que o celular mostra) e o **editor de configurações** (`agent/PhoneBox.Agent/settings.html`, a página local do PC onde se monta páginas e widgets). O tablet Android 2.3 usa um painel nativo próprio e não é afetado, exceto onde dito.

São oito itens. Cada um tem objetivo, situação medida hoje, passos, arquivos, testes de aceite, riscos e tamanho. No fim há a ordem recomendada.

| # | Item | Tamanho | Depende de |
|---|---|---|---|
| 1 | Checagem de traduções antes de enviar | Pequeno | nada |
| 2 | Testes de navegador mais rápidos | Médio | nada |
| 3 | Carregar só o idioma em uso | Médio | 1 (a checagem protege a mudança) |
| 4 | Dividir o `settings.html` em arquivos | Médio | 2 (testes rápidos ajudam) |
| 5 | Marcar no editor o que o tablet aceita | Médio | 4 |
| 6 | Visualização com o tamanho do aparelho | Pequeno | 4 |
| 7 | Editor de perfis do console | Médio | 4 |
| 8 | Agente de mentira para a ponte e o tablet | Médio | nada |

---

## Item 1. Checagem de traduções antes de enviar

### Objetivo
Achar texto sem tradução em segundos, na máquina do desenvolvedor, antes do CI de 13 minutos.

### Situação hoje
- O PR #4 falhou em dois testes de navegador (`panel-strings.spec.js`): o widget de glicose usava `tp('Glucose')` e um texto solto `'Glucose history'`, e nenhum dos 23 idiomas tinha esses textos na tabela do painel.
- Os testes existem e já rodam na máquina (`npx playwright test panel-strings.spec.js i18n` leva cerca de 50 s, 51 testes), mas ninguém os rodava antes de enviar.
- O teste lê `window.PhoneBoxI18n.PANEL` num navegador. Isso exige Chromium instalado e o servidor de demonstração.
- A mensagem de erro do teste mostra só o primeiro idioma que falha (`pt-BR: missing`), porque o `expect` para no primeiro.

### Passos
1. Criar `tools/check-i18n.cjs`, um script Node sem navegador. Ele carrega `i18n.js` e todos os `locale-*.js` dentro de um `vm` com um `window` falso (`localStorage`, `navigator`, `document` mínimos) e lê a tabela `PANEL` de cada idioma.
2. Repetir no script as mesmas contas de `panel-strings.spec.js`: (a) textos soltos nos widgets (`h(...)`, `toast(...)`, `aria-label`, `.textContent = ...`); (b) todo literal de `tp()`, `tpv()` e `en()` existe em todos os idiomas; (c) os `{marcadores}` batem entre o inglês e a tradução.
3. Imprimir um quadro por idioma com as chaves que faltam, todas de uma vez, e sair com código 1 se houver falta. Exemplo: `pt-BR: faltam 2 -> "Glucose", "Glucose history"`.
4. Para não duplicar regra: mover as expressões regulares para `tools/i18n-rules.cjs`, usado pelo script e pelo teste de navegador.
5. Ligar em `tools/ui-tests/package.json` como `npm run check-i18n`.
6. Ligar no CI como um trabalho próprio, antes dos testes de navegador, em `build.yml` (cerca de 5 s).
7. Documentar em `docs/DEVELOPMENT.md`, seção "Checks", com o comando. Mostrar como ligar o gancho local: `git config core.hooksPath .githooks` com `.githooks/pre-push` que roda o script. (A configuração do git é do usuário; o repositório só traz o arquivo.)
8. Opcional: `--fix-stub` que escreve no arquivo do idioma as chaves faltantes com o texto em inglês e um marcador `// TODO translate`, para o idioma não quebrar enquanto não há tradução.

### Arquivos
`tools/check-i18n.cjs` (novo), `tools/i18n-rules.cjs` (novo), `tools/ui-tests/panel-strings.spec.js`, `tools/ui-tests/package.json`, `.github/workflows/build.yml`, `.githooks/pre-push` (novo), `docs/DEVELOPMENT.md`.

### Aceite
- Apagar a chave "Glucose" de um idioma faz o script falhar em menos de 5 s e nomear o idioma e a chave.
- O script e o teste de navegador dão o mesmo veredito nos 23 idiomas atuais (todos passam).
- O trabalho novo do CI aparece antes dos testes de navegador e reprova o PR sozinho.

### Riscos
O `vm` com `window` falso pode divergir do navegador. Mitigação: o teste de navegador continua existindo e roda no CI; o script só adianta o aviso.

**Tamanho:** pequeno (meio dia).

---

## Item 2. Testes de navegador mais rápidos

**Estado: feito em parte (2026-12-03).** Os passos 1 a 3 e 6 estão feitos. O passo 4 (`fullyParallel`) e o passo 5 (rodar só o que mudou) ficaram de fora, ver "Feito" abaixo.

### Feito
- Medi o tempo por arquivo no registro do CI (922 testes, 1.319 s de teste, 11,2 min com 2 trabalhadores). Os maiores: `panel.spec.js` 153 s, `integration.spec.js` 114 s, `discord.spec.js` 110 s.
- `build.yml`: o trabalho `ui` virou `ui-shards` (4 partes com `--shard=N/4`) mais um `ui` que mantém o nome do check antigo, junta os relatórios e só passa se as quatro partes e as traduções passaram.
- `playwright.config.js`: no CI cada parte grava um relatório `blob`; o relatório HTML é montado pelo `ui` e guardado só quando algo falha.
- Resultado na rodada de teste (`workflow_dispatch` na branch `test/shards`): partes de 4,8, 4,6, 4,2 e 3,3 minutos, e o check "UI tests" passou. Antes eram 12,2 minutos.
- A divisão padrão do Playwright (por arquivos seguidos, contando testes) dá partes de 367, 280, 394 e 279 s de teste; uma divisão por tempo daria 330 s cada. A diferença é de uns 40 s, então ficou a divisão padrão, que não precisa de manutenção.

### Ficou de fora
- Passo 4, `fullyParallel`: não tentei. Pode dar flakiness em testes que dependem de ordem; só vale se as partes ficarem lentas de novo.
- Passo 5, "só o que mudou" (`affected.py`): fica para depois. Com as 4 partes o ganho adicional é menor e o risco (deixar passar um teste que dependia de outro arquivo) é maior.
- Cache do navegador (`actions/cache`): a ação não está fixada por SHA em nenhum outro fluxo do repositório, então não a adicionei sem poder confirmar o SHA.

### Observação do CI
Na mesma rodada, `Agent (win-arm64)` falhou em `QuotaConnectTests.DeadAddressesLeaveTimeForTheLastOne` (1 de 3.982). No PR #4 antes falhou outro teste de tempo, `DiscordFavoritesTests.A_slow_Discord_ends_the_pass...`. São testes de tempo e rede no runner ARM, não ligados aos navegadores.

### Plano original (mantido)

### Objetivo
Cair de uns 13 minutos para uns 4 a 5 minutos no CI, sem perder cobertura.

### Situação hoje
- 120 arquivos `*.spec.js` em `tools/ui-tests/`, 920 testes, 12,3 minutos no CI (lido do registro da execução).
- Os maiores: `integration.spec.js` (77 KB), `panel.spec.js` (46 KB), `discord.spec.js` (32 KB), `i18n.spec.js` (31 KB).
- `playwright.config.js` não define `workers` nem `fullyParallel`; o runner do GitHub tem 2 núcleos, então roda quase em fila.
- O servidor da demonstração é montado por `tools/pages/build.py` antes de cada execução.
- `retries: 1` no CI.

### Passos
1. **Medir.** Rodar uma vez com `--reporter=json` e listar os 20 testes e arquivos mais lentos. Guardar a lista em `docs/` como linha de base.
2. **Dividir em partes (shards).** Em `build.yml`, transformar o trabalho "UI tests" em uma matriz `shard: [1,2,3,4]` com `npx playwright test --shard=${{ matrix.shard }}/4 --reporter=blob`. Cada parte monta a própria demonstração (rápido) e instala o Chromium (usar cache de `~/.cache/ms-playwright`).
3. **Juntar o relatório.** Um trabalho final baixa os blobs e roda `npx playwright merge-reports --reporter=html`, para manter um relatório único e o artefato de falha.
4. **Deixar o Playwright usar mais núcleos** dentro de cada parte: `fullyParallel: true` só nos arquivos que não compartilham `localStorage` (os testes já limpam o armazenamento; conferir os que dependem de ordem, como os de `settings-*`).
5. **Rodar só o que mudou nos PRs** (segunda fase): `tools/ui-tests/affected.py` lê `git diff --name-only` e escolhe arquivos de teste. Regras conservadoras: mudou `main.js`, `style.css`, `i18n.js`, `locale-*`, `settings.html` ou `playwright.config.js` roda tudo; mudou `widgets/glucose.js` roda os testes que mencionam `glucose`. Em `main` e em tag, sempre tudo.
6. Um atalho local `npm run quick` roda `panel-strings`, `i18n` e `i18n-coverage` (cerca de 50 s).

### Arquivos
`.github/workflows/build.yml`, `tools/ui-tests/playwright.config.js`, `tools/ui-tests/package.json`, `tools/ui-tests/affected.py` (novo), `docs/DEVELOPMENT.md`.

### Aceite
- O tempo total do trabalho cai para 5 minutos ou menos (a parte mais lenta, não a soma).
- O número de testes que rodam continua 920, somando as quatro partes.
- Um teste quebrado de propósito reprova o PR e o relatório único mostra qual.
- No modo "só o que mudou", um PR que muda só `widgets/glucose.js` roda os testes de glicose e termina em menos de 2 minutos; um PR que muda `main.js` roda tudo.

### Riscos
Testes que dependem da ordem ou compartilham porta (o servidor usa `8781`; cada parte roda em máquina própria, então não colide). Cache do Chromium corrompido: manter o `playwright install` como plano B. Seleção por mudança deixar passar um teste que dependia de outro arquivo: por isso `main` roda tudo.

**Tamanho:** médio (1 a 2 dias).

---

## Item 3. Carregar só o idioma em uso

**Estado: feito em parte (2026-12-03), branch `feat/locale-on-demand`.** Em vez de um gerador, os arquivos `www/locales/<idioma>.js` viraram a fonte das traduções (migração única; as tabelas de cada idioma ficaram idênticas às de antes, conferido por comparação). `i18n.js` caiu de 1,1 MB para 93 KB e só tem o inglês; `locale-en.js` tem o resto do inglês; `lang-boot.js` carrega o idioma em uso antes do `i18n.js`. Trocar de idioma busca o arquivo na hora (`load`, `loadFor`, `onChange`). Falta: o passo 5 (separar as chaves `s.*` do editor) e medir o tempo em um aparelho antigo.

### Objetivo
O painel e o editor pararem de baixar e executar 3,5 MB de traduções que não usam.

### Situação hoje
- `index.html` (painel) e `settings.html` carregam **todos** os pacotes de idioma como `<script>` no início: `locale-existing.js` (1,29 MB, com 13 idiomas dentro: en, de, fr, es, it, pt, pt-BR, nl, pl, ru, el, vi, zh), mais `locale-tr/ja/ko/id/th/uk/hi/cs/ro/ar/zh-Hant.js` (de 126 a 281 KB cada), `locale-zz-night.js` e `locale-zz-widgets.js`. Total medido: 3,5 MB.
- `i18n.js` tem 1,1 MB (14.778 linhas): o dicionário em inglês do painel e do editor juntos (chaves `panel.*` e `s.*`).
- `i18n.js` lê `window.PhoneBoxLocaleData` no começo (linha 5), escolhe o idioma por `localStorage['pb-lang']` ou `navigator.languages` (linhas ~14635 a 14644), e `setLang()` troca em tempo de uso (linha ~14669).
- Os pacotes `zz` fundem dados por cima dos outros (`pbWidgetsMerge`), então a ordem de carga importa.
- Em celulares antigos o painel precisa baixar, analisar e executar tudo isso a cada abertura.
- Os testes `panel-strings` e `i18n-coverage` percorrem todos os idiomas em `PANEL`.

### Passos
1. **Dividir por idioma.** Escrever `tools/build-locales.py` que lê todos os pacotes atuais, funde (existente + `zz-night` + `zz-widgets` + arquivo do idioma) e escreve um arquivo por idioma em `www/locales/<idioma>.js` com a forma `window.PhoneBoxLocaleData = Object.assign(window.PhoneBoxLocaleData || {}, { "<idioma>": {...} })`. O inglês fica no `i18n.js` (não precisa de arquivo).
2. **Decidir se os arquivos gerados entram no git.** Recomendado: sim, com uma checagem (`python tools/build-locales.py --check`) que falha no CI se estiverem velhos, como já é feito com `sync-locales.py`. Assim o APK, o agente (recursos embutidos) e a demonstração não precisam de um passo de build novo.
3. **Escolher o idioma antes do script principal.** Um trecho pequeno e síncrono no `index.html`: calcula o idioma com a mesma regra de `i18n.js` e escreve a tag do arquivo (`document.write('<script src="locales/xx.js"><\/script>')`). Fica antes de `i18n.js`. Sem idioma conhecido, nada é carregado (inglês).
4. **Trocar de idioma em uso.** `setLang()` passa a carregar o arquivo (se ainda não carregou) e então aplica; enquanto carrega mantém o idioma atual. Expor `PhoneBoxI18n.loadAll()` (devolve uma promessa) para os testes.
5. **Dividir o dicionário do editor do painel.** (segunda fase) Mover as chaves `s.*` (editor) para `i18n-settings.js`, carregado só pelo `settings.html`, e deixar `panel.*` e `w.*` no `i18n.js`. O painel cai de 1,1 MB para algo perto de 0,4 MB. Conferir com `tools/ui-tests/i18n-coverage.spec.js`.
6. **Ajustar o editor** (`settings.html`, linhas ~1175 a 1190, que carrega `../panel/locale-*.js`) para o mesmo carregador.
7. **Atualizar os testes**: `panel-strings.spec.js` e os que percorrem `PANEL` chamam `await page.evaluate(() => PhoneBoxI18n.loadAll())` antes.
8. **Atualizar o `tools/pages/build.py`** e o `csproj` (os arquivos novos já entram pelo caminho `www/**`; conferir o `EmbeddedResource`).

### Arquivos
`tools/build-locales.py` (novo), `www/locales/*.js` (novos, gerados), `www/index.html`, `www/i18n.js`, `agent/PhoneBox.Agent/settings.html`, `tools/pages/build.py`, `tools/sync-locales.py` (lista de idiomas), testes `tools/ui-tests/*.spec.js`, `docs/DEVELOPMENT.md` (seção "Translations").

### Aceite
- Abrindo o painel em português, a rede mostra `locales/pt-BR.js` (cerca de 0,2 MB) e nenhum outro idioma; o peso de JavaScript cai de uns 4,6 MB para uns 1,5 MB (ou uns 0,8 MB depois do passo 5).
- Trocar para alemão nas configurações muda o texto sem recarregar e sem texto em inglês no meio.
- Os 920 testes passam; o item 1 não acusa falta.
- O tempo até o primeiro desenho do painel em um aparelho antigo cai (medir antes e depois com o mesmo aparelho e a mesma página).

### Riscos
- Ordem de fusão dos pacotes `zz`: o gerador faz a fusão uma vez, em ordem fixa; um teste compara o resultado fundido com o que o carregamento de todos os pacotes dava (mesmos textos para cada chave nos 23 idiomas).
- `document.write` é antigo, mas funciona nos WebViews alvo (Chromium 83 ou mais novo, ver `compat.js`). Plano B: carregar o idioma antes de iniciar o `main.js` com uma função `async`.
- Quem edita um idioma precisa lembrar de rodar o gerador. A checagem do CI cobre isso.

**Tamanho:** médio (2 a 3 dias; passo 5 à parte).

---

## Item 4. Dividir o `settings.html` em arquivos

### Objetivo
Trocar um arquivo de 5.138 linhas e 384 KB por arquivos de menos de 800 linhas, sem mudar nenhum comportamento.

### Situação hoje
- Um arquivo com HTML, CSS (até a linha ~1428) e uns 3.700 linhas de JavaScript em um `<script>` só.
- Seções já marcadas com `// ------- nome`: auxiliares (1429), editor visual de páginas (1454, 387 linhas), visualização ao vivo (1841, **986 linhas**), pareamento Wi-Fi (2827), aparelhos (2876), importar e exportar (2931), calendários (2989, 295 linhas), console de apps (3284), adaptadores de rede (3311), notícias (3329), câmeras (3500), regras (3553), cuidado da bateria (3722), webhooks (3764), atalhos (3826, 298 linhas), geral (4124, **726 linhas**), carregar e salvar (4850), papel de parede (5027).
- Servido por `Program.cs` na linha ~407 (`AppPaths.Resource("settings.html")`), embutido no `csproj` com `LogicalName="settings.html"`. O painel usa outra rota, `/panel/{*file}`, que serve `www/*` embutido.
- A página de demonstração (`tools/pages/build.py`, `settings_html()`) copia `settings.html` e injeta a API de mentira antes do script.
- Só 2 arquivos de teste leem `settings.html` como texto (`i18n-coverage.spec.js`, `shared-providers.spec.js`) e 1 teste em C# (`UsbLinkTests.cs`).
- As configurações são locais: a lista de caminhos permitidos na rede Wi-Fi (`Lan.cs`) deixa `settings` de fora de propósito.

### Passos
1. **Linha de base.** Rodar os 920 testes e guardar o resultado. Guardar também o texto do `<script>` original.
2. **Extrair o CSS** para `settings.css` (a parte antes de `</style>`), servido junto.
3. **Extrair o JavaScript em scripts clássicos, na mesma ordem**, um por seção: `settings/helpers.js`, `pages-editor.js`, `live-preview.js` (e dividir esse em dois ou três), `pairing.js`, `phones.js`, `import-export.js`, `calendars.js`, `console.js`, `network.js`, `feeds.js`, `cameras.js`, `rules.js`, `battery.js`, `webhooks.js`, `shortcuts.js`, `general.js` (dividir em duas), `load-save.js`, `wallpaper.js`. Scripts clássicos compartilham o escopo global (`const`, `let`, `function` no topo), então o comportamento é idêntico, sem converter para módulos.
4. **Script de verificação** `tools/check-settings-split.py`: junta os arquivos novos na ordem e compara com o `<script>` original (tirando só as linhas de separação). Deve ser igual byte a byte. Roda uma vez na divisão e some depois.
5. **Servir os arquivos.** Nova rota `GET /settings/{*file}` em `Program.cs`, igual à do painel, lendo recursos embutidos `settings/*`. Só local: o teste de caminhos da rede (`ConfigTests`) ganha as linhas `/settings/settings.css` e `/settings/pages-editor.js` como **não** permitidas por Wi-Fi.
6. **Embutir** no `csproj`: `<EmbeddedResource Include="settings\**" LogicalName="settings/%(RecursiveDir)%(Filename)%(Extension)" />`.
7. **Cache.** Responder com `Cache-Control: no-cache` e `ETag`, ou acrescentar `?v=<versão do agente>` nas tags, para uma atualização do agente não deixar o navegador com o script velho.
8. **Demonstração.** Ajustar `tools/pages/build.py` para copiar a pasta `settings/` e manter a injeção da API de mentira antes dos scripts.
9. **Atualizar os testes** que leem o texto de `settings.html` para ler também os novos arquivos.
10. **Documentar** em `docs/DEVELOPMENT.md`, seção "Source layout".

### Arquivos
`agent/PhoneBox.Agent/settings.html` (fica só com HTML), `settings.css`, `settings/*.js` (novos), `Program.cs`, `PhoneBox.Agent.csproj`, `tools/pages/build.py`, `tools/ui-tests/i18n-coverage.spec.js`, `tools/ui-tests/shared-providers.spec.js`, `agent/PhoneBox.Agent.Tests/UsbLinkTests.cs`, `ConfigTests.cs`.

### Aceite
- O script de verificação diz que a junção é igual ao original.
- 920 testes de navegador e todos os testes do agente passam como antes.
- Cada arquivo novo tem menos de 800 linhas.
- A página abre igual com o agente real e com a demonstração; a rota nova não responde por Wi-Fi.

### Riscos
Uma função declarada em uma seção e chamada antes de ser carregada: a ordem fixa evita. Estado compartilhado que dependia de ficar no mesmo `<script>` (ex.: `let` usado por outro arquivo): vale para scripts clássicos, mas um erro de sintaxe em um arquivo agora só quebra aquele arquivo; os testes pegam. Esquecer o `no-cache` e ficar com versão antiga: passo 7.

**Tamanho:** médio (1 a 2 dias).

---

## Item 5. Marcar no editor o que o tablet aceita

### Objetivo
Quem monta uma página no editor ver na hora o que o tablet Android 2.3 faz, faz em parte ou não faz, sem descobrir no tablet.

### Situação hoje
- As regras de compatibilidade do tablet estão espalhadas em `LayoutPanel.compatibility()`: uma lista de `else if (type.equals("x")) allowed = ",opção1,opção2,"` e outra de `limitation = "texto"`. O aviso ⚠ só aparece no tablet.
- O editor (`settings.html`, `widgets.json`) não sabe nada disso. `widgets.json` descreve os widgets e opções do painel web.
- Cerca de 100 tipos de widget, a maioria já tem entrada.

### Passos
1. **Fonte única** `android-legacy/app/src/main/assets/legacy-support.json`:
   ```json
   { "glucose": { "options": ["title","units","low","high","hours","showExtras"], "limits": [] },
     "quotas":  { "options": ["providers","rotate","pageSize","rotateInterval","showOverview"], "limits": [] },
     "html":    { "options": [], "limits": ["HTML compatível com Android 2.3"] },
     "camera":  { "unsupported": "O Android 2.3 não tem a API da câmera" } }
   ```
   Um widget sem entrada conta como "não suportado". Chave `options: "*"` quando aceita todas.
2. **O Java lê o arquivo** (org.json já está disponível) e a função `compatibility()` vira uma consulta curta. As duas listas de `else if` somem. O resultado do aviso no tablet fica igual (teste: comparar a saída antes e depois para todos os tipos de `widgets.json`).
3. **O editor lê o mesmo arquivo.** O build do agente copia o arquivo para `widgets/legacy-support.json` embutido; a demonstração (`build.py`) também. Nada duplicado à mão.
4. **No editor**: (a) selo no cartão do widget ("Tablet 2.3: completo", "parcial", "não"); (b) ao abrir as opções, as que o tablet ignora ganham um ícone pequeno com a dica "o tablet Android 2.3 não usa esta opção"; (c) um filtro no seletor de widgets: "mostrar só os que o tablet aceita".
5. **Só aparece quando importa.** O selo só é mostrado se existir um aparelho legado conectado ou se o usuário marcar "Mostrar compatibilidade do tablet" em Configurações (guardar em `localStorage`).
6. **Teste de consistência** em Python (`android-legacy/test_support.py`): todo `type` em `widgets.json` tem entrada ou está marcado como não suportado de propósito; todo tipo despachado em `Card.refresh` tem entrada com `options`; nenhuma opção listada some do `widgets.json` (evita erro de digitação).
7. **Textos** em português e inglês para os selos (22 idiomas pelo caminho normal; passa pelo item 1).

### Arquivos
`android-legacy/app/src/main/assets/legacy-support.json` (novo), `LayoutPanel.java` (`compatibility()`), `agent/PhoneBox.Agent/PhoneBox.Agent.csproj`, `settings/pages-editor.js` (depois do item 4), `tools/pages/build.py`, `android-legacy/test_support.py` (novo), `tools/ui-tests/legacy-support.spec.js` (novo), `i18n.js` e pacotes de idioma.

### Aceite
- Para cada tipo de widget, o aviso no tablet é o mesmo de antes (teste automático).
- No editor, `hadash` aparece como "parcial: mostra um aviso" e `camera` como "não"; uma opção ignorada pelo tablet mostra o ícone.
- Mudar uma opção em `legacy-support.json` muda o tablet e o editor juntos, sem outro arquivo.

### Riscos
O arquivo passar a ser a fonte da verdade e ficar desatualizado quando um widget novo do tablet nascer: o teste do passo 6 reprova o CI se faltar entrada. O Java ler JSON no Android 2.3: `org.json` existe desde a API 1.

**Tamanho:** médio (2 dias).

---

## Item 6. Visualização com o tamanho do aparelho

### Objetivo
Ver no editor como a página fica no celular **e** no tablet de 1024×768.

### Situação hoje
- A pré-visualização ao vivo é um `<iframe>` de 780×360 em escala (`settings.html`, CSS `.preview` com `aspect-ratio: 780 / 360`, `.preview iframe { width: 780px; height: 360px }`).
- Existe um seletor de aparelho (`.preview-device`, variáveis `previewPhones`, `previewDeviceId`, linhas ~1525 a 1548) que escolhe entre celulares já pareados, e o agente guarda o tamanho da janela que cada um informa (`PhoneRegistry.SetViewport`).
- O tablet USB fala pela ponte, que **não** informa tamanho ao agente; por isso ele não aparece nesse seletor.
- O painel decide linhas e colunas conforme a opção `display.tabletRows` e a orientação.

### Passos
1. **Predefinições fixas** no seletor: "Celular 780×360 (padrão)", "Tablet 1024×768", "Tablet 800×480", "Celular em pé 360×780".
2. **Tamanho como variável de CSS.** Trocar os 780 e 360 fixos por `--pw` e `--ph` no `.preview` e no `iframe`; a escala é `largura do quadro ÷ --pw`. O `aspect-ratio` usa as duas variáveis.
3. **Lembrar a escolha** em `localStorage['pb-preview-size']`.
4. **Usar o tamanho do último aparelho conhecido** como opção "Último aparelho visto": a ponte passa a mandar `POST /api/viewport` com largura e altura (rota local nova, só para a ponte); o agente a guarda como um "aparelho" chamado "Tablet USB". Assim o tablet aparece no seletor existente sem código novo no editor.
5. **Linhas do tablet.** Quando o tamanho tem 768 de altura, ligar a visualização das linhas do tablet (a opção `tabletRows` que o painel já tem).
6. **Teste de navegador** que escolhe "Tablet 1024×768" e confere o tamanho do quadro e a proporção.

### Arquivos
`settings.html` e depois `settings/live-preview.js` e `settings.css`, `Program.cs` (rota de tamanho), `PhoneRegistry.cs`, `android-legacy/bridge.py` (envio do tamanho, uma vez por conexão), `tools/ui-tests/preview-size.spec.js` (novo), textos.

### Aceite
- Escolher "Tablet 1024×768" mostra o quadro 4:3 com o painel desenhado nessa área, sem barra de rolagem estranha.
- A escolha continua depois de recarregar.
- Com o tablet ligado por USB, o seletor ganha "Tablet USB 1024×768".

### Riscos
Painel web desenhado em 1024×768 não é igual ao desenho nativo do tablet (é outro código). Deixar isso claro com um aviso pequeno na visualização: "Visualização do painel web; o tablet usa um painel próprio". O item 5 cobre a diferença de recursos.

**Tamanho:** pequeno a médio (1 dia).

---

## Item 7. Editor de perfis do console

### Objetivo
Criar um perfil do app-console em 2 minutos, sem abrir o Gerenciador de Tarefas e sem digitar atalhos de memória.

### Situação hoje
- O editor (`settings.html`, `renderConsole()`, linha ~3292) mostra por perfil: um campo de nome, um campo de apps, uma caixa de texto onde cada linha é `Rótulo = atalho`, e três campos do botão giratório.
- O agente valida o perfil só ao salvar (`SavingChecksTheKeysAndNeedsAnApp`); erros de atalho aparecem depois.
- Limites reais: 30 perfis, 12 teclas, 200 caracteres por atalho, 20 atalhos em sequência (`AppConsole.cs`).
- Sintaxe: `Ctrl+Shift+M, Win+D`; teclas de F1 a F24, teclado numérico, mídia, setas; uma tecla além dos modificadores por atalho (`KeySender.Parse`).
- O plano do app-console (`plano-app-console.md`) tem a Fase 3 com as mesmas ideias; este item é o desenho do editor.

### Desenho
Cada perfil vira um cartão:
1. **Cabeçalho**: nome, botão "Duplicar", "Exportar", "Remover".
2. **Apps**: etiquetas com `x`. Botão "Usar o app em foco": conta 5 segundos (o usuário troca de janela) e acrescenta o nome do processo lido pelo agente. Aviso se o nome for `ApplicationFrameHost` ou `WindowsTerminal`, com a explicação do guia.
3. **Teclas**: tabela de até 12 linhas com `[rótulo] [atalho] [testar]`. O campo de atalho tem o modo "gravar": o usuário clica e aperta a combinação, o campo mostra `ctrl+shift+m`. Linha com erro fica vermelha, com a mensagem do agente.
4. **Botão giratório**: três campos iguais (esquerda, direita, apertar), com "gravar" e "testar".
5. **Conflitos**: aviso quando dois perfis têm o mesmo app (ganha o primeiro da lista, mostrar a ordem e permitir arrastar).
6. **Perfis prontos**: botão "Adicionar perfil pronto" abre uma lista (VS Code, Visual Studio, Photoshop, Premiere, Blender, OBS, Discord, Excel, navegador, leitor de mídia) a partir de `console-presets.json` embutido.
7. **Importar e exportar** um perfil em JSON.

### Passos
1. **Agente**: `GET /api/console/focused` (local) devolve `{process}` do app em foco; `POST /api/console/validate` recebe um atalho e devolve `{ok, error}` com a mesma `KeySender.Parse`; `POST /api/console/test` manda um atalho para a janela em foco depois de um atraso (3 s) com as mesmas travas do console (não manda para app de administrador, usa o semáforo).
2. **Perfis prontos**: `console-presets.json` com 10 perfis e sete a doze teclas cada, embutido; revisar cada atalho contra a documentação do app.
3. **Editor**: reescrever `renderConsole()` no arquivo `settings/console.js` (depois do item 4) com o desenho acima; o gravador de teclas usa `keydown` e converte para os nomes do `KeySender`.
4. **Validação no campo**: chamar `validate` com um atraso de 300 ms depois de parar de digitar; guardar o resultado no campo.
5. **Salvar**: sem mudança de formato (`label`, `apps`, `keys[]`, `dialLeft`, `dialRight`, `dialPress`), para não quebrar arquivos antigos.
6. **Textos** no padrão de tradução.

### Arquivos
`agent/PhoneBox.Agent/Program.cs`, `AppConsole.cs`, `console-presets.json` (novo), `settings/console.js` (depois do item 4), `settings.css`, `agent/PhoneBox.Agent.Tests/AppConsoleTests.cs`, `tools/ui-tests/settings-console.spec.js` (novo), `docs/GUIDE.md`.

### Testes e aceite
- C#: `validate` aceita `ctrl+s` e recusa `ctrl+a+b`; `focused` devolve o processo certo (com o foco simulado como nos testes atuais); `test` recusa app de administrador e respeita o limite de uma tecla por vez.
- Navegador: adicionar um perfil pronto, gravar uma combinação, ver o erro de um atalho inválido, exportar e importar.
- Manual: do zero ao perfil funcionando em menos de 2 minutos.

### Riscos
O gravador captura teclas do próprio navegador (ex.: `Ctrl+W`): usar `preventDefault` só dentro do campo em modo gravar. `test` manda teclas para um app de verdade: sempre com contagem visível e botão cancelar, e só se o widget do console está ligado ao menos uma vez ("Enviar teclas" não é pré-requisito do teste, mas pede uma confirmação na primeira vez).

**Tamanho:** médio (3 a 4 dias).

---

## Item 8. Agente de mentira para a ponte e o tablet

### Objetivo
Testar a ponte e o tablet com dados de serviços que este PC não tem (Docker, OBS, Discord, Steam, llama-swap, Home Assistant, CodexBar...), usando os mesmos dados de mentira da demonstração web, e testando também as contas da ponte.

### Situação hoje
- A demonstração web (`tools/pages/demo.js`, 1.266 linhas) já traz dados de mentira para quase todos os serviços (apps, baterias, calendário, console, discord, docker, notícias, glicose, guba, Home Assistant, lyrics, mqtt, obs, fotos, cotas, spectrum, steam, ações, vikunja, trabalho). Mas ela os cria **dentro do navegador**: `demo.js` troca `window.fetch` e responde na hora.
- `tools/demo-server.py` (142 linhas) só serve os arquivos e a API de gatilhos (`/api/notify`, `/api/push`, `/api/goto`); não responde `/api/docker` nem as outras rotas de dados.
- Para o tablet, eu criei arquivos `PHONEBOX_FIXTURE` à mão (`fixture6.json`, `fixture8.json`... na pasta de rascunho da sessão): são o **resultado já convertido** da ponte, o que pula as funções de conversão (`obs_view`, `feeds_view`, `stocks_view`...) e pode esconder erro nelas.
- A ponte lê o agente em `AGENT = "http://127.0.0.1:8765"`, fixo em `bridge.py`.

### Passos
1. **Tirar os dados de `demo.js` para JSON.** Criar `tools/pages/demo-data/<serviço>.json` (docker, obs, discord, steam, ...), no formato exato que o agente real devolve em cada rota (`/api/docker`, `/api/obs`, ...). O `demo.js` passa a ler esses arquivos (um `fetch` interno ou um `import`) em vez de ter as tabelas no código. Nenhuma mudança visível na demonstração.
2. **Agente de mentira em HTTP.** Novo `tools/fake-agent.py` (só biblioteca padrão): serve as mesmas rotas de dados a partir de `demo-data/`, mais `/api/state` e `/api/config` com uma configuração de demonstração. Porta 8765 por padrão, `--port` para outra.
3. **A ponte aceita outro agente.** `AGENT = os.environ.get("PHONEBOX_AGENT", "http://127.0.0.1:8765")`. O resto não muda. Teste: com a variável, a ponte lê o agente de mentira.
4. **Rotas de ação.** O agente de mentira aceita os `POST` que a ponte usa (`/api/docker/<id>/restart`, `/api/obs/...`, `/api/rules/pause`, `/api/console/...`) e responde `{ok: true}`, gravando o último pedido para os testes olharem.
5. **Cenários.** `tools/fake-agent.py --scenario obs-live` troca respostas (OBS transmitindo, Docker com container parado, Steam sem chave) para cobrir estados difíceis.
6. **Testes da ponte com o agente de mentira.** Em `android-legacy/test_bridge.py`, um teste sobe o agente de mentira em uma thread e confere `collect()` ponta a ponta para os widgets das ondas 6 a 11, no lugar de vários `patch("bridge.api")`.
7. **Receita no tablet.** `docs/DEVELOPMENT.md`: `python tools/fake-agent.py &` e `PHONEBOX_AGENT=http://127.0.0.1:8765 python bridge.py` mostram o tablet com todos os serviços ligados. O `PHONEBOX_FIXTURE` continua existindo para casos pontuais.

### Arquivos
`tools/pages/demo-data/*.json` (novos), `tools/pages/demo.js`, `tools/fake-agent.py` (novo), `tools/demo-server.py` (opcional: reaproveitar), `android-legacy/bridge.py` (uma linha), `android-legacy/test_bridge.py`, `docs/DEVELOPMENT.md`.

### Aceite
- A demonstração web continua igual (os 920 testes de navegador passam).
- Com o agente de mentira, o tablet mostra docker, HA, MQTT, OBS, Discord, Steam, llama-swap e cotas com visão geral sem nenhum arquivo `PHONEBOX_FIXTURE`.
- Um erro de conversão (por exemplo, uma chave renomeada em `obs_view`) quebra um teste da ponte, o que os arquivos de fixture não pegavam.

### Riscos
Os dados de mentira envelhecerem em relação ao agente real: um teste de contrato compara as chaves dos JSON de demonstração com as classes C# (`QuotaOverview`, `LlamaSwapSnapshot`...) ao menos por nome de campo, ou o teste do agente usa o JSON da demonstração como entrada. Trabalho de mover tabelas do `demo.js`: fazer um serviço por vez.

**Tamanho:** médio (3 dias).

---

## Decisões do usuário (2026-12-02)

1. Os arquivos de idioma gerados (item 3) **ficam no git**, com a checagem de que não estão velhos.
2. O selo de compatibilidade do tablet (item 5) aparece **somente quando não há compatibilidade completa** (parcial ou nenhuma). Widget totalmente compatível não ganha selo.
3. O "testar tecla" do item 7 pode mandar teclas de verdade para a janela em foco, com contagem visível, botão cancelar e confirmação na primeira vez.
4. `PHONEBOX_FIXTURE` **fica** depois do agente de mentira (item 8), para casos pontuais em que um arquivo pequeno basta.

## Ordem recomendada

1. **Item 1** (traduções): barato e evita a falha do PR #4 de voltar.
2. **Item 2** (testes mais rápidos): faz todos os itens seguintes terem retorno mais rápido.
3. **Item 3** (idioma sob demanda): maior ganho para o usuário final; a checagem do item 1 e os testes do item 2 protegem a mudança.
4. **Item 4** (dividir o editor): pré-requisito de 5, 6 e 7.
5. **Item 5**, **Item 6**: pequenos, em qualquer ordem depois do 4.
6. **Item 7** (editor de perfis do console): o maior; depois do 4 e junto com as fases 3 e 4 do plano do app-console.
7. **Item 8** (agente de mentira): independente; fazer quando houver mais ondas do tablet para testar.

## Decisões que dependem do usuário

1. Os arquivos de idioma gerados (item 3) entram no git, ou são gerados no build? Recomendado: no git, com a checagem.
2. O selo de compatibilidade (item 5) fica sempre visível ou só quando há tablet ligado?
3. O botão "testar tecla" (item 7) manda teclas de verdade para a janela em foco: aceita, com contagem e confirmação na primeira vez?
4. Quer manter `PHONEBOX_FIXTURE` depois do agente de mentira (item 8)?
