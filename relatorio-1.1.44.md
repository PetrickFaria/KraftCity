# KraftCity 1.1.44

Minecraft Java 1.19.2 · Forge 43.5.0 · Java 17

## A. Pedidos realizados

1. Restringir o replantio a locais e espécies escolhidos pelo jogador, com suporte a árvores 2×2 e persistência.
2. Remover os afastamentos de 3, 5 e 7 blocos. Respeitar área ativa, solo, blocos existentes e permissões.
3. Reproduzir no save fornecido a corrida do Apicultor para os limites do Coletor. Preservar as saídas autorizadas e a prioridade do Apicultor para seus recursos.
4. Definir um intervalo ocioso de 100 ticks de caminhada e 60 ticks de pausa. Ceder a navegação quando houver trabalho.
5. Revalidar a coleta física do Soldado em Guarnecer, o retorno ao posto e a regra de descarte.
6. Ampliar as áreas do Apicultor para 11×11×7, 13×13×7, 15×15×7, 17×17×7 e 19×19×7, mantendo a escolha manual e migrando as opções antigas pelo índice.
7. Condicionar a reprodução à capacidade das colmeias ativas, ao nível e à área. Contar abelhas vinculadas em voo ou alojadas e vagas tomadas por outras abelhas.
8. Validar a versão no jogo, pelos testes automatizados e por reabertura do mundo. Entregar o JAR com download direto e SHA-256.

## B. Implementação

- **Lenhador.** LumberjackPlantings registra a espécie e as posições por dimensão. IndustrialEvents registra a colocação real feita pelo jogador. Os mixins LumberjackTreeGrowthMixin e LumberjackMegaTreeGrowthMixin associam a árvore gerada às mudas. LumberjackWork autoriza o replantio depois do corte completo. Falta de estoque, solo incompatível ou posição ocupada mantém a tarefa pendente.
- **Navegação do Apicultor.** No save, o posto do Apicultor fica em (-12, -43, -10) e o do Coletor em (-6, -43, -16). No tick 971179, o Apicultor iniciou o retorno ao apiário. No tick 971239, WorkplaceVisits encontrou o trabalhador fora de seu apiário e dentro da área 55×55 do Coletor. Substituiu a rota por um destino no perímetro do Coletor em (-8, -42, 12). Essa rota também suspendia o trabalho enquanto a saída estava ativa. WorkplaceVisits agora respeita a navegação do Apicultor em serviço. ApiaryWork, FarmerLogistics e IndustrialIdle limitam os destinos de trabalho e caminhada à área do apiário.
- **Deslocamento residencial.** A comparação também capturou saídas autorizadas por VillagerResidenceEvents.tickEmeraldTransfer. Na 1.1.44, a rotina encaminhou o trabalhador para (-1, -42, -10) e (5, -42, 6) durante o transporte de esmeraldas. O rastreamento de todas as rotas dessa amostra não registrou uma ordem de saída pelo perímetro do Coletor.
- **Ócio.** IndustrialIdle limita a janela de caminhada a 100 ticks e aplica 60 ticks de pausa. IndustrialEvents encerra a caminhada no limite. Se chegar cedo a um destino, o trabalhador pode escolher outro ponto seguro dentro da mesma janela.
- **Soldado.** Military e MilitaryLoot já realizavam coleta física até 25 blocos no modo Guarnecer, priorizavam ameaças e voltavam ao mesmo posto. Os testes revalidaram o comportamento e a condição de descarte com inventário cheio ou na rotina noturna.
- **Área e reprodução.** IndustrialRules, IndustrialWork, WorkPreview e WorkScreen usam as novas dimensões. O volume vai de Y+1 a Y+7, centralizado horizontalmente no posto. A interface exibe os cinco tamanhos e respeita os bloqueios por nível. ApiaryWork conta colmeias físicas e suas vagas, verifica o cadastro de abelhas vinculadas e recalcula o limite antes de gastar flores e no nascimento. A domesticação inicial continua possível sem colmeia.

## C. Pendências

A validação prevista para a entrega foi concluída.

## D. Correção adicional

O primeiro carregamento de uma cópia com o JAR 1.1.43 encerrou o servidor integrado em BeePollinateGoal.tick, ao tentar usar uma flor sem posição. ApiaryBeePollinationMixin agora interrompe esse objetivo quando a referência à flor desaparece. As aberturas seguintes ocorreram no perfil completo de 183 mods.

## E. Testes e validações

- Base 1.1.43 preservada no commit dd6343052e18e19fb05ad73e4b0965cb6486309f, com SHA-256 do JAR bc52107bfd6171f17c23bc63137c1887b3763d67b14c52e9fff6015e5e0dd131. [GitHub Actions da base](https://github.com/PetrickFaria/KraftCity/actions/runs/46214484709)
- O arquivo Teste.rar original conservou o SHA-256 8adada6412f7a65ea92530d2661b6ed26091dfd455ce9a334833b9774e08364c. Usei cópias independentes para o controle e a 1.1.44. O controle recebeu apenas a proteção contra o crash e o rastreamento temporário para localizar a causa.
- No save com a 1.1.44, a opção 11×11 migrou para 15×15×7 uma vez e os 15 vínculos de abelhas foram preservados. Na reabertura da mesma cópia em outra JVM, as 60 amostras de posição permaneceram dentro da área. Em uma cópia nova, confirmei pelo rastreamento que a saída observada durante o teste correspondia ao transporte residencial de esmeraldas.
- Na reabertura do mundo dos GameTests em outro servidor Forge, os registros persistidos de bétula e carvalho escuro 2×2 voltaram a associar as árvores que cresceram às cinco posições originais. Depois do corte, gravei as duas tarefas pendentes. Na JVM seguinte, com as quantidades exatas nos inventários de teste, os trabalhadores replantaram e consumiram uma muda de bétula e quatro mudas de carvalho escuro. As duas tarefas saíram da fila.
- Testes direcionados executados no Forge com 10 aprovados e 0 reprovados. Cobriram replantio exato, árvore natural, estoque de espécie incorreta, árvores 2×2, sobreposição do apiário e Coletor, capacidade das colmeias, dimensões e migração, ócio e coleta em Guarnecer.
- Os 12 verificadores estáticos passaram.
- A execução oficial registrou 371 GameTests aprovados e 0 reprovados.
- A suíte gráfica oficial aprovou a interface, as cenas de regressão e a persistência em outra JVM.
- Durante a validação local, ajustei as montagens dos testes de replantio para isolar o estoque e garantir piso caminhável. A primeira execução oficial aprovou 370 testes. A cena que falhou foi transferida para uma faixa vertical reservada para isolar os ninhos e cercas de outros lotes, e os quatro testes direcionados dessa área passaram. A checagem separada dos artefatos gráficos verificou os registros e as capturas das duas JVMs após o limite de tempo do processo local.

## F. Entrega

- Versão 1.1.44.
- Branch fix/player-replant-apiary-navigation.
- Commit 1b0e52f403f68633cadad6aae4865b3980ab4b81.
- [GitHub Actions](https://github.com/PetrickFaria/KraftCity/actions/runs/46225386240)
- [Download direto de kraftcity-1.1.44.jar](https://raw.githubusercontent.com/PetrickFaria/KraftCity/6c0a26d454695813c88bf0db4e09b1967e98ded4/kraftcity-1.1.44.jar)
- SHA-256 a38ec373203ad2eacb8cb2114f00785c9c7c1cbc48e23bf2ef0b85dfedc929b6.

## G. Acompanhamento

| Requisito | Status | Evidência |
|---|---|---|
| Replantio somente em locais definidos pelo jogador | Concluído | GameTests de plantio livre, árvore natural e replantio autorizado |
| Replantio da mesma espécie | Concluído | Estoque de carvalho recusado na reposição de bétula |
| Posição original preservada | Concluído | Bétula 1×1 e carvalho escuro 2×2 replantados nas posições registradas |
| Remoção das antigas restrições de distância | Concluído | Replantio perto da borda e de obstáculo físico, com proteção de posição ocupada |
| Persistência dos locais de replantio | Concluído | As cinco posições originais foram reconhecidas em outra JVM |
| Apicultor não corre para os limites do Coletor | Concluído | Rastreamento no save e GameTest com apiário dentro da área do Coletor |
| Caminhada ociosa de cinco segundos | Concluído | Janela de 100 ticks e GameTest com interrupção ao surgir trabalho |
| Pausa de três segundos | Concluído | Pausa programada de 60 ticks, observada entre deslocamentos no save |
| Soldado guarnecendo recolhe itens | Concluído | Coleta física próxima e a 25 blocos |
| Soldado retorna ao posto após coleta | Concluído | Retorno ao mesmo ponto no GameTest em Guarnecer |
| Soldado preserva a regra de descarte | Concluído | Coleta fica no inventário e o descarte ocorre com estoque cheio ou à noite |
| Área Apicultor Lv1 11×11×7 | Concluído | GameTest de dimensões e interface no cliente |
| Área Apicultor Lv2 13×13×7 | Concluído | GameTest de dimensões e seleção por nível |
| Área Apicultor Lv3 15×15×7 | Concluído | GameTest e seleção migrada no save |
| Área Apicultor Lv4 17×17×7 | Concluído | GameTest de dimensões e seleção por nível |
| Área Apicultor Lv5 19×19×7 | Concluído | GameTest de dimensões, capacidade e seleção por nível |
| Reprodução limitada pelas colmeias ativas | Concluído | Três vínculos com uma colmeia bloqueiam reprodução. Outra colmeia livre abre vagas |
| Contagem correta de abelhas dentro das colmeias | Concluído | GameTest de abelha vinculada alojada e vagas tomadas por ocupantes selvagens |
| Migração de mundos antigos | Concluído | Cinco opções migradas uma vez e seleção mantida ao reabrir |
| Ausência de regressões na suíte | Concluído | 371 GameTests, 12 verificadores e suíte gráfica oficial aprovados |
