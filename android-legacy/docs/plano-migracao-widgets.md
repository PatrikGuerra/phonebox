# Plano de migração dos widgets para o Android 2.3

Este documento é um roteiro de trabalho completo. Ele foi escrito para que outra pessoa ou outra IA, sem contexto anterior, consiga continuar a migração dos widgets do PhoneBox para o tablet Android 2.3 sozinha.

Estado de referência: 01/12/2026, branch `legacy-android-2-3` do fork `PatrikGuerra/phonebox`, commit `d6a18a7`. Todos os commits citados estão nessa branch. Widgets que já estão na tabela 5.1 aparecem também nas ondas da seção 6 só como referência: não refaça.

## 1. O que é o projeto

O PhoneBox (`ersinkoc/phonebox`, fork em `PatrikGuerra/phonebox`) transforma um celular ou tablet em um painel do PC: relógio, mídia, métricas, atalhos e dezenas de widgets. O app original roda em um WebView moderno e exige Android 7 ou superior.

Este fork adiciona o cliente `android-legacy`, que roda no Android 2.3 (API 10). Ele não usa WebView para o painel. Cada widget é desenhado em Java no próprio tablet. O PC só manda a configuração e os dados, nunca imagens da tela.

```
Editor (http://127.0.0.1:8765)  ->  agente Windows (PhoneBoxAgent.exe)  ->  bridge.py (PC)  ->  USB/adb  ->  app Java no tablet
```

| Parte | Onde | Papel |
|---|---|---|
| Editor e agente | `agent/PhoneBox.Agent/` (C#, `settings.html` embutido) | guarda páginas e widgets, expõe `/api/*` |
| App original | `android/app/src/main/assets/www/` | referência de visual e comportamento |
| Ponte | `android-legacy/bridge.py` | lê `/api/*`, filtra, manda pelo USB |
| Cliente 2.3 | `android-legacy/app/src/main/java/net/oxog/phonebox/legacy/` | desenha as páginas |
| Testes da ponte | `android-legacy/test_bridge.py`, `test_original_panel.py` | `unittest` |
| Visualizador | `android-legacy/tools/tablet_viewer.py` | ver e tocar o tablet pelo navegador do PC |
| Documentação | `android-legacy/README.md`, `android-legacy/docs/*.md` | em português |

## 2. Ambiente de trabalho

### 2.1 Máquina e pastas

| Item | Valor |
|---|---|
| Repositório | `C:\projetos\phonebox` |
| Pasta de execução | `C:\projetos\phonebox-runtime` (sem git: agente instalado, chave de assinatura, prints) |
| Agente em uso | `C:\projetos\phonebox-runtime\agent\PhoneBoxAgent.exe` |
| Lançador da ponte | `C:\projetos\phonebox-runtime\legacy-bridge-launch.py` (lê o código do tablet e chama `bridge.main()`) |
| Tablet | Android 2.3.4, 1024 × 768, densidade 240 (1,5×), root, serial `0123456789ABCDEF` |
| Toque do tablet | `/dev/input/event1` (`ft5x0x_ts`), 0–1024 × 0–768 |
| SO do PC | Windows, PowerShell 5 |

Não há Android SDK nem .NET SDK no PC. O APK e o agente são compilados só no GitHub Actions.

### 2.2 Compilar, instalar e conferir

Um ciclo completo para mudanças no app do tablet:

1. Commit e push para `legacy-android-2-3`: `git push origin legacy-android-2-3`. Nunca para `main`.
2. Esperar o workflow **Android Legacy** (`.github/workflows/legacy-android.yml`, cerca de 1,5 min). Ele roda `assembleDebug lintDebug` e os testes da ponte.

   ```
   $id = gh run list -R PatrikGuerra/phonebox -b legacy-android-2-3 -w "Android Legacy" -L 1 --json databaseId -q '.[0].databaseId'
   gh run watch $id -R PatrikGuerra/phonebox --exit-status
   gh run view $id -R PatrikGuerra/phonebox --log-failed | Select-String "error:"
   ```

3. Baixar e instalar:

   ```
   gh run download $id -R PatrikGuerra/phonebox -n phonebox-android-2.3 -D <pasta>
   adb install -r <pasta>\app-debug.apk
   adb shell am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n net.oxog.phonebox.legacy/.MainActivity
   ```

4. Se `bridge.py` mudou, reiniciar a ponte. Pare só processos `python*` com `legacy-bridge-launch` na linha de comando. Não filtre todos os processos pelo texto, senão o próprio PowerShell é morto.

   ```
   Get-CimInstance Win32_Process -Filter "Name like 'python%'" | ? { $_.CommandLine -match 'legacy-bridge-launch' } | % { Stop-Process -Id $_.ProcessId }
   Start-Process "C:\Users\localuser\AppData\Local\Programs\Python\Python312\pythonw.exe" -ArgumentList 'C:\projetos\phonebox-runtime\legacy-bridge-launch.py' -WorkingDirectory C:\projetos\phonebox-runtime
   ```

5. Ver o tablet: `python android-legacy/tools/tablet_viewer.py` e abrir [http://127.0.0.1:8790](http://127.0.0.1:8790). `GET /frame.png` devolve a tela. `POST /touch` com `{"points":[[x,y]]}` toca. `POST /key` com `{"key":"back|home|menu"}` aperta teclas. Na barra de baixo, `‹` fica em x≈292 e `›` em x≈666, y≈731.
6. Comparar com o live preview: abrir o editor, aba Pages, modo **Both**, e escolher a mesma página.

Mudanças em `agent/PhoneBox.Agent/settings.html` ou em `android/app/src/main/assets/www/` disparam o workflow **Legacy Windows agent**. O artefato `phonebox-legacy-agent-win-x64` traz `PhoneBoxAgent.exe`. Para instalar: copiar o `.exe` atual para `PhoneBoxAgent-before-<motivo>.exe`, parar `PhoneBoxAgent`, copiar o novo `.exe` e o `.pdb` e iniciar de novo.

### 2.3 Testes locais

```
cd android-legacy
python -m unittest test_bridge.py test_original_panel.py
cd tools
python -m unittest test_tablet_viewer.py
```

Hoje passam 52 testes da ponte e 4 do visualizador.

### 2.4 Regras do projeto

- Código, nomes, rotas e comentários em inglês. Documentação e textos do tablet em português do Brasil.
- Um commit por widget ou por correção, com mensagem `feat(legacy): ...` ou `fix(legacy): ...`. Commit e push a cada passo.
- Nunca force-push, nunca push para `main`, nunca criar `main`.
- Editar arquivos com uma ferramenta de edição. Comandos longos de PowerShell com muitas trocas de texto são bloqueados pela segurança do Kiro.
- Arquivos com acentos: ler e gravar como UTF-8. Em PowerShell, `Set-Content` muda o arquivo; usar Python ou `[IO.File]::WriteAllText` com `UTF8Encoding($false)`.
- A ponte só pode escutar e falar em `127.0.0.1`. O app só aceita conexões locais e autenticadas.

## 3. Como o cliente nativo funciona

### 3.1 Arquivos

| Arquivo | Papel |
|---|---|
| `LayoutPanel.java` (≈1.600 linhas) | grade, barra de páginas, histórico de métricas, cache de ícones de processos |
| `CardBase.java`, `CardTime.java`, `CardSky.java`, `CardQuota.java`, `CardMedia.java`, `CardPc.java`, `CardWeb.java`, `CardIntegrations.java`, `Card.java` | o antigo `Card` de cada widget, em uma cadeia de classes (`Card` herda de `CardIntegrations`, que herda de `CardWeb`... até `CardBase`). `CardBase` guarda todos os campos e uma declaração `abstract` de cada método, então a ordem da cadeia não importa; `Card` tem o construtor, `refresh` e `tick`. Para achar um widget: `grep "void renderX"` nesses arquivos. O acesso ao `LayoutPanel` é pelo campo `outer`. |
| `MainActivity.java` | conexão USB, fila de ações, fábrica de botões (`actionButton`, `styleButton`, `flatButton`, `roundButton`), ícones (`icon`, `configuredIcon`, `muteIcon`, `lucide`), fonte fina (`light()`) |
| `PanelIcon.java` | ícones desenhados em código (setas, play, nuvem, sol, lua, raio, neblina, alerta...) |
| `LucideIcons.java` | fonte Lucide em `assets/lucide/`, nomes em `codepoints.json` |
| `MoonDisc.java` | lua na fase do dia |
| `ButtonRow.java` | espaço de 6 dp entre botões, em linha ou coluna |
| `CenteredIconSpan.java` | ícone dentro do texto, centralizado |
| `PageColors.java` | cores por página (`palette`) |
| `PageBackground.java` | fundo com brilho, como o original |
| `RemotePanel.java`, `LegacyHtmlWidget.java` | painel remoto e widget HTML |

### 3.2 Ciclo de vida de um widget

1. `LayoutPanel.rebuild()` cria um `Card` para cada widget da página e o coloca na `Grid` (12 colunas; os espaços ficam só entre as células).
2. O construtor `Card(JSONObject w)` monta a moldura: fundo (`surface`, ou nada para widgets "bare"), título (`caption`), aviso ⚠ (`compatibility()`), `ScrollView` com `content` e um `body` de texto.
3. Logo depois, o construtor chama o `init` do tipo: `initClock`, `initMedia`, `initSky`, ou monta o gráfico e os medidores.
4. A cada dado novo, `LayoutPanel.update(data)` grava o histórico e chama `Card.refresh(data)`. O `refresh` despacha por tipo: `renderStat`, `renderSky`, `renderChart`, `renderMeters`, `renderMedia`...
5. Uma vez por segundo, `tick()` chama `Card.tick()`, para relógios e timers.

Um widget ainda não adaptado cai no `else` final do `refresh` e mostra "Widget ainda não adaptado".

### 3.3 Peças prontas para reusar

| Peça | Uso |
|---|---|
| `skyHeader(title, color)` | linha de título como `.w-title`: rótulo à esquerda e texto apagado à direita; devolve o `TextView` da direita |
| `pageText(text, size, color, bold)` | texto com as cores da página; 0xffedf5ff vira texto e 0xff91a8be vira texto apagado |
| `activity.light()` | Roboto Light para números grandes |
| `activity.shape(fill, stroke)` | retângulo arredondado |
| `pageButton`, `flatButton`, `roundButton`, `ButtonRow` | botões |
| `activity.icon`, `configuredIcon("lucide:nome")` | ícones |
| `Spark` | gráfico pequeno no fundo do card |
| `HistoryChart` | gráfico grande igual ao `chart()` do original |
| `Bar` | barra de 6 dp, como `.track` |
| `MonthGrid`, `SunArc`, `MoonDisc` | calendário, arco do sol, lua |
| `metricParts(metric, data)` | valor, unidade e detalhe de uma métrica, como `metricText()` e `METRICS[...].sub()` |
| `metricColor(metric)`, `chartColor(i, metric)` | cores do original e da paleta |
| `history(metric)`, `metricMax(metric)`, `HIST = 90` | histórico; um ponto por `pc.seq` |
| `gpuMem(g)`, `rate(bps)`, `weatherIcon`, `weatherName` | ajudantes de dados |
| `nowMillis()`, `hostZone()`, `zoneFromHost(zone)` | hora e fuso do PC |
| `activity.send(kind, id, op, value, muted)`, `activity.queue(text)` | ações para o PC |
| `processRow(p, byCpu, max, color, card)`, `sortProcesses`, `memText` | linha de processo do original (ícone, nome ×N, cadeado, barra, valores) |
| `procIcon(name)`, `storeIcons(json)` | ícones de processo: memória, depois `cacheDir/proc-icons/`; cada um cruza o USB uma vez |
| `sheet(holder, title, sub, color, maxWidth)` | janela do próprio app (fundo escurecido, card escuro, ×, toque fora e Voltar fecham); use no lugar de `AlertDialog` |
| `FlowRow(ctx, gap, maxLines)` | etiquetas que quebram linha como `flex-wrap`, escondendo o que não cabe |
| `VolumeBar` | barra arrastável, deitada ou de pé |
| `meter(name, value, share, color)`, `meterSpace()` | linha de medidor (rótulo, valor, `Bar`) espalhada na altura |

### 3.4 Cuidados do Android 2.3

- API 10. Não usar `View.setBackground`; usar `activity.background(view, drawable)`. Não usar `View.setAlpha`, lambdas, `Objects`, `String.join` ou nada acima da API 10. O `lintDebug` falha o CI com `NewApi`.
- Um `LayerDrawable` como fundo zera o padding. Chame `setPadding` de novo depois.
- As fontes do sistema não têm ⚠ nem muitos símbolos. Use `PanelIcon` ou Lucide dentro de `CenteredIconSpan`.
- `Paint.setTextSize` em `px`. Use `activity.dp()` para tamanhos.
- Nada de animação contínua. Um `postInvalidateDelayed` de 1 s está ok.
- Nada de `AlertDialog` para conteúdo do painel: ele usa o visual cinza do Android 2.3. Use `sheet()`.
- Um comentário `//` no meio de uma linha longa engole o resto dela. Já quebrou o CI uma vez (`4340c53`).

## 4. Como a ponte entrega dados

`bridge.py` monta um payload por ciclo. Cada bloco só é buscado quando um widget visível precisa dele (`wants({...})`).

| Chave do payload | Origem no agente | Quando | Usado por |
|---|---|---|---|
| `pc`, `ping`, `host`, `update`, `epochMs`, `timezoneOffsets` | `/api/state` | sempre | stat, chart, meters, gpu, clock |
| `media`, `mediaArt`, `audio` | `/api/media`, `/api/state` | `media`, `volume` | media, volume |
| `controls` | `/api/controls/*` | widgets de áudio, brilho, energia | volume, mixer |
| `processes`, `procsSummary`, `procIcons` | `/api/procs?top=30`, `/api/procs/icon` | `processes`, `topprocs`, e 30 s após a ação `procs` | processes, lista de CPU/RAM; ícones só uma vez por app (`ProcessIcons`) |
| `calendar.events`, `updated`, `errors` | `/api/calendar` | `calendar`, `agenda`, `nextup` | até 40 eventos com início, fim, dia todo, local, calendário e cor |
| `quotas` | `/api/quotas` | `quotas`, `codexbar`, `quotaring`, `html` | quotas |
| `work` | `/api/work` | `sessions`, `github`, `html` | sessions, github |
| `weather` | Open-Meteo pela ponte (`Weather`, `parse_weather`) | `clock`, `weather`, `forecast`, `html` | atual, 24 h, 7 dias |
| `sun`, `air` | Open-Meteo pela ponte (`Environment`) | `sun`, `air` | sky |
| `pushed`, `htmlPush` | `/api/push` | `push`, `html` | push |
| `notifications` | `POST /api/notify` guardados pela ponte | sempre | inbox |
| `docker`, `ha`, `mqtt`, `obs` | `/api/docker`, `/api/ha`, `/api/mqtt/status`, `/api/controls/obs` | o widget | controle |
| `batteries` | `/api/batteries` | `batteries` | baterias |
| `privacy`, `meetingObs` | `/api/state` | `meeting-status`, `onair` | reunião |
| `layout` | `/api/config` filtrado | sempre | páginas, `display.*` |

Ainda **não** chega ao tablet: `/api/llamaswap`, `/api/procs` completo (150), espectro de áudio, Discord, Steam, apps, console, fotos, feeds, cotações.

A lista de processos (`/api/procs?top=10`) também chega por 30 s depois que o tablet manda a ação `procs` (toque em CPU ou RAM). A ação `inbox-clear` limpa as notificações guardadas na ponte.

Para adicionar um dado:

1. Buscar com `optional("/api/...", {})` ou com uma classe de cache como `Environment`, nunca dentro do loop USB se for internet.
2. Proteger com `wants({...})`.
3. Cortar tamanho: listas limitadas, textos com `[:160]`.
4. Escrever um teste em `test_bridge.py` para a função que transforma os dados.
5. Lembrar de reiniciar a ponte para testar no tablet.

## 5. Estado atual

O original tem 81 widgets (`grep "^W\." widgets/*.js`; `codexbar` é `W.quotas`).

| Grupo | Quantos | Significado |
|---|---|---|
| Igual ao original | 33 | desenho nativo conferido com o preview (mais 2 novos: `vikunja` e `glucose`) |
| Só texto | 17 | o tablet mostra os dados, mas como texto simples |
| Não existe | 31 | o tablet mostra "Widget ainda não adaptado" |

### 5.1 Igual ao original

| Widget | Commit | Falta |
|---|---|---|
| `clock` | `7ef08ca` | — |
| `analog` | `13777e4` | — |
| `media` | `7ef08ca` | — |
| `stat` | `7ef08ca`, `fa05d22` | — (tocar em CPU/RAM abre os processos) |
| `weather`, `forecast`, `sun`, `air`, `moon` | `2e7e747`…`cf47c63` | — |
| `calendar` | `1737445` | — |
| `chart` | `71ae704`, `3e38269` | — (14 métricas; toque abre os processos) |
| `meters` | `71ae704`, `e4aeaeb` | — |
| `agenda`, `nextup` | `3e38269` | conferir com eventos reais (o PC de teste não tem calendário) |
| `processes` | `c7b5fbc`, `24694ba`, ícones em `61b6d0c` | — (2 colunas, CPU/RAM, detalhes e encerrar no próprio app) |
| `volume` | `0795e1f` | — (deitado ou de pé, como o original) |
| `gpu` | `7774764` | — (todos os tamanhos: só VRAM abaixo de 120 dp, etiquetas acima de 190 dp) |
| `worldclock` | `da5a6e1`, `92ec43f`, `146f3c5`, `c69d609` | — (colunas ou linhas; fuso padrão do original quando `zones` está vazio) |
| `gauge` | `da5a6e1` | — (anel com a cor da métrica; amarelo e vermelho perto do limite) |
| `topprocs` | `da5a6e1` | — (linhas com ícone, CPU ou memória; toque abre os detalhes) |
| `countdown` | `da5a6e1`, `c69d609` | — (mesmo formato do original: `24d 3h`, `11h 34m`, `4:05`) |
| `progress` | `da5a6e1` | — (Dia, Semana, Mês e Ano; a semana segue `display.weekStart`) |
| `batteries` | `da5a6e1`, `92ec43f` | conferir com dispositivos sem fio reais (o PC de teste não tem) |
| `battery` | `da5a6e1`, `c69d609` | — (bateria do tablet em anel) |
| `quotas`, `codexbar` | `da5a6e1`, onda 12 | cartão `showOverview` e grade compacta (4 ou mais limites) feitos, vistos com dados falsos; o agente manda `overview: null` neste PC porque falta o CodexBar |
| `quotaring` | `da5a6e1` | conferir com limites reais |
| `sessions` | `d0c08e9` | lista com ponto de estado, ferramenta, título, modelo e tempo; falta o painel de detalhes e a conversa ao tocar (aviso ⚠ no editor) |
| `timer` | `8d25a65`, `686ad88` | — (anel, predefinições de minutos, limpar e pausar; alarme só como aviso na tela) |
| `pomodoro` | `8d25a65`, `686ad88` | sequência própria (`sequence`) e `rounds` não existem; foco, pausa e pausa longa funcionam |
| `stopwatch` | `8d25a65` | — (tempo grande, voltas, bandeira e zerar) |
| `counter` | `8d25a65` | — |
| `checklist` | `8d25a65` | — (caixa desenhada, riscado quando feito) |
| `note`, `label` | `8d25a65` | — (nota com degradê da cor; texto maior para frases curtas) |
| `inbox` | `8d25a65`, `686ad88` | — (barra de nível, idade, Limpar) |
| `push` | `8d25a65` | — (estilos grande, lista e anel; cor pelo nível; barra de progresso) |
| `onair`, `meeting-status` | `8d25a65` | — (placa NO AR acende em vermelho) |
| `button` | `8d25a65` | atalho grande que ocupa o cartão; sem os estados de ligar e desligar do original |
| `github` | `d0c08e9` | revisões pedidas e meus PRs com ponto de CI, repositório, título e estado da revisão |
| `vikunja` (novo, não existe no original) | `8a0207d`, `c6a09ab`, `e8ec949` | conferir com um Vikunja de verdade; textos só em inglês e pt-BR |
| `glucose` (novo, Nightscout e Lumose) | PRs [#1](https://github.com/PatrikGuerra/phonebox/pull/1) `b41d82c` e [#2](https://github.com/PatrikGuerra/phonebox/pull/2) `7d614d3` | conferir com um Nightscout e um Lumose de verdade; textos só em inglês e pt-BR |
| `shortcuts`, `html`, `trackpad`, `stack`, `pagebuttons` | antes desta revisão | revisar o desenho (onda 4) |

### 5.2 Painel e editor

| Mudança | Commit | Estado |
|---|---|---|
| Aviso de página: ao trocar, um balão desce do topo com ícone e nome por 1,5 s | `1bc3ce0`, `537a004` | feito |
| Seletor de páginas do próprio app (grade de blocos, atual em destaque), no lugar da janela do Android | `9b5bb1c`, `a2110b7` | feito, conferido no tablet |
| Ícones Lucide iguais no editor, no painel web e no tablet; seletor de ícones com busca | PR [#3](https://github.com/PatrikGuerra/phonebox/pull/3) `b9c6c50` | feito |
| Avisos de notificação do webhook aparecem no tablet | PR [#3](https://github.com/PatrikGuerra/phonebox/pull/3) `59f224b` | feito |
| Editor: navegação e canvas preservados | `d6a18a7` | feito |

Falta traduzir os textos do `vikunja` e do `glucose` para os outros 22 idiomas. Sem isso, 3 testes de `tools/ui-tests/i18n-coverage.spec.js` falham.

## 6. Roteiro por widget

### Próximos 10 itens recomendados

Os 10 itens anteriores (`worldclock`, `gauge`, `topprocs`, `countdown`, `progress`, `batteries`, `battery`, a primeira parte da divisão do `LayoutPanel.java`, `quotas`/`codexbar` e `quotaring`) foram feitos em `da5a6e1`…`98fee73`. Escolha os próximos nas ondas abaixo, começando pela onda 3.

| # | Item | Por quê |
|---|---|---|
| ✓ | traduzir `vikunja`, `glucose`, cores da página e "Both" nos 22 idiomas | feito em `a9586bc` (`locale-zz-widgets.js`); os 3 testes de tradução passam |
| ✓ | `quotas`: cartão `showOverview` e grade compacta | feitos. Vistos com dados falsos: o agente manda `overview: null` neste PC porque falta o CodexBar |
| 2 | dividir o `LayoutPanel.java`, segunda parte | seção 8 |
| ✓ | ondas 4 e 5 | feitas em `8d25a65` e `686ad88` |
| 3 | ondas 6 a 11 | ver abaixo |

Cada item abaixo é uma tarefa. Para todas vale a lista de aceite da seção 7.

Colunas: **Fonte** é o arquivo e a linha do `W.<nome>` em `android/app/src/main/assets/www/widgets/`. **Dados** diz de onde vem a informação. **Ponte** diz se o payload já traz isso.

### Onda 1: tempo e agenda (dados já chegam)

| Widget | Fonte | Dados | Ponte | O que fazer |
|---|---|---|---|---|
| `worldclock` | `basic.js:1157` | `tick`, opção `zones` | `timezoneOffsets` sim | Faixa de colunas como no print do usuário: cidade em maiúsculas pequena, hora grande em fonte fina, "Hoje, +5h" embaixo, divisórias verticais. Hoje mostra "Configure fusos no PC". |
| `countdown` | `basic.js:1553` | `tick`, opções `label`, `target` | local | Número grande dos dias, horas e minutos até o alvo, rótulo e data. |
| `progress` | `time.js:50` | `tick` | local | Quatro linhas: Dia, Semana, Mês, Ano, cada uma com rótulo, % e `Bar`. A semana usa `display.weekStart`. |

### Onda 2: PC (dados já chegam)

| Widget | Fonte | Dados | Ponte | O que fazer |
|---|---|---|---|---|
| `gauge` | `basic.js:338` | `state` | sim | Anel com arco colorido (`metricColor`), valor no centro, rótulo e detalhe embaixo. Reusar `metricParts`. |
| `topprocs` | `pc.js:1873` | `procs` | top 30 | Hoje usa o mesmo desenho do `processes`. Fazer a versão compacta do original reusando `processRow()` e os ícones. |
| `battery` | `pc.js:1823` | `tick` + bateria do aparelho | não | Bateria do **tablet**: ler `Intent.ACTION_BATTERY_CHANGED` no app. Mostrar % grande e "carregando". |
| `batteries` | `pc.js:189` | `/api/batteries` | sim | Lista de dispositivos com ícone, nome, % e `Bar`; opção `low` destaca em vermelho. |

### Onda 3: IA e trabalho (feita; o cartão `showOverview` veio depois, só falta o painel de detalhes das sessões)

| Widget | Fonte | Dados | Ponte | O que fazer |
|---|---|---|---|---|
| `quotas` / `codexbar` | `basic.js:458` | `quotas`, config `codexBar` (`rotate`, `pageSize`, `rotateInterval`) | sim | Um cartão por provedor: nome, cada limite com `Bar`, %, tempo até zerar e marca de ritmo. Rodar páginas a cada `rotateInterval` segundos. |
| `quotaring` | `pc.js:1917` | `quotas` | sim | Um limite como anel, igual ao `gauge`, com a marca de ritmo (`ringSvg` em `main.js:562`). |
| `sessions` | `basic.js:678` | `work.sessions` | sim | Lista de sessões de IA: ferramenta, projeto, estado com cor ("waiting" em vermelho claro), tempo. |
| `github` | `basic.js:1009` | `work.github` | sim | Contadores grandes de notificações, revisões e PRs, com ícones Lucide. |

Antes desta onda, dividir o `LayoutPanel.java` (veja a seção 8). Ele já tem ≈1.600 linhas.

### Onda 4: ferramentas locais (feita; falta revisar `shortcuts`, `processes`, `stack` e `pagebuttons`)

| Widget | Fonte | Dados | O que fazer |
|---|---|---|---|
| `timer` | `time.js:100` | `tick` | Número grande, botões redondos de iniciar, pausar e zerar, anel de progresso. |
| `pomodoro` | `basic.js:1319` | `tick`, opção `focus` | Anel de fases (foco, pausa), sequência de texto como "25 focus, 5 break". |
| `stopwatch` | `time.js:80` | `fast` | Voltas já funcionam (`3e38269`). Falta o desenho: tempo com décimos, botões redondos de ícone. |
| `counter` | `time.js:150` | `tick`, `label`, `step`, `daily` | Número grande e botões − e +. |
| `checklist` | `time.js:330` | `items`, `daily` | Caixas de marcar desenhadas, riscado quando feito, zera por dia. |
| `note`, `label` | `basic.js:1588`, `1723` | local | Note: fundo amarelado do original, editar ao tocar. Label: texto grande alinhado. |
| revisar `shortcuts`, `processes`, `stack`, `pagebuttons` | — | — | Comparar com o preview e ajustar espaços, cores e fontes. |

### Onda 5: avisos e controles simples (feita)

| Widget | Fonte | Dados | Ponte | O que fazer |
|---|---|---|---|---|
| `inbox` | `basic.js:1981` | `notes` | `notifications` | Botão Limpar já existe (`3e38269`). Falta o desenho: lista com app, título e hora. |
| `push` | `basic.js:1762` | `push` | sim | Estilos do original: valor grande, unidade, `sub`, barra, lista `items`. |
| `onair` | `pc.js:1793` | `state`, `push` | sim | Placa "NO AR" vermelha quando câmera ou microfone em uso. |
| `meeting-status` | `controls.js:710` | `state.privacy` | sim | Ícones de câmera e microfone com estado. |
| `button` | `basic.js:1148` | `state` | sim | Um atalho grande "bare" com ícone e rótulo. |

### Onda 6: controles com permissão (feita)

Testada no tablet com dados falsos: `PHONEBOX_FIXTURE=<json>` na ponte sobrepõe `controls`, `layout` e as demais chaves do payload (este PC não tem Docker, Home Assistant nem OBS; o MQTT está desligado). Controles de escrita (parar container, alternar HA, enviar MQTT, gravar no OBS) só foram desenhados; o envio real não foi exercitado. A ponte agora manda `obs` com `enabled`, `control`, `streaming`, `recording`, `recordPaused`, `streamMs`, `recordMs`, `scene`, `micMuted` e `error`.

| Widget | Fonte | Dados | Ponte | O que fazer |
|---|---|---|---|---|
| `docker` | `pc.js:1570` | `/api/docker` | sim | Lista de containers com ponto de estado e botões iniciar, parar e reiniciar. Só com `control` ligado. |
| `ha` | `pc.js:1498` | `/api/ha` | sim | Cartões de entidades com ícones Lucide; tocar alterna (`/api/ha/toggle/`). |
| `mqtt` | `basic.js:1846` | `push`, `/api/mqtt/status` | sim | Valores e botões; trocar a entrada numérica por `SeekBar`. |
| `obs` | `pc.js:225` | `/api/controls/obs` | sim | Botões gravar e transmitir com estado, cenas em grade. |

### Onda 7: novos sem internet (feita)

Testada no tablet. Diferenças em relação ao original: `wordclock` fala a hora em português (sem grade de letras, como o original, que é texto); `water-intake` tem só os botões +250 e +500 ml, sem campo de quantidade livre nem som no lembrete; `meeting-timer` não tem cálculo de custo (o original também não); `focushistory` soma só passos de foco do pomodoro concluídos, sem o passo que ainda está rodando, e a zona de tempo é a do PC. O histórico fica em `SharedPreferences` (`focus-history`).

| Widget | Fonte | O que fazer |
|---|---|---|
| `wordclock` | `time.js:389` | Grade de letras com as palavras da hora acesas. Bare. |
| `breathe` | `time.js:253` | Círculo que cresce e encolhe; usar `postInvalidateDelayed`, parar fora da tela. |
| `quote` | `time.js:308` | Citação do dia de uma lista local, com aspas grandes. |
| `water-intake` | `time.js:171` | Total, meta, barra e botões rápidos; salvar em `SharedPreferences`. |
| `meeting-timer` | `controls.js:823` | Tempo de reunião e custo estimado. |
| `focushistory` | `basic.js:1457` | Barras dos últimos 7 dias de foco do pomodoro; precisa guardar o histórico no tablet. |

### Onda 8: novos com internet (feita)

Testada no tablet: hackernews, exchange e crypto com dados reais da internet; stocks e feeds com dados falsos (`PHONEBOX_FIXTURE`), porque este PC não tem ações nem feeds configurados. A ponte busca em uma thread (`WebCache`: HN e cripto a cada 15 e 5 min, câmbio a cada hora) e manda só números. Limites: `stocks` só no modo lista (o modo gráfico ainda mostra o aviso de limitação); em tiles estreitos (menos de 260 dp) a variação em % some, como no original; abrir uma notícia no PC (`/api/feeds/open`) está ligado, mas não foi exercitado de verdade.

A ponte busca com cache (`Environment` serve de modelo), no máximo a cada 5–30 min, e manda só os números.

| Widget | Fonte | O que fazer |
|---|---|---|
| `crypto` | `web.js:148` | Lista de moedas: preço, variação colorida, sparkline (`Spark`). |
| `stocks` | `web.js:174` | Igual ao crypto, para ações. |
| `exchange` | `web.js:115` | Pares de moedas com taxa. |
| `hackernews` | `web.js:6` | Títulos e pontos; tocar abre no PC (`/api/feeds/open`). |
| `feeds` | `web.js:45` | Itens de RSS; tocar abre no PC. |
| `glucose` (novo) | `glucose.js` | Feito: ver 5.1. |

### Onda 9: ações no PC (feita)

Testada no tablet: `command` (saída do comando; um toque executa agora), `rules` (as ativas primeiro; o botão pausa e retoma as regras no agente, confirmado), `chargecare` (bateria do tablet com a faixa da proteção de carga do PC), `pcswitch` (mostra só este PC: o tablet fala por USB com um computador) e `apps` (só um aviso, porque o agente lista apps apenas no macOS). Regras e faixa de carga foram vistas com dados falsos (`PHONEBOX_FIXTURE`), pois este PC não tem regras.

`app-console` (feito depois): botões das teclas do perfil do app em foco e um botão giratório (a cada 24 graus de giro vai um clique, até 5 por envio; um toque no centro aperta). A ponte só repassa teclas se o widget tem "Enviar teclas ao computador" ligado e a tecla é do perfil atual. Visto no tablet com um perfil de teste; o envio real de teclas não foi exercitado, pois este PC não tem perfis de console configurados.

| Widget | Fonte | API do agente | O que fazer |
|---|---|---|---|
| `apps` | `pc.js:1635` | `/api/apps/open`, `/api/apps/icon` | Grade de apps com ícone (miniatura pela ponte) que abre no PC. |
| `command` | `basic.js:1731` | ação existente | Botão que roda um comando e mostra a saída curta. |
| `app-console` | `console.js:23` | `/api/console` | Últimas linhas de saída de um app, fonte mono. |
| `pcswitch` | `pc.js:1843` | `state` | Lista de PCs; tocar troca o PC ativo. |
| `rules` | `pc.js:1990` | `state` | Lista de regras com interruptor. |
| `chargecare` | `pc.js:2019` | `tick` + bateria | Faixa de carga ideal do notebook ou do tablet. |

### Onda 10: integrações (feita)

Testada no tablet com dados falsos (`PHONEBOX_FIXTURE`), pois este PC não tem llama-swap, Discord, Steam nem música tocando. Diferenças em relação ao original: `lyrics` não muda a posição ao tocar numa linha; `spectrum` recebe quadros por um canal rápido da ponte (cerca de 5 por segundo, não medido no USB real); `discord` mostra servidores e canais em lista, sem avatares, favoritos, chat nem tela compartilhada; `discord-bar` não tem os botões Tela e Chat; `steam` e `steam-activity` mostram iniciais coloridas no lugar das fotos; `steam-library` é uma lista (sem capas) e só abre jogos da Steam; `hadash` mostra um aviso, porque o original é uma página web que o tablet não abre (use o widget `ha`); `guba` mostra a lista de posts. Nada disso foi testado com os serviços de verdade.

### Onda 10: integrações (detalhe original)

| Widget | Fonte | O que fazer |
|---|---|---|
| `lyrics` | `lyrics.js:54` | Linha atual em destaque, anterior e próxima apagadas; depende de `media.posMs`. |
| `spectrum` | `spectrum.js:78` | Barras de áudio; a ponte manda no máximo cerca de 5 quadros por segundo, com poucos valores. |
| `discord`, `discord-bar` | `pc.js:808`, `692` | Canal de voz e botões de mudo e surdo; avatares como miniaturas. |
| `steam`, `steam-activity`, `steam-library` | `pc.js:1379`, `1425`, `steam-library.js:110` | Amigos online, jogo atual, biblioteca com capas pequenas e "abrir" (`/api/steam/launch`). |
| `llama-swap` | `basic.js:897` | Modelos carregados e pedidos em andamento; a ponte precisa buscar `/api/llamaswap`. |
| `guba` | `web.js:450` | Ler a fonte antes de planejar. |
| `hadash` | `pc.js:141` | Painel do Home Assistant em grade. |

### Onda 11: imagens (feita)

Testada no tablet: `image` com uma foto da internet (a ponte baixa, reduz para JPEG de até 70 KB e manda) e `photos` com uma foto de teste (a ponte escolhe a próxima foto da lista do agente a cada N segundos). A pasta de fotos não está configurada neste PC; o sorteio e a troca foram vistos só nos testes da ponte. `camera` e `dictate` mostram um aviso de que não existem no Android 2.3. Sem Pillow na ponte, as imagens não aparecem.

| Widget | Fonte | O que fazer |
|---|---|---|
| `image` | `web.js:490` | A ponte baixa, reduz para o tamanho da célula e manda em base64 só quando muda (como `mediaArt`). |
| `photos` | `photos.js:8` | Igual, com troca a cada N segundos e cache no tablet. |

### Fora

`camera` (`camera.js:16`) e `dictate` (`dictate.js:24`) ficam fora: o Android 2.3 não tem as APIs de câmera e voz que o original usa. Mostrar uma mensagem clara no card.

## 7. Lista de aceite de cada widget

Um widget só está pronto quando:

1. O desenho segue o CSS do original: tamanhos, cores (`style.css :root`), fontes, alinhamento e espaços.
2. Fica certo em um card pequeno e em um card grande, sem cortar texto e sem barra de rolagem visível.
3. Respeita as cores da página (`palette`), o tema (`display.theme`), o estilo de superfície (`appearance.style`) e a escala de fonte.
4. Mostra um estado vazio legível ("Carregando...", "Indisponível") quando não há dados.
5. As opções do editor funcionam; as que não funcionam ficam em `compatibility()` com o ⚠.
6. Não pesa: nada de laço de desenho contínuo, e os dados só chegam quando o widget está visível.
7. CI verde, testes da ponte passando e um teste novo para cada função nova da ponte.
8. Print do tablet (`tablet_viewer.py`) comparado lado a lado com o preview **Both**.
9. `docs/visual-original.md` e este plano atualizados, com o commit na tabela 5.1.

## 8. Dividir o `LayoutPanel.java`

Primeira parte feita em `98fee73`: as views sem estado do painel saíram para arquivos próprios, um por classe, como o `MoonDisc.java`: `Ring.java`, `Bar.java`, `Spark.java`, `FlowRow.java`, `MonthGrid.java` e `SunArc.java`. O `LayoutPanel.java` caiu de 1.858 para 1.756 linhas. Home, System 2 e Weather & sky foram conferidos no tablet sem diferença.

Segunda parte, ainda por fazer. Os métodos `render*` continuam dentro do `Card`, porque usam os campos dele e do painel. Para tirá-los de lá sem mudar comportamento:

1. Tornar o `Card` uma classe do pacote (`Card.java`) que recebe o `LayoutPanel`, ou passar o `Card` como parâmetro.
2. Mover as famílias: clima e céu (`initSky`, `renderSky`, `renderForecast`, `renderSun`, `renderAir`, `renderCalendar`) para `SkyWidgets.java`; métricas (`renderStat`, `renderChart`, `renderMeters`, `renderGauge`, `metricParts`) para `PcWidgets.java`; cotas (`renderQuotas`, `renderQuotaRing`, `pace`) para `QuotaWidgets.java`.
3. Manter o `Card` como dono da moldura e dos campos compartilhados.
4. Compilar no CI e conferir Home, System, Weather & sky e World no tablet antes e depois.

## 9. Riscos e decisões já tomadas

- Testes que precisam do APK vão para uma branch temporária (`test/<nome>`), porque só o CI tem a chave de assinatura. Depois do aceite, a branch entra na `legacy-android-2-3` por fast-forward e é apagada.
- O CPU/RAM de `stat`, `chart` e `meters` abre a lista de processos. A ponte só busca processos por 30 s depois da ação `procs`; a lista aberta pede de novo a cada 20 s.

- A previsão usa linhas quando o widget é mais alto que 0,9 da largura, medido na célula do preview (68 × 56 px). Se o preview mudar, revisar `renderForecast`.
- O histórico guarda 90 pontos e só aceita um ponto por `pc.seq`. Valores vazios viram 0, como no original.
- O relógio, o relógio analógico e a mídia seguem o original sem a barra de título; o ⚠ do relógio vai para a linha de status.
- A barra superior foi trocada por uma linha de páginas embaixo (‹, bolinhas, ›, grade). O texto "USB conectado" só aparece quando há problema.
- O tablet mostra "Semana N" cortado em cards de 3 colunas; aceito.
- O visualizador mostra uma imagem a cada ~0,8 s; não é vídeo. O `scrcpy` exige Android 5.
- A chave de assinatura do APK (`C:\projetos\phonebox-runtime\legacy-signing.jks`) e os segredos `PHONEBOX_LEGACY_KEYSTORE` e `PHONEBOX_LEGACY_PASSWORD` do GitHub não podem ser perdidos; sem eles o tablet não aceita atualizações do app.
