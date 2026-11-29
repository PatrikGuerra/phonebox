# PhoneBox para Android 2.3

Este cliente independente mostra CPU, RAM, discos e atalhos configurados no agente PhoneBox. A conexão usa USB e não exige Wi-Fi.

1. Instale o agente PhoneBox para Windows e mantenha-o aberto.
2. Instale o APK `phonebox-android-2.3` gerado pelo GitHub Actions e abra **PhoneBox Legacy** no tablet.
3. Instale Python 3 e Android Platform Tools no PC; confirme que `adb devices` mostra o tablet como `device`.
4. Execute `python android-legacy/bridge.py` e digite o código mostrado no tablet. Mantenha a janela aberta.

O aplicativo escuta apenas em loopback. O código autentica cada conexão e não é enviado pelo USB. Os atalhos são executados pelo agente existente; configure-os no painel de configurações do PhoneBox. Desconexões são repetidas automaticamente enquanto a ponte permanecer aberta.

Para compilar: `android/gradlew -p android-legacy assembleDebug lintDebug`. O APK de desenvolvimento possui assinatura de debug; não é compatível com atualização do aplicativo oficial.
