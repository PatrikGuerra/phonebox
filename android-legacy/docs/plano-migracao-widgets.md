# Plano de migração dos widgets para o Android 2.3

Este plano lista os widgets do app original (`android/app/src/main/assets/www/widgets/*.js`) e diz como cada um vai chegar ao cliente nativo do Android 2.3 (`android-legacy`). Ele mostra o estado de 30/11/2026, branch `legacy-android-2-3`, commit `dca4dbb`.

O cliente nativo desenha cada widget em Java, sem WebView e sem streaming. A ponte (`android-legacy/bridge.py`) busca os dados no agente do PC ou na internet e manda só o necessário pelo USB. A referência visual é sempre o live preview do editor (`http://127.0.0.1:8765`, modo **Both** para editar e ver juntos) e o CSS original (`style.css`).

## Estado atual

O original tem 81 widgets. No tablet eles estão em três grupos.

| Grupo | Quantos | Significado |
|---|---|---|
| Igual ao original | 18 | desenho nativo conferido com o preview |
| Só texto | 32 | o tablet mostra os dados, mas como texto simples |
| Não existe | 31 | o tablet mostra "Widget ainda não adaptado" |

### Igual ao original

| Widget | Commit | Falta |
|---|---|---|
| `clock` | `7ef08ca` | — |
| `analog` | `13777e4` | — |
| `media` | `7ef08ca` | — |
| `stat` | `7ef08ca` | toque em CPU/RAM abrir processos |
| `weather`, `forecast`, `sun`, `air`, `moon` | `2e7e747`…`cf47c63` | — |
| `calendar` | `1737445` | — |
| `chart` | `71ae704` | toque em CPU/RAM abrir processos; métricas `cputemp`, `hotspot`, `gpupower`, `gpuclock`, `cpupower` |
| `meters` | `71ae704` | toque abrir processos |
| `shortcuts`, `html`, `processes`, `trackpad`, `stack`, `pagebuttons` | antes desta revisão | revisar o desenho na onda 4 |

### Só texto (adaptar o desenho)

| Família | Widgets |
|---|---|
| PC | `gpu`, `gauge`, `topprocs`, `battery`, `batteries` |
| IA e trabalho | `quotas`, `codexbar`, `quotaring`, `sessions`, `github` |
| Tempo | `worldclock`, `countdown`, `progress`, `timer`, `pomodoro`, `stopwatch` |
| Agenda e avisos | `agenda`, `nextup`, `inbox`, `push`, `onair`, `meeting-status` |
| Notas | `note`, `label`, `checklist`, `counter` |
| Controle | `button`, `volume`, `docker`, `ha`, `mqtt`, `obs` |

### Não existe

| Família | Widgets | Dados |
|---|---|---|
| Sem dados externos | `wordclock`, `breathe`, `quote`, `water-intake`, `meeting-timer`, `focushistory` | locais ou já no agente |
| Internet | `crypto`, `stocks`, `exchange`, `hackernews`, `feeds` | ponte busca, com cache |
| Ações no PC | `apps`, `command`, `app-console`, `pcswitch`, `rules`, `chargecare` | agente do PC |
| Mídia e jogos | `lyrics`, `spectrum`, `discord`, `discord-bar`, `steam`, `steam-activity`, `steam-library`, `llama-swap`, `guba`, `hadash` | agente do PC |
| Imagem | `image`, `photos` | ponte manda miniaturas |
| Hardware do tablet | `camera`, `dictate` | Android 2.3 não tem as APIs do original |

## Como migrar cada widget

Cada widget segue os mesmos passos. Um commit por widget, com CI verde e conferência no tablet.

1. Ler o `create()` e o CSS do widget no original.
2. Ver se a ponte já manda os dados. Se não, adicionar o campo em `bridge.py`, só quando o widget está visível (`wants({...})`), com um teste em `test_bridge.py`.
3. Criar `init<Nome>()` e `render<Nome>()` em `LayoutPanel.Card`, como `initSky()`/`renderSky()` e `renderChart()`/`renderMeters()`.
4. Reusar as peças que já existem:
   - texto e títulos: `skyHeader()` (título e subtítulo), `pageText()`, `activity.light()` (fonte fina);
   - botões e ícones: `ButtonRow`, `PanelIcon`, `LucideIcons`;
   - desenhos: `Spark`, `HistoryChart`, `Bar`, `MoonDisc`, `MonthGrid`, `SunArc`;
   - dados: `metricParts()`, `metricColor()`, `history()`, `gpuMem()`, `rate()`.
5. Tirar o widget de `compatibility()` quando todas as opções forem suportadas, para o ⚠ sumir.
6. Comparar com o live preview em um card pequeno e em um card grande. A tela do tablet pode ser vista e tocada pelo PC com `android-legacy/tools/tablet_viewer.py`.
7. Atualizar `docs/visual-original.md` e este plano.

## Ordem

As ondas vão do mais usado e mais barato para o mais caro.

| Onda | Widgets | Por quê |
|---|---|---|
| 1 | `worldclock`, `agenda`, `nextup`, `countdown`, `progress` | dados já chegam; muito visíveis |
| 2 | `gpu`, `gauge`, `topprocs`, `battery`, `batteries`; toque em CPU/RAM abrir processos | dados já chegam; completam as telas do PC |
| 3 | `quotas`, `codexbar`, `quotaring`, `sessions`, `github` | dados já chegam; anéis e barras |
| 4 | `timer`, `pomodoro`, `stopwatch`, `counter`, `checklist`, `note`, `label`; revisar `shortcuts`, `processes`, `stack` | locais, só desenho |
| 5 | `inbox`, `push`, `onair`, `meeting-status`, `button`, `volume` | dados já chegam |
| 6 | `docker`, `ha`, `mqtt`, `obs` | controles com permissão |
| 7 | `wordclock`, `breathe`, `quote`, `water-intake`, `meeting-timer`, `focushistory` | novos, sem internet |
| 8 | `crypto`, `stocks`, `exchange`, `hackernews`, `feeds` | novos, a ponte busca na internet |
| 9 | `apps`, `command`, `app-console`, `pcswitch`, `rules`, `chargecare` | novos, ações no PC |
| 10 | `lyrics`, `spectrum`, `discord`, `discord-bar`, `steam*`, `llama-swap`, `guba`, `hadash` | novos, integrações |
| 11 | `image`, `photos` | miniaturas pelo USB |
| Fora | `camera`, `dictate` | sem câmera nem voz no Android 2.3 |

## Limites

- `spectrum` precisa de dados de áudio contínuos. A ponte manda poucos valores por segundo, sem streaming.
- `image` e `photos` mandam imagens pequenas e só quando mudam, para não pesar no USB.
- `camera` e `dictate` ficam fora: o Android 2.3 não tem as APIs que o original usa.
- O `LayoutPanel.java` já tem cerca de 1.300 linhas. Antes da onda 3, mover cada família para um arquivo próprio (`SkyWidgets.java`, `PcWidgets.java`, ...).
- A escolha de linhas ou colunas no `forecast` usa a forma da célula do preview (68 × 56 px). Se o preview mudar de tamanho, a regra pode errar perto do limite.
