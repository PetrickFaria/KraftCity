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

## C. Pendente e limites da validação

A cópia disponível do mundo do usuário é anterior ao relato com cerca de 100 mudas. O replantio com esse estoque foi reproduzido em um mundo de teste. A comparação gráfica usou o cliente com Fresh Animations 1.8, EMF 2.0.2 e ETF 6.0.1, com dois conjuntos mistos de ferro e diamante. Outros materiais de mods e a combinação com shaders carregados permanecem sem validação específica. A retirada real do Padeiro foi comprovada com barril e Baú Arcano (Fim) 1.0.5, e a entrega com baú variante do Quark. A compatibilidade com outros provedores de inventário cobre as interfaces existentes e depende do tipo de acesso exposto por cada mod.

## D. Diagnóstico e correções constatados

- A cópia do mundo tinha trigo no inventário profissional do Fazendeiro e nenhum descarte vinculado a ele. Depois de vincular um barril pela interface, os nove trigos foram coletados. O Padeiro parou em X=15,4963, Y=-42, Z=-19,7625, junto ao Baú Arcano em X=15, Y=-42, Z=-21. Trigo, cota e viagem pendente sobreviveram ao salvamento. Com a correção, o Padeiro contornou o bloco e foi observado na célula acima do posto em X=15, Y=-42, Z=-41. A segunda viagem reproduziu o bloqueio no sentido inverso. Um portão foi aberto na cópia para dar acesso ao barril dentro do cercado. No retorno, a terra arada e a trilha, um dezesseis avos abaixo de um bloco cheio, exigiram corrigir a altura de referência. Passos curtos permitiram passar entre as plantações pelo portão aberto. Foram preservados o vínculo, a cota e o trigo durante as reaberturas.
- O tecido abaixo do torso do Villager encobria as leggings de modo intermitente. A primeira alteração removeu esse cruzamento maior, mas uma captura frontal ainda mostrava um recorte perto da bota. A revisão ajustou a junção e registrou a pose antes de omitir a geometria de pele coberta quando ambas as peças são vanilla. Foram usados dois conjuntos completos em cliente Forge na mesma cópia do mundo.
- A versão anterior encaminhava todos os trabalhadores ao pagamento inicial pela interface. A nova confirmação gratuita usa os dados do servidor. O teste gráfico verificou o saldo do jogador e o retorno ao posto, e o cenário de salvamento conferiu a disponibilidade da recontratação após reabrir. Na cópia do mundo, o Soldado Lv5 foi demitido e recontratado na interface com zero esmeraldas no inventário do jogador e voltou com o equipamento. Um caso legado com nível efetivo Lv1 gravado como zero foi recuperado a partir da atribuição existente e preservou o XP.
- O Lenhador que já está na área pode voltar a procurar pontos de plantio depois de uma interrupção. Um ponto que falhou fica temporariamente fora da busca apenas para aquela espécie. A seleção ainda exige solo, iluminação, distâncias, espaço para crescer e autorização. Um cenário com 100 mudas e quatro pontos isolados confirmou quatro colocações distintas mantendo o estoque misturado. Reabri o mesmo mundo gerado numa segunda JVM, liberei um dos pontos durante a noite e confirmei que ficou vazio até o amanhecer. O Lenhador caminhou até lá, plantou uma muda da selva e salvou o quinto plantio com 95 mudas restantes. Fiz essa muda crescer com farinha de osso no cliente e entreguei o machado no posto. O trabalhador cortou todos os dez troncos, recolheu os dez e replantou no mesmo local. O salvamento registrou seis plantios.

## E. Resultados

- GitHub Actions da revisão de entrega. **371 GameTests executados, 371 aprovados e 0 reprovados.** Os 12 verificadores estáticos passaram. A suíte gráfica e a reabertura do mesmo mundo em outra JVM passaram. [GitHub Actions](https://github.com/PetrickFaria/KraftCity/actions/runs/46214484709)
- Seis GameTests direcionados locais passaram, incluindo quatro ciclos de replantio, ciclo com duas viagens do Padeiro, barril a 100 e rejeição a 101 blocos, geometrias da área, gratuidade e histórico legado. No GameTest de fornada, avançaram-se os passos de produção somente depois que a IA chegou fisicamente ao posto. Na cópia do mundo do usuário com 183 mods, a duração de 60 segundos por pão do Lv1 foi mantida. Os dois lotes retiraram 9 e 6 trigos no mesmo dia e depositaram 3 e 2 pães respectivamente no baú variante do Quark. Um trigo colocado depois permaneceu no barril. Uma nova rodada direcionada confirmou também as duas viagens, a distância de 100 blocos e a proteção de áreas sobrepostas.
- As rodadas de desenvolvimento corrigiram dois cenários de teste inadequados. Um ponto de plantio artificial sobrepunha a residência e o teste do limite do baú colocava o recipiente na camada abaixo do novo volume. Uma versão intermediária da suíte gráfica ainda esperava a abertura do pagamento num passo que agora confirma a recontratação. Após o ajuste, uma execução local excedeu o prazo de sincronização do Churrasqueiro. A repetição local passou nessa tela, completou a suíte gráfica e confirmou a persistência em outra JVM sem mudar a lógica de contratação. Na primeira rodada oficial integral, o teste das oito conversões industriais ainda esperava a antiga taxa de uma esmeralda do mesmo morador. A asserção passou a conferir a cobrança na primeira contratação e saldo intacto nas demais, além da conversão física de cada posto.

## F. Arquivos para download

- **Versão** 1.1.43, branch `fix/worker-armor-replant-rehire-baker`, commit validado `dd6343052e18e19fb05ad73e4b0965cb6486309f`.
- **JAR** `kraftcity-1.1.43.jar`, SHA-256 `bc52107bfd6171f17c23bc63137c1887b3763d67b14c52e9fff6015e5e0dd131`. [Download direto](https://raw.githubusercontent.com/PetrickFaria/KraftCity/refs/heads/downloads/kraftcity-1.1.43/kraftcity-1.1.43.jar)

## G. Acompanhamento por requisito

| Requisito | Status | Evidência |
| --- | --- | --- |
| Leggings encaixadas na pose parada | Concluído | Cliente instalado, capturas frontal e lateral com ferro e diamante. |
| Armadura acompanha a respiração | Concluído | Sequência de respiração do Villager com Fresh Animations, EMF e ETF. |
| Armadura sincronizada durante a caminhada | Concluído | Vídeos no cliente com Villager e Steve. O Villager também correu e atravessou um degrau. |
| Replantio em vários ciclos | Concluído | Quatro espécies e 100 mudas de partida. O sexto plantio ocorreu depois de cortar e recolher dez troncos de uma árvore da selva crescida no cliente. |
| Replantio após interrupções | Concluído | Tempestade validada no servidor Forge. O quinto plantio foi concluído após a noite e a reabertura em outra JVM. |
| Recontratação gratuita | Concluído | Interface oferece confirmação sem abrir o pagamento e preserva as esmeraldas disponíveis, com teste também sem esmeraldas. |
| Nível e XP preservados | Concluído | Histórico por profissão, cenário legado e reabertura em outra JVM. |
| Contratação inicial continua paga | Concluído | Teste do pagamento inicial e da interface de esmeraldas. |
| Área do Padeiro 9×9×9 | Concluído | Cálculo no servidor e prévia via o mesmo método. |
| Área começa acima do bloco | Concluído | Volume validado de Y+1 até Y+9. |
| Descartes vinculados até 100 blocos | Concluído | Trajeto físico com barril a 100 blocos. Barril a 101 ficou intacto. |
| Padeiro caminha e retira trigo | Concluído | Testes de caminho e duas coletas físicas na cópia do mundo. |
| Padeiro fabrica e deposita | Concluído | Testes no servidor e ciclo real com depósito no baú variante do Quark. |
| Armazenamento compartilhado Arcano | Concluído | No Baú Arcano (Fim) vinculado do canal 5, o Padeiro recolheu três trigos e deixou uma maçã dourada. No dia seguinte, a cota iniciou em três e o novo pão foi entregue no baú do Quark. |
| Persistência e regressões | Concluído | Suíte integral, reabertura em outra JVM e retomada do Padeiro com cota e trigo preservados. |
