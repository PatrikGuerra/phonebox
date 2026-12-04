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

## Riscos
- Um widget novo fora de `widget-files.js` não aparece. O teste novo pega isso.
- `basic.js` importa `controls.js`, `time.js` e `stack.js`. Então o relógio ainda traz esses arquivos. O V2c resolve.
