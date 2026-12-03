# Plano: trocar o motor de traduções do painel web por i18next

Escrito em 2026-12-03. Vale só para a parte web: o painel do celular (`android/app/src/main/assets/www/`) e o editor de configurações (`agent/PhoneBox.Agent/settings.html`). O tablet Android 2.3 tem painel nativo em Java e não entra.

## Por que

Hoje o projeto tem um motor de traduções feito à mão em `www/i18n.js` (93 KB, só inglês) e `www/lang-boot.js`. Ele escolhe o idioma, carrega o arquivo do idioma (`www/locales/<código>.js`), troca placeholders `{n}`, cuida de RTL e tem as três tabelas `STRINGS`, `CATALOG` e `PANEL`. Isso é o que o i18next faz, com formato de arquivo padrão (JSON), plugins e ferramentas de mercado. Regra do projeto para a parte web: usar biblioteca padrão em vez de refazer.

## Como está hoje (medido)

| Peça | Quantidade |
|---|---|
| `t(` (chaves como `panel.allPages`) | 1.062 chamadas |
| `tp(` / `tpv(` / `en(` (texto em inglês como chave) | 304 / 63 / 28 |
| `tc(` (catálogo, texto em inglês como chave) | 75 |
| `data-i18n*` no HTML | 399 |
| Textos: `STRINGS` / `CATALOG` / `PANEL` | 29.016 / 18.984 / 10.138 em 24 idiomas |
| Arquivos de teste que leem as tabelas | 7 (`i18n*.spec.js`, `panel-strings`, `workbuddy-sessions`...) |

Comportamentos que o motor atual garante e que a troca tem de manter:

1. Texto que falta no idioma cai para o inglês. Em `tc` e `tp` a chave já é o inglês, então sem tradução aparece o próprio inglês.
2. Tradução vazia aparece vazia, sem cair para o inglês (`check-release.py` confere).
3. Só entradas próprias valem: o texto `constructor` não pode devolver o `constructor` do objeto.
4. Placeholders `{n}` com chaves simples. Valor com `$&`, `$$` ou `` $` `` entra literal (há teste).
5. Em idioma RTL (árabe) o valor trocado vem entre as marcas U+2068 e U+2069.
6. `pt-BR` não cai para `pt`, e `zh-Hant` não cai para `zh`. Só cai para o inglês.
7. Regras de escolha do idioma: valor salvo, depois `window.__phoneboxLanguages` (idiomas do Android), depois `navigator.languages`; `in` vira `id`; `zh-TW`, `zh-HK`, `zh-Hant` viram `zh-Hant`.
8. A primeira tela já sai no idioma certo. Trocar de idioma busca o arquivo e redesenha.

## Desenho

**Configuração do i18next**
- `keySeparator: false` e `nsSeparator: false`: as chaves têm pontos (`s.photos.hint`) e os textos em inglês têm `.` e `:`.
- `interpolation: { prefix: '{', suffix: '}', escapeValue: false }` mantém os `{n}` de hoje, sem mudar nenhum texto.
- `fallbackLng: 'en'`, `load: 'currentOnly'`, `supportedLngs`: os 24 códigos. `load: 'currentOnly'` impede a cadeia `pt-BR → pt` e `zh-Hant → zh` (item 6).
- `returnEmptyString: true` mantém o item 2.
- Três espaços de nomes (namespaces): `ui` (chaves `panel.*` e `w.*`), `editor` (chaves `s.*`, só o editor carrega) e `catalog`/`panel` (texto em inglês como chave). Isso faz de graça o passo 5 do item 3 do plano da ferramenta web (tirar do painel as chaves do editor).
- Placeholder em RTL (item 5): função em `interpolation.format`.

**Camada de compatibilidade.** `window.PhoneBoxI18n` continua existindo com a mesma forma (`t`, `tc`, `tp`, `setLang`, `getLang`, `getLocale`, `applyDom`, `populateSelect`, `loadAll`, e `STRINGS`/`CATALOG`/`PANEL` como leitura do `i18next.store`). Cada função tem uma linha e chama `i18next.t` com o namespace certo. Assim as 1.500 chamadas e os 7 arquivos de teste não mudam na primeira etapa. Trocar as chamadas por `i18next.t` direto é opcional, depois.

**Plugins padrão**
- `i18next-browser-languagedetector` no lugar de `resolveLang` (item 7), com um detector próprio para `__phoneboxLanguages` e `convertDetectedLanguage` para `in → id` e `zh-TW → zh-Hant`.
- Carregamento dos arquivos: decidir no teste de viabilidade (abaixo) entre `i18next-http-backend` (arquivos JSON, `fetch`) e manter um arquivo `.js` por idioma com `i18next.addResourceBundle`.
- Ligação com o HTML (`data-i18n`): não conheço plugin padrão e mantido para JavaScript puro. O `loc-i18next` existe, mas usa outra sintaxe (`[title]chave`) e não verifiquei se ainda tem manutenção. Recomendação: manter `applyDom` (uns 25 linhas, só lê `data-i18n*` e chama `t`).

**Como entra no projeto.** O painel não tem etapa de build (arquivos copiados como estão). A biblioteca entra como arquivo único em `www/vendor/` (versão fixa, licença MIT anotada), copiado por um `tools/sync-vendor.py`, no mesmo modelo de `tools/sync-lucide.py` que já faz isso com o Lucide.

## Etapas (um PR por etapa)

**Etapa 0. Teste de viabilidade (meio dia, sem mudar o produto).** Responder com um protótipo:
1. Quanto pesa o `i18next.min.js` (e o backend) e roda no Chromium 83 (mínimo do `compat.js`)?
2. O `fetch` de um JSON funciona onde o painel roda: WebView do Android (como o painel é servido: página do agente ou `assets`?), WKWebView do iOS com `phonebox://`, e a página de demonstração? Se `fetch` falhar em algum, usar `addResourceBundle` com arquivos `.js`.
3. Os oito comportamentos da lista acima, um teste curto para cada (em especial 3, 4, 5 e 6).
4. O `i18next-cli extract` reconhece `t`, `tc`, `tp` e `tpv` e acha textos faltando? Se sim, ele pode substituir parte do `check-i18n.cjs`.
Saída: um parágrafo "seguir" ou "não seguir", com os números. Se algum comportamento exigir mais código do que o motor de hoje, parar aqui.

**Etapa 1. Dados e motor (1 a 2 dias).**
1. Script único que lê as tabelas atuais (como o `verify.cjs` da migração anterior) e escreve `www/locales/<idioma>/<namespace>.json`. Comparar entrada por entrada com as tabelas de antes (29.016, 18.984, 10.138).
2. Colocar o i18next em `www/vendor/`, trocar o miolo de `i18n.js` e apagar `lang-boot.js`. `main.js` espera o `init` antes de desenhar (é módulo, aceita `await` no topo); `settings.html` já carrega tudo em função assíncrona.
3. Atualizar o agente: `PhoneBox.Agent.csproj` (embutir `vendor/` e `locales/**`), a rota `/panel/{*file}` em `Program.cs` (hoje aceita só um nível de pasta) e o iOS (`rsync` já copia a pasta toda).
4. Atualizar `check-i18n.cjs`, `check-release.py` e `docs/DEVELOPMENT.md`.
Aceite: os 920 testes de navegador e o teste `locale-on-demand.spec.js` passam sem mudar as chamadas; o painel em português baixa só os arquivos de `pt-BR`; as tabelas são iguais às de antes.

**Etapa 2. Detector de idioma (meio dia).** Trocar `resolveLang` pelo plugin e apagar o código próprio. Aceite: os testes de "follow system" (`zh-Hant`, `in`) passam.

**Etapa 3. Separar o editor (meio dia).** Namespace `editor` só no `settings.html`. Aceite: o painel não baixa nenhuma chave `s.*`; o peso do inglês no painel cai de uns 93 KB para o que sobrar sem `s.*` (medir).

**Etapa 4 (opcional). Chamadas diretas.** Trocar `tp`/`tc`/`t` por `i18next.t` com codemod, e `check-i18n.cjs` por `i18next-cli`. Só vale se a etapa 0 mostrar que o `i18next-cli` cobre as regras de hoje.

## Riscos

| Risco | O que fazer |
|---|---|
| `fetch` de JSON não funciona em algum WebView | Etapa 0 testa. Plano B: arquivos `.js` com `addResourceBundle` |
| Primeira tela espera o `init` (um pedido a mais) | Medir na etapa 0; arquivo local, deve ser poucos milissegundos |
| `constructor`, `$&` ou RTL se comportam diferente | Um teste por item na etapa 0; sem eles, não seguir |
| Versão nova do i18next muda a API | Versão fixa em `vendor/`; atualizar só por `sync-vendor.py` |
| Trabalho grande sem ganho visível ao usuário | Ganho real: formato padrão de arquivo (editável por ferramentas de tradução), menos código próprio, separação do editor |

## Tamanho

Médio: 3 a 5 dias somando as etapas 0 a 3.

## O que não foi verificado

O tamanho exato do i18next e dos plugins, a compatibilidade com o Chromium 83 e com o iOS, e a manutenção atual do `loc-i18next` e do `i18next-cli`. A etapa 0 existe para medir isso.
