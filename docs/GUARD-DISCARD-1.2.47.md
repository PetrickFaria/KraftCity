# Guarnição em postos elevados

Na versão 1.2.46, a cópia do mundo Teste reproduziu 15 episódios de afastamento ou tentativa de saída da guarnição em 3.000 ticks. Um Arqueiro mantinha cinco bolas de slime no inventário e tinha um Baú Esmerálico vinculado três blocos abaixo da posição dos pés. A escada de mão ficava do lado oposto à rota de caminhada escolhida para o baú.

A navegação aceitava uma descida abrupta a partir da borda do bloco militar. Depois de 100 ticks sem progresso suficiente, o descarte cedia o controle à guarnição. O guarda voltava ao centro e, após a pausa de 100 ticks, a mesma rota era solicitada. O desvio chegou a 0,50 bloco. As memórias vanilla de caminhada e de olhar estavam vazias durante o ciclo.

O descarte de guardas a pé usa a rota existente de escada de mão para descer de um posto elevado e exige uma descida caminhável nas rotas pelo chão. Se uma tentativa falhar, ela para apenas a rota que havia assumido e mantém os itens para a próxima tentativa. A mesma regra vale para Guerreiros e Cavaleiros desmontados em Guarnecer.

O GameTest `raised_guard_uses_the_ladder_to_discard_and_waits_if_it_is_blocked` reproduz um baú três blocos abaixo. O teste verifica a transferência física pelo caminho da escada, a posição e a orientação durante a espera, a retenção dos itens quando o acesso está bloqueado e a retomada do descarte após restaurar a escada.
