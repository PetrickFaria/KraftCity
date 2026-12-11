# KraftCity 1.1.84 — Projeção do Papel de Esquema

Minecraft Java 1.19.2, Forge 43.5.0 e Java 17. Base aprovada 1.1.83, commit `1da3abecd407d00763d9fe8c51c6833fca22b468`.

## Controles

- Segure o **Papel de Esquema preenchido** na mão principal. A prévia mostra os modelos dos blocos e acompanha a mira. O bloco mirado fica no centro da base. Em dimensões pares, ele corresponde à coluna de menor coordenada entre as duas centrais.
- **Clique direito** fixa a projeção. O modo **Posicionar** permite escolher outro ponto. **Ctrl** fixa a distância da mira no ar e **Ctrl + rolagem** ajusta essa distância.
- **Alt + rolagem** percorre **Posicionar**, **Mover X/Z**, **Mover Y**, **Girar** e **Espelhar**. **Ctrl + rolagem** ajusta o modo ativo. Mire numa lateral para mudar X/Z ou espelhar o eixo. A rotação segue passos de 90° em torno do mesmo ponto da grade. Para mover Y, basta rolar no modo vertical.
- **Shift + rolagem** move quatro blocos na lateral apontada ou na direção horizontal da mira. **Shift + clique direito** abre as coordenadas X, Y e Z e os seletores de rotação e espelhamento.
- A tecla **O** abre o planejamento, onde aparecem materiais, blocos já corretos e conflitos. **Confirmar posição** salva o plano. Use **Construir** no posto para autorizar a execução profissional.

## Persistência e renderização

O papel guarda o esquema, a dimensão, a origem e as transformações aceitas. Reposicionar um papel já confirmado exige confirmar o novo plano. Um holograma fixado pode ser recuperado ao reabrir o mundo. A instalação de uma obra ainda depende do fluxo do posto.

A projeção usa as texturas e os estados usados na construção. Mover ou acompanhar a mira reaproveita a malha, que é montada em lotes quando o esquema ou a transformação muda. As faces ocultas entre blocos ficam fora da malha. Modelos de blocos animados sem malha convencional recebem um marcador de contorno. Os relatórios de terreno são processados pelo servidor em lotes e associados à posição examinada.

O fluxo usa a biblioteca e o formato NBT do KraftCity. O mod funciona sem o Create instalado. [Referência funcional do Create](https://github.com/Creators-of-Create/Create/wiki/Loading-a-Schematic)
