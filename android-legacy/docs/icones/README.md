# Ícones do PhoneBox Legacy

Esta pasta contém os 12 ícones predefinidos em `PanelIcon.java`, exportados individualmente em PNG de 256 × 256 pixels, com fundo transparente. `catalogo.png` reúne todos em uma imagem; `icones.zip` contém os PNGs individuais.

| Arquivo | Uso |
| --- | --- |
| `back.png`, `forward.png` | Página anterior e próxima página |
| `clock.png`, `media.png` | Relógio e mídia |
| `cpu.png`, `gpu.png`, `ram.png`, `net.png` | Processador, GPU, memória e rede |
| `previous.png`, `next.png` | Faixa anterior e próxima faixa |
| `play.png`, `pause.png` | Reprodução e pausa |

CPU e GPU compartilham o mesmo desenho no app atual. Os ícones de widgets usam a cor de destaque padrão (`#54dfbd`); os controles usam `#eaf4ff`. O editor pode alterar a cor de destaque dos widgets.

Os PNGs são reproduções da geometria de `../../app/src/main/java/net/oxog/phonebox/legacy/PanelIcon.java`, renderizadas com Pillow. A suavização pode diferir ligeiramente do Android. Para regenerá-los, instale Pillow e execute `python renderizar.py` nesta pasta. Se `PanelIcon.java` mudar, atualize também a geometria de `renderizar.py` antes de regenerar.
