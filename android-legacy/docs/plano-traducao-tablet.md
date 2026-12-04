# Plano: traduzir o painel do tablet Android 2.3

Escrito em 2026-12-03. Vale para o app do tablet (`android-legacy/app/`) e para as mensagens que a ponte (`android-legacy/bridge.py`) envia a ele. A parte web já tem traduções e fica como está. Para ela, veja [plano-i18next.md](plano-i18next.md).

[Arquitetura do cliente legado](arquitetura.md)

## Como está hoje (medido)

O tablet não tem nenhum suporte a tradução. Todo texto está fixo em português no código Java.

| Onde | Textos em português | Observação |
| --- | --- | --- |
| `LayoutPanel.java` | 59 | Títulos padrão (`label()`), avisos de compatibilidade, conexão |
| `CardWeb.java` | 55 | |
| `CardIntegrations.java` | 48 | |
| `MainActivity.java` | 45 | Painel completo, código, diálogos |
| `CardPc.java` | 42 | |
| `CardQuota.java` | 35 | |
| `CardMedia.java` | 32 | Inclui `dayName()` com "Hoje" e "Amanha" |
| `CardSky.java` | 22 | |
| Outros (`CardTime`, `Card`, `Breathe`, `CardBase`, `RemotePanel`, `LegacyHtmlWidget`) | 24 | |
| **Total** | **362 usos, ~297 textos diferentes** | Contagem por heurística: é um mínimo |
| `bridge.py` | 24 | `result` enviado ao tablet: "Comando enviado", "Falha: …", "Notificações limpas" |

Muitos textos são montados em pedaços (`n + " páginas"`, `" · há " + x`). A ordem das palavras muda de idioma para idioma, então esses pedaços precisam virar frases inteiras com marcador (`{n} páginas`).

O que já existe e pode ser reaproveitado:

- O painel web tem traduções em inglês + 23 idiomas: inglês em `android/app/src/main/assets/www/i18n.js` e cada idioma em `www/locales/<código>.js`. Os widgets do tablet copiam os widgets web, então muitos textos já estão traduzidos lá (por exemplo `w.weatherUnavailable`).
- A config do agente já tem o idioma escolhido no editor: `display.language` (`"auto"` ou um dos 24 códigos, em `agent/PhoneBox.Agent/Config.cs`).
- O tablet já manda o idioma do aparelho para a ponte (`locale` na resposta de cada troca).
- Há um precedente de "script copia dados do lado web para o APK": `tools/sync-lucide.py` gera `android-legacy/app/src/main/assets/lucide/`.

## Desenho

```mermaid
flowchart LR
  Web["www/i18n.js +<br/>www/locales/*.js"] --> Sync["android-legacy/tools/<br/>sync_strings.py"]
  Own["android-legacy/locales/*.json<br/>(textos só do tablet)"] --> Sync
  Keys["chaves usadas no Java<br/>(Tr.t(\"...\"))"] --> Sync
  Sync --> Assets["app/src/main/assets/i18n/<br/>&lt;código&gt;.json"]
  Assets --> Tr["Tr.java no tablet"]
  Config["display.language<br/>(editor)"] -->|"layout.display.language"| Tr
```

### 1. Onde ficam as traduções

- **Textos que já existem na web:** o tablet usa a mesma chave (`w.weatherUnavailable`). Nada novo para traduzir.
- **Textos só do tablet:** ficam em `android-legacy/locales/<código>.json`, com chaves `legacy.*`. Ficam fora dos arquivos da web para não pesar no painel web.
- **Script `android-legacy/tools/sync_strings.py`:** procura no Java as chaves usadas em `Tr.t("...")`. Pega só essas nas duas fontes e grava um arquivo por idioma em `app/src/main/assets/i18n/<código>.json`. Os arquivos gerados ficam no git, como na web.
- Tamanho esperado: ~300 textos, cerca de 20 a 40 KB por idioma. O app carrega só o idioma em uso.

### 2. `Tr.java` no tablet

- `Tr.t(key)` e `Tr.t(key, "n", valor, ...)`, com o mesmo marcador `{n}` da web.
- Lê `assets/i18n/<código>.json` uma vez, com `org.json`, que já existe no Android 2.3.
- Texto que falta no idioma cai para o inglês. Chave que falta até no inglês mostra a própria chave, para ser fácil de achar.
- Mesmas regras de idioma da web (`lang-boot.js`): `pt-BR` não cai para `pt`, `zh-TW`/`zh-HK` viram `zh-Hant`, `in` vira `id`.
- Nomes de dia e mês vêm do Java (`java.text.DateFormatSymbols` e `SimpleDateFormat` com o `Locale`), não de traduções.

### 3. Qual idioma usar

- A ponte passa a enviar `display.language` dentro do layout (`panel_layout()` em `bridge.py`). Muda a `revision`, então o tablet recebe na hora.
- `"auto"` usa o idioma do aparelho (`Locale.getDefault()`).
- O último idioma fica em `SharedPreferences("legacy")`, para a tela sem conexão já abrir traduzida.
- Trocar o idioma no editor redesenha as páginas (`LayoutPanel.rebuild()`), sem reiniciar o app.

### 4. Mensagens da ponte

- `result` passa a aceitar `{"key": "legacy.commandSent", "vars": {...}}`. O tablet traduz.
- Um texto simples continua funcionando, para versões antigas do app e para erros que vêm do agente (`"Falha: " + erro`). O erro do agente não é traduzido.

### 5. Verificação

- `sync_strings.py --check` falha se os arquivos gerados estiverem desatualizados, ou se uma chave do Java não existir em inglês.
- Teste em Python (`android-legacy/test_strings.py`): queda para o inglês, `{n}`, `pt-BR` sem cair para `pt`, chave inexistente.
- CI: `legacy-android.yml` roda `--check` e o teste. Também passa a rodar quando muda `android/app/src/main/assets/www/locales/**`.

## Risco: o que o Android 2.3 consegue desenhar

O Android 2.3 não tem suporte a direita para esquerda (veio no 4.2). Também desenha mal escritas que juntam letras, como devanágari (hindi) e tailandês. O app usa `Roboto-Light.ttf`, que não tem chinês, japonês, coreano, árabe nem hindi. Não sei se o sistema troca para outra fonte nesses casos.

Por isso a fase 1 testa os 24 idiomas no tablet antes de migrar os widgets. Idioma que não desenha direito entra numa lista no `Tr.java` e cai para o inglês. Hipótese até o teste: `ar`, `hi` e `th` caem para o inglês.

## Fases

Cada fase vai num branch de teste. O CI gera o APK assinado, o teste é no tablet, e o merge em `legacy-android-2-3` só acontece com o seu ok.

| Fase | O que entra | Pronto quando |
| --- | --- | --- |
| 1. Base | `Tr.java`, `sync_strings.py`, `test_strings.py`, `display.language` na ponte, CI. Tela de teste com uma frase em cada idioma. | Lista de idiomas que o tablet desenha, conferida no aparelho |
| 2. Moldura | `MainActivity`, `LayoutPanel` (títulos padrão, navegação, conexão, avisos de compatibilidade), `Card`, `RemotePanel` | Barra de páginas, painel completo e avisos trocam de idioma |
| 3. Widgets de tempo e clima | `CardTime`, `CardSky`, `CardMedia` (inclui `dayName()`) | Relógio, timer, clima e agenda em inglês e pt-BR no tablet |
| 4. Widgets do PC e cotas | `CardPc`, `CardQuota` | Processos, gráficos e cotas trocam de idioma |
| 5. Widgets web e integrações | `CardWeb`, `CardIntegrations`, `Breathe`, `LegacyHtmlWidget` | Mesma checagem nos widgets dessas classes |
| 6. Ponte | `result` com chave em `bridge.py`, testes em `test_bridge.py` | "Comando enviado" e afins aparecem no idioma do tablet |
| 7. Traduções | Textos `legacy.*` nos 23 idiomas | `--check` sem faltas. Amostra conferida no tablet |

As fases 3 a 5 podem trocar de ordem. Cada uma só mexe nos seus arquivos.

## Decisões em aberto

Os padrões abaixo valem até você decidir outra coisa.

1. **Idioma:** segue o editor (`display.language`). Com `"auto"`, segue o tablet.
2. **Idiomas que o tablet não desenha:** caem para o inglês. Não somem do editor.
3. **Textos `legacy.*`:** o agente traduz para os 23 idiomas, como nas ondas de widgets.

## Alternativa descartada

`res/values-<idioma>/strings.xml`, o caminho padrão do Android. Ele repete as traduções que a web já tem e só segue o idioma do aparelho. Para seguir o editor, seria preciso trocar o `Locale` do app em tempo de execução, o que é frágil no Android 2.3.

## Dependência com o plano do i18next

`sync_strings.py` lê o formato atual de `www/locales/*.js`. Se o [plano-i18next.md](plano-i18next.md) entrar antes, os arquivos viram JSON. Aí só muda a função que lê esses arquivos, e fica mais simples.
