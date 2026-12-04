# Bug: o tablet fica em "Reconectando USB" com a ponte funcionando

Registrado em 2026-12-04. Correção na branch `fix/tablet-single-screen` (veja "Estado").

## O que se vê
O painel do tablet (Android 2.3) mostra na barra de baixo **"Reconectando USB • última atualização desconhecida"** e os widgets ficam em "Carregando...". Do lado do PC, tudo parece normal:
- o agente responde (`/api/state`, `/api/config`);
- a `android-legacy/bridge.py` troca mensagens com o tablet sem erro (nenhuma linha "Aguardando conexão" no console);
- `netstat` no tablet mostra a conexão na porta 18765 como `ESTABLISHED`.

Reiniciar a ponte ou o agente não resolve. **Reiniciar o app do tablet resolve na hora.** Já tinha acontecido em 2026-12-02 (lá pareceu que reiniciar o agente e a ponte tinha resolvido).

## Causa
Ficaram **duas telas (activities) do app abertas no mesmo processo**, em tarefas diferentes. Só a escondida recebia os dados.

1. O app foi aberto por `adb shell am start -n net.oxog.phonebox.legacy/.MainActivity`. Esse comando não manda a ação `MAIN` nem a categoria `LAUNCHER`, então a tela nasce numa tarefa própria.
2. Mais tarde, um toque no ícone do app abriu uma **segunda** `MainActivity`, numa tarefa nova. O manifesto não tem `launchMode`, então o Android permite isso.
3. Cada `MainActivity.onCreate()` abre um `ServerSocket` em `127.0.0.1:18765` (`serve()`). A primeira tela já estava com a porta. Na segunda, o `bind` falha, e `serve()` engole a `IOException` sem avisar.
4. A ponte, pelo `adb forward tcp:18765`, fala com a **primeira** tela, que está escondida e recebe e desenha os dados nela mesma.
5. A tela visível nunca recebe nada: `lastTelemetry` fica 0 ("desconhecida") e `disconnected` fica `true` ("Reconectando USB").

### Provas (log do tablet, `adb logcat -d`, relógio do tablet)
```
11-05 19:35:24 Starting: Intent { flg=0x10000000 cmp=net.oxog.phonebox.legacy/.MainActivity } from pid 22559
11-05 19:35:24 Start proc net.oxog.phonebox.legacy ... pid=22566
11-06 06:56:58 Starting: Intent { act=android.intent.action.MAIN cat=[android.intent.category.LAUNCHER] flg=0x10200000 cmp=net.oxog.phonebox.legacy/.MainActivity }
11-07 07:30:47 Process net.oxog.phonebox.legacy (pid 22566) has died.
11-07 07:30:47 WINDOW DIED Window{40824e10 net.oxog.phonebox.legacy/...MainActivity paused=false}
11-07 07:30:47 WINDOW DIED Window{406fed38 net.oxog.phonebox.legacy/...MainActivity paused=false}
```
O primeiro `Starting` é o `am start -n` (sem `MAIN`/`LAUNCHER`). O segundo é o ícone, numa tarefa nova (`0x10200000`). As duas linhas `WINDOW DIED` do mesmo processo mostram as duas telas. Depois de reiniciar o app (uma tela só), a mesma ponte e o mesmo agente funcionaram na hora. Parar a ponte por 30 minutos e voltar também funcionou: a falha não é da ponte.

## Partes envolvidas
| Arquivo | O que tem |
|---|---|
| `android-legacy/app/src/main/AndroidManifest.xml` | `MainActivity` sem `android:launchMode`: cada entrada nova pode abrir outra tela |
| `android-legacy/app/src/main/java/net/oxog/phonebox/legacy/MainActivity.java`, `serve()` | ignora a falha ao abrir a porta 18765 |
| `android-legacy/docs/plano-migracao-widgets.md` (linha ~61) | manda usar `adb shell am start -n ...`, que abre a tela numa tarefa separada |

## Correção sugerida
**Revisão (2026-12-04):** os passos 1 a 3 estão certos, com um ajuste no 2: só avisar não basta, porque a tela ficaria sem dados até alguém reiniciar o app. `serve()` passa a tentar abrir a porta de novo a cada 2 s, com `setReuseAddress(true)`. Assim a tela pega a porta assim que a outra a solta (por exemplo, a tela antiga que o Android destrói depois de uma rotação). Feito na branch `fix/tablet-single-screen`; veja "Estado" no fim.
1. No manifesto, `android:launchMode="singleTask"` na `MainActivity`. Fica uma tela só, e um novo `am start` ou toque no ícone traz de volta a que já existe.
2. Em `serve()`, quando o `bind` falhar, mostrar um aviso na tela (por exemplo, "Porta USB ocupada: feche o outro PhoneBox"), em vez de seguir calado.
3. Nos documentos, abrir o app com a intenção do ícone: `adb shell am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n net.oxog.phonebox.legacy/.MainActivity`.
4. Testar no tablet: abrir pelo `am start -n`, tocar no ícone e conferir que os dados chegam e que `logcat` mostra uma janela só.

## Risco parecido
O app de demonstração `net.oxog.phonebox.legacy.glucosedemo` (outro pacote) também abre a porta 18765. Com os dois apps abertos, o que abrir a porta primeiro fica com a ponte. Se a ponte usa o código do outro app, a troca falha.

## Como sair do problema agora
Reinicie o app do tablet: feche pela lista de apps recentes ou mate o processo (`adb shell "su -c 'kill <pid>'"`) e abra pelo ícone.

## Estado (2026-12-04)
Corrigido na branch `fix/tablet-single-screen`, ainda não mergeado em `legacy-android-2-3`.
- `AndroidManifest.xml`: `android:launchMode="singleTask"`.
- `MainActivity.serve()`: abre a porta com `setReuseAddress(true)` e tenta de novo a cada 2 s enquanto ela estiver ocupada. Enquanto isso, `portBusy` fica ligado, e a barra do painel (`LayoutPanel.updateIndicator()`) mostra "Porta USB ocupada por outra tela do PhoneBox • feche-a".
- `plano-migracao-widgets.md`: o `am start` usa a intenção do ícone.

Testado no tablet com o APK do CI da branch:
- O mesmo caminho do bug, primeiro `am start -n` e depois a intenção do ícone (`MAIN`, `LAUNCHER`, `0x10200000`), deixa **uma** `MainActivity` (`dumpsys activity`: um só `HistoryRecord`), sem processo novo, e os dados chegam.
- **Não verificado no aparelho:** o aviso de porta ocupada. Não houve como segurar a porta 18765 no tablet: o app `glucosedemo` não a abriu, e não há `nc` no tablet.
