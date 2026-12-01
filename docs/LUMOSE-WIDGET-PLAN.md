# Plano: widget de glicose com o Lumose

Este documento planeja a integração do PhoneBox com o **Lumose**. Existe um plano irmão para o Nightscout em `docs/NIGHTSCOUT-WIDGET-PLAN.md`. Os dois planos usam o **mesmo widget**, chamado `glucose`, com o mesmo layout. A única diferença é a fonte dos dados.

## Situação e revisão do plano

Implementação na branch `feature/lumose-glucose`, baseada na branch Nightscout. Validação com dados simulados; não houve teste contra instância Lumose real. O app instalado no tablet ainda não foi atualizado por causa da assinatura descrita em [GLUCOSE.md](GLUCOSE.md). A comparação em um dispositivo com o APK definitivo e a fusão exigida pelo plano permanecem pendentes.

O código oficial consultado aceita `X-API-Key`, mas as rotas examinadas não aplicam `ScopeChecker`. Escopos de leitura, portanto, não são garantia suficiente de restrição no servidor. Os campos de bateria e reservatório são objetos com timestamp; COB não tem timestamp próprio e não é exibido. O resumo é identificado como IA. A implementação não segue o plano quando ele sugere mostrar dados cuja atualidade não pode ser comprovada. Detalhes e referências em [GLUCOSE.md](GLUCOSE.md).

## O que é o Lumose

O [Lumose](https://lumose.org/) (repositório [lumose-health/GlycemicGPT](https://github.com/lumose-health/GlycemicGPT), antes chamado GlycemicGPT) é uma plataforma aberta e auto-hospedada (FastAPI + Next.js, em Docker). Ela lê o sensor contínuo de glicose (CGM), a bomba de insulina ou um Nightscout já existente, e gera resumos diários com IA. A API é REST, com chaves de API por escopo.

## Dados: o que o Lumose fornece

A tabela compara com o Nightscout para mostrar o que o layout comum cobre.

| Dado | Lumose | Nightscout | Linha do layout |
|---|---|---|---|
| Valor atual, hora da leitura | sim | sim | comum |
| Tendência (seta) | sim | sim | comum |
| Variação desde a leitura anterior | calculada pelo agente | sim | comum |
| Histórico de 3 h | sim | sim | comum |
| Faixa alvo | sim | sim | comum |
| Tempo na faixa (24 h) | sim | calculado pelo agente | comum |
| IOB (insulina ativa) | sim | sim | comum |
| COB (carboidrato ativo) | sim | sim | comum |
| Reservatório e bateria da bomba | sim | sim | comum |
| Estado do loop | sim | sim | comum |
| Resumo diário de IA | sim | não | só Lumose |
| Idade do sensor e da cânula | não | sim | só Nightscout |

Uma linha que a fonte não fornece fica vazia (`null`), e o widget a esconde. Por isso um layout só atende às duas fontes.

## Chamadas à API

Autenticação: cabeçalho `X-API-Key` com uma chave criada em `POST /api/v1/api-keys`, com os escopos `read:glucose` e `read:pump`. Nenhum escopo de escrita.

| Dado | Chamada | Campos usados |
|---|---|---|
| Leitura atual | `GET /api/integrations/glucose/current` | `value`, `trend`, `trend_rate`, `reading_timestamp`, `minutes_ago`, `is_stale` |
| Histórico | `GET /api/integrations/glucose/history?minutes=360&limit=72` | `readings[].value`, `readings[].reading_timestamp` |
| Tempo na faixa | `GET /api/integrations/glucose/time-in-range` | `low_pct`, `in_range_pct`, `high_pct`, `low_threshold`, `high_threshold` |
| Bomba e loop | `GET /api/integrations/pump/status` | `reservoir`, `battery`, `loop_status.state`, `cob_grams` |
| IOB | `GET /api/integrations/pump/history` (evento mais novo) | `iob_at_event` |
| Resumo diário | `GET /api/ai/briefs` (o mais novo) | primeira frase do texto |

- A tendência do Lumose usa nomes em minúsculas. O agente os traduz para os nomes do widget: `double_up` › `DoubleUp`, `single_up` › `SingleUp`, `forty_five_up` › `FortyFiveUp`, `flat` › `Flat`, `forty_five_down` › `FortyFiveDown`, `single_down` › `SingleDown`, `double_down` › `DoubleDown`, `not_computable` e `rate_out_of_range` › `NOT COMPUTABLE`.
- A variação é a diferença entre as duas leituras mais novas do histórico.
- O resumo diário muda uma vez por dia. O agente o busca a cada 30 min, não a cada 60 s.

## Layout (igual nos dois planos)

| Tamanho | Conteúdo |
|---|---|
| Pequeno (1x1, 2x1) | Valor, seta, variação, idade da leitura ("há 3 min") |
| Médio (2x2 a 4x2) | O pequeno, mais o gráfico do período escolhido com a faixa alvo pintada |
| Grande (4x3 ou maior) | O médio, mais uma linha de chips: IOB, COB, tempo na faixa, reservatório, bateria, loop. Depois, a linha só da fonte: resumo diário (Lumose) ou idade do sensor e da cânula (Nightscout) |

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
Lumose  --HTTPS-->  agente no PC (GlucoseMonitor + LumoseSource)  --/api/glucose-->  telefone e tablet legado
```

O formato de `/api/glucose` é o mesmo para as duas fontes:

```json
{
  "source": "lumose",
  "now": { "value": 128, "time": 1796000000000, "direction": "FortyFiveUp", "delta": 6 },
  "history": [ { "t": 1795989200000, "v": 110 } ],
  "targets": { "low": 70, "high": 180 },
  "timeInRange": { "low": 4.1, "in": 78.5, "high": 17.4 },
  "iob": 1.35, "cob": 12,
  "pump": { "reservoir": 84.5, "battery": 62 },
  "loop": "looping",
  "extras": { "brief": "Noite estável, alta depois do almoço." },
  "updated": 1796000030000,
  "errors": []
}
```

Valores sempre em mg/dL. O widget converte para mmol/L (divide por 18) se a opção pedir.

## Arquivos que mudam

A parte **comum** é feita pelo primeiro plano a ser executado. O segundo plano só adiciona a sua fonte.

| Parte | Arquivo | Comum ou Lumose |
|---|---|---|
| Configuração | `agent/PhoneBox.Agent/Config.cs`: `GlucoseConfig` com `Source`, `LumoseUrl`, `LumoseApiKey` (a chave não vai ao telefone, como o token do Home Assistant) | comum + Lumose |
| Coleta | `agent/PhoneBox.Agent/GlucoseMonitor.cs` (novo): `BackgroundService` no molde de `CalendarMonitor.cs`, laço de 60 s, `Wake` para recarregar | comum |
| Fonte | `agent/PhoneBox.Agent/LumoseSource.cs` (novo): as seis chamadas, tradução da tendência, cálculo da variação, cache do resumo | Lumose |
| Rota | `agent/PhoneBox.Agent/Program.cs`: `AddMonitor<GlucoseMonitor>` e `MapGet("/api/glucose")` | comum |
| Rede | `agent/PhoneBox.Agent/Lan.cs`: liberar `/api/glucose`, como `/api/calendar` | comum |
| Testes | `agent/PhoneBox.Agent.Tests/LumoseSourceTests.cs` (novo): JSON de exemplo, 404 sem leituras, bomba ausente, chave fora do log | Lumose |
| Catálogo | `agent/PhoneBox.Agent/widgets.json`: entrada `glucose` (categoria `Personal`) | comum |
| Configurações | Seção "Glucose" na tela do agente: fonte, URL, chave, botão "Testar" | comum + Lumose |
| Widget web | `android/app/src/main/assets/www/widgets/pc.js`: `W.glucose` no molde de `W.agenda` | comum |
| Textos | `android/app/src/main/assets/www/i18n.js`: inglês e pt-BR | comum |
| Tablet legado | `android-legacy/bridge.py`: `wants({"glucose"})` e `parse_glucose`; `android-legacy/test_bridge.py`: teste | comum |
| Desenho no tablet | `android-legacy/app/src/main/java/net/oxog/phonebox/legacy/LayoutPanel.java`: `type.equals("glucose")` | comum |
| Documentação | `docs/GLUCOSE.md` (novo) e `PRIVACY.md` | comum + Lumose |

## Etapas

1. **Verificar a API.** Subir o Lumose em Docker (`docker compose up -d`), criar a chave e chamar as seis rotas com `X-API-Key`. As rotas de glicose e bomba usam a dependência `DiabeticOrAdminUser`. Esta etapa confirma que ela aceita chave de API. Se não aceitar, a saída é abrir uma issue no Lumose ou usar o login por `Bearer`, que exige guardar usuário e senha (pior). Guardar as respostas como JSON de exemplo para os testes.
2. **Agente.** `GlucoseConfig`, `GlucoseMonitor`, `LumoseSource`, rota, `Lan.cs` e testes. Rodar só os testes novos.
3. **Configurações.** Seção "Glucose" com "Testar", que mostra o valor lido ou o erro.
4. **Widget web.** Catálogo, `W.glucose`, textos. Conferir na pré-visualização ao vivo nos três tamanhos.
5. **Tablet legado.** `bridge.py`, teste, `LayoutPanel.java`. Em um branch de teste, com o APK do CI instalado no tablet e comparado com a pré-visualização. Juntar em `legacy-android-2-3` só com a sua aprovação.
6. **Documentação.** `docs/GLUCOSE.md` e `PRIVACY.md`.

Se o plano do Nightscout já tiver sido feito, as etapas 3 a 5 só ganham a linha do resumo diário.

## Segurança e privacidade

- Glicose é dado de saúde. A chave fica só no PC, mascarada nos logs, e nunca vai ao telefone.
- O resumo diário pode ter sido gerado por uma IA na nuvem, conforme a configuração do Lumose. O PhoneBox só lê o texto pronto e não envia nada.
- URL só `https://`, com exceção de endereço da rede local (`192.168.x.x`, `10.x.x.x`, `*.local`).
- Resposta limitada a 1 MB e tempo limite de 20 s, como o `WidgetFeedProxy`.
- Só leitura: escopos `read:glucose` e `read:pump`.

## Soluções existentes consultadas

- O Lumose tem complicações de Wear OS no repositório `lumose-health/android-unofficial`. Elas servem de referência para o tamanho pequeno.
- A documentação da API do Lumose fica em `http://<servidor>:8000/docs` (FastAPI).

## Fora do escopo

- Alarmes sonoros e regras do `RuleEngine`.
- Chat com a IA do Lumose ou geração de resumo pelo PhoneBox.
- Enviar dados ao Lumose.
- Várias pessoas no mesmo widget.
