# KraftCity 1.1.83 — Papel do Engenheiro

Base aprovada 1.1.82, commit `dd662314906f52cfb051df83d05e0454f6669cb6`. Minecraft Java 1.19.2, Forge 43.5.0 e Java 17.

## Controles

1. Com o **Papel do Engenheiro** na mão principal, clique com o botão direito para marcar o primeiro canto e repita para marcar o segundo. Os dois blocos entram na seleção em qualquer ordem.
2. Ao apontar para o ar, **Ctrl + rolagem** ajusta a distância do marcador. Um bloco sob a mira tem prioridade.
3. Com a caixa pronta, a face sob a mira fica destacada. **Ctrl + rolagem** desloca essa face um bloco a cada passo, sem trocar o item na barra rápida.
4. **Shift + botão direito** limpa o rascunho. Os esquemas salvos e as obras continuam na biblioteca.
5. Um terceiro clique direito abre a nomeação. **Cancelar** ou **Esc** retorna à caixa. **Salvar** registra o esquema na biblioteca e encerra a seleção. Esquemas duplicados e nomes inválidos são recusados.

## Biblioteca e construção

A captura grava posições relativas e estados de blocos no formato Structure NBT que o Construtor já usa. A biblioteca aceita a seleção dimensionada, em chunks carregados e sob as permissões aplicáveis. Blocos administrativos são recusados. Dados de entidades e inventários de contêineres ficam fora do esquema.

A exportação usa nomes internos únicos em `config/kraftcity/schematics/kc-<UUID>.nbt` na instância que hospeda o mundo. Em servidor dedicado o arquivo fica no servidor. A biblioteca do mundo permanece disponível mesmo se a exportação falhar.

O fluxo tem como referência o Esquema e Pena do Create e roda com o KraftCity e Forge. A captura integra-se à biblioteca, à prévia, ao posicionamento, à rotação, ao espelhamento e à construção física e cooperativa já existentes. [Documentação do Create](https://github.com/Creators-of-Create/Create/wiki/Saving-a-Schematic)
