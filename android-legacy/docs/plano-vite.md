# Plano: migrar a parte web para Vite e modularizar

Escrito em 2026-12-03. Feito para ser entregue a outra IA (ou pessoa) que **não viu a conversa que o originou**. Leia a seção "Antes de começar" inteira, depois faça um item por vez.

Vale só para a parte web: o **painel** (`android/app/src/main/assets/www/`) e o **editor de configurações** (`agent/PhoneBox.Agent/settings.html`). O tablet Android 2.3 tem painel nativo em Java (`android-legacy/`) e **não entra**.

Este plano absorve o item 4 do `android-legacy/docs/plano-ferramenta-web.md` (dividir o `settings.html`) e o `android-legacy/docs/plano-i18next.md` (o i18next passa a vir do npm).

---

## Antes de começar

### O que é o projeto (em cinco linhas)
PhoneBox mostra no celular ou tablet um painel com widgets (relógio, clima, Docker, OBS, cotas de IA, etc.) alimentado por um **agente** no PC (`agent/PhoneBox.Agent`, C# .NET 10). O agente serve duas páginas web: o **painel** (`/panel/`, é também embutido no APK Android e no app iOS) e o **editor** (`/settings/`, página local do PC onde o usuário monta páginas e widgets). O editor só abre quando o usuário quer customizar. O painel fica aberto o dia todo no celular.

### Estado de partida
- Base: a branch `legacy-android-2-3`, depois que o PR #5 (`feat/locale-on-demand`, um arquivo por idioma em `www/locales/`) for mergeado. **Confira antes** com `gh pr view 5 --repo PatrikGuerra/phonebox`. Se não estiver mergeado, pare e avise o usuário.
- O repositório é `PatrikGuerra/phonebox`. Passe sempre `--repo PatrikGuerra/phonebox` ao `gh`.
- Hoje não há nenhuma etapa de build na parte web: os arquivos são copiados como estão.

### Como está hoje (medido em 2026-12-03)

| Peça | Medida |
|---|---|
| `www/main.js` | 3.509 linhas, 203 KB. Módulo ES, importa `./grid.js`, `./registry.js`, `./appearance.js` e `./widgets/*.js` |
| `www/widgets/` | 16 arquivos, 457 KB (`pc.js` 132 KB, `basic.js` 110 KB, `controls.js` 77 KB, `web.js` 31 KB, `time.js` 20 KB) |
| `www/registry.js` | `export const W = {}`; cada widget faz `W[tipo] = { needs, bare?, create(box, ctx) -> { update(kind), destroy() } }` |
| `www/index.html` | `<script>` clássicos (`compat.js`, `cq-units.js`, `locale-en.js`, `lang-boot.js`, `i18n.js`, `lucide.js`) e `<script type="module" src="main.js">` |
| `www/i18n.js` | 93 KB, só inglês; idiomas em `www/locales/<código>.js` (23 arquivos) |
| `agent/PhoneBox.Agent/settings.html` | 5.138 linhas, 384 KB. HTML + CSS (até a linha ~1428) + um `<script>` com ~3.700 linhas e 18 seções marcadas `// ------- nome` |
| `agent/PhoneBox.Agent/widgets.json` e `templates.json` | catálogo escrito à mão que alimenta o editor |
| Testes de navegador | `tools/ui-tests/` (Playwright 1.65.1), 120+ arquivos `*.spec.js`, ~920 testes, rodam contra a **demonstração** (`.ui-site`, montada por `tools/pages/build.py`) |

### Quem lê a pasta `www/` hoje (tudo isso muda no V1)

| Lugar | Como lê |
|---|---|
| `agent/PhoneBox.Agent/PhoneBox.Agent.csproj` (linhas ~68 a 71) | `EmbeddedResource` de `www\*.*`, `www\widgets\*.*`, `www\locales\*.*` com `LogicalName="www/..."`; `settings.html` com `LogicalName="settings.html"` |
| `agent/PhoneBox.Agent/Program.cs` (~linha 412) | rota `/panel/{*file}`; regex `^(widgets/\|locales/)?[A-Za-z0-9_.-]+$`; lê `AppPaths.Resource("www/" + file)`. O editor é servido por outra rota, só local (a lista de caminhos permitidos pelo Wi-Fi, em `Lan.cs`, deixa `settings` de fora de propósito) |
| `android/app/build.gradle.kts` | **não há configuração**: o Gradle usa por convenção `android/app/src/main/assets/` |
| `ios/PhoneBox/project.yml` (linhas ~67 a 74) | `rsync -a --delete` de `android/app/src/main/assets/www/` para `www/` dentro do app |
| `tools/pages/build.py` | `WWW = ROOT/android/app/src/main/assets/www`; copia para `<saída>/panel` (sem `index.html`), monta `index.html` com o `demo.js`, copia `settings.html` e injeta a API de mentira |
| `tools/demo-server.py` | serve `site.WWW` em `/panel/` |
| `tools/check-release.py` | `check_languages()` lê `www/i18n.js`, `www/locales/*.js`, `www/index.html`, `agent/settings.html` |
| `tools/check-i18n.cjs` e `tools/i18n-rules.cjs` | leem `www/index.html`, `www/locales/`, `www/main.js`, `www/widgets/*.js` |
| `.github/workflows/` | `build.yml` (jobs `i18n`, `ui-shards` x4, `ui`, agente por plataforma, APK), `pages.yml` (paths `android/.../www/**`), `legacy-agent.yml`, `ios.yml` |
| `docs/DEVELOPMENT.md` | seções "Source layout" e "Translations" descrevem a estrutura de hoje |

### Decisões já tomadas (não reabra)
1. O código novo fica em `web/` na raiz do repositório.
2. A saída do build (`web/dist/`) **não** vai para o git. Ela é gerada no CI e na máquina de quem compila.
3. TypeScript entra aos poucos: arquivo novo é `.ts`; arquivo mexido de forma grande é convertido junto. Sem conversão em massa.
4. O **painel não usa framework** (precisa ser leve, roda em WebView velho). O **editor usa Preact**, uma seção por vez.
5. Angular, React e Vue estão fora.
6. O formato do arquivo de configuração do usuário **não muda**.
7. A parte web deve usar bibliotecas padrão de mercado em vez de reinventar (regra do usuário).

### Regras de trabalho
- **Um item por PR.** Branch a partir de `legacy-android-2-3`; nome `web/v<N>-<assunto>`. O PR aponta para `legacy-android-2-3`. **Nunca** faça push para `main` nem para `legacy-android-2-3`. Antes de abrir o PR, faça `git push -u origin <branch>` como comando simples, sozinho na linha.
- **Plano antes do código** em itens grandes (V1, V2, V3, V8): escreva em `android-legacy/docs/` uma nota curta com o que vai fazer, antes de mexer.
- **Todo código, nomes, rotas e páginas em inglês.** Esta documentação e os textos de explicação ficam em português.
- **Não mude comportamento nem aparência** em V0 a V3. Se um teste mudar de resultado, o código está errado, não o teste.
- **Não apague teste para passar.** Teste só muda se testava um detalhe interno que o item mudou de propósito (por exemplo, o caminho de um arquivo); diga qual no PR.
- Widgets novos precisam de tradução nos **23 idiomas** (os testes `panel-strings` e `i18n-coverage` falham no CI sem elas). Rode `node tools/check-i18n.cjs` antes de enviar.
- Windows e PowerShell: ao escrever arquivos, use a ferramenta de edição, não `Set-Content` (acrescenta BOM e muda quebras de linha). Preserve CRLF ou LF do arquivo. Caminhos absolutos em `[IO.File]`. Não escreva `-d @` em nenhum comando (uma regra de segurança do ambiente bloqueia o texto). Se `npm` precisar de `-D`, escreva `npm install --save-dev <pacote>`.
- Ambiente: Node 22 no CI (a máquina local tem Node 26), .NET 10, JDK 17, Python 3. Versões de dependências ficam **fixas** (`package-lock.json` no git, `npm ci` no CI).
- Não use `git reset --hard`, `rm -rf` nem force push.

### Linha de base (rode e anote os números antes de começar o V0)
```sh
python tools/check-release.py
node tools/check-i18n.cjs
dotnet test agent/PhoneBox.Agent.Tests
cd tools/ui-tests && npm ci && npx playwright install chromium && npx playwright test
cd android && ./gradlew assembleDebug        # no Windows: .\gradlew.bat assembleDebug
```
Anote: número de testes de navegador, número de testes de C#, tamanho do APK. **Todo item termina com esses mesmos comandos dando o mesmo resultado** (o número de testes só pode subir).

### Como entregar cada item
Ao terminar, responda com: o que mudou (arquivos), o resultado de cada comando de aceite (copie a última linha), o que **não** foi feito ou não foi verificado, e o PR. Atualize a seção "Estado" deste arquivo (uma linha por item: feito, em parte ou não feito, com o commit).

### Fora do escopo (não faça)
O painel do tablet 2.3 (`android-legacy/`), a lógica do agente em C# (só os pontos de leitura de `www/` listados acima), o formato da configuração, a aparência dos widgets, widgets novos.

---

## Estado

| Item | Estado |
|---|---|
| V0 | feito (veredito: seguir, com condições; veja "Resultado do V0"), branch `web/v0-vite-feasibility` |
| V1 | feito, PR #7 (CI todo verde: agente nos 4 sistemas, APK, iOS, 924 testes de navegador). Não testado no celular nem no tablet. Branch `web/v1-skeleton` |
| V2 | feito: V2a (PR #10), V2b (PRs #11 e #12; `main.js` com 293 linhas), V2c (uma pasta por widget; relógio e clima com 60% menos JavaScript). Veja `plano-vite-v2.md` |
| V3 | em parte: 8 seções em `editor/sections/` (rede, aparelhos, importar e exportar, console de apps, câmeras, cuidado da bateria, notícias, atalhos); o `index.html` caiu de 5.132 para cerca de 4.410 linhas. Faltam as seções que outras partes usam no nível de cima (pareamento, webhooks, regras, calendários, papel de parede, auxiliares, seletor de modelos) e as 3 grandes. Veja `plano-vite-v3.md` |
| V4 a V8 | não começados |

---

## Ideia central

| | Painel | Editor |
|---|---|---|
| Quem usa | O celular, o dia todo | O usuário, de vez em quando, para customizar |
| Prioridade | Pequeno, rápido, abre offline em WebView velho | Fácil de mudar e de estender |
| Peso inicial | Importa muito | Quase não importa |
| Como carregar | Só o código dos widgets que a página usa | Uma seção por vez, ao abrir a aba |

Como o editor não fica aberto, não gaste esforço em deixá-lo mais rápido. O ganho dele é organização. O ganho do painel é peso e tempo de abertura.

O projeto é mantido com ajuda de IA. Por isso o plano usa tecnologia comum e bem conhecida (Vite, TypeScript, Preact), tipos que apontam o erro antes de rodar, arquivos pequenos de uma responsabilidade, testes que dizem se quebrou, e um `AGENTS.md` com o mapa.

## Estrutura alvo

```
web/
  package.json            # vite, typescript, preact (só o editor), vitest, eslint
  vite.config.ts          # duas entradas: panel e editor
  tsconfig.json
  AGENTS.md               # mapa curto para quem edita (pessoa ou IA)
  packages/
    shared/               # usado pelos dois
      grid.ts  config.ts  api.ts  types.ts  i18n/  format.ts
    panel/
      index.html  main.ts
      core/               # estado, layout, aprovação, regras, standby, tema
      widgets/<nome>/     # um widget por pasta (index.ts, style.css, manifest.json)
    editor/
      index.html  main.tsx
      sections/<nome>.tsx # uma por aba, em Preact
  dist/                   # saída do build (fora do git)
```
Os arquivos nascem como `.js` (V1) e viram `.ts` aos poucos (V5). O playwright e os testes continuam em `tools/ui-tests/`.

Regras de modularização (valem para tudo que entra daqui em diante):
1. **Um arquivo, uma responsabilidade, menos de 500 linhas.** Um teste automático reprova arquivo maior.
2. **O painel só importa de `shared/` e `core/`. O editor só importa de `shared/`.** Nunca um importa do outro. O eslint (`no-restricted-imports`) garante.
3. **Widget é um módulo isolado** que se registra pelo contrato do `registry` e traz um `manifest.json` (nome, opções, tamanho).
4. **Seção do editor é um módulo isolado** com `render()` e `collect()`. Nada de variável global entre seções.

---

## Itens

Ordem e dependências:
```
V0 ──> V1 ──┬──> V2 ──┐
            └──> V3 ──┴──> V4 ──> V5 ──> V6 ──> V7 ──> V8
```
V2 e V3 podem andar em paralelo (arquivos diferentes). V6 pode adiantar para logo depois do V1.

### V0. Teste de viabilidade (meio dia; não muda o produto)
**Pré-requisito:** PR #5 mergeado e a linha de base anotada.
**Objetivo:** provar que o Vite serve aqui antes de mexer em qualquer coisa. Este item **não entra no produto**: o resultado é um relatório e, no máximo, um protótipo em uma branch descartável.
**Passos**
1. Criar `web/` com um Vite mínimo que empacota o painel atual sem mudar o código. Versão do Vite fixa. `build.target: 'chrome83'` (o mínimo do `www/compat.js`) e `base: './'` (caminhos relativos: necessário para `phonebox://` no iOS e para o agente servir em `/panel/`).
2. Medir e anotar: tamanho total da saída, tamanho do primeiro carregamento, tempo do build.
3. Abrir a saída nestes lugares: (a) o Chromium mais antigo que o Playwright oferecer, (b) o agente real (`dotnet run` na pasta do agente, abrir `/panel/`), (c) a demonstração (`python tools/demo-server.py`, `http://127.0.0.1:8790/panel/`). O WebView do celular e o simulador do iOS **precisam de uma pessoa**: peça ao usuário e registre como "não verificado" se ele não puder.
4. Rodar os testes de navegador contra a saída (aponte o `webServer` do Playwright para ela em uma cópia da configuração).
5. Conferir que `import.meta.glob` e `import()` dinâmico funcionam nesses lugares.
**Aceite:** um parágrafo no fim deste item, com "seguir" ou "não seguir", os números medidos e a lista de lugares testados e não testados. Os testes de navegador passam contra a saída do Vite.
**Parar e avisar se:** um dos lugares testados não abrir o painel, ou a saída usar sintaxe que o Chromium 83 não entende.

**Resultado do V0 (2026-12-03). Veredito: seguir, com as condições abaixo.**
- PR #5 mergeado (0c2713b). Linha de base local: `check-release.py` e `check-i18n.cjs` passam; navegador: **911 passam e 13 falham de 924** (15,3 min, 2 workers; falhas em `controls`, `glucose`, `integration` x2, `opencode-settings` e `settings-photos` x8, todas do editor). Testes de C#, tamanho do APK e Gradle **não medidos**.
- Protótipo na branch `web/v0-vite-feasibility`: `web/package.json` e `web/vite.config.js` (Vite 8.4.1 fixo, `root` em `www/`, `base: './'`, `target: 'chrome83'`). Build em 0,25 s.
- Tamanho: JS do painel 353 KB (124 KB gzip) contra 657 KB hoje; CSS 144 KB (29 KB gzip) contra 160 KB. A saída passa no parser ES2020 e falha no ES2019 (só `?.`, aceito no Chrome 80+).
- Navegador contra a saída do Vite: **902 passam e 22 falham**. Na primeira rodada eram 98 falhas, porque ~46 specs fazem `import('/panel/main.js')` e esperam os exports; isso foi resolvido com `main` como segunda entrada e `preserveEntrySignatures: 'strict'`. As 22 restantes são, pelo que vi, o mesmo acoplamento: specs que fazem `import('/panel/registry.js')` (como `clock-colon`, `sun-refresh`) ou leem `/panel/style.css`, e que no meu site de teste pegam a cópia do código-fonte e não o pacote. Só `settings-photos:167` falha também na linha de base. **Não analisei as 22 uma a uma.**
- Condições para o V1:
  1. Os scripts clássicos (`compat.js`, `cq-units.js`, `locale-en.js`, `lang-boot.js`, `i18n.js`, `lucide.js`) e `locales/` não são copiados pelo Vite. Um plugin os copia.
  2. `lucide.css`, `lucide.ttf` e `lucide.js` precisam sair com nome fixo em `/panel/`, porque o editor os usa.
  3. As specs acessam `/panel/main.js`, `/panel/registry.js` e `/panel/style.css`. Ou o build expõe o `registry` com nome fixo (como `main`), ou as specs passam a usar uma ponte de teste. Isso é mudança de teste de propósito e vai ser dita no PR.
- **Não verificado:** o agente real (`dotnet run`), a demonstração em `tools/demo-server.py`, `import.meta.glob` e `import()` dinâmico (V2), o WebView do celular e o iOS (precisam de uma pessoa) e o Chromium antigo (o Playwright 1.65.1 só traz o 159).

### V1. Esqueleto e build, sem mudar comportamento (1 a 2 dias)
**Pré-requisito:** V0 com "seguir".
**Objetivo:** o produto passa a sair do Vite e o código de produto não muda.
**Passos**
1. Mover com `git mv` (a história continua) o conteúdo de `android/app/src/main/assets/www/` para `web/packages/panel/` e o `settings.html` para `web/packages/editor/`. Só mover: **nenhuma linha dentro dos arquivos muda**, a não ser caminhos de importação que quebrarem por causa da mudança de pasta.
2. `vite.config.ts` com duas entradas (`panel/index.html`, `editor/index.html`), saída em `web/dist/panel/` e `web/dist/editor/`. Os arquivos que hoje são `<script>` clássicos (`compat.js`, `cq-units.js`, `lang-boot.js`, `i18n.js`, `lucide.js`, `locale-en.js`, `locales/*.js`) precisam continuar clássicos e na mesma ordem. Se o Vite os embrulhar em módulo, o idioma deixa de carregar antes do painel: confira com `tools/ui-tests/locale-on-demand.spec.js`.
3. Trocar os lugares que leem a pasta (tabela "Quem lê a pasta `www/` hoje"):
   - `PhoneBox.Agent.csproj`: embutir `web/dist/**`, mantendo os `LogicalName` de hoje (`www/...` e `settings.html`) para que `Program.cs` quase não mude. Um alvo do MSBuild roda `npm ci && npm run build` antes (pulado se `web/dist` existe e está novo). Mensagem clara se `npm` não existir.
   - `Program.cs`: a regex da rota passa a aceitar `assets/` (arquivos com hash do Vite). Nada além disso. O editor continua só local.
   - `android/app/build.gradle.kts`: tarefa `Copy` de `web/dist/panel` para a pasta de assets, ligada ao `preBuild` (ou `sourceSets.main.assets.srcDir`). Confira que o APK assinado continua assinando.
   - `ios/PhoneBox/project.yml`: o `rsync` aponta para `web/dist/panel/`.
   - `tools/pages/build.py` e `tools/demo-server.py`: `WWW` aponta para `web/dist/panel`; `build.py` roda `npm run build` antes se `dist` não existir.
   - `tools/check-release.py`, `tools/check-i18n.cjs`, `tools/i18n-rules.cjs`: leem os caminhos novos (os arquivos de código-fonte continuam em `web/packages/panel/`; só o que precisa do empacotado lê `dist`).
   - CI: um trabalho `web` roda `npm ci && npm run build` uma vez e guarda `web/dist` como artefato; APK, agente, iOS, Pages e testes de navegador baixam o artefato. Ajuste os `paths:` de `pages.yml`, `legacy-agent.yml` e `ios.yml` para `web/**`.
4. Escrever `web/AGENTS.md` (uma tela): estrutura de pastas, as quatro regras de modularização, como rodar `dev`/`build`/testes, onde fica cada coisa. Cada pasta grande (`widgets/`, `sections/`) ganha um `README.md` de três linhas com o contrato do módulo.
5. Atualizar `docs/DEVELOPMENT.md` ("Source layout", "Translations", "Checks").
**Aceite (todos os comandos da linha de base, mais):**
```sh
cd web && npm ci && npm run build        # gera web/dist/panel e web/dist/editor
cd ../tools/ui-tests && npx playwright test   # mesmo número de testes, todos passando
dotnet test agent/PhoneBox.Agent.Tests         # todos passando (inclui ConfigTests: /settings não vai pela rede)
```
E: o APK gerado contém `assets/index.html` e `assets/assets/*`; o app iOS contém `www/index.html`; `git diff --stat` não mostra nenhuma linha de código de produto mudada além de caminhos.
**Parar e avisar se:** a assinatura do APK, o app iOS ou o `dotnet publish` do agente deixarem de achar os arquivos e a correção exigir mudar a lógica do agente.
**Risco:** é o item que mexe em mais lugares. Um PR só, com a lista acima como checklist.

### V2. Modularizar o painel (3 a 4 dias; pode andar com V3)
**Pré-requisito:** V1.
**Objetivo:** `main.js` (3.509 linhas) vira módulos pequenos e cada widget só carrega quando a página o usa.
**Passos**
1. Antes de cortar: anote o tamanho do JavaScript do primeiro carregamento de uma página só com relógio e clima (aba de rede do navegador, ou `vite build --report`).
2. Cortar `main.js` por assunto em `core/`: `state`, `api` (chamadas ao agente), `layout` (montar a grade), `approval`, `rules`, `standby`, `theme`, `bridge` (ponte com o app). **Um corte por commit**, com `npx playwright test` entre eles. Funções que os widgets importam de `main.js` (`tp`, `tpv`, `en`...) vão para `shared/` e **mantêm o nome**.
3. Dividir cada arquivo de `widgets/` (16 arquivos com vários widgets) em uma pasta por widget: `widgets/<nome>/index.js` e `manifest.json` (nome, tipo, opções e tamanho, copiados de `widgets.json`). Carregar com `import.meta.glob('./widgets/*/index.js')` **sem `eager`**.
4. Ao montar a página, ler os tipos de widget presentes e fazer `import()` só deles. Enquanto o módulo chega, o cartão mostra o esqueleto.
5. Teste novo (Vitest ou Playwright): para cada `manifest.json` existe a entrada em `agent/PhoneBox.Agent/widgets.json` e vice-versa.
**Aceite:** nenhum arquivo do painel passa de 500 linhas (`git ls-files web/packages/panel | xargs wc -l` ou script equivalente no PowerShell); todos os testes de navegador passam; o primeiro carregamento da página relógio e clima baixa **menos JavaScript** que o número anotado no passo 1 (meta sugerida: 40% a menos; é uma suposição, ajuste com o número real e registre).
**Parar e avisar se:** widgets de um mesmo arquivo compartilham variáveis que não dá para separar sem mudar comportamento. Mapeie com `eslint --rule no-undef` antes de cortar.

### V3. Modularizar o editor (2 a 3 dias; absorve o item 4 do plano da ferramenta web)
**Pré-requisito:** V1.
**Objetivo:** o `settings.html` vira um HTML pequeno mais um arquivo por seção.
**Passos**
1. Guardar o texto do `<script>` original (para a verificação do passo 5).
2. Extrair o CSS para `editor/styles/*.css`.
3. Extrair as 18 seções (`// ------- nome`; o arquivo tem 19 linhas de separação, confira qual não é seção antes de cortar): auxiliares, editor de páginas, visualização ao vivo, pareamento Wi-Fi, aparelhos, importar e exportar, calendários, console de apps, adaptadores de rede, notícias, câmeras, regras, cuidado da bateria, webhooks, atalhos, geral, carregar e salvar, papel de parede. Cada uma em `editor/sections/<nome>.js`. As maiores se dividem: visualização ao vivo (986 linhas) em 3 arquivos, geral (726) em 2.
4. O estado compartilhado (`cfg`, `catalogRaw`, `changed()`, `fillDefaults()`) vai para `editor/store.js` com importação explícita no lugar de variável global. **É o único passo que muda código, não só de lugar.**
   - **Handlers no HTML.** Módulos não criam funções globais. As 6 linhas com `onclick=`, `onchange=` ou `oninput=` em `web/packages/editor/index.html` passam para `addEventListener` (ou a função é ligada em `window` de propósito). Liste-as antes de cortar.
   - **Variáveis globais entre seções.** Antes de cortar, rode `eslint --rule no-undef` no `<script>` e mapeie quem usa o que de quem. Sem esse mapa, não corte.
5. Verificação única: uma ferramenta descartável junta as seções na ordem original e compara com o `<script>` guardado; só as linhas de separação, as importações e os handlers do passo 4 podem diferir.
6. Cada aba carrega sua seção ao ser aberta (`import()` no `hashchange`).
7. **Ordem dos scripts.** `locale-en.js`, `lang-boot.js`, `i18n.js` e `appearance.js` continuam como scripts comuns, carregados **antes** do módulo do editor. Não mude essa ordem (o V4 é quem os troca).
8. **Fatia piloto.** Faça primeiro uma seção pequena (por exemplo atalhos) em um PR de teste e veja o CI (4 grupos de testes de navegador). Só depois faça as outras.
**Antes de começar:** escreva a nota curta do V3 em `android-legacy/docs/` (regra "plano antes do código"), abra a branch a partir do V2c (PR empilhado, sem reescrever commits) e anote a linha de base de testes.
**Aceite:** nenhum arquivo passa de 500 linhas; todos os testes de navegador e de C# passam (em especial `i18n-coverage.spec.js`, `shared-providers.spec.js` e `UsbLinkTests.cs`, que leem o texto do `settings.html` e vão precisar ler os arquivos novos); `tools/pages/build.py`, `tools/demo-server.py`, `agent/PhoneBox.Agent/Config.cs` e `Program.cs` também citam `settings.html`: confirme que cada um continua achando o editor; a página abre igual com o agente real e com a demonstração.
**Parar e avisar se:** uma função global usada por outra seção não puder virar importação sem mudar comportamento.

### V4. i18next pelo npm (1 a 2 dias)
**Pré-requisito:** V2 e V3.
Siga `android-legacy/docs/plano-i18next.md`, com estas mudanças: a biblioteca vem de `npm install i18next` (sem `www/vendor/` nem `sync-vendor.py`); os arquivos de idioma passam a JSON em `shared/i18n/locales/<código>/<namespace>.json`, carregados com `import.meta.glob` sob demanda; `lang-boot.js` e `locale-en.js` deixam de existir.
**Portão:** a etapa 0 daquele plano (os 8 comportamentos que o motor atual garante: queda para inglês, tradução vazia fica vazia, `constructor` não vaza, `{n}` e `$&` literais, marcas RTL, `pt-BR` não cai em `pt`, regras de escolha do idioma, primeira tela já traduzida). Se algum falhar e custar mais código que o motor de hoje, **pare e avise**.
**Aceite:** os testes `i18n*.spec.js`, `panel-strings`, `workbuddy-sessions`, `locale-on-demand` passam (podem mudar só nos pontos que chamam a API interna); o painel não baixa as chaves `s.*` do editor; os 23 idiomas têm as mesmas entradas de antes (compare tabela a tabela com a versão anterior, como a migração do PR #5 fez).

### V5. Biblioteca compartilhada e TypeScript (2 dias)
**Pré-requisito:** V4.
**Objetivo:** `shared/` vira o único lugar do que os dois lados usam e o código ganha tipos.
**Passos**
1. Mover `grid.js` e os valores padrão (hoje `fillDefaults()` do editor e valores espalhados no painel) para `shared/`.
2. `tsconfig.json` com `allowJs`, `checkJs` e `strict` só para `shared/` e para os arquivos já `.ts`. `tsc --noEmit` roda no CI.
3. Tipar primeiro o que os dois lados trocam: `Config`, o catálogo de widgets e as respostas do agente (`/api/state`, `/api/settings`, `/api/catalog`) em `shared/types.ts`. Um teste compara os nomes dos campos com as classes de C# do agente.
4. Daqui em diante: arquivo novo é `.ts`; arquivo mexido de forma grande é convertido junto.
**Aceite:** `npx tsc --noEmit` passa; o painel e o editor usam os mesmos valores padrão (teste compara); renomear um campo em `Config` faz o `tsc` apontar cada uso.

### V6. Ferramentas de desenvolvimento (1 dia)
**Pré-requisito:** V1 (pode adiantar).
1. `npm run dev` sobe o Vite com a demonstração (`tools/pages/demo.js`) como agente de mentira; a mudança em um widget aparece na hora no navegador.
2. `eslint` com as regras de importação (regra 2) e o limite de 500 linhas; roda no CI.
3. `vitest` para os módulos puros (`grid`, formatação, valores padrão, leitura do que o agente devolve).
**Aceite:** `npm run dev` mostra o painel com dados de mentira e recarrega ao salvar; `npm test` roda em menos de 10 segundos; `npm run lint` passa e reprova um arquivo de teste com 501 linhas.

### V7. Contrato de widget novo e gerador (1 dia)
**Pré-requisito:** V2 e V5.
1. `npm run new-widget <nome>` cria `widgets/<nome>/index.ts`, `manifest.json`, um teste de navegador mínimo e as entradas de tradução em inglês.
2. O `manifest.json` passa a ser a fonte de `widgets.json` (o build gera o arquivo que o agente embute). Isso também alimenta o item 5 do plano da ferramenta web (selo do que o tablet aceita).
3. `check-i18n` e o teste de manifesto reprovam widget sem tradução ou sem manifesto.
**Aceite:** criar um widget de exemplo com o gerador faz o cartão aparecer no editor e o widget no painel sem editar outro arquivo; depois apague o exemplo.

### V8. Editor em Preact, uma seção por vez (3 a 5 dias)
**Pré-requisito:** V3 e V5.
**Por que:** a IA conhece bem Preact e erra mais em DOM montado à mão com estilo próprio do projeto.
1. Adicionar `preact` e `@preact/preset-vite` só ao pacote do editor. O painel não recebe framework.
2. Esqueleto: uma aba de teste em Preact dentro do editor atual, para provar que seções antigas e novas convivem na mesma página.
3. Converter **uma seção por PR**, da mais simples para a mais difícil: `webhooks`, `battery`, `calendars`, `cameras`, `rules`, `shortcuts`, `console`, `pages-editor`, `live-preview`, `general`. A seção nova lê e grava o mesmo `store` e o mesmo formato de configuração.
4. Depois de cada seção: testes de navegador da aba e os de idioma (RTL incluso).
5. Ao fim, apague o código antigo de montar HTML e a camada de ligação.
**Aceite por seção:** os mesmos testes de antes passam sem mudar; a configuração salva é idêntica byte a byte (teste novo compara o JSON salvo antes e depois); o JavaScript da seção nova é menor que o da antiga.
**Parar e avisar se:** uma seção ficar pior em Preact. Ela fica como está (a convivência dos dois estilos é suportada).

---

## Tamanho

| Item | Tamanho |
|---|---|
| V0 | meio dia |
| V1 | 1 a 2 dias |
| V2 | 3 a 4 dias |
| V3 | 2 a 3 dias |
| V4 | 1 a 2 dias |
| V5 | 2 dias |
| V6 | 1 dia |
| V7 | 1 dia |
| V8 | 3 a 5 dias |
| **Total** | **cerca de 15 a 22 dias** |

## Riscos que valem para o plano todo

| Risco | O que fazer |
|---|---|
| O painel fica mais pesado ou mais lento | Medir no V0 e no V2; a meta é cair, não subir |
| Um lugar que lê `www/` fica esquecido | A tabela "Quem lê a pasta `www/` hoje"; um teste do CI abre o APK, o pacote do agente e o app iOS e confere `index.html` e `assets/` |
| Quem só quer compilar o agente agora precisa de Node | Anotar em `docs/DEVELOPMENT.md`; o alvo do MSBuild dá mensagem clara se `npm` faltar |
| Muita mudança de uma vez em algo que o usuário vê todo dia | Um PR por item; V1 não muda código de produto |
| Dependências do npm | `package-lock.json` no git, `npm ci`, `npm audit` como aviso; poucas dependências (Vite, TypeScript, Vitest, ESLint, i18next e, só no editor, Preact) |
| Preact fica pior em alguma seção | Uma seção por PR, a mais difícil por último; se piorar, a seção fica como está |

## O que não foi verificado quando este plano foi escrito
- O tamanho do painel depois do Vite e se o Chromium 83, o WebView do celular e o iOS aceitam a saída: é o que o V0 mede.
- Qual versão do Vite roda bem com o Node 26 local e com o Node 22 do CI e gera código para o Chromium 83.
- O tempo do build e do `npm ci` extra no CI.
- Se o Gradle copia `web/dist` sem mudar a assinatura do APK.
- Os números de testes (cerca de 920 de navegador) mudam a cada PR: use sempre o da linha de base.
