# PhoneBox para Android 2.3

O cliente oferece o painel original do PhoneBox e uma interface nativa para Android 2.3. O painel original é executado em um navegador isolado no PC, transmitido por USB e controlado por toque no tablet. Os layouts, páginas e widgets são configurados no editor original em `http://127.0.0.1:8765`.

1. Instale o agente PhoneBox para Windows e mantenha-o aberto.
2. Instale o APK `phonebox-android-2.3` gerado pelo GitHub Actions e abra **PhoneBox Legacy** no tablet.
3. Instale Python 3 e Android Platform Tools no PC; confirme que `adb devices` mostra o tablet como `device`.
4. Instale o navegador Microsoft Edge ou Google Chrome no PC e execute `python -m pip install -r android-legacy/requirements.txt`.
5. Abra **Painel** e toque em **Código** no tablet. Execute `python android-legacy/bridge.py` e digite o código exibido. Mantenha a janela aberta.

O aplicativo escuta apenas em loopback. O código autentica cada conexão e não é enviado pelo USB. Os atalhos são executados pelo agente existente; configure-os no painel de configurações do PhoneBox. Desconexões são repetidas automaticamente enquanto a ponte permanecer aberta.

Configure cidade, agenda, estações de rádio e OBS no agente do PC. O clima consulta Open-Meteo pelo PC usando a cidade configurada. Encerrar processos exige confirmação e a permissão correspondente no PhoneBox. As notas das páginas usam a configuração do PC; notas e tarefas do painel nativo completo ficam no tablet.

Na barra do painel original, **Telas** abre as páginas nativas compatíveis e **Painel** abre a interface nativa completa. Para digitar, selecione o campo no painel original e toque em **Teclado**. Um perfil separado em `%LOCALAPPDATA%\PhoneBoxLegacy\browser` preserva o estado local dos widgets. Funções que exigem sensores, áudio ou recursos nativos do telefone não estão disponíveis no navegador do PC. A transmissão aumenta o uso de CPU do PC e pode ser menos fluida que o app original.

Para compilar: `android/gradlew -p android-legacy assembleDebug lintDebug`. O workflow usa os segredos `PHONEBOX_LEGACY_KEYSTORE` e `PHONEBOX_LEGACY_PASSWORD` para assinar atualizações com a mesma chave. Uma compilação local sem esses segredos usa assinatura de debug e não atualiza o APK do workflow. Este app não substitui o aplicativo oficial.
