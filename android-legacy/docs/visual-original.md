# Visual igual ao app original

Este documento explica como o cliente Android 2.3 copia o visual do app PhoneBox original (`android/app/src/main/assets/www`). A referência é a tela Home vista no preview do editor (`http://127.0.0.1:8765`).

## Fonte das medidas

| Parte | Arquivo original |
|---|---|
| Cores do tema | `style.css`, `:root` (`--bg`, `--card`, `--line`, `--cpu`, `--gpu`, `--ram`, `--net`) |
| Relógio | `style.css` (`.clock`, `.status`, `.date`, `.wx`) e `widgets/basic.js` (`W.clock`) |
| Mídia | `style.css` (`.w-media`, `.art-wrap`, `.m-app`, `.bar`, `.fill`) |
| Métricas | `style.css` (`.w-stat`, `.t-label`, `.t-val`, `.t-sub`) e `main.js` (`METRICS`) |
| Paginação | `style.css` (`#dots`) |

## O que muda

1. **Tema padrão.** Fundo `#06080b`, cartão branco a 4,5 % (`#111316`), borda branca a 8 %, texto `#eef2f6`, texto secundário `#8a94a3`. Os outros temas (amoled, midnight, warm, graphite) não mudam.
2. **Navegação.** A barra superior sai. Embaixo fica uma linha só: `‹`, bolinhas das páginas, `›` e o ícone de grade que abre o Painel completo. Tocar nas bolinhas abre a lista de páginas. A página atual é uma pílula. O texto de conexão só aparece quando há problema.
3. **Relógio.** Sem cartão e sem título, como o `bare: true` do original. Linha de status com ponto verde e nome do PC (e a versão nova, quando houver). Hora em fonte fina e grande, ajustada ao tamanho do cartão, com os dois-pontos mais apagados. Clima com ícone e temperatura grandes e duas linhas de detalhe à direita.
4. **Mídia.** Capa grande e quadrada. Rótulo `MÍDIA` pequeno acima do título. Barra fina branca com tempos embaixo. Anterior, próxima e volume como ícones sem fundo. Reproduzir como círculo branco.
5. **Métricas (CPU, GPU, RAM, rede).** Rótulo com a cor de cada métrica e sem ícone. Valor grande com unidade pequena. Linha de detalhe (modelo, °C, W, ms). Gráfico pequeno no pé do cartão, a 50 % de opacidade.
6. **Gráfico e medidores** (`W.chart`, `W.meters` em `widgets/basic.js`, `chart()` em `main.js`). Gráfico com o nome da métrica na cor dela, o modelo do CPU ou da GPU à direita, o valor grande e uma etiqueta de detalhe. Com várias métricas, um valor colorido por métrica; na rede, ping e perda à direita. O histórico tem 90 pontos, um por amostra do agente (`pc.seq`), entra pela direita, ocupa o resto do cartão até as bordas, com três linhas de fundo, sombra e traço de 1,6 dp. Métricas: CPU, GPU, RAM, VRAM, rede, download, upload, ping e temperatura da GPU. Medidores mostram "Memória", há quanto tempo o PC está ligado e barras de RAM, memória de cada GPU e cada disco.
7. **Clima e céu** (`widgets/sky.js`, `W.weather`, `W.forecast`, `W.sun`, `W.air`, `W.moon`). Clima com ícone e temperatura grandes. Previsão em colunas (hora, ícone, temperatura, chuva a partir de 20 %), por hora ou 7 dias. Sol com o arco do dia, nascer, pôr, luz restante e fase da lua. Qualidade do ar com o número na cor da faixa europeia e os poluentes em etiquetas. Lua desenhada na fase do dia, com a próxima lua cheia ou nova. A ponte agora busca as próximas 24 horas e os 7 dias no Open-Meteo (`parse_weather` em `bridge.py`).

## O que não muda

- Os comandos, a ponte e o formato dos dados continuam iguais, com uma exceção: a ponte passa também `host` e `update` do agente para a linha de status.
- As cores por página (`docs/cores-por-pagina.md`) continuam valendo por cima do tema.
- O aviso de compatibilidade (⚠) continua nos cartões que têm opções sem suporte. No relógio ele fica no fim da linha de status.

## Estilo de superfície

O campo **Surface style** do editor (global, por página e por widget) vale também no tablet. O cliente segue as mesmas regras do `appearance.js`: cada estilo define canto, espaço entre cards, preenchimento e borda, e a camada mais específica vence.

| Estilo | Tablet |
|---|---|
| Padrão / Cards / Seamless | cartão escuro com borda de 1 px (Seamless sem espaço e sem canto) |
| Flat | cartão um pouco mais claro que o fundo, sem borda |
| Borderless | sem cartão |
| Glass | brilho branco na diagonal e borda clara, sem desfoque |

Como no original, o Glass não muda Atalhos, Processos, Cotas e Notas. A sombra não é desenhada.

## Limites

- O Android 2.3 não tem fonte fina. O app inclui a Roboto Light (Apache 2.0) em `app/src/main/assets/fonts/`.
- Não há desfoque, sombra suave nem animação, como no resto do cliente.
