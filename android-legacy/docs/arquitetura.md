# Arquitetura do PhoneBox Legacy (Android 2.3)

[Voltar ao README](../README.md)

Este documento explica como o cliente para Android 2.3 funciona, para quem abre o projeto pela primeira vez. O PhoneBox original roda o painel num WebView moderno. O Android 2.3 não consegue fazer isso, então este cliente desenha cada página com views nativas Java e recebe do PC só a configuração e os dados.

## Visão geral

```mermaid
flowchart LR
  subgraph PC["PC (Windows)"]
    Agent["Agente PhoneBox<br/>(.NET, porta 8765)"]
    Editor["Editor web<br/>settings.html"]
    Bridge["Ponte<br/>bridge.py"]
    Original["original_panel.py<br/>(Playwright, opcional)"]
    Web(("APIs públicas<br/>Open-Meteo, CoinGecko,<br/>Frankfurter, HN"))
  end
  subgraph Tablet["Tablet Android 2.3"]
    App["MainActivity<br/>(socket 127.0.0.1:18765)"]
    Layout["LayoutPanel + Card<br/>(páginas nativas)"]
    Remote["RemotePanel<br/>(painel original em imagens)"]
  end
  Editor -->|salva config| Agent
  Bridge -->|"HTTP /api/*"| Agent
  Bridge -->|HTTPS| Web
  Bridge --> Original
  Original -->|"abre o painel"| Agent
  Bridge <-->|"USB: adb forward tcp:18765<br/>JSON + HMAC-SHA256"| App
  App --> Layout
  App --> Remote
```

| Parte | Onde | Função |
| --- | --- | --- |
| Agente PhoneBox | `agent/PhoneBox.Agent/` | Lê o sistema do PC, guarda a configuração e executa atalhos. É o mesmo agente do app oficial. |
| Editor web | `agent/PhoneBox.Agent/settings.html` | Monta páginas e widgets. O catálogo de widgets está em `agent/PhoneBox.Agent/widgets.json`. |
| Painel web original | `android/app/src/main/assets/www/` | Painel do app oficial. Serve de referência visual para o tablet e de prévia no editor. |
| Ponte | `android-legacy/bridge.py` | Roda no PC. Junta dados do agente e da internet, envia ao tablet e repassa os comandos do tablet ao agente. |
| Painel original transmitido | `android-legacy/original_panel.py` | Opcional. Abre o painel web num navegador isolado (Playwright com Edge ou Chrome) e envia imagens ao tablet. |
| App do tablet | `android-legacy/app/src/main/java/net/oxog/phonebox/legacy/` | Desenha as páginas, guarda o último layout e envia toques e comandos. |
| Visor do tablet | `android-legacy/tools/tablet_viewer.py` | Ferramenta de desenvolvimento. Mostra e toca a tela do tablet pelo navegador do PC (`127.0.0.1:8790`). |

O tablet nunca fala com o agente nem com a internet. Tudo passa pela ponte.

## Conexão e segurança

1. Na primeira abertura, o app cria uma chave aleatória de 16 bytes e a salva em `SharedPreferences("legacy")`. O botão **Código** mostra essa chave em hexadecimal.
2. O usuário digita o código na ponte (`getpass`). O código não passa pelo USB.
3. A ponte roda `adb forward tcp:18765 tcp:18765`. O app escuta só em `127.0.0.1:18765`.
4. Cada troca segue o desafio abaixo. Os dois lados assinam com HMAC-SHA256 sobre `papel:nonce:dados`, com papel `host` ou `tablet`.

```mermaid
sequenceDiagram
  participant B as Ponte
  participant T as Tablet
  T->>B: nonce (32 hex)
  B->>T: {data, mac(host)}
  T->>B: {data, mac(tablet)}
  Note over B,T: no protocolo 2 a mesma conexão repete o ciclo
```

A resposta do tablet traz: `command` (fila de ações), `page` (página visível), `stacks` (filho ativo de cada Stack), `layoutRevision`, `viewer` (`native` ou `original`), `width`, `height`, `locale`, `protocol` e `instanceId`.

A ponte só executa comandos para atalhos e controles presentes no último retrato do agente (`execute()` em `bridge.py`). Encerrar processos exige a permissão do widget e confirmação no tablet.

## Laço principal da ponte

`bridge.py` tem duas linhas de execução.

| Linha | Classe ou função | O que faz |
| --- | --- | --- |
| Coleta | `SnapshotCollector` | A cada ~2 s chama o agente e monta um retrato (`snapshot`). Busca só os dados dos widgets da página visível (`visible_widgets`, `active_layout`). Se o agente cair, marca `agentOffline`. |
| USB | `main()` + `DeviceSession` | Envia o retrato ao tablet, lê a resposta e executa o comando recebido. Intervalo de 0,25 s no protocolo 2, 0,05 s em páginas com trackpad ou espectro, 2 s no protocolo 1. |

Regras do envio:

- O layout vem de `panel_layout()`: páginas, página inicial e parte de `display` e `codexBar`. Ele leva um `revision` (SHA-256 do JSON canônico).
- O layout só vai de novo quando o tablet informa outra `layoutRevision`.
- No protocolo 2, `native_delta()` envia só os campos que mudaram desde o último retrato entregue.
- Se o `instanceId` do tablet muda (app reiniciado), a ponte reenvia tudo.
- Notificações de `POST /api/notify` viram avisos (`result`) e ficam no histórico só enquanto a ponte roda.

Fontes de dados usadas pela ponte:

| Origem | Exemplos |
| --- | --- |
| Agente (`http://127.0.0.1:8765`) | `/api/state`, `/api/config`, `/api/media`, `/api/procs`, `/api/calendar`, `/api/controls/state`, `/api/obs`, `/api/docker`, `/api/ha/states`, `/api/mqtt/status`, `/api/spectrum`, `/api/photos`, `/api/widget/…`, `/api/push/…`, `/api/run/…` |
| Internet, pela ponte | Open-Meteo (clima e ar), CoinGecko, Frankfurter, Hacker News, feeds e letras |
| Locais | Fusos via `zoneinfo` + `tzdata`. Capas e imagens reduzidas a JPEG com Pillow (`fit_jpeg`). |

Cada widget com dados próprios tem uma função `*_view` ou `*_load` em `bridge.py` (por exemplo `stocks_view`, `lyrics_data`, `console_view`). Elas cortam e limitam o que vai ao tablet.

`PHONEBOX_FIXTURE` aponta para um JSON que substitui partes do retrato (`apply_fixture`). Serve para testar widgets no tablet sem o serviço real.

## App do tablet

```mermaid
flowchart TD
  MA["MainActivity<br/>socket, chave, fila de comandos, painel completo"]
  LP["LayoutPanel<br/>páginas, grade, navegação, cache"]
  RP["RemotePanel<br/>imagens do painel original"]
  C["Card<br/>um widget"]
  V["Views próprias<br/>Ring, Bar, Spark, SunArc, MonthGrid, ..."]
  H["LegacyHtmlWidget<br/>widget Custom HTML"]
  MA --> LP
  MA --> RP
  LP -->|Grid| C
  C --> V
  C --> H
```

- `MainActivity` cria a chave, abre o socket numa thread e chama `render(payload)` na thread da interface. Também tem o **Painel completo** nativo (processos, áudio, notas e tarefas locais) e a fábrica de botões `actionButton`.
- `LayoutPanel` recebe o layout, monta a página escolhida numa `Grid` e chama `tick()` em cada card a cada segundo. Guarda em `SharedPreferences("legacy")` o último layout (`cachedLayout`) e a página atual. Assim a última tela aparece mesmo sem conexão.
- `LayoutPanel.compatibility()` lista as opções que o tablet entende por tipo de widget. Opções fora da lista viram um ícone de aviso no título do card.
- `RemotePanel` aparece quando o usuário pede o painel original. A ponte liga `original_panel.py`, que envia quadros e recebe toques validados.

### A cadeia de classes `Card`

Um widget é um `Card`. O construtor monta a view, `refresh()` (em `CardPc`) escolhe o `render*` do tipo com os dados novos e `tick()` (em `CardMedia`) redesenha por tempo. O código está dividido por tema numa cadeia de herança, para manter cada arquivo pequeno:

```mermaid
flowchart LR
  CardBase --> CardTime --> CardSky --> CardQuota --> CardMedia --> CardPc --> CardWeb --> CardIntegrations --> Card
```

| Classe | Widgets |
| --- | --- |
| `CardBase` | Estado comum e declarações usadas por toda a cadeia |
| `CardTime` | Timer, pomodoro, cronômetro, contador, checklist, nota, rótulo, Stack |
| `CardSky` | Clima, previsão, sol, ar, calendário, relógio mundial, medidor, bateria |
| `CardQuota` | Cotas, contagem regressiva, progresso, baterias, top processos, Vikunja, sessões, GitHub |
| `CardMedia` | Volume, agenda, próximo evento, relógio, mídia, glicose, `tick()` |
| `CardPc` | Estatísticas, gráfico, GPU, medidores, processos, áudio, OBS, rádio, deck, atalhos, `refresh()` |
| `CardWeb` | Inbox, push, Docker, Home Assistant, MQTT, relógio por extenso, água, reunião, foco, Hacker News, câmbio, cripto, ações, feeds, apps, comando, regras |
| `CardIntegrations` | llama-swap, letras, espectro, Discord, Steam, guba, hadash, imagem, fotos, app-console |
| `Card` | Construtor: fundo, título, aviso de compatibilidade e montagem inicial |

Estado local de widgets (timer, contador, água, feeds lidos) fica em `SharedPreferences("widgets")`.

Restrições do Android 2.3 (API 10): Java 8 sem bibliotecas, sem animações, sem desfoque. Listas e detalhes novos do painel usam a folha própria do app (`LayoutPanel.sheet()`, um `PopupWindow`), não `AlertDialog`. Ícones vêm da fonte Lucide em `app/src/main/assets/lucide/` (veja [lucide.md](lucide.md)).

## Como um widget chega ao tablet

1. O widget existe no catálogo `agent/PhoneBox.Agent/widgets.json` e no painel web (`android/app/src/main/assets/www/widgets/`).
2. O usuário o coloca numa página no editor. O agente salva a config.
3. A ponte lê `/api/config`, monta o layout e, se o widget estiver visível, busca os dados dele.
4. O tablet recebe o layout e os dados. `LayoutPanel` cria o `Card` e o card lê seus campos do payload.
5. Um toque vira um texto na fila (`queue`, por exemplo `action:{...}`). A ponte o lê na próxima troca e chama o agente.

Para adaptar um widget novo, normalmente é preciso mexer em:

| Arquivo | Mudança |
| --- | --- |
| `android-legacy/bridge.py` | Buscar e reduzir os dados (`*_view`), e aceitar as ações em `execute()` |
| `android-legacy/test_bridge.py` | Testes da função nova |
| Classe certa da cadeia `Card*` | Desenhar o widget |
| `LayoutPanel.compatibility()` | Opções suportadas |
| Traduções do painel (23 idiomas) | Textos novos. Rode `node tools/check-i18n.cjs` antes do push. |

O plano das ondas de migração está em [plano-migracao-widgets.md](plano-migracao-widgets.md).

## Build, testes e CI

| O quê | Comando ou workflow |
| --- | --- |
| APK | `android/gradlew -p android-legacy assembleDebug lintDebug` |
| Testes da ponte | `python -m unittest -v test_bridge.py test_original_panel.py` (na pasta `android-legacy`) |
| CI do APK | `.github/workflows/legacy-android.yml`: roda em mudanças em `android-legacy/**`, assina com `PHONEBOX_LEGACY_KEYSTORE` e `PHONEBOX_LEGACY_PASSWORD` e publica o artefato `phonebox-android-2.3` |
| CI do agente | `.github/workflows/legacy-agent.yml`: gera `phonebox-legacy-agent-win-x64` quando mudam o agente ou o painel web |
| Testes de interface | `tools/ui-tests/` (Playwright), em 4 partes no CI |

Fluxo de trabalho: mudanças para testar vão num branch de teste, o CI gera o APK assinado, o teste é no tablet, e o merge em `legacy-android-2-3` acontece depois.

## Outros documentos

| Documento | Assunto |
| --- | --- |
| [visual-original.md](visual-original.md) | Como o tablet copia o visual do painel original |
| [cores-por-pagina.md](cores-por-pagina.md) | Cores por página |
| [usabilidade.md](usabilidade.md) | Toque, feedback e bloqueio de envio |
| [lucide.md](lucide.md) | Ícones Lucide |
| [plano-ferramenta-web.md](plano-ferramenta-web.md) | Melhorias do editor web |
| [plano-app-console.md](plano-app-console.md) | Widget app-console |
| [plano-widget-vikunja.md](plano-widget-vikunja.md) | Widget Vikunja |
| [plano-traducao-tablet.md](plano-traducao-tablet.md) | Tradução do painel do tablet |
