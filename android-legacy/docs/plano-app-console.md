# Plano do app-console (teclas e botão giratório do app em foco)

Atualizado em 2026-12-02. Este documento diz o que o app-console é, o que já existe nas três camadas (agente, painel web e tablet Android 2.3), o que falta e em que ordem refinar. Nada aqui foi inventado do zero: o widget já existe e já foi migrado para o tablet na onda 9. O plano é de **refino**.

## 1. O que é

Um painel de atalhos que muda com o app que está na frente do PC. Com o VS Code em foco, o tablet mostra os botões do VS Code ("Salvar", "Executar"...) e um botão giratório. Com o Photoshop em foco, mostra os do Photoshop. Cada toque manda para o PC um atalho de teclado que o usuário definiu antes.

| Peça | Papel |
|---|---|
| **Perfil** | Um conjunto por app: nome, lista de processos (`photoshop, gimp-2.10`), até 12 teclas (rótulo = atalho) e três atalhos do botão (`dialLeft`, `dialRight`, `dialPress`). |
| **Tecla** | Rótulo e atalho, por exemplo `Salvar = ctrl+s`. Vários atalhos em sequência: `ctrl+k, ctrl+s`. |
| **Botão giratório** | Girar para a esquerda ou direita repete o atalho (`[` e `]` para o tamanho do pincel, por exemplo). Tocar no centro manda `dialPress`. |

## 2. O que já existe

| Camada | Arquivo | Estado |
|---|---|---|
| Agente (C#) | `agent/PhoneBox.Agent/AppConsole.cs` (221 linhas) | Pronto. Segue o app em foco, escolhe o perfil, manda as teclas. Só Windows. |
| Agente (C#) | `agent/PhoneBox.Agent/KeySender.cs` | Pronto. Lê `Ctrl+Shift+M, Win+D`, aceita F1 a F24, teclado numérico, mídia, setas. Tem envio para Windows, macOS e Linux. |
| Agente (rotas) | `Program.cs` | `GET /api/console?widget=<página>/<widget>` (estado) e `POST /api/console/{perfil}/{tecla}?widget=...&times=N` (ação). |
| Configurações | `settings.html`, função `renderConsole()` (linha ~3292) | Editor de perfis: nome, apps, caixa de texto `Rótulo = atalho` por linha, três campos do botão. |
| Painel web | `www/widgets/console.js` | Pronto. Mostra teclas, botão giratório que gira com o dedo, mensagens de estado. |
| Tablet | `CardIntegrations.renderAppConsole`, `ConsoleDial.java` | Feito hoje. Teclas em grade, botão giratório de verdade, mesmas mensagens. |
| Ponte (Python) | `bridge.py`: `console_view`, ramo `kind == "console"` | Feito hoje. Pergunta o estado ao agente a cada ciclo e repassa as teclas com travas. |
| Testes | `AppConsoleTests.cs` (18), `AppConsoleFocusRaceTests.cs`, `test_bridge.py` (1 do console) | O agente está bem coberto. O tablet e o botão giratório não têm teste automático. |

### Limites que já valem

| Limite | Valor | Onde |
|---|---|---|
| Perfis | 30 | `MaxProfiles` |
| Teclas por perfil | 12 | `ConsoleProfile.MaxKeys` |
| Tamanho de um atalho | 200 caracteres | `MaxSpec` |
| Atalhos em sequência | 20 | `MaxCombos` |
| Cliques do botão por envio | 5 (o agente corta em 1 a 5) | `Act` |
| Fila | um envio por vez; o seguinte espera 2 s e depois recebe 429 | `_sending` |

## 3. Como funciona (e por que é seguro)

```
PC: janela em foco -> AppConsole.Focused() -> perfil que combina -> /api/console
   -> ponte (Python): console_view() limpa e limita -> USB -> tablet desenha
Tablet: toque -> activity.send("console", "pagina/widget", "k2"|"dial-right"|"dial-press", vezes)
   -> ponte: execute() confere -> POST /api/console/<perfil>/<tecla> -> agente confere de novo -> SendInput
```

Travas que existem hoje, todas devem continuar:

1. O tablet **nunca manda teclas**, só o id do perfil e o nome da posição (`k0`..`k11`, `dial-left`, `dial-right`, `dial-press`). Os atalhos ficam no PC.
2. O widget precisa estar numa página ativa e ter a opção "Enviar teclas ao computador" (`control`) ligada. Cada widget vale por si.
3. A ponte só aceita uma tecla se o perfil dela é o perfil em foco **agora** (`controls["console"]`), com 1 a 5 vezes.
4. O agente confere o app em foco antes de **cada** atalho. Se o foco mudou no meio de uma sequência, para.
5. App aberto como administrador é recusado com uma razão (o Windows não deixa digitar nele).
6. O estado que sai do PC tem só id, nome do perfil e rótulos. Nunca o nome do processo nem o título da janela.

## 4. O que falta (lacunas por camada)

### 4.1 Tablet e ponte

| # | Lacuna | Efeito hoje | Tamanho |
|---|---|---|---|
| T1 | Nenhum retorno visual ao tocar uma tecla | Não dá para saber se foi. Só aparece um aviso (`Falha: ...`) se der erro. | Pequeno |
| T2 | Nenhuma vibração nem destaque na tecla apertada | O toque parece morto. | Pequeno |
| T3 | O estado chega a cada 1 a 2 s | Ao trocar de app, o tablet leva até 2 s para mudar de perfil. | Médio (usar o mesmo canal rápido do `spectrum`) |
| T4 | Mais de 12 teclas não existem, mas com 12 em tela pequena os botões ficam apertados | Texto cortado. | Pequeno |
| T5 | Sem ícones nas teclas | Só texto. | Médio (precisa de campo novo no agente) |
| T6 | O botão giratório não foi testado com dedo de verdade | Não sei se 24 graus por clique é bom em tela de 1024x768 e Android 2.3. | Pequeno (teste manual) |
| T7 | Sem repetição ao segurar uma tecla | Setas e volume exigem muitos toques. | Médio |
| T8 | A mensagem "Console indisponível: confira o aparelho cadastrado" aparece também quando o agente simplesmente não respondeu | Texto enganoso. | Pequeno |
| T9 | Sem teste automático de `ConsoleDial` | Regressão silenciosa. | Médio (extrair a conta do ângulo para uma classe pura) |
| T10 | Widget dentro de Smart Stack: a ponte olha `visible_widgets` do layout ativo | Precisa conferir se `pagina/stack:card` funciona. | Pequeno (teste) |

### 4.2 Agente e Configurações

| # | Lacuna | Efeito hoje | Tamanho |
|---|---|---|---|
| A1 | Não há perfis prontos | O usuário começa do zero, digitando atalhos de memória. | Médio |
| A2 | Para saber o nome do processo, o usuário abre o Gerenciador de Tarefas | Erro comum (por exemplo `ApplicationFrameHost` de apps da Loja). | Médio |
| A3 | Não há botão "testar esta tecla" | Só se descobre o erro de atalho ao usar o widget. | Pequeno |
| A4 | Sem importar e exportar perfis | Não dá para compartilhar nem fazer cópia. | Pequeno |
| A5 | Sem perfil padrão ("qualquer app") | Em app sem perfil, o widget fica vazio. | Pequeno |
| A6 | Se dois perfis combinam, ganha o primeiro da lista, sem aviso | Surpresa ao editar. | Pequeno |
| A7 | Combinar só por nome do processo | Terminais com abas e navegadores com vários sites não se distinguem. | Grande |
| A8 | Atalhos só de teclado. Sem texto digitado, atraso nem segurar tecla | Macros pobres. | Grande |
| A9 | Só Windows sabe qual app está em foco | No macOS e no Linux o widget diz "só Windows". O envio de teclas já existe nesses sistemas, falta saber o foco. | Grande |
| A10 | Sem ícone ou cor por tecla | Ver T5. | Médio |

### 4.3 Documentação e testes

| # | Lacuna |
|---|---|
| D1 | `docs/GUIDE.md` cita o widget em uma linha; falta um guia de como montar um perfil (exemplos, nomes de processo, limites). |
| D2 | O plano de migração dizia "últimas linhas de saída de um app, fonte mono" para o app-console, o que não é verdade. Já corrigido neste plano; falta corrigir a tabela da onda 9. |
| D3 | Falta um teste de ponta a ponta com agente de verdade e perfil de verdade (o de hoje usou dados falsos). |

## 5. Capacidades que o app-console exige (se fosse criado do zero)

| Capacidade | Como é feita aqui | Onde mudar para outro sistema |
|---|---|---|
| Saber o app em foco | Windows: `GetForegroundWindow` e o nome do processo (`FocusedNow`) | macOS: `NSWorkspace.frontmostApplication`. Linux: `xdotool getactivewindow` e `/proc/<pid>/comm`; no Wayland não há forma geral. |
| Dizer se o app é administrador | Windows: token do processo | macOS e Linux: não se aplica. |
| Mandar teclas | `SendInput` (Windows), `xdotool`, `wtype` ou `ydotool` (Linux), eventos de acessibilidade (macOS) | Já existe em `KeySender`. |
| Guardar perfis | `config.json`, bloco `console.profiles` | Já existe, com validação ao salvar (precisa de app e atalhos válidos). |
| Permissão do usuário | Opção `control` por widget | Já existe. |
| Canal tablet para PC | Ponte USB com id do perfil e posição | Já existe. |
| Desenho do botão giratório | Visão própria com `atan2` e 24 graus por clique | `ConsoleDial.java` (tablet) e `console.js` (web). |

## 6. Plano de refino, por fases

Cada fase termina com a branch de teste, o CI verde, o teste no tablet e a fusão na `legacy-android-2-3`, como nas ondas.

### Fase 0: provar o que já existe (meio dia)

1. Criar um perfil de verdade nas Configurações: `Bloco de notas` (processo `notepad`), teclas `Salvar = ctrl+s`, `Selecionar tudo = ctrl+a`, `Desfazer = ctrl+z`, botão `dialLeft = left`, `dialRight = right`, `dialPress = home`.
2. Colocar um widget `app-console` com "Enviar teclas" ligado numa página de teste.
3. Abrir o Bloco de notas, digitar um texto e usar o tablet: tocar uma tecla, girar o botão com o dedo, apertar o centro.
4. Anotar: tempo entre trocar de app e o tablet mudar, se 24 graus por clique é bom, se algo trava.
5. Testar o caminho de erro: foco numa janela de administrador, perfil sem atalho, agente parado.

**Aceite:** as três ações chegam ao Bloco de notas; cada erro mostra um aviso legível no tablet.

### Fase 1: retorno ao usuário (pequena, 1 dia)

| Tarefa | Arquivos |
|---|---|
| T1 e T2: a tecla muda de cor por um instante ao tocar, e o tablet vibra se o aparelho tiver motor | `CardIntegrations.java` |
| T8: separar "agente não respondeu" de "widget fora de página ativa" (hoje as duas viram `known = false`) | `bridge.py` (`console_view`), `CardIntegrations.java` |
| T4: com 7 ou mais teclas, usar altura menor e fonte menor; com mais que a tela comporta, rolar | `CardIntegrations.java` |
| T10: teste de widget dentro de Smart Stack | `test_bridge.py` |

**Aceite:** a tecla reage em menos de 100 ms; as quatro mensagens de estado são diferentes e corretas; teste de stack passa.

### Fase 2: velocidade e botão giratório (1 a 2 dias)

| Tarefa | Arquivos |
|---|---|
| T3: canal rápido para o estado do console, igual ao do `spectrum` (fio próprio na ponte, só enquanto há widget na página) | `bridge.py`, `MainActivity.java` |
| T6: ajustar a sensibilidade pelo teste da Fase 0; opção `dialStep` no widget (12, 24, 36 graus) | `ConsoleDial.java`, `CardIntegrations.java` |
| T9: extrair a conta de ângulo e cliques para `DialMath` (classe pura) com teste unitário em Java | novo `DialMath.java`, teste local com `javac` simples |
| T7: repetir ao segurar uma tecla de seta ou volume, só se o perfil marcar a tecla como repetível | agente (campo novo), tablet |

**Aceite:** trocar de app muda o perfil em até 0,5 s; o botão dá 1 clique a cada passo configurado, sem pular nem repetir.

### Fase 3: perfis fáceis de criar (2 a 3 dias, no agente)

| Tarefa | Detalhe |
|---|---|
| A1: perfis prontos | Lista embutida: VS Code, Visual Studio, Photoshop, Premiere, Blender, OBS, Discord, Excel, navegador, leitor de mídia. Botão "Adicionar perfil pronto". |
| A2: "usar o app em foco" | Rota só local `GET /api/console/focused` devolvendo o nome do processo; o editor ganha um botão com contagem de 5 s para o usuário trocar de janela. |
| A3: "testar" | Botão ao lado de cada tecla; manda para a janela em foco depois da contagem. |
| A4: importar e exportar | JSON de um perfil, com a mesma validação de salvar. |
| A5: perfil padrão | Um perfil com `apps = *` só vale se nenhum outro combinar. |
| A6: aviso de conflito | O editor avisa quando dois perfis combinam com o mesmo processo. |

**Aceite:** do zero ao perfil funcionando em menos de 2 minutos, sem abrir o Gerenciador de Tarefas.

### Fase 4: teclas mais ricas (3 a 5 dias, agente, painel web e tablet)

1. Ícone e cor por tecla (A10 e T5): campos `icon` (nome do Lucide) e `color` em `ConsoleKey`; web e tablet desenham. O Lucide já está na ponte e no tablet.
2. Macros com `type:texto` (digita um texto) e `wait:150` (espera 150 ms) dentro do atalho; teto de 20 passos mantido.
3. Segurar tecla (`hold:shift`) por tempo curto.
4. Páginas de teclas dentro do perfil (grupo "Edição" e grupo "Arquivo"), para passar das 12.

**Aceite:** um perfil usa ícones e uma macro de três passos; o limite e as travas de segurança continuam valendo (cada passo confere o foco).

### Fase 5: outros sistemas e outros critérios de combinar (opcional, grande)

| Tarefa | Detalhe |
|---|---|
| A9: foco no macOS e no Linux | Implementar `Focused` por sistema; no Linux, avisar que Wayland não é suportado. |
| A7: combinar por título | Campo opcional `titleContains`; o título nunca sai do PC, só decide o perfil. |

### Fase 6: documentação e testes finais (1 dia)

| Tarefa | Detalhe |
|---|---|
| D1 | Seção nova em `docs/GUIDE.md`: como montar um perfil, nomes de processo comuns, limites, exemplos. |
| D2 | Corrigir a linha do app-console na tabela da onda 9 do plano de migração. |
| D3 | Teste de ponta a ponta no tablet com perfil real (repetir a Fase 0 como lista de aceite fixa). |
| Testes | Ponte: casos de limite (12 teclas, rótulos longos, `value` fora de 1 a 5). Agente: perfil padrão, conflitos, macros. Web: o teste do navegador do widget com perfil de exemplo. |

## 7. Riscos

| Risco | Cuidado |
|---|---|
| Mandar tecla para o app errado | Manter a conferência antes de cada atalho. Nunca guardar o resultado do foco por mais de um ciclo. |
| Macros com texto digitado podem escrever senha ou lixo | Só texto fixo vindo do perfil; limite de tamanho; nunca texto vindo do tablet. |
| O canal rápido esgotar a USB | Só ligar enquanto o widget está na página e limitar a 4 quadros por segundo. |
| Mudar o formato do perfil quebra arquivos antigos | Campos novos opcionais; ler perfis antigos sem erro (já há teste para atalhos longos de arquivo antigo). |
| Android 2.3 sem vibração ou com tela imprecisa | Tudo que for efeito (vibrar, destacar) é opcional e não pode travar o toque. |

## 8. Decisões que dependem do usuário

1. As fases 1 e 2 bastam para o uso diário, ou vale seguir até a Fase 4 (ícones e macros)?
2. Perfis prontos: quais apps você usa de verdade (para a lista da Fase 3 começar pelos certos)?
3. Vale suportar macOS e Linux (Fase 5), ou o painel segue só com Windows?
4. O botão giratório deve ser opcional por widget (já é, via `dial`) ou também por perfil?

## 9. Ordem sugerida

Fase 0, depois 1 e 3 (dão o maior ganho para quem monta perfis), depois 2, depois 4 e 6. A Fase 5 só se houver uso em macOS ou Linux.
