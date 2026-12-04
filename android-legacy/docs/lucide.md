# Ícones Lucide no PhoneBox

O Android legado, o editor e o painel web usam a fonte local `lucide-static` 1.84.0. A cópia web é idêntica à fonte do tablet e contém os mesmos nomes e códigos. Os arquivos são distribuídos no aplicativo e no agente; não é necessária conexão com a internet. Os avisos de licença ISC e MIT acompanham a fonte em `app/src/main/assets/lucide/`.

No editor, use o seletor **Escolher ícone Lucide** em uma página ou atalho, pesquise pelo nome e selecione o resultado. Também é possível digitar `lucide:heart-pulse` ou outro nome do catálogo instalado. A busca é paginada em grupos de 60 para manter a interface responsiva. Emojis reconhecidos continuam funcionando. Um nome desconhecido é sinalizado no editor e permanece como texto na prévia; no tablet, o atalho permanece sem imagem. O site da Lucide pode listar ícones ainda não presentes na versão instalada.

Os ícones usam a cor e o tamanho definidos pelo contexto. O mesmo glifo pode ter pequenas diferenças de suavização e alinhamento entre navegador e Android 2.3. Os ícones estáticos não executam animações. A sincronização de imagens personalizadas para o tablet legado continua fora desse recurso.

## Atualização da fonte

Atualize em conjunto `app/src/main/assets/lucide/lucide.ttf`, `codepoints.json`, `emoji.json` e as licenças, preservando a compatibilidade do Android legado. Depois execute na raiz do repositório:

```sh
python tools/sync-lucide.py
```

Isso copia a fonte e atualiza os mapas usados pelo navegador. Atualize o número de versão nesta documentação e em `lucide.js`. Execute os testes `lucide-parity.spec.js`, `emoji-icons.spec.js` e `icon-size.spec.js`, compile o agente e confira no tablet. O teste de paridade compara os códigos e o hash da fonte entre as duas plataformas.
