# V2: modularizar o painel (nota de plano)

Item V2 de `plano-vite.md`. Escrito antes do código. Fica em cima do V1 (PR #7).

## Mudança de ordem
O plano dizia: cortar `main.js` primeiro, depois dividir os widgets, e só no fim carregar sob demanda. Aqui o carregamento sob demanda vem **primeiro**, porque é o que deixa o painel mais leve e é o passo de menor risco. O V2 sai em três PRs empilhados:

| PR | O que faz |
|---|---|
| V2a | O painel carrega um arquivo de `widgets/` só quando uma página usa um widget dele. |
| V2b | `main.js` (3.509 linhas) é cortado em `core/` por assunto, um corte por commit. |
| V2c | Cada arquivo de `widgets/` vira uma pasta por widget com `manifest.json`, e um teste compara os manifestos com `widgets.json`. |

## V2a, como funciona
- `widget-files.js` lista que tipos de widget cada arquivo de `widgets/` registra (142 tipos em 15 arquivos). A lista foi tirada do navegador: um `registry.js` de teste anotou o arquivo de cada registro.
- `main.js` deixa de importar `widgets/*.js` direto. `buildLayout()` vê os tipos das páginas (e dos cartões dentro de um Smart Stack). Se falta algum, carrega os arquivos e desenha depois.
- A prévia do editor também espera os widgets antes de desenhar, para não perder a página escolhida.
- `loadAllWidgets()` (exportada) carrega todos. Os testes que usam `W.<tipo>` direto chamam essa função antes (mudança de teste de propósito).
- Um teste novo confere que `widget-files.js` bate com o que os arquivos registram de fato.

## Como confiro
Os 924 testes de navegador passam. O primeiro carregamento de uma página só com relógio e clima baixa menos JavaScript que hoje (medido no Playwright, somando os arquivos `.js` pedidos).

## Resultado do V2a (2026-12-03)
- Testes de navegador: 927 de 927 passam (924 de antes mais 3 novos em `widget-files.spec.js`).
- Página com relógio e clima, segunda abertura (configuração salva), JavaScript do painel sem os scripts clássicos: **366 KB no V1, 249 KB no V2a (32% a menos)**. Com os scripts clássicos (`i18n.js`, `lucide.js` etc., 167 KB que não mudam): 532 KB para 414 KB.
- O relógio ainda traz `controls.js` (43 KB) e `time.js`, porque `basic.js` os importa. A meta de 40% fica para o V2c.
- Na primeira abertura de todas, sem configuração salva, o painel desenha as páginas padrão e carrega `basic.js` até a configuração chegar.
- Testes mudados de propósito: 6 arquivos que usam `W.<tipo>` direto chamam `loadAllWidgets()`; `i18n.spec.js` (calendário) espera o idioma do painel antes de ler o formato da data (corrida que a mudança de tempo expôs).

## Resultado do V2b, parte 1 (2026-12-03)
- Oito seções saíram de `main.js` para `core/`, sem mudar o código: `helpers`, `status-line`, `shortcuts`, `quotas`, `sessions`, `page-photos`, `process-sheet` e `metrics`. `main.js` caiu de 3.539 para 2.631 linhas.
- Uma ferramenta descartável fez os cortes e recusava um corte quando: o código movido reatribui uma variável que fica em `main.js` (ou o contrário); o código movido usa, ao carregar, algo de `main.js`; ou a seção tem código solto. Esse código solto vai para uma função `init<Nome>()`, que `main.js` chama no mesmo lugar onde a seção ficava.
- `main.js` reexporta todos os nomes, então `widgets/*.js` importam como antes.
- `tools/i18n-rules.cjs` agora lê `core/*.js` também.
- Testes: 927 de 927 passam. Ajustes de teste (corridas que o carregamento mais rápido expôs): `tools/pages/demo.js` grava a configuração de demonstração assim que carrega; 14 arquivos esperam essa configuração antes de lê-la; `settings-save`, `week-start-and-timer`, `panel` (pontos no topo) e `edge-wrap` esperam o primeiro desenho ou a carga das configurações.

## O que falta no V2b
As outras seções (clima, mídia, avisos, aprovações, páginas, navegação, troca calma de página, barra de páginas, noite, sensores, proteção de tela, dados do agente, Wake-on-LAN) mexem em variáveis compartilhadas: `cfg`, `pages`, `curPage`, `online`, `media`, `lastTouch`, `wakeUntil` e outras. Para cortá-las, essas variáveis vão para `core/state.js` com uma função para mudar cada uma (`setCfg(...)` no lugar de `cfg = ...`). A leitura continua igual. É uma mudança de código, não só de lugar, e fica para a parte 2.

## Resultado do V2b, parte 2 (2026-12-03)
- Etapa 1, um commit só: as 43 variáveis do topo que são escritas fora da própria seção passam a mudar por uma função `assign<Nome>(valor)`, declarada logo depois da variável (por exemplo `assignCurPage(i)` no lugar de `curPage = i`). São 100 escritas. A leitura não muda. O prefixo é `assign` porque já existem funções `set...` com lógica (`setOnline`, `setNight`, `setCfgVersion`). Não foi preciso criar `core/state.js`: as variáveis ficam com a seção que as declara.
- Etapa 2: mais 16 seções foram para `core/`, um commit por seção. `main.js` ficou com **293 linhas** (era 3.539). Nele ficam os imports, o estado das páginas (`pager`, `pages`, `mounted`) e o bloco de início. O maior arquivo de `core/` é `page-bar.js`, com 413 linhas, e nenhum passa de 500.
- Testes: 927 de 927 passam. `settings-update.spec.js` passou a esperar a página de configurações carregar (a mesma corrida de antes).
- A ferramenta de corte também passou a respeitar o escopo: uma variável local com o mesmo nome de uma do topo (`weatherKey` no bloco da prévia, por exemplo) não conta como escrita.

## O que falta no V2
- V2c: uma pasta por widget com `manifest.json`, para o relógio não trazer `controls.js`.
- Um teste que reprove arquivo com mais de 500 linhas (o plano põe isso no V6, com o eslint).

## Resultado do V2c (2026-12-04)
- Os 15 arquivos de `widgets/` viraram **94 pastas** `widgets/<nome>/` com `index.js` (o registro do widget) e `manifest.json` (a entrada do catálogo, igual à de `widgets.json`). Uma ferramenta descartável fez a divisão sem mudar o código: o que dois ou mais widgets usam, ou o que é exportado, fica em `widgets/<família>.js`; o que só um usa vai com ele; cada arquivo importa só o que usa. Comandos soltos (ouvintes, timers) ficam no arquivo da família, que carrega junto com qualquer widget dela, como antes.
- Algumas pastas têm mais de um tipo: `deck/` (24 widgets de áudio e sistema registrados num laço) e `deck-groups/`. Os 142 tipos do catálogo estão nos manifestos, cada um uma vez.
- `widget-files.js` deixou de ser escrito à mão: um plugin em `web/vite.config.js` monta a lista a partir dos manifestos, sem levar o texto do catálogo para o painel. Os pedaços do build de cada pasta se chamam `assets/w-<nome>-<hash>.js`.
- Arquivos de família que ficaram vazios saíram: `camera.js`, `console.js`, `glucose.js`, `photos.js`. Saiu também o `import './glucose.js'` de `web.js`, que só servia para registrar o widget.
- Um conflito antigo apareceu: `pc.js` tinha `W['meeting-status'] = W.onair` e `controls.js` (carregado depois) trocava por uma versão que chama `W.onair`. A linha de `pc.js` saiu, porque nunca valia, e `meeting-status/` importa `onair/`. Isso já podia falhar no V2a numa página só com `meeting-status`.
- Página com relógio e clima, segunda abertura, JavaScript do painel sem os scripts clássicos: **V1 366 KB, V2a 249 KB, V2c cerca de 147 KB (60% a menos que o V1)**. A meta de 40% foi batida.
- Testes: 927 de 927 passam. `widget-files.spec.js` agora confere os manifestos contra o catálogo e contra o que as pastas registram. Ajustes de teste para corridas: `integration` (`layout()` espera o widget pedido), `panel` (potência da CPU), `ha` e `grok-sessions`. `tools/smoke-agent.py` acha o widget stack no novo pedaço. `tools/i18n-rules.cjs` lê as pastas.
- Ainda passam de 500 linhas: `widgets/controls.js` (725, código do deck que vários widgets usam), `widgets/discord/` (746) e `widgets/trackpad/` (614).

## Riscos
- Um widget novo fora de `widget-files.js` não aparece. O teste novo pega isso.
- `basic.js` importa `controls.js`, `time.js` e `stack.js`. Então o relógio ainda traz esses arquivos. O V2c resolve.
