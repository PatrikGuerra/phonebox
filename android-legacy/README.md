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

Notificações e valores enviados por `POST /api/notify` e `POST /api/push/{chave}` aparecem nos widgets nativos; o histórico de notificações dura enquanto a ponte estiver aberta. Docker, Home Assistant, MQTT e trackpad seguem as permissões dos widgets no editor. O trackpad oferece movimento, clique e rolagem básicos; o widget sinaliza as opções ainda não adaptadas. O relógio, os fusos e a contagem regressiva usam a hora recebida do PC. Se o PC não reconhecer um fuso, o widget indica que ele está indisponível.

Para compilar: `android/gradlew -p android-legacy assembleDebug lintDebug`. O workflow usa os segredos `PHONEBOX_LEGACY_KEYSTORE` e `PHONEBOX_LEGACY_PASSWORD` para assinar atualizações com a mesma chave. Uma compilação local sem esses segredos usa assinatura de debug e não atualiza o APK do workflow. Este app não substitui o aplicativo oficial.
