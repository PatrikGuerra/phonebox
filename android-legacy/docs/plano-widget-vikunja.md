# Plano: widget do Vikunja

O [Vikunja](https://vikunja.io) é um app de tarefas que você mesmo hospeda. Este plano descreve um widget do PhoneBox que mostra as tarefas abertas do Vikunja e, se você permitir, marca uma tarefa como feita pelo tablet.

Hoje o PhoneBox não tem nada do Vikunja.

**Estado (30/11/2026):** as 3 fases estão feitas na branch `legacy-android-2-3`. Decisões tomadas sem resposta às dúvidas abaixo: aceita Vikunja 1.0 e mais antigo (cai para `tasks/all`), rede local ou internet, mostra todas as tarefas por padrão, e marcar feita fica desligado até ligar a opção `control` no widget. Testado com um servidor Vikunja falso (`/api/v1/tasks`, `/projects`, `/tasks/{id}`), na prévia web e no tablet. Falta testar com um Vikunja de verdade. As traduções existem só em inglês e pt-BR; o teste `i18n-coverage.spec.js` vai pedir os outros idiomas.

## O que já existe e serve de base

| Parte | Modelo no PhoneBox | Por quê |
| --- | --- | --- |
| Endereço + token no PC | `HomeAssistantConfig` em `agent/PhoneBox.Agent/Config.cs` | mesmo formato: URL do servidor e um token |
| Token que não volta para a tela | `MqttConfig.Redact` em `agent/PhoneBox.Agent/MqttConfig.cs` | a senha do MQTT é só de escrita |
| Busca em segundo plano | `FeedMonitor` em `agent/PhoneBox.Agent/FeedMonitor.cs` | só busca quando uma página ligada mostra o widget |
| Ação pelo tablet com trava | `/api/feeds/open` e a opção `open` do widget Feeds | ação desligada por padrão, ligada por widget |
| Widget web | `W.feeds` em `android/app/src/main/assets/www/widgets/web.js` | lista com toque |
| Tablet legado | `agenda` em `android-legacy/bridge.py` e `LayoutPanel.java` | lista simples de itens com data |

Solução pronta lá fora: o [Homepage](https://github.com/gethomepage/homepage/blob/dev/src/widgets/vikunja/widget.js) tem um widget do Vikunja. Ele lê `tasks/all?filter=done%3Dfalse&sort_by=due_date` (Vikunja antes da 1.0) e `tasks?filter=done%3Dfalse&sort_by=due_date` (Vikunja 1.0 em diante). A [discussão #6232](https://github.com/gethomepage/homepage/discussions/6232) mostra que a 1.0 quebrou o caminho antigo. O PhoneBox deve tentar o novo e cair no antigo.

## API do Vikunja usada

Todas com `Authorization: Bearer <token>`. O token é criado em Vikunja › Configurações › Tokens de API.

| Uso | Chamada |
| --- | --- |
| Tarefas abertas | `GET {url}/api/v1/tasks?filter=done%3Dfalse&sort_by=due_date&order_by=asc&per_page=100` |
| Mesma coisa, Vikunja < 1.0 | `GET {url}/api/v1/tasks/all?...` (se a primeira der 404) |
| Nome dos projetos | `GET {url}/api/v1/projects` |
| Marcar feita (fase 3) | `POST {url}/api/v1/tasks/{id}` com a tarefa inteira e `done: true` |

Data vazia no Vikunja vem como `0001-01-01T00:00:00Z`. Ela vira "sem prazo".

O `POST` de update grava a tarefa inteira. Mandar só `{"done": true}` pode apagar outros campos. Por isso o agente lê a tarefa (`GET /tasks/{id}`), troca `done` e manda de volta.

## Desenho

```
Vikunja (rede local) -> VikunjaMonitor (PC) -> GET /api/vikunja -> widget web / bridge.py -> tablet
                                            <- POST /api/vikunja/done?id=  (só com a opção ligada)
```

A URL e o token ficam no PC. O tablet só recebe título, projeto, prazo, prioridade e progresso.

### Agente (C#, `agent/PhoneBox.Agent`)

1. `Config.cs`: `AgentConfig.Vikunja` do tipo `VikunjaConfig { Url, Token }`. Normalizar como o Home Assistant (trim, sem `/` no fim).
2. Token só de escrita: `/api/settings` devolve `tokenSet: true` em vez do token. Salvar sem token mantém o antigo. Copiar o jeito do `MqttConfig.Redact` e `KeepPassword`.
3. `VikunjaMonitor.cs` (novo, `BackgroundService`):
   - busca a cada 5 minutos, só se uma página ligada mostra um widget `vikunja`;
   - também busca logo após mudar a config e em `/api/refresh`;
   - aceita endereço da rede local (o Vikunja costuma estar em casa), como o Home Assistant;
   - timeout de 15 s; erro guarda a última lista boa;
   - mensagens de erro passam por um `Redact` que tira o token, como `SteamMonitor.Redact`;
   - no máximo 100 tarefas.
   - Snapshot: `{ tasks: [{ id, title, project, due, priority, percentDone }], updated, error, canDone }`.
4. `Program.cs`: `AddMonitor<VikunjaMonitor>`, `GET /api/vikunja` e (fase 3) `POST /api/vikunja/done`.
5. `Lan.cs`: liberar `/api/vikunja` na lista de rotas do painel, como `/api/feeds`.
6. `widgets.json`: entrada `vikunja`, categoria "Web & data", tamanho 4×3, mínimo 2×2. Opções:
   - `title` (texto, padrão "Vikunja");
   - `project` (texto, nome ou id; vazio = todos);
   - `due` (lista: todas, atrasadas, hoje, próximos 7 dias);
   - `limit` (número, padrão 20);
   - `control` (bool, padrão `false`): "Marcar tarefas como feitas pelo telefone".

### Página de configurações (`agent/PhoneBox.Agent/settings.html`)

Um cartão "Vikunja" perto de "Calendars": campo URL, campo token (tipo senha, mostra "salvo" quando `tokenSet`) e botão "Testar". O teste chama uma rota local `POST /api/vikunja/test` que só a página do PC pode usar.

### Widget web (`android/app/src/main/assets/www`)

- `widgets/web.js`: `W.vikunja`, copiando o `W.feeds`. Cada linha: bolinha da prioridade, título, projeto e prazo em tempo relativo. Atrasada em vermelho.
- Toque numa tarefa com `control` ligado: confirma e chama `/api/vikunja/done`.
- `main.js`: ícone `vikunja: '✅'` (ou outro) na tabela de ícones.
- Textos `w.vikunja.*` em `locale-*.js`. Pelo menos inglês e pt-BR. Conferir se os outros idiomas caem para o inglês sozinhos.
- `tools/pages/demo.js`: resposta falsa de `/api/vikunja` para a prévia web.

### Tablet legado (`android-legacy`)

- `bridge.py`: `optional("/api/vikunja", {})` só se `wants({"vikunja"})`. Cortar para 40 tarefas e campos curtos, como `calendar_events`.
- `LayoutPanel.java`: opções aceitas `,title,project,due,limit,control,`; `initVikunja` e `renderVikunja` no estilo da `agenda`.
- Fase 3: toque manda a ação pelo canal que o bridge já usa para ações.

## Fases

| Fase | Entrega | Pronto quando |
| --- | --- | --- |
| 1 | Agente + configurações + widget web, só leitura | prévia web e tablet novo mostram as tarefas |
| 2 | Tablet legado, só leitura | build do CI no ramo de teste, print no tablet |
| 3 | Marcar como feita (web e legado) | tarefa some da lista e aparece feita no Vikunja |

Seguindo o costume do projeto: cada fase num ramo de teste, build no CI, teste no tablet, e só depois merge em `legacy-android-2-3`.

## Testes

- `agent/PhoneBox.Agent.Tests/VikunjaTests.cs`: leitura do JSON (data vazia, prioridade), queda para `tasks/all` no 404, nada buscado sem widget, token fora das mensagens de erro e de `/api/settings`, `done` recusado sem a opção `control`.
- `android-legacy/test_bridge.py`: `/api/vikunja` só é chamado com o widget na página; corte para 40.
- `tools/ui-tests`: o widget mostra a lista do demo.

## Dúvidas para você

1. Qual versão do Vikunja você usa (1.0 ou mais antiga)?
2. O Vikunja está na rede local ou na internet (HTTPS)?
3. Quais tarefas mostrar por padrão: todas, ou só com prazo perto?
4. Quer a fase 3 (marcar feita pelo tablet), ou só leitura basta?

## Riscos

- O token dá acesso às suas tarefas. Ele fica só no PC e some das respostas e dos logs.
- O update do Vikunja grava a tarefa inteira. Ler antes de gravar evita apagar campos.
- A API mudou na 1.0 e pode mudar de novo. A queda para `tasks/all` cobre só a mudança conhecida.
