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

## Riscos
- Um widget novo fora de `widget-files.js` não aparece. O teste novo pega isso.
- `basic.js` importa `controls.js`, `time.js` e `stack.js`. Então o relógio ainda traz esses arquivos. O V2c resolve.
