# KraftCity 1.2.32 — Auditoria final

Minecraft Java 1.21.11, NeoForge 21.11.48 e Java 21. A referência publicada é a 1.2.31 em `04e1b78fec9b4405291dc857cbba42e13fe0e78e`. A revisão retomada da auditoria foi `bc4dcc53f0b4ebcc8410041e913b8fd980d7a1f5`. A primeira revisão desta retomada foi `25e8652be6029d5dc79c91b235a1e0fbcb2d7280`. A revisão integrada à branch oficial é `2745cd38cc9d87427cda53e7bf2aa8bcc2f5f86c`. O produto distribuível é idêntico ao da sua revisão-pai, `a0e8e8e13641011b6c731fdb5d2fa07d4f81d103`, que difere somente na preparação de um GameTest.

O commit de mapas `cb6160ffe2735684bb45a4926d02c5a4fa086d05` desloca a rampa que obstruía a saída de uma residência e inclui no ensaio os chunks adjacentes da rua. Nesse commit de preparação, o código e os recursos do mod permaneceram idênticos aos da revisão retomada. As correções posteriores estão descritas abaixo.

## Correções reaproveitadas

- O índice de atribuições profissionais evita revalidar os mesmos vínculos dentro de um tick. Os testes incluem contratação, troca de titularidade, remoção do posto e reabertura do mundo.
- Pratos de ferro sobre lajes inferiores usam a altura física correta no modelo, no abastecimento e no consumo. Na referência, o jogo recusava seis dessas colocações por mapa.
- Açougueiro e Criador têm uma página de administração de espécies entre o estabelecimento e o contratado. A suíte gráfica aprovou a navegação e verificou os dados depois de fechar e reabrir o jogo.
- Confeiteiros mantêm o fornecedor selecionado ao devolver baldes. Na reprodução de um save urbano, o morador entregou o balde ao Criador depois de 1.200 ticks. A referência terminou o mesmo cenário sem entregar o balde.
- A busca de entrada residencial ganhou uma segunda tentativa com orçamento limitado. A correção permitiu a um arqueiro contornar a casa, chegar ao andar correto e dormir na cama persistida.
- A subida desde o porão foi corrigida. Um Criador saiu do porão e ordenhou uma vaca no teste de regressão. Um arqueiro que volta da refeição no piso do posto dá prioridade ao caminho desse piso. As escadas dos mapas também ganharam o vão necessário sobre o primeiro degrau.

Os UUIDs, reproduções comparativas e correções de preparação dos mapas constam do relatório de investigação incluído no pacote de auditoria.

## Retorno de animais que escaparam

Ao reabrir a cópia do mapa de `bc4dcc5`, os residentes das bordas voltaram a receber ticks. Dois Açougueiros continuaram alternando entre o posto e as vacas registradas que haviam escapado. Os registros do save localizaram duas vacas em Z=-16, junto ao limite anterior da simulação, e o portão do primeiro cercado na face Sul. A distância até o portão ultrapassava o alcance padrão de busca da vaca.

A revisão `52e3c3d25714ca05de471db83afc62fcdda540af` conserva a busca normal e tenta uma busca limitada mais longa ao conduzir uma vaca de volta. O teste inicial falhou ao verificar um caminho completo. Com a correção, a vaca foi conduzida fisicamente ao cercado e manteve seu vínculo original. O primeiro teste integrado detectou uma falha na volta curta de uma vaca do Criador. A revisão atual limita a busca ampliada aos casos de recuperação distante e rejeita quedas de mais de um bloco nesses caminhos. Na reabertura do save controlado anterior em `8ba4535`, os dois Açougueiros recolheram três vacas que tinham saído dos cercados. Ao final de 4.000 ticks, as quatro vacas registradas estavam vivas, com os mesmos UUIDs, nos respectivos cercados e com os dois portões fechados. O pacote de auditoria inclui o estado persistido dessa reprodução anterior.

[Reprodução da busca interrompida](https://github.com/PetrickFaria/KraftCity/actions/runs/51951251480) · [Regressão da busca ampliada](https://github.com/PetrickFaria/KraftCity/actions/runs/51951337301) · [Rodada histórica em `8ba4535`](https://github.com/PetrickFaria/KraftCity/actions/runs/51952532195)

O Actions da primeira promoção ainda detectou um retorno interrompido após a busca encontrar um caminho completo. A reprodução nas coordenadas do caso mostrou que a vaca continuava caminhando quando a ordem curta venceu, a cerca de 12 blocos do portão. Em `25e8652`, a aproximação estendida recebe 20 ticks adicionais por bloco de distância restante, dentro do limite do planejador. O cancelamento por falta de progresso permanece ativo. Na reprodução do mesmo cercado, a vaca contornou a cerca, atravessou fisicamente o portão e manteve o registro. Essa geometria foi mantida no GameTest. A travessia curta e o fechamento do portão conservaram o mesmo prazo.

[Reprodução original no Actions](https://github.com/PetrickFaria/KraftCity/actions/runs/51956909231/job/160649029260) · [Retornos curtos e distantes em `25e8652`](https://github.com/PetrickFaria/KraftCity/actions/runs/51960927905) · [Suíte da nova candidata](https://github.com/PetrickFaria/KraftCity/actions/runs/51960881498) · [Novas rodadas dos mapas](https://github.com/PetrickFaria/KraftCity/actions/runs/51960880866) · [Desempenho pareado atualizado](https://github.com/PetrickFaria/KraftCity/actions/runs/51960880875)

## Validação integrada da candidata

| Verificação | Resultado |
|---|---|
| GameTests integrados | 830 aprovados e zero falhas no resultado agregado dos oito grupos de `25e8652`, na primeira tentativa. |
| Verificadores estáticos e empacotamento | Os 12 verificadores e a compilação do JAR passaram. |
| Cliente NeoForge com reabertura do mundo | Aprovado na revisão `25e8652`, com reabertura e conferência dos estados persistidos. |
| Regressões de escadas, porão e retorno ao posto | Incluídas na suíte integrada |
| Ciclo animal | 25 cenários extras aprovados. A reexecução da eclosão, com a revisão atual, confirmou alimentação pelo Criador, postura sobre areia e eclosão. Na primeira tentativa, as tartarugas receberam alimento e iniciaram a escavação, mas o bloco de ovos não apareceu no intervalo observado. O relógio e os ticks aleatórios da eclosão foram controlados, usando o processamento vanilla. |
| Cliente com opcionais | Seis vistas aprovadas com o código da candidata atual, Sodium, Iris, EMF, ETF, Fresh Animations e Complementary Unbound ativos. |
| Barra de obra | Quatro vistas visíveis e verificação da oclusão da barra verde por uma parede aprovadas no cliente sem opcionais. |
| Combate militar | 18 combinações de arma, modo e turno aprovadas com o código atual. |

[Suíte integrada](https://github.com/PetrickFaria/KraftCity/actions/runs/51960881498) · [Capturas e logs da reabertura](https://github.com/PetrickFaria/KraftCity/actions/runs/51960881498/artifacts/17917513014) · [Matriz de reprodução e abate](https://github.com/PetrickFaria/KraftCity/actions/runs/51960927887) · [Eclosão de tartarugas](https://github.com/PetrickFaria/KraftCity/actions/runs/51960927758) · [Matriz militar](https://github.com/PetrickFaria/KraftCity/actions/runs/51958406679) · [Cliente com opcionais](https://github.com/PetrickFaria/KraftCity/actions/runs/51960927857) · [Barra de obra em cinco vistas](https://github.com/PetrickFaria/KraftCity/actions/runs/51948942405)

## Compatibilidade com o mundo Teste

Os JARs de `25e8652`, `3b3ac5f` e `a0e8e8e` foram executados separadamente no servidor NeoForge 21.11.48 instalado, cada um com uma nova cópia intacta do `Teste.rar` e as versões registradas de Sky Island 1.0.2, Baús Arcanos 2.2.6, TMU 1.0.3, Magic Build Wand 1.0.13, Jetpack 0.2.0 e Stackpack 4.0.3. A primeira sessão executou um sprint de 1.800 ticks. Após salvar e reabrir, a segunda executou mais 480. O relógio do mundo avançou 2.288 ticks entre o original e a segunda gravação com o JAR da revisão `a0e8e8e`. O teste alterou apenas a cópia extraída, incluindo a carga dos chunks para acompanhar as rotas sem jogadores conectados.

Na revisão atual, as duas gravações preservaram os 32 vínculos residenciais em nove casas, 18 vínculos diretos de trabalho, os três membros da equipe de construção, os 21 postos, os dez vínculos de baú, os 40 registros de trabalhadores com suas profissões e níveis, as três obras e os três papéis associados. As 26 camas que já tinham atribuição conservaram seus vínculos e mais cinco camas foram atribuídas no decorrer da simulação. O arqueiro acompanhado chegou ao ponto de guarda. O Criador e o Construtor foram observados nas mesmas posições de cama após a reabertura. O RAR de origem conservou o SHA-256. O NeoForge local registrou avisos do serviço de chaves da Mojang e do appender de log de depuração ao inicializar. As duas sessões completaram o sprint, gravaram o save e encerraram normalmente. A cópia desse mundo permanece privada. O pacote de auditoria inclui a comparação dos dados persistidos.

## Duas cidades

Cada mapa executou 20 ciclos de 24.000 ticks com o código e o gerador de mundos da revisão final. Havia 57 residentes ao início de cada mapa, com três de cada profissão, arqueiros e moradores sem profissão. O NeoForge salvou e reabriu os mundos a cada dia. O sprint nativo do Minecraft avançou ticks completos. Os registros individuais indicam alimentação, sono, atividades no posto e evolução ao longo de cada sessão.

| Cidade | Ticks reais | Comeram | Dormiram | Ganharam XP | Mortes registradas | MSPT médio / p95 / p99 |
|---|---:|---:|---:|---:|---:|---:|
| Controlada | 480.000 | 57 | 57 | 42 | 15 | 2,95 / 5,93 / 12,26 |
| Urbana | 480.000 | 57 | 57 | 39 | 20 | 3,01 / 6,06 / 31,94 |

As contagens de refeição e sono são observações ao longo dos 20 dias, incluindo moradores que depois morreram sob pressão hostil. Na cidade controlada, os logs registraram três mortes por zumbis e 12 por três soldados ou arqueiros zumbificados. Na urbana, registraram seis mortes por zumbis e 14 por dois soldados ou arqueiros zumbificados. A identidade desses hostis foi conferida no NBT dos dois saves.

Os Criadores depositaram 122 ovos nos três barris vinculados do mapa controlado e 108 nos três barris do mapa urbano. As 16 profissões produziram evidência de atividade na combinação dos mapas e dos ensaios direcionados. O pacote de auditoria contém as observações por indivíduo e os totais nativos dos barris.

Cada cidade registrou 20 mudanças de turnos ou modos militares, uma mudança de cama, cinco mudanças de prato e quatro descarregamentos confirmados de chunks, todos seguidos de recarga. Os cenários incluíram tempestades, mudanças de estoques, retirada de ferramentas, bloqueio de passagem e ameaças. A matriz militar e os GameTests de rotas e alimentação exercitaram interações específicas em condições controladas.

Em uma rodada anterior do mapa controlado, o arqueiro `de914ed8-d925-4c30-be9a-d8819a7722d3` chegou a X=-33, onde a entidade ficava carregada sem receber ticks. Após ampliação da margem naquele save, o arqueiro se moveu no tick 20, voltou à casa no tick 120 e ocupou a cama no tick 160. O mapa controlado final já foi semeado com a margem correta e seus 57 moradores comeram e dormiram durante a rodada principal.

[Rodada final dos dois mapas](https://github.com/PetrickFaria/KraftCity/actions/runs/52215676340) · [Reabertura que identificou a fronteira do mapa controlado](https://github.com/PetrickFaria/KraftCity/actions/runs/52214403121) · [Rodada anterior dos dois mapas](https://github.com/PetrickFaria/KraftCity/actions/runs/52211333833)

## Desempenho pareado da revisão final

Cada população partiu do mesmo save no mesmo runner dedicado ao grupo. Foram duas repetições de 7.200 ticks por versão em cada grupo, na ordem 1.2.31, 1.2.32, 1.2.32 e 1.2.31. O pico de heap foi amostrado. O sprint mede trabalho realizado sem a espera habitual entre ticks.

| Residentes | MSPT médio | p95 | p99 | CPU por tick | Pico de heap amostrado |
|---:|---:|---:|---:|---:|---:|
| 57 | 4,39 → 4,69 ms | 8,29 → 8,33 | 13,02 → 12,89 | 8,53 → 8,85 ms | 612,49 → 621,55 MiB |
| 108 | 6,26 → 6,30 ms | 11,01 → 11,16 | 17,41 → 16,97 | 10,54 → 10,34 ms | 780,81 → 760,07 MiB |
| 193 | 14,86 → 14,48 ms | 21,76 → 21,41 | 31,16 → 31,72 | 22,40 → 22,15 ms | 820,84 → 824,65 MiB |

Na rodada com a correção da escada, o MSPT médio caiu com 193 moradores e subiu com 57 e 108. O p99 caiu nos grupos de 57 e 108 e subiu com 193. As rodadas anteriores tiveram sinais diferentes em alguns perfis. A variação impede concluir ganho geral. O pico de 1.219 MiB observado em uma execução anterior de `25e8652` ficou em 830 MiB na repetição daquela revisão e em 825 MiB na rodada atual com 193.

A busca de caminhos dos Fazendeiros, a coleta profissional e a validação de água nos aquários apareceram com frequência nos perfis com 193 moradores. No ensaio urbano de 20 dias de `25e8652`, o p99 passou de 50 ms nos dias 6 a 13 e chegou a 180,26 ms no décimo dia. Em uma reprodução instrumentada nessa revisão, o p99 ultrapassou 60 ms novamente nos dias 7 a 10. No décimo dia da reprodução, 7.016 de 12.539 amostras da thread do servidor tiveram `ResidentialLadderRoute.walkingPath` como o quadro mais próximo do KraftCity. Dessas, 5.863 passaram pela busca de trajetos longos ao selecionar uma refeição e 917 ao planejar o abastecimento. O maior evento de pausa de GC nesse dia foi de 39,0 ms. O perfil identifica o principal custo recorrente durante a reprodução. A otimização específica dessas rotas continua em aberto.

[Medições e JFR após a correção da escada](https://github.com/PetrickFaria/KraftCity/actions/runs/52215676303) · [Medições em `3b3ac5f`](https://github.com/PetrickFaria/KraftCity/actions/runs/52211427546) · [Comparação da revisão anterior](https://github.com/PetrickFaria/KraftCity/actions/runs/51960880875) · [Repetição anterior de 193 residentes](https://github.com/PetrickFaria/KraftCity/actions/runs/52204890596) · [Perfilamento dos picos urbanos](https://github.com/PetrickFaria/KraftCity/actions/runs/52205515937)

### FPS no cliente

A medição coletou 60 quadros após o aquecimento em seis vistas, a 1600 × 900, com OpenGL por software. As duas versões abriram cópias do mesmo save sem opcionais, na mesma ordem intercalada do servidor. O FPS é o total de quadros dividido pelo tempo acumulado de cada versão.

| Vista | FPS 1.2.31 | FPS 1.2.32 | Variação |
|---|---:|---:|---:|
| Entrada estreita | 8,20 | 8,29 | +1,05% |
| Entrada pelo alto | 13,96 | 13,61 | −2,50% |
| Apartamentos | 16,65 | 16,77 | +0,68% |
| Estabelecimentos | 22,03 | 21,91 | −0,58% |
| Obra de perto | 18,22 | 19,07 | +4,65% |
| Obra à distância | 18,51 | 19,33 | +4,43% |

A compilação após a correção da escada ganhou FPS em quatro vistas e perdeu em duas. Os resultados de algumas vistas mudaram de sinal em relação à rodada anterior. Na medição atual, as chamadas de desenho de elementos e cópia de framebuffer concentraram 5.289 de 7.554 amostras da thread gráfica na candidata e 5.433 de 7.582 na referência. Os perfis são de OpenGL por software. A causa das variações entre cenas e o desempenho em GPU física permanecem inconclusivos.

[Medição gráfica atual](https://github.com/PetrickFaria/KraftCity/actions/runs/52215781926) · [Perfil visual com opcionais](https://github.com/PetrickFaria/KraftCity/actions/runs/52215781818) · [Medição anterior](https://github.com/PetrickFaria/KraftCity/actions/runs/52211397256)

## Incidentes da validação integrada

Em um grupo do Actions 51952548069, o ensaio de recuperação seguido de abate de quatro excedentes não completou o abate. O mesmo teste foi aprovado em isolamento tanto na revisão anterior quanto na candidata exata. A reexecução seletiva aprovou o grupo 6 com 192 testes, e a verificação agregada aceitou os 830 resultados. Os outros sete grupos e os jobs de compilação e gráficos conservaram os resultados da primeira execução. Nenhuma expectativa do teste foi relaxada. [Comparação isolada](https://github.com/PetrickFaria/KraftCity/actions/runs/51953042416) · [Grupo 6 na segunda tentativa](https://github.com/PetrickFaria/KraftCity/actions/runs/51952548069/job/160634058853) · [Agregação](https://github.com/PetrickFaria/KraftCity/actions/runs/51952548069/job/160635104475)

A primeira tentativa oficial apresentou falhas na entrega do excedente de trigo do Açougueiro, no abastecimento do Padeiro por três fornecedores e na travessia de uma vaca recuperada pelo portão. Os dois primeiros casos passaram em ensaios isolados. O terceiro passou em três ensaios isolados com origens distintas do GameTest. Nas repetições seletivas, a falha de travessia voltou a ocorrer. A reprodução nas coordenadas reais do teste permitiu ajustar o prazo de aproximação em `25e8652`. A suíte de auditoria dessa revisão aprovou os oito grupos na primeira tentativa. [Execução oficial](https://github.com/PetrickFaria/KraftCity/actions/runs/51956909231) · [Padeiro e reserva do Açougueiro](https://github.com/PetrickFaria/KraftCity/actions/runs/51957337447) · [Retorno distante](https://github.com/PetrickFaria/KraftCity/actions/runs/51957570813)

## Revalidação da residência sem cama

Na validação oficial de `25e8652`, a compilação, os 12 verificadores, o cliente gráfico e sete grupos de GameTests passaram. O grupo 6 falhou nos testes de retorno de uma vaca do Criador e no abate dos quatro excedentes depois da recuperação da sexta vaca. A vaca do Criador apareceu na planície, dez blocos abaixo do pátio da fixture. O pátio do teste passou a ter piso contínuo e cerca externa. O trabalhador ainda precisa atravessar o portão original com a vaca, fechá-lo e preservar o animal desvinculado. Os quatro retestes isolados com o pátio corrigido passaram. O teste de abate passou quatro vezes em isolamento e nas duas reproduções instrumentadas do grupo.

A reprodução integrada também detectou que um residente sem cama podia continuar recebendo alvos de caminhada fora da residência após fechar a porta. A busca vanilla reiniciava a pausa que antecede a caminhada interna. A revisão `3b3ac5f` descarta esse alvo exterior durante a rotina noturna de moradores sem cama. A lógica de ameaça e outras tarefas prioritárias segue sendo verificada antes da caminhada interna. O teste original passou quatro vezes com a correção. O novo teste injeta a busca exterior e exige que o residente caminhe dentro da casa após fechar a porta. Aquele teste falhou na revisão anterior e passou na corrigida.

[Validação oficial anterior](https://github.com/PetrickFaria/KraftCity/actions/runs/52206030832) · [Comparação dos pátios](https://github.com/PetrickFaria/KraftCity/actions/runs/52207109238) · [Quatro repetições após a correção](https://github.com/PetrickFaria/KraftCity/actions/runs/52211039032) · [GameTest antes e depois](https://github.com/PetrickFaria/KraftCity/actions/runs/52211397523)

## Recuperação do Soldado em uma residência vizinha

No save urbano de `3b3ac5f`, o Soldado `5928cb07-8417-4a54-8d50-1e7084d2cdb8` ficou imobilizado no topo de uma escada em X=51, Y=69, Z=60. A entidade recebia ticks e tentava voltar à própria residência em X=29, Y=68, Z=58. Chegou a zero de fartura e um ponto de vida. O ensaio na mesma cópia do save reproduziu o bloqueio. Caminhar para a plataforma lateral, por si só, deixou o Soldado preso no andar superior da residência vizinha.

A correção verifica se há uma escada conectada a um piso seguro e usa essa descida ao retomar a volta para casa. Na repetição dos mesmos 24.000 ticks, o Soldado desceu, voltou à residência no tick 380, comeu sete porções que elevaram a fartura de zero a 14 pontos e dormiu no tick 620. O teste de regressão repete a descida e exige sono na cama da residência e vínculo com o posto original.

A instrumentação dos mapas manteve a margem oeste do mapa urbano também na cidade controlada. O ajuste evita a perda de ticks de entidades encontrada nos arqueiros em mapas anteriores. A rotina programada de descarregamento e recarga do distrito continua presente.

[Reprodução original e tentativa lateral](https://github.com/PetrickFaria/KraftCity/actions/runs/52214918893) · [Descida e ciclo no save real](https://github.com/PetrickFaria/KraftCity/actions/runs/52215212256) · [GameTest antes e depois](https://github.com/PetrickFaria/KraftCity/actions/runs/52215377740)

## Estabilidade do grupo de testes

A fixture do desvio em um corredor ocupado passou a definir explicitamente o horário diurno e o tempo claro. O testador continuou exigindo que o morador passasse pelo desvio, chegasse ao destino e preservasse a posição do ocupante. O grupo 6 aprovou a fixture alterada.

Na cadeia Açougueiro–Churrasqueiro, duas rodadas integradas registraram carne ainda no inventário ao fim do descarte. Após a falha, o teste passou em quatro execuções isoladas, quatro execuções integradas com registro adicional e uma execução integrada do commit exato sem instrumentação. O código de entrega e as condições de aprovação foram preservados. A causa da intermitência anterior permanece inconclusiva.

[Grupos direcionados](https://github.com/PetrickFaria/KraftCity/actions/runs/52216700068) · [Retestes isolados](https://github.com/PetrickFaria/KraftCity/actions/runs/52216286583) · [Grupo instrumentado](https://github.com/PetrickFaria/KraftCity/actions/runs/52217378609) · [Grupo exato sem instrumentação](https://github.com/PetrickFaria/KraftCity/actions/runs/52217797860)

## Abrangência e limitações

- As verificações de alimentação e navegação combinaram pratos em pisos, cantos, locais elevados e lajes, residências com andares e porões, trajeto por escada comum e de mão, portas, portões, filas de refeição e retorno ao trabalho.
- Os testes profissionais combinaram produção e entrega real nos mapas, testes direcionados de cada rotina e verificação dos vínculos após reabertura. A evolução de cada indivíduo e a sobrevivência em todas as combinações de configuração e combate permanecem sem validação exaustiva.
- A validação gráfica cobre o perfil padrão e um perfil com Sodium, Iris, EMF, ETF, Fresh Animations e Complementary Unbound. A comparação de desempenho gráfico se aplica ao OpenGL por software utilizado pelos runners.
- Os registros por UUID, as durações brutas dos ticks e as evidências da interface estão no pacote de auditoria. `arquivos-modificados.tsv` lista as alterações da 1.2.31 até `2745cd3`.

## Publicação

A revisão `2745cd38cc9d87427cda53e7bf2aa8bcc2f5f86c` foi integrada por avanço direto à branch oficial `neoforge-1.21.11` depois da conferência dos dois mapas. O JAR usado no ensaio do Teste é `kraftcity-neoforge-1.21.11-1.2.32.jar` e tem SHA-256 `707ed51617632e79cc48cf67aaccc9d0161f6442a643f66851e071aefb22e2fa`. O JAR da compilação oficial tem o mesmo conteúdo, conferido byte a byte e pelo SHA-256. [Actions oficial](https://github.com/PetrickFaria/KraftCity/actions/runs/52220231851)

Na primeira validação oficial, a compilação e os 12 verificadores passaram. O JAR oficial foi comparado byte a byte com o JAR que reabriu a cópia do Teste. Os grupos 2, 5 e 6 falharam, respectivamente, na refeição do Aquarista, na redução pacífica do rebanho e no desvio pelo corredor. Nas duas repetições isoladas, o Aquarista e o desvio passaram nas duas, e a redução ficou pendente em uma delas. [Testes direcionados](https://github.com/PetrickFaria/KraftCity/actions/runs/52220691022)

Quatro repetições isoladas com rastreamento e o grupo integrado de 85 testes completaram a condução pacífica dos quatro excedentes e o fechamento do portão. Os grupos com rastreamento residencial também passaram. O Aquarista saiu da água, aguardou a refeição, subiu, recuperou de 7 a 16 pontos de fartura em três mordidas e retomou o trabalho. O morador do corredor usou o desvio enquanto o ocupante permaneceu no lugar. As repetições registram a execução correta nos cenários observados. A causa das falhas intermitentes da primeira rodada oficial e da repetição do rebanho permanece inconclusiva. [Redução isolada](https://github.com/PetrickFaria/KraftCity/actions/runs/52221048461) · [Redução integrada](https://github.com/PetrickFaria/KraftCity/actions/runs/52221694814) · [Rotas integradas](https://github.com/PetrickFaria/KraftCity/actions/runs/52221155610)

A segunda tentativa oficial executou novamente apenas os grupos 2, 5 e 6. A agregação confirmou 832 GameTests executados, 832 aprovados e zero falhas. A compilação, os 12 verificadores estáticos e a suíte gráfica no cliente NeoForge foram aprovados na primeira tentativa. A suíte gráfica salvou o mundo, abriu um novo processo do cliente e confirmou, entre outros estados, os vínculos dos lobos, as páginas de Açougueiro e Criador e a reciclagem do papel do Construtor. Os três incidentes anteriores estão registrados como intermitências. O código do produto e os critérios dos testes permaneceram iguais entre as duas tentativas oficiais.

[Validação oficial, segunda tentativa](https://github.com/PetrickFaria/KraftCity/actions/runs/52220231851/attempts/2) · [Aprovação dos 832 GameTests](https://github.com/PetrickFaria/KraftCity/actions/runs/52220231851/job/161492383507) · [Suíte gráfica](https://github.com/PetrickFaria/KraftCity/actions/runs/52220231851/job/161484186607) · [Actions da publicação](https://github.com/PetrickFaria/KraftCity/actions/runs/52222875578)

| Arquivo | SHA-256 |
|---|---|
| `kraftcity-neoforge-1.21.11-1.2.32.jar` | `707ed51617632e79cc48cf67aaccc9d0161f6442a643f66851e071aefb22e2fa` |
| `KraftCity-Cidade-Controlada.zip` | `d37d9334adcc285e77b32b230213d2a9f9d20a02d90b6dc8ad549f556a3454c9` |
| `KraftCity-Cidade-Urbana.zip` | `f93f593ee60bdac55d14230b51aeacd535e5d92e0aa626524dea1f7039aabfb4` |

[Baixar o JAR](https://github.com/PetrickFaria/KraftCity/releases/download/neoforge-1.21.11-v1.2.32/kraftcity-neoforge-1.21.11-1.2.32.jar) · [Cidade controlada](https://github.com/PetrickFaria/KraftCity/releases/download/neoforge-1.21.11-v1.2.32/KraftCity-Cidade-Controlada.zip) · [Cidade urbana](https://github.com/PetrickFaria/KraftCity/releases/download/neoforge-1.21.11-v1.2.32/KraftCity-Cidade-Urbana.zip) · [Evidências e scripts](https://github.com/PetrickFaria/KraftCity/releases/download/neoforge-1.21.11-v1.2.32/KraftCity-Auditoria-1.2.32.zip)
