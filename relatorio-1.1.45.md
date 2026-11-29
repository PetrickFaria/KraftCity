# KraftCity 1.1.45

## A. Pedidos realizados

- Concluir corte, remoção de folhas, coleta e replantio por árvore. Preservar a espécie, a posição registrada, as quatro mudas quando aplicável e a espera de 100 ticks desde o último corte.
- Reter recursos florestais durante o expediente enquanto houver capacidade. Depositar excedentes no baú vinculado quando a capacidade bloquear o trabalho ou durante o fechamento noturno.
- Preservar as cores, a transparência e o padrão das mangas ao alternar a pose do modelo Villager.
- Variar as rotas ociosas, manter o ciclo de caminhada e pausa e permitir acesso ao próprio território compartilhado com outra profissão.
- Corrigir divergências entre posto, contratação e registro do Coletor. Preservar regras de coleta, nível, XP e estoque.
- Usar caminhada para o passeio e corrida moderada para tarefas, com os ritmos existentes do Fazendeiro, dos Soldados e do retorno residencial.
- Validar no Forge 43.5.0 com Java 17, incluindo movimentação física, gráficos, outra JVM e o JAR do GitHub Actions.

## B. Implementação

- `LumberjackWork.java` grava a conclusão do corte e prioriza a coleta e a muda correspondente antes da próxima árvore. Replantios sem muda ou sem posição utilizável continuam na fila persistente.
- `FarmerLogistics.java` verifica a geometria das rotas do Coletor e abandona tentativas sem avanço. A coleta também verifica a capacidade para o item elegível, incluindo espaço em pilhas compatíveis. O Lenhador usa o baú vinculado, oferece os excedentes e retoma a coleta.
- `IndustrialIdle.java` considera seis destinos recentes e usa caminhos acessíveis dentro dos próprios limites. A propriedade profissional dos itens continua sendo verificada na coleta.
- `Employment.java` reconcilia o Coletor quando o aldeão, o bloco carregado e o posto ativo conferem. O estoque continua pertencendo ao posto e o nível e XP são recuperados do histórico. A profissão vanilla `minecraft:none` é esperada para o emprego personalizado do KraftCity.
- `Employment.java`, `FarmerLogistics.java`, `ApiaryWork.java`, `LumberjackWork.java`, `IndustrialWork.java` e `CommercialWork.java` usam os ritmos de 0,50 para passeio e 0,80 para rotas de trabalho nos pontos pertinentes, sem alterar o atributo-base ou os temporizadores de produção.
- `WorkerTextures.java` adapta os pixels da manga para os braços retos. A adaptação mantém a resolução nativa, o alfa dos texels e a altura original do punho.

## C. Pendências

A média em blocos por tick foi medida no Coletor. As rotas do Lenhador, do Apicultor e do Padeiro também tiveram medições durante movimento físico, com os resultados registrados abaixo. A cópia de Teste reproduziu a paralisação física junto ao Baú Arcano com o vínculo ativo. O cenário direcionado de cadastro reproduziu separadamente a perda do registro e confirmou a recuperação a partir do posto.

## D. Correções adicionais

A rodada completa expôs interferências entre os cenários de teste. Em `IndustryGameTests.java`, as montagens florestais ganharam plataformas isoladas e passaram a manter o Bloco Residencial durante a preparação do terreno. Os aldeões da montagem são registrados no chunk do posto antes da contratação. `ApiaryHiveStock.java` usa o ponto real de interação com a cerca ao calcular a chegada do Apicultor. A coleta florestal detecta uma aproximação sem progresso. Após 200 ticks sem transferir recursos da árvore, o Lenhador conclui a tentativa de coleta, segue para o replantio e deixa os itens restantes no chão para nova tentativa. A rota para o replantio tem uma fase persistida para impedir que uma nova coleta a tome novamente. O alcance na margem do Fazendeiro passou a considerar um item flutuando abaixo dos pés, mantendo a verificação de distância e colisão. A expectativa de descarte do estoque parcial foi ajustada para verificar que a transferência começa no turno noturno, conforme a nova regra solicitada.

## E. Testes e validações

- GameTests oficiais. 373 executados, 373 aprovados e 0 reprovados.
- GameTests locais da revisão final. 373 executados e 373 aprovados.
- Verificações estáticas. Os 12 verificadores passaram.
- Suíte gráfica. Cliente Minecraft aprovado na execução oficial.
- Reabertura do mundo em outra JVM. O mesmo mundo passou na segunda JVM, incluindo estoque, empregos e retomada das tarefas.
- Ritmo físico do Coletor em terreno plano. O cenário mediu aproximadamente 0,115 bloco/tick no passeio e 0,255 bloco/tick a caminho de um item, seguido da coleta.
- Ritmos de navegação em movimento real. O valor observado foi 0,40 no Lenhador durante as rotas para árvores e manuseio de recursos. O Apicultor atingiu 0,40 ao buscar favos. No Padeiro, a ida ao trigo, o retorno ao posto e a entrega atingiram 0,40. Esses valores são do controle de movimento do jogo.
- Evidência específica da skin original. O PNG original foi capturado com braços cruzados e retos no modelo Villager, com e sem Fresh Animations 1.8, EMF 2.0.2 e ETF 6.0.1. O machado e as mangas foram vistos em uso. A mesma skin e o corte ativo voltaram na segunda JVM.

- Cópia do mundo `Teste`. O perfil Forge carregou 183 mods. O Coletor recolheu três couros marcados. Na segunda JVM, o mesmo Coletor voltou a circular com os três itens preservados no posto. Uma prova adicional reproduziu a paralisação junto a um Baú Arcano. Ao reabrir o save travado na revisão atual, o Coletor contornou o baú, recolheu os dois couros pendentes e retomou o passeio. Os dois itens foram conferidos no arquivo do posto após salvar.
- Testes direcionados. Dez passaram na revisão atual, incluindo o trigo na correnteza, o terceiro replantio e a instalação do ninho. Oito também passaram em duas sementes de diagnóstico durante a revisão anterior. Três cenários mediram o movimento do Lenhador, do Apicultor e do Padeiro. Um cenário separado verificou o passeio do Coletor com cinco destinos, pausa de 69 ticks e 128 ticks de movimento dentro do apiário compartilhado.

## F. Entrega

- Versão `1.1.45`, registrada em `gradle.properties`
- Branch `fix/professional-work-cycles`
- Commit `e6625bb0e7f45e4ac4397b75a7636e52888e1473`
- [GitHub Actions](https://github.com/PetrickFaria/KraftCity/actions/runs/46279589105)
- [Baixar kraftcity-1.1.45.jar](https://raw.githubusercontent.com/PetrickFaria/KraftCity/8a7b0989e77e6083a6a4644c67d1f7d2a17f3a7b/kraftcity-1.1.45.jar)
- SHA-256 `a7472f7e9b23f8fe17ebbc7667445cba5bd48e57a3d7c8682707b7a1081d5a92`

O envio para os anexos de uma GitHub Release retornou HTTP 401. O download usa o mesmo binário aprovado, com URL fixa para seu commit de distribuição.

## G. Acompanhamento por requisito

| Requisito | Status | Evidência |
|---|---|---|
| Lenhador conclui uma árvore por ciclo | Concluído | Cenário integrado de três árvores, com replantio na posição correspondente. |
| Lenhador coleta os recursos antes de replantar | Concluído | O teste confirmou madeira recolhida antes do primeiro replantio. |
| Lenhador replanta antes de iniciar outra árvore | Concluído | O teste proibiu novo corte antes da primeira muda voltar ao solo. |
| Intervalo de 100 ticks | Concluído | GameTest do fim da copa e da espera desde o último corte. |
| Descarte com estoque cheio ou à noite | Concluído | O teste manteve estoque parcial no posto durante o dia e verificou as duas condições de descarte. |
| Replantios pendentes | Concluído | Cenários com espécie incompatível, bloqueio físico e árvores 2×2. |
| Mangas cruzadas e retas | Concluído | Capturas no cliente com o PNG original, inclusive com Fresh Animations, EMF e ETF. |
| Skins personalizadas e ferramentas | Concluído | Machado renderizado durante o serviço e skin preservada após reiniciar. |
| Passeio com caminhos variados | Concluído | Teste no Forge registrou cinco destinos e uma pausa de 69 ticks. O alvo da pausa é 60 ticks, com retomada no próximo ciclo do posto. |
| Passagem por áreas sobrepostas | Concluído | O Coletor se moveu por 128 ticks dentro do apiário compartilhado no teste de caminhada. A coleta reservada foi verificada com o Fazendeiro. |
| Coleta por profissão | Concluído | Couro e peixe foram coletados e as cenouras reservadas permaneceram no local. |
| Vínculo do Coletor | Concluído | O vínculo válido restaurou o cadastro ausente e manteve o estoque e o histórico. |
| Retomada do Coletor | Concluído | Na cópia de Teste, a mesma entidade retomou a rota e recolheu os dois couros a partir do ponto travado junto ao Baú Arcano. |
| Caminhada ociosa e corrida profissional | Concluído | Medição no Coletor de 0,115 e 0,255 bloco por tick, respectivamente. |
| Lenhador corre para cortar, coletar e replantar | Parcial | O ciclo completo passou. Foram registradas corridas durante a busca de árvores e o manuseio de recursos. A velocidade do trajeto de replantio não foi medida separadamente. |
| Apicultor corre para tarefas do apiário | Parcial | A coleta física de favos teve corrida medida. A instalação e as demais atividades tiveram percursos e ações verificados nos cenários do apiário. |
| Coletor corre para recolher itens | Concluído | Distância percorrida e coleta medidas no servidor Forge. |
| Padeiro corre durante o ciclo produtivo | Concluído | Busca de trigo, retorno ao posto e entrega medidos durante movimento físico e verificados no cliente. |
| Fazendeiro preserva o ritmo profissional | Concluído | A abordagem do Fazendeiro continua em 0,80 e passou pelos cenários agrícolas. |
| Soldados preservam seus ritmos | Concluído | A suíte gráfica verificou os cenários militares já existentes. |
| Retorno à caminhada após a tarefa | Concluído | O Coletor recolheu os itens, voltou a percorrer a área e fez pausas em Teste. |
| Persistência em outra JVM | Concluído | O Lenhador retomou um corte em andamento e o Coletor conservou o vínculo e os três couros. |
| Suíte completa de regressão | Concluído | 373 executados, 373 aprovados e 0 reprovados. |
