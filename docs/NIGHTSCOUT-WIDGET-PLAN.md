# Plano: widget de glicose com o Nightscout

Este documento planeja a integração do PhoneBox com o **Nightscout**. Existe um plano irmão para o Lumose em `docs/LUMOSE-WIDGET-PLAN.md`. Os dois planos usam o **mesmo widget**, chamado `glucose`, com o mesmo layout. A única diferença é a fonte dos dados. Nada foi programado ainda.

## O que é o Nightscout

O [Nightscout](https://nightscout.github.io/) é um servidor aberto e auto-hospedado. Ele guarda as leituras do sensor contínuo de glicose (CGM), a insulina, os carboidratos e o estado da bomba e do loop. Quase todo app de diabetes (xDrip+, AAPS, Loop, Trio, Juggluco) envia dados para ele. A API é REST.

## Dados: o que o Nightscout fornece

A tabela compara com o Lumose para mostrar o que o layout comum cobre.

| Dado | Nightscout | Lumose | Linha do layout |
|---|---|---|---|
| Valor atual, hora da leitura | sim | sim | comum |
| Tendência (seta) | sim | sim | comum |
| Variação desde a leitura anterior | sim | calculada pelo agente | comum |
| Histórico de 3 h | sim | sim | comum |
| Faixa alvo | sim | sim | comum |
| Tempo na faixa (24 h) | calculado pelo agente | sim | comum |
| IOB (insulina ativa) | sim | sim | comum |
| COB (carboidrato ativo) | sim | sim | comum |
| Reservatório e bateria da bomba | sim | sim | comum |
| Estado do loop | sim | sim | comum |
| Idade do sensor e da cânula | sim | não | só Nightscout |
| Resumo diário de IA | não | sim | só Lumose |

Uma linha que a fonte não fornece fica vazia (`null`), e o widget a esconde. Por isso um layout só atende às duas fontes.

## Chamadas à API

Autenticação: `?token=` com um *access token* de papel `readable`, criado em Admin Tools › Subjects. O plano **não** aceita o `API_SECRET`, porque ele dá escrita total no servidor.

| Dado | Chamada |
|---|---|
| Leituras das últimas 24 h | `GET /api/v1/entries/sgv.json?count=288&token=...` |
| Variação, tendência, IOB, COB, bomba, loop, idades | `GET /api/v2/properties/bgnow,delta,direction,iob,cob,pump,loop,sage,cage?token=...` |
| Faixa alvo e unidade do servidor | `GET /api/v1/status.json?token=...` (`settings.thresholds`, `settings.units`) |

- As 288 leituras (24 h com uma a cada 5 min) servem para o histórico de 3 h e para o agente calcular o tempo na faixa.
- `direction` já vem com os nomes que o widget usa: `DoubleUp`, `SingleUp`, `FortyFiveUp`, `Flat`, `FortyFiveDown`, `SingleDown`, `DoubleDown`, `NOT COMPUTABLE`.
- Os plugins `pump`, `loop`, `sage` e `cage` só respondem se estiverem ligados no servidor (`ENABLE`). Se faltarem, os campos ficam `null`.

## Layout (igual nos dois planos)

| Tamanho | Conteúdo |
|---|---|
| Pequeno (1x1, 2x1) | Valor, seta, variação, idade da leitura ("há 3 min") |
| Médio (2x2 a 4x2) | O pequeno, mais o gráfico do período escolhido com a faixa alvo pintada |
| Grande (4x3 ou maior) | O médio, mais uma linha de chips: IOB, COB, tempo na faixa, reservatório, bateria, loop. Depois, a linha só da fonte: idade do sensor e da cânula (Nightscout) ou resumo diário (Lumose) |

| Faixa | Cor |
|---|---|
| Abaixo do alvo (padrão 70 mg/dL) | vermelho |
| Dentro do alvo | verde |
| Acima do alvo (padrão 180 mg/dL) | âmbar |
| Leitura com mais de 15 min | cinza, com a idade em destaque |

Opções do widget: `title`, `units` (mg/dL ou mmol/L), `low`, `high`, `hours` (1 a 6), `showExtras`. O widget só mostra dados. Ele não dispara alarmes e não sugere doses.

## Arquitetura

Segue o widget **Agenda**: o segredo fica no PC e o telefone só recebe os dados prontos.

```
Nightscout  --HTTPS-->  agente no PC (GlucoseMonitor + NightscoutSource)  --/api/glucose-->  telefone e tablet legado
```

O formato de `/api/glucose` é o mesmo para as duas fontes:

```json
{
  "source": "nightscout",
  "now": { "value": 128, "time": 1796000000000, "direction": "FortyFiveUp", "delta": 6 },
  "history": [ { "t": 1795989200000, "v": 110 } ],
  "targets": { "low": 70, "high": 180 },
  "timeInRange": { "low": 4.1, "in": 78.5, "high": 17.4 },
  "iob": 1.35, "cob": 12,
  "pump": { "reservoir": 84.5, "battery": 62 },
  "loop": "looping",
  "extras": { "sensorAge": "6d 3h", "cannulaAge": "1d 20h" },
  "updated": 1796000030000,
  "errors": []
}
```

Valores sempre em mg/dL. O widget converte para mmol/L (divide por 18) se a opção pedir.

## Arquivos que mudam

A parte **comum** é feita pelo primeiro plano a ser executado. O segundo plano só adiciona a sua fonte.

| Parte | Arquivo | Comum ou Nightscout |
|---|---|---|
| Configuração | `agent/PhoneBox.Agent/Config.cs`: `GlucoseConfig` com `Source`, `NightscoutUrl`, `NightscoutToken` (o token não vai ao telefone, como o do Home Assistant) | comum + Nightscout |
| Coleta | `agent/PhoneBox.Agent/GlucoseMonitor.cs` (novo): `BackgroundService` no molde de `CalendarMonitor.cs`, laço de 60 s, `Wake` para recarregar | comum |
| Fonte | `agent/PhoneBox.Agent/NightscoutSource.cs` (novo): as três chamadas, cálculo da variação e do tempo na faixa | Nightscout |
| Rota | `agent/PhoneBox.Agent/Program.cs`: `AddMonitor<GlucoseMonitor>` e `MapGet("/api/glucose")` | comum |
| Rede | `agent/PhoneBox.Agent/Lan.cs`: liberar `/api/glucose`, como `/api/calendar` | comum |
| Testes | `agent/PhoneBox.Agent.Tests/NightscoutSourceTests.cs` (novo): JSON de exemplo, plugins ausentes, leitura velha, token fora do log | Nightscout |
| Catálogo | `agent/PhoneBox.Agent/widgets.json`: entrada `glucose` (categoria `Personal`) | comum |
| Configurações | Seção "Glucose" na tela do agente: fonte, URL, token, botão "Testar" | comum + Nightscout |
| Widget web | `android/app/src/main/assets/www/widgets/pc.js`: `W.glucose` no molde de `W.agenda` | comum |
| Textos | `android/app/src/main/assets/www/i18n.js`: inglês e pt-BR | comum |
| Tablet legado | `android-legacy/bridge.py`: `wants({"glucose"})` e `parse_glucose`; `android-legacy/test_bridge.py`: teste | comum |
| Desenho no tablet | `android-legacy/app/src/main/java/net/oxog/phonebox/legacy/LayoutPanel.java`: `type.equals("glucose")` | comum |
| Documentação | `docs/GLUCOSE.md` (novo) e `PRIVACY.md` | comum + Nightscout |

## Situação da implementação

Agente, configuração, widget web, ponte e renderizador Android legado implementados na branch `feature/nightscout-glucose`. Os testes usam exclusivamente respostas simuladas. Uma demonstração separada foi exibida no tablet; o aplicativo original ainda não foi atualizado, pois a assinatura local é diferente e o GitHub Actions recusou executar o workflow. Uma instância real também não foi validada. Veja [GLUCOSE.md](GLUCOSE.md) para configuração, bloqueio de instalação, privacidade e limitações.

## Etapas

1. **Verificar a API.** Com um Nightscout de teste, criar o token `readable` e chamar as três rotas. Guardar as respostas como JSON de exemplo para os testes.
2. **Agente.** `GlucoseConfig`, `GlucoseMonitor`, `NightscoutSource`, rota, `Lan.cs` e testes. Rodar só os testes novos.
3. **Configurações.** Seção "Glucose" com "Testar", que mostra o valor lido ou o erro.
4. **Widget web.** Catálogo, `W.glucose`, textos. Conferir na pré-visualização ao vivo nos três tamanhos.
5. **Tablet legado.** `bridge.py`, teste, `LayoutPanel.java`. Em um branch de teste, com o APK do CI instalado no tablet e comparado com a pré-visualização. Juntar em `legacy-android-2-3` só com a sua aprovação.
6. **Documentação.** `docs/GLUCOSE.md` e `PRIVACY.md`.

## Segurança e privacidade

- Glicose é dado de saúde. O token fica só no PC, mascarado nos logs, e nunca vai ao telefone.
- URL só `https://`, com exceção de endereço da rede local (`192.168.x.x`, `10.x.x.x`, `*.local`).
- Resposta limitada a 1 MB e tempo limite de 20 s, como o `WidgetFeedProxy`.
- Só leitura: token de papel `readable`.

## Soluções existentes consultadas

- As telas de relógio do próprio Nightscout (`/clock/clock`, `/clock/bgclock`) são a referência visual do tamanho pequeno.
- [Nightscout.Net](https://github.com/legoandmars/Nightscout.Net) mostra a API v1 em .NET. Não vale a dependência para três chamadas GET.

## Fora do escopo

- Alarmes sonoros e regras do `RuleEngine`.
- Enviar dados ao Nightscout.
- Várias pessoas no mesmo widget.
