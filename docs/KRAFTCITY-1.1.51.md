# Açougueiros em 1.1.51

## Área e migração

| Nível | Área selecionável máxima | Adultos administrados |
|---|---|---|
| 1 | 7×7×5 | 2 |
| 2 | 9×9×5 | 3 |
| 3 | 11×11×5 | 4 |
| 4 | 13×13×5 | 5 |
| 5 | 15×15×5 | 6 |

A seleção fica no posto e pode ser menor que o máximo do nível. Uma seleção antiga válida de 7 a 13 blocos mantém sua largura até o limite atual do trabalhador. A seleção antiga de 5 blocos passa ao mínimo de 7. Postos sem seleção começam em 7. A visualização e a rotina usam o mesmo volume, com o posto no centro e dois blocos acima e abaixo.

## Criação e abastecimento

Candidatos adultos precisam permanecer na área por pelo menos 60 ticks observados. Os vínculos são registrados por UUID e em ordem de admissão. Um adulto que sai da área por tempo suficiente libera sua vaga. Animais já cadastrados no sistema antigo são considerados primeiro. O posto leva em conta a identidade do emprego para que uma demissão seguida de nova contratação não herde um ciclo da contratação anterior.

O Açougueiro usa alimentos aceitos por ambos os animais e pode buscar alimentos nos descartes vinculados dos Fazendeiros. Ele alimenta os dois adultos presencialmente. O Minecraft executa a reprodução, o nascimento e o crescimento. O posto registra o filhote do ciclo. Somente quando ele cresce e há dois adultos da mesma espécie disponíveis o trabalhador pode abater o membro mais antigo e incorporar o adulto mais jovem.

A ordenha troca um balde vazio por um de leite e aguarda 1.200 ticks antes da próxima ordenha profissional. O sistema reutiliza os baldes devolvidos pelo Confeiteiro. Os ovos de galinhas vinculadas recebem a origem profissional no momento da postura vanilla. A coleta física e os descartes usam as rotinas industriais.

## Cercado

O Açougueiro procura troncos compatíveis com receitas de cercas e portões nos descartes vinculados dos Lenhadores. Usa as receitas carregadas pelo servidor e conserva as sobras de tábuas, gravetos e cercas para o próximo trecho. Coloca cada peça presencialmente. O mundo registra as peças instaladas e o posto guarda os materiais em uso.

O perímetro acompanha a área selecionada. O trabalhador aproveita cercas e portões existentes no nível de trabalho e preserva o perímetro anterior após expansão. Se o terreno não fornece apoio contínuo no nível escolhido ou há obstruções, o posto indica a pendência. Um cercado anterior completamente fechado sem portão precisa de uma abertura feita pelo jogador.
