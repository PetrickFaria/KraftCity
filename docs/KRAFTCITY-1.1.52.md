# KraftCity 1.1.52

Minecraft Java 1.19.2, Forge 43.5.0 e Java 17. O identificador do mod continua sendo `residenciasaldeoes`. A atualização parte da 1.1.51.

## Açougueiro, Pastoreiro e Criador

- Os postos usam cinco camadas acima do bloco, de Y+1 a Y+5. Os níveis desbloqueiam larguras de 7, 9, 11, 13 e 15 blocos. A seleção cabe ao jogador, com capacidade de dois a seis animais conforme o nível.
- O cercado externo fica a um bloco do limite horizontal. O portão controla a entrada de animais quando o posto está lotado. Os registros distinguem os animais admitidos e os filhotes da produção.
- O trabalhador procura apoio e passagem física para construir. Ele mantém a contenção anterior durante a ampliação e conduz animais registrados antes de confirmar uma redução. Recupera materiais de peças registradas pelo próprio posto depois de fechar o novo perímetro.
- Cada tronco fornece dez peças da madeira correspondente. O estoque e o crédito que sobram são persistidos.
- As duas páginas do posto separam inventário e configurações. Os slots profissionais e a capacidade ficam visíveis na página de trabalho.

## Abastecimento e processamento

- Na versão 1.1.52, o alcance entre profissões era de 250 blocos, medido pela distância euclidiana em três dimensões entre o posto solicitante e o contêiner vinculado do fornecedor. As rotas usam postos cadastrados e chunks disponíveis. A retirada exige chegada ao contêiner e respeita suas proteções.
- O Apicultor pode buscar um tronco do Lenhador e obter quatro tábuas. A receita da colmeia continua usando três tábuas e seis favos.
- Os profissionais Comerciais caminham nas rotas de trabalho. O Confeiteiro transfere cada ingrediente assim que fica disponível. O Churrasqueiro circula enquanto ocioso e prepara carne sem combustível. O bloco acende durante o preparo, com fumaça discreta.
- Padeiro e Confeiteiro movem os dois braços durante a fabricação. O Churrasqueiro move o direito. Os modos Villager e Steve mantêm seus próprios modelos e skins.
- O tempo de fabricação de 1.200 ticks e as cotas existentes continuam em vigor. O Bloco de Açougueiro tem um modelo de defumador com frente própria.

## Progressão, estoque e Lenhador

- A recontratação recupera o histórico registrado para a mesma profissão. Uma profissão inédita usa o custo e a progressão iniciais.
- A remoção de um posto Industrial ou Comercial devolve o bloco genérico correspondente e os itens do posto. Ingredientes de uma produção parcial são recuperados. O histórico do trabalhador permanece disponível.
- Os estoques preservam as quantidades gravadas, inclusive pilhas antigas acima do limite padrão. Os dados dos postos e o original do mundo de comparação foram preservados.
- A área do Lenhador vai de Y−15 a Y+25. A análise de árvores aplica a regra de inclusão da árvore na área. A geometria do Coletor conserva suas próprias dimensões.

## Validação

A validação da compilação é anexada pelo GitHub Actions, junto com o JAR, o código-fonte, os logs Forge, as capturas e o SHA-256. Os testes incluem fluxo de abastecimento, cercados, fabricação, estoque, recontratação, interface e reabertura do mesmo mundo em outra JVM.
