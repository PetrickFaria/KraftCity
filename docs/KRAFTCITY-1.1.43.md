# KraftCity 1.1.43

## A. Pedidos realizados

1. Corrigir o encaixe das leggings e botas do Soldado na pose parada e no movimento, incluindo a respiração de Fresh Animations.
2. Manter o Lenhador plantando em ciclos sucessivos quando houver mudas e posições válidas, inclusive após interrupções.
3. Permitir recontratar de graça um morador com histórico legítimo, preservando a cobrança inicial e o histórico por profissão.
4. Fixar a área do Padeiro em 9×9×9 acima do posto e permitir retirada física de trigo do descarte vinculado do Fazendeiro até 100 blocos, seguida de preparo e entrega do pão.

## B. Implementado

- `SoldierLegPoseCapture`, `FreshVillagerParts` e `SoldierLegCubeMixin` preservam as matrizes emitidas para as pernas e ocultam a túnica longa do Villager durante a renderização com leggings. A túnica gira com o tronco e seu tecido podia passar na frente das duas leggings. As botas e as leggings continuam seguindo as respectivas poses. A altura das duas peças ganhou uma pequena sobreposição na junção. Quando ambas as peças são vanilla, a geometria da pele encoberta é omitida durante a emissão, após registrar a sua pose. A alteração se restringe ao modelo Villager equipado com leggings.
- `LumberjackWork` e `IndustrialWork` retomam o replantio quando o Lenhador já está em sua área e dispõe de mudas. A busca adia a combinação de posição e espécie que falhou no momento do plantio, permitindo que as próximas tentativas avaliem outros locais. O diagnóstico de desenvolvimento distingue estoque vazio, restrições geométricas e rota/recusa. Mantém os afastamentos de três, cinco e sete blocos e os requisitos de solo, luz e espécie.
- `Employment`, `WorkMenu`, `LevelPaymentMenu`, `WorkScreen` e `WorkforceData` oferecem **Recontratar grátis** diretamente na lista de candidatos quando o servidor confirma histórico de profissão conhecida e nível válido. O servidor revalida posto, candidato e proteção. O nível e o XP ficam registrados por profissão. Uma atribuição antiga e comprovada com nível gravado como zero é normalizada para Lv1 ao encerrar o vínculo. Contratações iniciais continuam passando pelos cinco slots de dez esmeraldas.
- `BakerWork`, `IndustrialWork`, `IndustrialRules`, `IndustryNetwork` e `WorkPreview` usam a mesma geometria fixa do Padeiro, de Y+1 a Y+9, quatro blocos a cada lado. O contorno comercial segue azul. A busca por trigo permanece independente e usa até 100 blocos de distância do posto. `FarmerLogistics`, `DiscardChests` e `ArcaneDiscard` adaptam o acesso ao recipiente pela face alcançada e pelo vínculo do Fazendeiro, com leitura restrita a trigo nos armazenamentos compartilhados. As rotas de abastecimento e de retorno conferem a colisão real dos próximos passos e podem contornar um obstáculo antes de prosseguir. O Padeiro usa a altura real da terra arada e das trilhas ao escolher desvios e pode atravessar uma passagem aberta em etapas curtas. A lógica de quota acumulada, de 15 a 75 trigos conforme o nível, e a receita de três trigos por pão foram preservadas.
- O canal de emprego foi atualizado. Use 1.1.43 tanto no cliente quanto no servidor.

## C. Pendente

Os resultados e as limitações da validação são registrados no relatório da entrega, junto com as evidências.

## D. Correções adicionais

Nenhum sistema profissional fora dos quatro pedidos foi reformulado. A integração comercial só usa a autorização de um armazenamento compartilhado quando seu vínculo com o Fazendeiro continua válido.

## E. Testes e validações

Os testes de regressão incluem compras iniciais, recontratação sem custo, contorno 9×9×9, replantio de quatro espécies com 100 mudas e interrupção por tempestade, trajeto de dois lotes ao longo do expediente e limite de 100 blocos. Consulte os resultados da execução oficial no relatório da entrega.

## F. Entrega

Minecraft Java 1.19.2, Forge 43.5.0, Java 17. A versão 1.1.42 e seu JAR foram preservados. O relatório da entrega identifica o arquivo, o download, o SHA-256, o commit e o GitHub Actions.

## G. Tabela de acompanhamento

O relatório da entrega atribui um status a cada requisito a partir das evidências obtidas.
