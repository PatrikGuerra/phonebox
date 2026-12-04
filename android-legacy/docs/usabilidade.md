# Usabilidade no Android 2.3

A barra superior oferece seleção direta de páginas pelo título, navegação anterior/próxima e acesso ao painel completo. Os controles principais usam alvos maiores e os atalhos adaptam as colunas ao espaço disponível. Em cartões pequenos, role para acessar o conteúdo.

O gráfico aceita até cinco séries, com nome, valor, unidade, cor e traçado próprios. Percentuais compartilham uma escala; download e upload compartilham outra. Dados ausentes aparecem como `--`. A escala de texto configurada continua respeitada.

O indicador de conexão mostra se o PC está disponível e há quanto tempo chegaram dados válidos. Toque nele para ajuda. O último layout permanece disponível ao desconectar; dados antigos não são apresentados como atuais.

Botões de ação exibem “Enviando comando…” e bloqueiam novos toques por 1,5 segundo. A ponte exibe o resultado recebido em uma mensagem separada. Esse bloqueio é temporário, não é confirmação de execução; ações em caixas de diálogo e controles contínuos não têm esse bloqueio individual. A confirmação informa envio, não garante que a aplicação de destino tenha concluído a ação.

O ícone de alerta no título de um cartão indica opções sem suporte. Toque para ver detalhes. O editor de cores avisa sobre contraste baixo para textos, ícones e linhas de gráfico, sem impedir o salvamento. São limiares de orientação, não uma certificação de acessibilidade; a legibilidade depende também do tamanho, brilho e condições reais de uso.

O aplicativo continua renderizando dados localmente. O modo de painel original é separado e usa imagem remota. A documentação das cores por página está em [cores-por-pagina.md](cores-por-pagina.md).

## Validação e instalação em 30/11/2026

O APK do workflow `46395080330` foi instalado no tablet Android 2.3.4. O painel abriu e o aviso de compatibilidade foi acionado no dispositivo. O workflow `46395287670` gerou o agente Windows com o editor atualizado. Foram aprovados 45 testes Python, 23 testes de aparência no navegador e os testes dos workflows Android e Windows. A verificação física cobriu inicialização, conexão, renderização e o diálogo de compatibilidade; não cobriu todas as ações e combinações de widgets.

O agente anterior está em `C:\projetos\phonebox-runtime\agent\PhoneBoxAgent-before-ui-21f05ff.exe`. O backup privado da configuração anterior está em `%APPDATA%\PhoneBox\config-before-ui-21f05ff.json`. O arquivo de configuração permaneceu inalterado e os IDs das nove páginas do agente coincidiram com o cache no tablet. Para reverter, encerre a ponte e o agente, aguarde a liberação do executável, restaure o backup do executável e reinicie ambos. Preserve a configuração atual antes de qualquer restauração.
