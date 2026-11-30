# Plano: widget de glicose (Nightscout e Lumose)

Este documento planeja um widget novo do PhoneBox que mostra a glicose de um sensor contínuo (CGM). O widget lê os dados de uma de duas fontes: o **Nightscout** ou o **Lumose**. Nada foi programado ainda.

## O que são as duas fontes

- **Nightscout** ([docs](https://nightscout.github.io/)): servidor aberto e auto-hospedado que guarda as leituras do CGM, a insulina e os carboidratos. Quase todo app de diabetes (xDrip+, AAPS, Loop, Juggluco) envia dados para ele. A API é REST simples.
- **Lumose** ([lumose.org](https://lumose.org/), repositório [lumose-health/GlycemicGPT](https://github.com/lumose-health/GlycemicGPT), antes chamado GlycemicGPT): plataforma aberta e auto-hospedada (FastAPI + Next.js). Ela lê o CGM, a bomba de insulina ou um Nightscout já existente, e gera resumos diários com IA. Tem API REST com chaves de API.

## O que o widget mostra

| Tamanho | Conteúdo |
|---|---|
| Pequeno (1x1, 2x1) | Valor atual, seta de tendência, variação desde a leitura anterior, idade da leitura ("há 3 min") |
| Médio (2x2 a 4x2) | O pequeno, mais o gráfico das últimas 3 horas com a faixa alvo pintada |
| Grande (4x3 ou maior) | O médio, mais IOB e COB (Nightscout) ou tempo na faixa (Lumose), e a primeira linha do resumo diário do Lumose |

Regras de cor (padrão, ajustáveis nas opções):

| Faixa | Cor |
|---|---|
| Abaixo de 70 mg/dL | vermelho |
| 70 a 180 mg/dL | verde |
| Acima de 180 mg/dL | âmbar |
| Leitura com mais de 15 min | cinza, com o aviso da idade |

O widget só mostra dados. Ele não dispara alarmes e não sugere doses. Um texto curto nas opções avisa que o widget não serve para decisões de tratamento.

## Arquitetura

O desenho segue o widget **Agenda**, que já resolve o mesmo problema: um segredo (a URL do calendário) fica no PC e o telefone só recebe os dados prontos.

```
Nightscout ou Lumose  --HTTPS-->  agente no PC (GlucoseMonitor)  --/api/glucose-->  telefone (web) e tablet legado (bridge.py)
```

1. O agente busca os dados a cada 60 segundos. O CGM grava uma leitura a cada 5 minutos, então 60 s basta.
2. O agente converte as duas fontes para um formato único.
3. O telefone e o tablet só leem `/api/glucose`. O token e a chave de API nunca saem do PC.

### Formato único de `/api/glucose`

```json
{
  "source": "nightscout",
  "units": "mg/dL",
  "now": { "value": 128, "time": 1796000000000, "direction": "FortyFiveUp", "delta": 6 },
  "history": [ { "t": 1795989200000, "v": 110 } ],
  "targets": { "low": 70, "high": 180 },
  "iob": 1.35,
  "cob": 12,
  "timeInRange": null,
  "brief": null,
  "updated": 1796000030000,
  "errors": []
}
```

- `value` e `history` sempre em mg/dL. O widget converte para mmol/L (divide por 18) se a opção pedir.
- `direction` usa os nomes do Nightscout: `DoubleUp`, `SingleUp`, `FortyFiveUp`, `Flat`, `FortyFiveDown`, `SingleDown`, `DoubleDown`, `NOT COMPUTABLE`. O Lumose é mapeado para esses nomes.
- Campos que a fonte não tem ficam `null`, e o widget esconde a linha.

### Chamadas a cada fonte

**Nightscout** (API v1, autenticação por `?token=` de um *access token* com papel `readable`, criado em Admin Tools):

| Dado | Chamada |
|---|---|
| Leituras das últimas 3 h | `GET /api/v1/entries/sgv.json?count=40&token=...` |
| IOB, COB | `GET /api/v2/properties/iob,cob?token=...` |
| Faixa alvo | `GET /api/v1/status.json?token=...` (`settings.thresholds`) |

O plano não aceita o `API_SECRET` do Nightscout, porque ele dá escrita total. Só o token de leitura.

**Lumose** (cabeçalho `X-API-Key`, chave criada com o escopo `read:glucose`):

| Dado | Chamada |
|---|---|
| Leitura atual, tendência, idade | `GET /api/integrations/glucose/current` |
| Últimas 3 h | `GET /api/integrations/glucose/history` |
| Tempo na faixa | `GET /api/integrations/glucose/time-in-range` |
| Resumo diário | `GET /api/ai/briefs` (mais recente) |

## Arquivos que mudam

| Parte | Arquivo | Mudança |
|---|---|---|
| Configuração | `agent/PhoneBox.Agent/Config.cs` | Classe `GlucoseConfig`: `Source`, `NightscoutUrl`, `NightscoutToken`, `LumoseUrl`, `LumoseApiKey`. O token e a chave ficam fora do que vai ao telefone, como o token do Home Assistant |
| Coleta | `agent/PhoneBox.Agent/GlucoseMonitor.cs` (novo) | `BackgroundService` no molde do `CalendarMonitor.cs`: laço de 60 s, `Wake` para recarregar, mapeadores `FromNightscout` e `FromLumose` |
| Rota | `agent/PhoneBox.Agent/Program.cs` | `AddMonitor<GlucoseMonitor>` e `app.MapGet("/api/glucose", ...)` |
| Acesso pela rede | `agent/PhoneBox.Agent/Lan.cs` | Liberar `/api/glucose` para o telefone pareado, como `/api/calendar` |
| Testes do agente | `agent/PhoneBox.Agent.Tests/GlucoseMonitorTests.cs` (novo) | Mapeamento das duas fontes com JSON de exemplo, leitura velha, campos ausentes, token fora do log |
| Catálogo | `agent/PhoneBox.Agent/widgets.json` | Entrada `glucose` (categoria `Personal`) com opções `title`, `units` (mg/dL ou mmol/L), `low`, `high`, `hours` (1 a 6), `showBrief` |
| Tela de Configurações | página de Configurações do agente | Seção "Glucose": escolher a fonte, URL, token ou chave, botão "Testar" |
| Widget web | `android/app/src/main/assets/www/widgets/pc.js` | `W.glucose` no molde de `W.agenda`: valor, seta, gráfico SVG com a faixa alvo |
| Textos | `android/app/src/main/assets/www/i18n.js` | Textos em inglês e pt-BR. As outras línguas caem no inglês |
| Tablet legado | `android-legacy/bridge.py` | `wants({"glucose"})` busca `/api/glucose`; `parse_glucose` reduz ao que o tablet desenha |
| Testes do tablet | `android-legacy/test_bridge.py` | Teste de `parse_glucose` e de que `/api/glucose` só é pedido quando a página tem o widget |
| Desenho no tablet | `android-legacy/app/src/main/java/net/oxog/phonebox/legacy/LayoutPanel.java` | `type.equals("glucose")`, igual ao widget web nos três tamanhos |
| Documentação | `docs/GLUCOSE.md` (novo) e `PRIVACY.md` | Como ligar cada fonte; que dado de saúde passa pelo PC e não sai dele |

## Etapas

1. **Verificar o Lumose.** Subir o Lumose em Docker, criar uma chave `read:glucose` e chamar `/api/integrations/glucose/current` com `X-API-Key`. A rota usa a dependência `DiabeticOrAdminUser`, e o plano precisa confirmar que ela aceita chave de API. Se não aceitar, usar `/api/v1/glucose/stream` ou abrir uma issue no projeto.
2. **Agente.** `GlucoseConfig`, `GlucoseMonitor`, rota, `Lan.cs` e testes. Rodar só os testes novos.
3. **Configurações.** Seção "Glucose" com o botão "Testar", que mostra o valor lido ou o erro.
4. **Widget web.** `widgets.json`, `W.glucose`, textos. Conferir na pré-visualização ao vivo do editor nos três tamanhos.
5. **Tablet legado.** `bridge.py`, teste, `LayoutPanel.java`. Fazer em um branch de teste, gerar o APK no CI, instalar no tablet e comparar com a pré-visualização. Juntar em `legacy-android-2-3` só quando o usuário aprovar.
6. **Documentação.** `docs/GLUCOSE.md` e `PRIVACY.md`.

## Segurança e privacidade

- Glicose é dado de saúde. O token e a chave ficam só no PC, mascarados nos logs, e nunca vão ao telefone.
- URL só `https://`, com exceção de endereço da rede local (`192.168.x.x`, `10.x.x.x`, `*.local`), porque muita gente roda Nightscout ou Lumose em casa.
- Resposta limitada a 1 MB e tempo limite de 20 s, como o `WidgetFeedProxy`.
- Só escopos de leitura: token `readable` no Nightscout, `read:glucose` no Lumose.

## Soluções existentes consultadas

- O próprio Nightscout tem as telas de relógio (`/clock/clock`, `/clock/bgclock`), boa referência visual para o tamanho pequeno.
- [Nightscout.Net](https://github.com/legoandmars/Nightscout.Net) mostra o uso da API v1 em .NET. Não vale a dependência para três chamadas GET.
- O Lumose tem complicações para Wear OS no repositório `lumose-health/android-unofficial`, referência para o layout compacto.

## Fora do escopo

- Alarmes sonoros e regras do `RuleEngine` (por exemplo, acender uma luz com glicose baixa). Podem vir depois, mas exigem cuidado médico.
- Enviar dados para o Nightscout ou o Lumose.
- Várias pessoas no mesmo widget.

## Perguntas em aberto

1. Qual fonte você usa hoje: Nightscout, Lumose ou as duas?
2. Unidade: mg/dL ou mmol/L?
3. Começar pelo telefone (web) e o tablet legado juntos, ou só um deles primeiro?
