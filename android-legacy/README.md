# PhoneBox para Android 2.3

O cliente renderiza páginas nativamente no Android 2.3. O PC envia apenas a configuração e os dados via USB; não há transmissão de imagens. Os layouts, páginas e widgets são configurados no editor original em `http://127.0.0.1:8765`.

1. Instale o agente PhoneBox para Windows e mantenha-o aberto.
2. Instale o APK `phonebox-android-2.3` gerado pelo GitHub Actions e abra **PhoneBox Legacy** no tablet.
3. Instale Python 3.9 ou superior e Android Platform Tools no PC; confirme que `adb devices` mostra o tablet como `device`. Execute `python -m pip install -r android-legacy/requirements-native.txt` para instalar a base de fusos e o processamento de capas.
4. Abra **Painel completo** e toque em **Código** no tablet. Execute `python android-legacy/bridge.py` e digite o código exibido. Mantenha a janela aberta.

O aplicativo escuta apenas em loopback. O código autentica cada conexão e não é enviado pelo USB. Os atalhos são executados pelo agente existente; configure-os no painel de configurações do PhoneBox. Desconexões são repetidas automaticamente enquanto a ponte permanecer aberta.

Configure cidade, agenda, estações de rádio e OBS no agente do PC. O clima consulta Open-Meteo pelo PC usando a cidade configurada. Encerrar processos exige confirmação e a permissão correspondente no PhoneBox. As notas das páginas usam a configuração do PC; notas e tarefas do painel nativo completo ficam no tablet.

Widgets e opções ainda não adaptados são indicados na tela. O último layout fica salvo no tablet e aparece mesmo sem conexão. A ponte mantém compatibilidade com versões anteriores do cliente durante a atualização; essas versões ainda podem solicitar o painel transmitido e precisam de `python -m pip install -r android-legacy/requirements.txt` e Microsoft Edge ou Google Chrome.

O Smart Stack usa os componentes e a ordem configurados no editor. Notas dentro de um Stack são exibidas, mas não podem ser editadas porque o agente ainda não suporta esse caminho. Baterias e dados ambientais são buscados pelo PC apenas quando aparecem no painel; clima e qualidade do ar exigem coordenadas válidas e acesso ao Open-Meteo. O widget de mídia recebe apenas uma miniatura limitada quando a capa muda; não há streaming de tela.

O painel nativo usa ícones desenhados no dispositivo, botões com estados de toque e indicadores de conexão com texto e cor. Os temas, a cor de destaque e a aparência continuam definidos no editor do PC. O gráfico exibe até cinco métricas com legenda; CPU, GPU e RAM usam percentual, enquanto download e upload compartilham uma escala em KiB/s. Em cartões pequenos, role o conteúdo para ver todas as legendas. O acabamento não usa animações.

Cada página pode substituir cores do tema global no editor do PC. Uso, campos, limites e recuperação de versões anteriores estão em [Cores por página](docs/cores-por-pagina.md).

Como as partes se ligam (ponte, protocolo USB, classes do app e CI) está em [Arquitetura](docs/arquitetura.md).

O aplicativo inclui a fonte de ícones [Lucide](https://lucide.dev/) (`lucide-static` 1.84.0), carregada localmente apenas quando necessária. O editor e a prévia web usam a mesma fonte e os mesmos nomes do tablet. Escolha um emoji reconhecido ou use nomes como `lucide:house` e `lucide:alarm-clock` nos campos de ícone de páginas e atalhos; o seletor pesquisável mostra o catálogo disponível. O editor sinaliza nomes desconhecidos. As imagens personalizadas dos atalhos ainda não são sincronizadas neste cliente. A fonte, a lista de nomes e as licenças ISC/MIT estão em `app/src/main/assets/lucide/`. Consulte [Ícones Lucide](docs/lucide.md) para atualizar o catálogo.

Notificações enviadas por `POST /api/notify` aparecem como aviso temporário no tablet conectado e no widget nativo de notificações; valores enviados por `POST /api/push/{chave}` aparecem nos widgets correspondentes. O histórico de notificações dura enquanto a ponte estiver aberta. A ponte descarta avisos pendentes após 60 segundos e o painel original mostra seus próprios avisos. Docker, Home Assistant, MQTT e trackpad seguem as permissões dos widgets no editor. O trackpad oferece movimento, clique e rolagem básicos; o widget sinaliza as opções ainda não adaptadas. O relógio, os fusos e a contagem regressiva usam a hora recebida do PC. Se o PC não reconhecer um fuso, o widget indica que ele está indisponível.

O widget Custom HTML renderiza o HTML configurado no PC localmente no WebView do tablet. Use HTML, CSS e JavaScript compatíveis com o navegador do Android 2.3; recursos modernos podem não funcionar. Endereços externos, acesso à rede e arquivos locais estão desativados; o aplicativo original também exige Android 7 ou superior para páginas por URL. Não há interface Java exposta ao JavaScript. Use apenas HTML de confiança: o WebView antigo não oferece isolamento equivalente ao navegador moderno.

O widget oferece `phonebox.on(tipo, callback)`, `phonebox.data`, `phonebox.run(id)`, `phonebox.run(id, valor)` e `phonebox.goto(idPagina)`. Atalhos precisam existir na configuração do PC; valores numéricos também são validados pelo agente. `state`, `weather`, `work` e `quotas` contêm os dados simplificados disponíveis no cliente legado, com campos diferentes do aplicativo original. `push` inclui até 32 itens, com limite de 2 KiB por item. Os dados adicionais são consultados apenas quando o widget está visível. A página deve tolerar dados ausentes.

Exemplo compatível com o tablet:

```html
<div>CPU: <span id="cpu">--</span>%</div>
<button onclick="phonebox.run('meu-atalho')">Executar</button>
<script>
phonebox.on('state', function (s) {
  if (s && s.pc) document.getElementById('cpu').innerHTML = Number(s.pc.cpu || 0).toFixed(0);
});
</script>
```

Para compilar: `android/gradlew -p android-legacy assembleDebug lintDebug`. O workflow usa os segredos `PHONEBOX_LEGACY_KEYSTORE` e `PHONEBOX_LEGACY_PASSWORD` para assinar atualizações com a mesma chave. Uma compilação local sem esses segredos usa assinatura de debug e não atualiza o APK do workflow. Este app não substitui o aplicativo oficial.

## Relógio e reprodução

O relógio usa a hora e o fuso informados pelo PC. Segundos e formato de 12 horas seguem as configurações globais; data, alinhamento e clima seguem o widget. O clima é consultado pela ponte, com cidade, condição, temperatura, sensação térmica e mínima/máxima quando disponíveis. Sem dados, o cartão mostra a indisponibilidade. Algumas opções, incluindo a linha de status, continuam indicadas pelo aviso de compatibilidade.

O widget de reprodução mostra capa ou marcador, título, artista, posição e botões anterior/reproduzir/próxima. Quando o sistema informar suporte ao controle, oferece volume e mudo do PC. O volume é validado pela ponte entre 0 e 100; a busca de posição continua protegida contra troca de faixa. Em cartões menores o conteúdo pode ser rolado. A arte é uma miniatura enviada quando muda, não uma transmissão de tela. O controle e os dados dependem do suporte do agente e da aplicação de mídia no PC.

## Botões nativos

Os controles nativos usam a fábrica `MainActivity.actionButton`: texto e ícones centralizados, área mínima desejada de 48 dp, cores por página e estados normal, pressionado, focado e desativado. `CenteredIconSpan` mantém ícones vetoriais alinhados com a linha de texto. O botão guarda ícone e texto separados: `icon()` (ícones desenhados), `configuredIcon()` (Lucide ou emoji) e `muteIcon()` (som/mudo) podem ser chamados de novo sem duplicar o ícone. O ícone tem 1,7 vez o tamanho do texto, então `setTextSize` também muda o ícone. `ButtonRow` funciona em linha ou em coluna (`setOrientation(VERTICAL)`) e distribui um espaço mínimo de 6 dp entre botões vizinhos e entre linhas de botões empilhadas, sem descartar margens já definidas. Ícones sem nome conhecido mantêm o texto. O feedback de envio e o bloqueio temporário descritos em [usabilidade.md](docs/usabilidade.md) continuam ativos.

O tamanho efetivo depende do espaço imposto pelo layout; cartões pequenos podem exigir rolagem. Caixas de diálogo do sistema e conteúdo do widget HTML usam seus próprios controles. O painel original transmitido também mantém a aparência do navegador.

## Ver e tocar no tablet pelo PC

Com o tablet no USB, rode `python android-legacy/tools/tablet_viewer.py` e abra [http://127.0.0.1:8790](http://127.0.0.1:8790). A página mostra a tela do tablet mais ou menos uma vez por segundo. Clique para tocar, arraste para deslizar e use os botões Voltar, Início e Menu. Não é vídeo ao vivo: o `scrcpy` exige Android 5 ou superior. A ferramenta precisa de `adb`, root no tablet e Pillow, e só escuta em `127.0.0.1`.
