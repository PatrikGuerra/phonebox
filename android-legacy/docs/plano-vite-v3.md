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

## Andamento

- Feitas (PR #19): rede, aparelhos, importar e exportar, console de apps, câmeras, cuidado da bateria, notícias, atalhos. Cada uma só exporta funções (`Object.assign(globalThis, {...})`), e nenhuma é usada no nível de cima do script da página.
- Como a página espera: `<script type="module" src="/panel/editor/main.js">` no fim do `<body>`. Ele roda depois do script da página e antes de `DOMContentLoaded`, e o evento `load` espera por ele. `load()` começa a buscar as configurações na hora, como antes, e só desenha depois de `sectionsReady`.
- Testes: `bridge-settings`, `mqtt-settings` e o teste de câmera em `camera.spec.js` mudavam a página antes de ela carregar. Essa corrida já existia (os de MQTT e de ponte já falhavam às vezes na `legacy-android-2-3`). Ganharam a mesma espera que o PR #9 pôs nos outros.
- Faltam, porque a ferramenta recusou: pareamento (`pairOverWifi` usado no nível de cima), webhooks (`loadPushed`), regras (`tl` é variável usada fora), calendários (`CAL_COLORS`), papel de parede (`wallpaperShown`), auxiliares (`getPath`), seletor de modelos (`onModalClose`). Para essas, primeiro o `store.js` ou mover junto quem as usa.

### Segunda leva (store.js e as 7 restantes)

- `editor/store.js`: os auxiliares (`toast`, `changed`, `getPath`, `setPath`) e o `tl` das regras. Cada seção importa deles o que usa (`import { changed, toast } from '../store.js'`). Eles também ficam em `globalThis`, porque o script da página e os testes os chamam pelo nome.
- Novas seções: `modal.js` (fechar o diálogo; `setOnModalClose` no lugar de `onModalClose = ...`), `templates.js`, `pairing.js`, `calendars.js`, `rules.js`, `webhooks.js`, `wallpaper.js`. As linhas soltas do fim do script (botões do diálogo, do pareamento e dos webhooks) foram junto com a sua seção.
- `wallpaperShown` (lido pela visualização ao vivo) fica em `globalThis` com um getter, para ser sempre o valor do módulo.
- `route()`: na abertura em `#webhooks`, chama `loadPushed` depois de `sectionsReady`, porque ele agora está num módulo.
- O estado (`cfg`, `saved`, `cfgVersion`, `catalogRaw`) ainda está no script da página: ele é trocado em `load()`, no Reverter e no JSON, que ficam na parte "carregar e salvar". Vai para o `store.js` junto com ela.
- Testes: `antigravity-sessions` ganhou a mesma espera da carga (já falhava 1 em 4 vezes na `legacy-android-2-3`).
