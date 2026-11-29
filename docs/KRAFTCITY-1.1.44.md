# KraftCity 1.1.44

Minecraft Java 1.19.2 · Forge 43.5.0 · Java 17

## A. Pedidos realizados

1. Replantar só árvores originadas de mudas colocadas pelo jogador, na posição exata, com a mesma espécie, incluindo grupos 2×2. Persistir a procedência e a fila após salvar.
2. Remover os antigos afastamentos de 3, 5 e 7 blocos. Verificar área ativa, solo, blocos existentes e permissões antes de plantar.
3. Reproduzir no save fornecido a saída do Apicultor de sua área quando há sobreposição com o Coletor. Preservar as saídas de segurança, as entregas e a prioridade dos recursos.
4. Definir 100 ticks de caminhada ociosa e 60 ticks de pausa para os trabalhadores industriais, com prioridade para as tarefas.
5. Confirmar que o Soldado em Guarnecer percorre o caminho até o saque elegível, volta ao posto e só vai ao descarte com o inventário cheio ou no encerramento do dia.
6. Migrar as cinco seleções antigas do apiário para 11×11×7, 13×13×7, 15×15×7, 17×17×7 e 19×19×7, mantendo a escolha manual para cada nível e o volume de Y+1 a Y+7.
7. Limitar a reprodução a três abelhas por colmeia ativa, respeitando nível, área, abelhas vinculadas em voo ou alojadas e vagas tomadas por outras abelhas.
8. Executar as verificações e publicar o JAR instalável com download direto e SHA-256.

## B. Implementação

- *Lenhador.* `LumberjackPlantings` persiste a posição e o bloco da muda, por dimensão. As rotinas de crescimento associam o tronco confirmado à colocação anterior. Depois que o Lenhador termina o corte, o registro passa a autorizar o replantio. A tarefa aguarda o estoque correto e uma posição livre. Árvores naturais continuam cortáveis. `IndustrialEvents`, `LumberjackWork` e os dois mixins de crescimento ligam as etapas.
- *Apicultor.* `IndustrialRules`, `IndustrialWork` e `WorkPreview` calculam o mesmo volume para o servidor e a prévia. `WorkScreen` exibe as cinco dimensões e `Employment` inicializa novos contratados na primeira opção. A revisão da navegação envolve `WorkplaceVisits`, `IndustrialIdle`, `ApiaryWork` e `FarmerLogistics`.
- *Colmeias.* `ApiaryWork` usa as colmeias colocadas e em uso no apiário. Desconta ocupantes de fora do vínculo e conta as abelhas vinculadas pelo cadastro persistente, inclusive as que se encontram em colmeias. Verifica a capacidade antes de gastar flores e antes de aceitar o nascimento. A domesticação inicial continua possível sem colmeia.
- *Ócio.* `IndustrialIdle` permite destinos curtos consecutivos até o fim da janela. `IndustrialEvents` encerra a caminhada no limite de 100 ticks, sem interromper uma rota de trabalho que já tenha assumido a navegação.
- *Guarnecer.* `Military` e `MilitaryLoot` já priorizavam ameaças, faziam coleta física até 25 blocos, retornavam ao posto e preservavam os limites de descarte em 1.1.43. Foram mantidos para a revalidação.

## C. Pendências

A nova execução oficial e a publicação desta versão ainda estão em andamento.

## D. Correção adicional

A versão 1.1.43 encerrou o servidor integrado ao abrir uma cópia de `Teste.rar`. Uma abelha que estava executando o objetivo de polinização ficou sem a posição da flor. `ApiaryBeePollinationMixin` encerra o objetivo quando a referência deixa de existir e evita que o tick continue com uma posição nula.

## E. Testes e evidências

- Base preservada em `dd6343052e18e19fb05ad73e4b0965cb6486309f`, com a execução aprovada da versão 1.1.43. [GitHub Actions da base](https://github.com/PetrickFaria/KraftCity/actions/runs/46214484709)
- SHA-256 do `Teste.rar` preservado: `8adada6412f7a65ea92530d2661b6ed26091dfd455ce9a334833b9774e08364c`. O Apicultor está ligado ao posto em `(-12, -43, -10)`, com seleção anterior de 11×11. O posto do Coletor em `(-6, -43, -16)` tem seleção de 55×55.
- Os 12 verificadores estáticos foram aprovados na primeira rodada local. A suíte completa, a validação visual e a persistência serão registradas aqui após concluídas.
- No save fornecido, o retorno ao apiário foi substituído por uma rota de `WorkplaceVisits` para o perímetro do Coletor em `(-8, -42, 12)`. O rastreamento da correção também confirmou que o transporte residencial de esmeraldas ainda pôde sair do apiário. Ao reabrir a cópia em outra JVM, as 60 posições amostradas ficaram dentro do apiário e a seleção migrada foi mantida em 15×15×7.
- Os 10 GameTests direcionados foram aprovados. No mundo dessa rodada, reabri a fila de replantio em outro servidor Forge e confirmei uma muda de bétula e quatro de carvalho escuro replantadas nas cinco posições registradas.
- A primeira execução oficial registrou 370 aprovações e uma falha na cena de recolocação do ninho em cerca isolada. A cena passou para uma altura reservada no mundo de testes para isolar a área ampliada dos outros lotes. As verificações de estoque, orientação, mel e abelha alojada continuam ativas. Os quatro GameTests direcionados de colmeias passaram após o isolamento. [Primeira execução oficial](https://github.com/PetrickFaria/KraftCity/actions/runs/46223243342)

## F. Entrega

A branch de trabalho é `fix/player-replant-apiary-navigation`. O JAR final de 1.1.44 depende do resultado da validação.

## G. Acompanhamento

| Requisito | Status | Evidência atual |
|---|---|---|
| Replantio somente em locais definidos pelo jogador | Parcial | Registro de colocação e conclusão do corte implementados |
| Replantio da mesma espécie | Parcial | Validação pelo identificador do bloco da muda |
| Posição original preservada | Parcial | Registro da posição exata e das quatro posições para grupos 2×2 |
| Remoção das antigas restrições de distância | Parcial | Afastamentos substituídos pela validação do local registrado |
| Persistência dos locais de replantio | Parcial | Registro persistido por dimensão. Reabertura em validação |
| Apicultor não corre para os limites do Coletor | Parcial | Deslocamento reproduzido em uma cópia. Correção em validação |
| Caminhada ociosa de cinco segundos | Parcial | Limite de 100 ticks implementado |
| Pausa de três segundos | Parcial | Pausa de 60 ticks implementada |
| Soldado guarnecendo recolhe itens | Parcial | Comportamento existente preservado. Revalidação em andamento |
| Soldado volta após recolher | Parcial | Comportamento existente preservado. Revalidação em andamento |
| Soldado preserva a regra de descarte | Parcial | Comportamento existente preservado. Revalidação em andamento |
| Área Lv1 de 11×11×7 | Parcial | Implementada no servidor e na interface |
| Área Lv2 de 13×13×7 | Parcial | Implementada no servidor e na interface |
| Área Lv3 de 15×15×7 | Parcial | Implementada no servidor e na interface |
| Área Lv4 de 17×17×7 | Parcial | Implementada no servidor e na interface |
| Área Lv5 de 19×19×7 | Parcial | Implementada no servidor e na interface |
| Reprodução limitada pelas colmeias ativas | Parcial | Limite calculado antes de gastar flores e no nascimento |
| Abelhas alojadas incluídas na contagem | Parcial | Roster persistente e leitura de ocupantes |
| Migração das seleções antigas | Parcial | Conversão única pelo índice guardada em NBT |
| Ausência de regressões | Pendente | Suítes completas em andamento |
