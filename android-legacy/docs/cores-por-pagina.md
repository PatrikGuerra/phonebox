# Cores por página no PhoneBox Legacy

Cada página pode definir uma paleta própria no editor do PC. O agente envia essas cores ao cliente Android 2.3 junto com o layout. O tablet desenha os componentes localmente; não é necessário transmitir a tela.

## Configuração

1. No PC, abra as configurações do PhoneBox, entre em **Páginas** e selecione a página.
2. Abra **Cores da página**. Selecione as cores desejadas e use **Herdar** para remover uma escolha. **Herdar tudo** remove a paleta da página.
3. Use a prévia ao vivo para uma referência e salve. A prévia usa o renderizador moderno e pode diferir da aparência nativa do Android 2.3; confira o resultado no tablet.

As opções incluem fundo da página e da barra superior; fundo e borda dos cartões; títulos, textos principal e secundário; ícones; fundo e texto dos botões; estados pressionado e desativado; e cinco linhas do gráfico. O editor alerta quando encontra baixo contraste entre cores comuns de texto, ícone e fundo. O aviso não impede salvar e não substitui a verificação visual de todos os widgets e estados.

Valores não escolhidos seguem o tema e a cor de destaque globais. Os ajustes existentes de estilo, fonte, tamanho, espaçamento, preenchimento, borda e cantos continuam independentes. Um cartão configurado como transparente continua transparente. O conteúdo de um widget HTML, fotos, capas, notificações e cores de alerta não são recoloridos. Controles nativos do Android, como a parte gráfica de barras deslizantes e caixas de seleção, mantêm o estilo do sistema.

## Formato e herança

A propriedade opcional `palette` pertence à página e aceita cores opacas no formato `#RRGGBB`. Ausência ou `null` significa herdar. O agente normaliza cores válidas para maiúsculas e descarta valores inválidos. Um campo inválido não altera os demais. O tablet valida novamente antes de desenhar.

```json
{
  "id": "trabalho",
  "title": "Trabalho",
  "palette": {
    "background": "#101C2E",
    "headerBackground": "#14283C",
    "surface": "#1C3048",
    "border": "#46617A",
    "title": "#A5E6FF",
    "text": "#FFFFFF",
    "mutedText": "#C2D0DE",
    "icon": "#80D8FF",
    "buttonBackground": "#264C70",
    "buttonText": "#FFFFFF",
    "buttonPressed": "#35668F",
    "buttonDisabled": "#202D3B",
    "chart1": "#80D8FF",
    "chart2": "#A8E080",
    "chart3": "#FFC080",
    "chart4": "#C084FC",
    "chart5": "#FB7185"
  }
}
```

Campos omitidos conservam as cores do tema. A paleta é separada de `appearance`, portanto mudar ou restaurar um estilo de cartão não apaga as cores. As linhas do gráfico seguem a ordem das métricas escolhidas; o cliente legado mostra no máximo cinco, cada uma com legenda e unidade. As métricas disponíveis no legado são CPU, GPU, RAM, download e upload. As linhas de rede compartilham uma escala, diferente da escala percentual. Em cartões pequenos, role o conteúdo para acessar todas as legendas. A configuração da página, inclusive a paleta, faz parte da revisão do layout e do último layout salvo no tablet. Ao trocar de página, a paleta anterior é descartada; sem conexão, o último layout disponível continua visível com aviso de desconexão.

## Compatibilidade e recuperação

Um aplicativo Android antigo ignora a nova propriedade e conserva sua aparência anterior. O agente antigo não conhece `palette`: uma gravação da configuração feita por ele pode apagar essas cores. Antes de voltar para uma versão antiga, faça backup privado do `config.json` completo; restaure-o ao voltar para a versão nova. Não publique esse arquivo: ele pode conter dados e credenciais do usuário.

Para compilar e testar, execute os testes do agente, `node tools/test-page-palette.cjs`, os testes de aparência em `tools/ui-tests` e `python -m unittest discover -s android-legacy -p "test_*.py"`. Os workflows `legacy-agent.yml` e `legacy-android.yml` geram, respectivamente, o agente Windows e o APK assinado. Mantenha uma cópia do executável anterior e do arquivo de configuração fora do repositório antes de trocar a versão em uso.

## Implantação nesta máquina

Em 30/11/2026, o APK assinado com suporte a cinco linhas foi instalado no tablet conectado. O agente Windows validado foi instalado no caminho habitual `C:\projetos\phonebox-runtime\agent\PhoneBoxAgent.exe`. O executável anterior foi preservado em `C:\projetos\phonebox-runtime\agent\PhoneBoxAgent-before-palettes.exe`; a cópia do artefato validado está em `C:\projetos\phonebox-runtime\agent-palette-five-2c26813\PhoneBoxAgent.exe`. A ponte usa `C:\projetos\phonebox-runtime\legacy-bridge-launch.py`.

O backup privado criado imediatamente antes da troca está em `%APPDATA%\PhoneBox\config-before-palettes-20261130-061547.json`. Após a troca, o `config.json` permaneceu byte a byte igual ao backup e as nove páginas reais foram sincronizadas. Uma comparação das APIs identificou campos públicos adicionais e revisões de ícones atualizadas, sem campos públicos removidos. A comparação não registrou valores da configuração.

Para reverter o agente, encerre o agente e a ponte, faça outro backup privado do `config.json` atual e copie `PhoneBoxAgent-before-palettes.exe` sobre `PhoneBoxAgent.exe`. Reinicie o agente e depois a ponte. O backup mais recente é importante: o arquivo de 30/11 representa apenas o estado anterior à implantação. Ao voltar para o agente novo, restaure o executável validado e, se necessário, a configuração com as paletas. A versão antiga pode descartá-las ao salvar.

Foram verificados no dispositivo duas paletas diferentes, retorno ao tema herdado, cache offline, cinco legendas e cinco cores no gráfico. Também foram testados o salvamento em um agente isolado, a prévia e o aviso de contraste no navegador, além dos testes automatizados e dos dois workflows. Os dados usados nas páginas de teste eram simulados; depois, o layout real foi restaurado.

## Gradiente ambiente

Quando a página herda o fundo do tema, o cliente Android 2.3 desenha um brilho radial estático usando a cor de destaque configurada no PC. O tema AMOLED permanece preto e o tema graphite reduz a intensidade. Se a página definir uma cor de fundo própria, essa cor sólida prevalece, como no painel original. O efeito não usa streaming nem animação contínua. O gradiente é uma aproximação do brilho do painel: ainda não há editor de gradientes personalizados, malha do estilo glass, nem mudança da cor conforme a capa da música.
