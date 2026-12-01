# Widget de glicose: Nightscout e Lumose

O agente consulta uma instância Nightscout configurada pelo usuário. O widget exibe a última leitura, tendência, variação, idade e, quando houver espaço, histórico e dados opcionais. Ele não gera alarmes, não altera dados e não recomenda tratamentos ou doses. Não use o painel como substituto do sistema de monitoramento ou de decisões clínicas.

Também é possível selecionar uma instância Lumose como fonte. Os dados são consultados somente pelo PC e apresentados no mesmo widget.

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

## Fonte Lumose

Em Configurações, selecione **Lumose**, informe o endereço base HTTPS e uma chave de API. Crie uma chave com os escopos `read:glucose` e `read:pump`, use **Testar** e salve. A chave fica no PC e é enviada ao Lumose pelo cabeçalho `X-API-Key`; ela não é enviada ao tablet. O botão para remover a credencial afeta apenas a fonte selecionada. HTTP só é aceito em endereços locais e expõe chave e dados à rede.

O agente busca leitura, histórico, tempo na faixa, bomba e eventos. O resumo diário de IA é consultado no máximo a cada 30 minutos e aparece identificado como IA. Pode conter interpretações ou recomendações geradas pelo Lumose: não use o texto para decisões clínicas. O Lumose pode enviar dados a um provedor de IA, conforme sua configuração própria.

O Lumose sinaliza leituras antigas a partir de seu próprio critério; o widget respeita essa sinalização além do limite de 15 minutos. A bomba, bateria, IOB e loop são exibidos apenas com horário próprio recente. O COB não aparece porque a resposta atual não oferece horário independente que permita verificar sua idade. O tempo na faixa do Lumose é uma estimativa por leituras, usando os limites do servidor, e só aparece com pelo menos 200 amostras; essa contagem não garante ausência de lacunas.

**Limitação de segurança do servidor:** na revisão do código oficial Lumose em 30/11/2026, commit `0f9e117a8d57599e99ff3651a43226393e21e443`, as rotas de integração e resumo analisadas usam autenticação e papel do usuário, mas não aplicam o `ScopeChecker` de API keys. Assim, selecionar escopos de leitura não garante por si só que o servidor os imponha nessas rotas ou em outras. O PhoneBox faz apenas requisições GET, mas isso não limita o que outra pessoa com a chave poderia acessar. Confirme a correção na versão instalada e restrinja rede e acesso à chave antes do uso real.

Fontes consultadas: [autenticação e checagem de escopo](https://github.com/lumose-health/GlycemicGPT/blob/0f9e117a8d57599e99ff3651a43226393e21e443/apps/api/src/core/auth.py), [rotas de integração](https://github.com/lumose-health/GlycemicGPT/blob/0f9e117a8d57599e99ff3651a43226393e21e443/apps/api/src/routers/integrations.py) e [resumos](https://github.com/lumose-health/GlycemicGPT/blob/0f9e117a8d57599e99ff3651a43226393e21e443/apps/api/src/routers/briefs.py). A integração foi validada com respostas simuladas, não com um servidor Lumose em execução.

## Privacidade e validação

A URL e o token ficam no arquivo de configuração do PC. A API de configurações devolve apenas se existe token; o tablet recebe dados filtrados sem URL ou token. Valores ficam em memória durante a execução, sem histórico persistente específico do widget. Dados de glicose são sensíveis: controle o acesso ao PC, ao arquivo de configuração e aos dispositivos pareados.

A implementação foi testada com respostas sintéticas. Sem uma instância Nightscout real, compatibilidade com configurações específicas de servidor, plugins e permissões ainda precisa de validação. A versão Android legada foi compilada localmente; confira o estado dos testes e da instalação antes de usar no tablet.

## Estado da instalação no tablet

Em 30/11/2026, a branch `feature/nightscout-glucose` continha a implementação, mas o app original `net.oxog.phonebox.legacy` ainda não havia sido atualizado. O APK local de depuração usa um certificado diferente do app instalado e o Android rejeita sua instalação como atualização. Não desinstale o app original para contornar a assinatura: isso apagaria seus dados e configurações.

Uma demonstração separada, `net.oxog.phonebox.legacy.glucosedemo`, foi compilada e instalada no tablet. Ela usa apenas leituras fictícias incorporadas à demonstração. Sua captura está em `C:\projetos\phonebox-runtime\tablet-glucose-seta-neutra.png` nesta máquina; essa imagem não faz parte do repositório. A demonstração não valida a integração com uma instância Nightscout real nem atualiza o app original.

A chave de assinatura foi localizada em `C:\projetos\phonebox-runtime\legacy-signing.jks`, mas a senha não estava disponível no ambiente. Os segredos `PHONEBOX_LEGACY_KEYSTORE` e `PHONEBOX_LEGACY_PASSWORD` estão cadastrados no fork GitHub; em 30/11/2026, o disparo de `legacy-android.yml` retornou `HTTP 422: Actions has been disabled for this repository.`

Para concluir a instalação, restaure o funcionamento do GitHub Actions e execute o workflow na branch, ou forneça a senha da chave ao processo local por variável de ambiente, sem registrá-la em arquivos, logs ou chat. Compile com a chave original, confirme que o certificado do APK corresponde ao instalado e atualize com `adb install -r`. Preserve a instalação existente se a assinatura não corresponder. Depois, prepare uma fonte simulada e um layout de teste para validar a versão real no tablet sem expor dados de saúde.
