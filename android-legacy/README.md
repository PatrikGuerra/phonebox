# PhoneBox para Android 2.3

Este cliente independente mostra CPU, RAM, discos, GPU, rede, ping, histórico e processos. Também oferece atalhos, controles de áudio, mídia e OBS, além de relógio, clima, agenda, rádio, notas, lista de tarefas e pomodoro. A conexão usa USB e não exige Wi-Fi.

1. Instale o agente PhoneBox para Windows e mantenha-o aberto.
2. Instale o APK `phonebox-android-2.3` gerado pelo GitHub Actions e abra **PhoneBox Legacy** no tablet.
3. Instale Python 3 e Android Platform Tools no PC; confirme que `adb devices` mostra o tablet como `device`.
4. Toque em **Código** no tablet. Execute `python android-legacy/bridge.py` e digite o código exibido. Mantenha a janela aberta.

O aplicativo escuta apenas em loopback. O código autentica cada conexão e não é enviado pelo USB. Os atalhos são executados pelo agente existente; configure-os no painel de configurações do PhoneBox. Desconexões são repetidas automaticamente enquanto a ponte permanecer aberta.

Configure cidade, agenda, estações de rádio e OBS no agente do PC. O clima consulta Open-Meteo pelo PC usando a cidade configurada. Encerrar processos exige confirmação no tablet e a permissão correspondente no PhoneBox. Notas e tarefas ficam no tablet.

Para compilar: `android/gradlew -p android-legacy assembleDebug lintDebug`. O workflow usa os segredos `PHONEBOX_LEGACY_KEYSTORE` e `PHONEBOX_LEGACY_PASSWORD` para assinar atualizações com a mesma chave. Uma compilação local sem esses segredos usa assinatura de debug e não atualiza o APK do workflow. Este app não substitui o aplicativo oficial.
