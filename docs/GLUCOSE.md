# Widget de glicose Nightscout

O agente consulta uma instância Nightscout configurada pelo usuário. O widget exibe a última leitura, tendência, variação, idade e, quando houver espaço, histórico e dados opcionais. Ele não gera alarmes, não altera dados e não recomenda tratamentos ou doses. Não use o painel como substituto do sistema de monitoramento ou de decisões clínicas.

## Configuração

1. No Nightscout, crie um token de acesso de um usuário com papel `readable`. Não use `API_SECRET` nem credenciais de administrador. O PhoneBox valida o formato do token, mas não consegue verificar as permissões atribuídas no servidor.
2. No PhoneBox do PC, abra Configurações e encontre a seção de glicose. Informe a URL base e o token. Use **Testar** e salve. O campo vazio preserva o token salvo; use o botão de limpar para removê-lo.
3. Adicione o widget **Glucose** a uma página habilitada. Configure título, unidade, limites, histórico e exibição de detalhes no editor.

A URL deve usar HTTPS. HTTP é aceito somente para localhost, endereços IP privados e nomes `.local`; nessa situação, a rede pode observar o token e os dados. O token é enviado ao Nightscout como parâmetro de URL: servidores intermediários e logs do próprio servidor podem registrá-lo. Proteja esses logs e restrinja o acesso à instância.

## Apresentação e limites

- As leituras são consultadas a cada 60 segundos enquanto houver widget habilitado. A idade é calculada a partir do horário da leitura, não do horário da consulta. Após 15 minutos, a leitura fica cinza e é marcada como antiga. Falhas são indicadas sem expor detalhes da conexão.
- O histórico cobre até seis horas. Falhas de mais de 15 minutos não são ligadas por uma linha. Os limites padrão são 70 e 180 mg/dL; podem ser alterados no widget. Valores em mmol/L são convertidos de mg/dL dividindo por 18.
- O percentual na faixa é uma **estimativa baseada nas amostras** das últimas 24 horas, usando os limites do servidor, mesmo que o widget tenha limites diferentes. Só aparece com pelo menos 200 amostras distribuídas por pelo menos 18 horas. Lacunas podem enviesar a estimativa.
- IOB, COB, bomba e loop só aparecem quando a resposta contém um horário próprio recente, de até 15 minutos. Plugins ausentes ou sem horário utilizável ficam indisponíveis. Idades do sensor e da cânula dependem dos plugins do servidor.
- O agente limita cada resposta a 1 MB e a consulta completa a 20 segundos. Redirecionamentos não são seguidos.

## Privacidade e validação

A URL e o token ficam no arquivo de configuração do PC. A API de configurações devolve apenas se existe token; o tablet recebe dados filtrados sem URL ou token. Valores ficam em memória durante a execução, sem histórico persistente específico do widget. Dados de glicose são sensíveis: controle o acesso ao PC, ao arquivo de configuração e aos dispositivos pareados.

A implementação foi testada com respostas sintéticas. Sem uma instância Nightscout real, compatibilidade com configurações específicas de servidor, plugins e permissões ainda precisa de validação. A versão Android legada foi compilada localmente; confira o estado dos testes e da instalação antes de usar no tablet.

## Estado da instalação no tablet

O APK é compilado e assinado pelo GitHub Actions (workflow `Android Legacy`), com a mesma chave do app instalado. Para testar:

1. Baixe o artefato `phonebox-android-2.3` do run da branch.
2. Instale por cima com `adb install -r app-debug.apk`. Não desinstale o app: isso apaga o pareamento.
3. Use uma fonte de teste com leituras fictícias para conferir o desenho sem expor dados reais.

A integração com um Nightscout real ainda precisa ser conferida.
