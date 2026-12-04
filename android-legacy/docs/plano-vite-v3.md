# V3: dividir o editor (nota de trabalho)

Parte do `plano-vite.md`. Esta nota diz o que foi medido e como o corte será feito.

## Medido em `web/packages/editor/index.html` (5.132 linhas)

- CSS: linhas 10 a 512. Script: linhas 1180 a 5129 (3.950 linhas). Antes do script, 4 scripts comuns (`locale-en`, `lang-boot`, `i18n`, `appearance`) que **continuam comuns e antes**.
- 20 trechos (18 seções, mais o início e o seletor de modelos). Os maiores: visualização ao vivo 947 linhas, geral 730, páginas 387. Esses três passam de 500 se ficarem inteiros, então se dividem.
- 235 nomes no nível de cima. 59 são usados por outra seção.
- 20 deles são **trocados** (`x = ...`) por outra seção, então precisam de função para trocar: `cfg`, `saved`, `cfgVersion`, `osName`, `selKey`, `catalog`, `catalogRaw`, `editorScreenId`, `gridLib`, `previewPhones`, `previewDeviceId`, `automaticPreviewDeviceId`, `selPage`, `selWidget`, `activeStackSubIdx`, `palQuery`, `onModalClose`, `plexList`, `plexListKey`, `appearancePreviewReady`.
- 5 linhas de HTML com `onchange=` ou `onclick=` (linhas 929, 965, 966, 968, 1006) chamam funções globais. Viram `addEventListener`.
- O mapa completo (quem define e quem usa cada nome) sai de uma ferramenta descartável (`acorn` + `eslint-scope`), que não entra no repositório.

## Como o corte será feito

1. Fatia piloto: uma seção pequena (rede, 18 linhas) num PR de teste. Vê o CI inteiro.
2. Depois o resto, na ordem do arquivo, com a mesma ferramenta gerando `import` e `export`.
3. `cfg` e os outros estados trocados ficam em `editor/store.js`, com funções para trocar.
4. A cada passo: a ferramenta junta as seções e compara com o script guardado; só separadores, `import`/`export` e os handlers podem diferir.

## Decisão pendente

`web/vite.config.js` copia o editor como está. Para dividir em módulos o editor precisa ser empacotado pelo Vite. Isso muda como `dist/editor/index.html` é feito e como `tools/pages/build.py`, `demo-server.py` e `Config.cs` o encontram. É o primeiro passo do PR piloto.
