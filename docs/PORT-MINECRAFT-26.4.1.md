# Portabilidade do KraftCity para Minecraft 26.4.1

A branch `port/minecraft-26.4.1` parte da versão estável `v1.2.24`, no commit `4b0a5e50d342c40551b956c1e93b6f399b7edb81`. O destino usa Minecraft Java 26.4.1, Forge 68.0.1, JDK 25 e Gradle 9.7.1. O identificador `residenciasaldeoes` é mantido. O nome reservado para a primeira entrega é `kraftcity-26.4.1-1.0.0.jar`.

A auditoria usou o MDK exato do Forge, o manifesto da Mojang, o binário vanilla e as fontes geradas pelo ForgeGradle 7.0.42. O MDK compilou com Temurin 25.0.5.1. O código da 1.2.24 tem 293 arquivos Java de produção, 30 arquivos de GameTests com 778 casos, e 20 arquivos da suíte gráfica. A aprovação desses testes na 1.19.2 é evidência da linha original.

## Inventário de compatibilidade

| Componente | Classificação inicial | Caminho de adaptação e verificação |
|---|---|---|
| Build, dependências e metadados | API substituída | ForgeGradle 7 e Mavenizer no Gradle 9.7.1. As classes da 26.4.1 já usam nomes oficiais. O manifesto informa a configuração do Mixin. A configuração de publicação reserva nome e tag próprios para o JAR. |
| Blocos, itens e abas criativas | Precisa de adaptação | `DeferredRegister` e `RegistryObject` continuam disponíveis. Cada bloco e item precisa de `setId` nas propriedades. As abas criativas usam registros e eventos. Vínculos usam as chaves registradas e exigem testes de carga e reabertura. |
| Tipos de entidade, nove tocos, quatro blocos de setor e postos profissionais | Precisa de adaptação | Preservar nomes e chaves. O tipo do zumbi militar usa uma chave, o aldeão vanilla mudou de pacote e as subclasses precisam das novas assinaturas. |
| Block entities dos postos, da âncora e do baú | API substituída | O tipo recebe fornecedor e conjunto de blocos. A persistência usa `ValueInput` e `ValueOutput`, com componentes de item e acesso a registros. |
| Eventos, comandos e configurações | API substituída | O EventBus 7 usa buses tipados e `BusGroup`. A configuração recebe o contexto injetado do mod. Os eventos de tick têm tipos `Pre` e `Post`. Os comandos precisam do novo sistema de permissões. |
| Menus e screens | API substituída | A abertura com dados usa `ServerPlayer.openMenu`. Pressão de slots, transferências, troca de páginas e desenho exigem testes de cliente. A renderização da GUI usa o novo pipeline de extração. |
| Rede | API substituída | Quatro canais `SimpleChannel` abrigam as cinco classes de protocolo. Forge usa `ChannelBuilder`, `CustomPayloadEvent.Context`, direções explícitas, protocolo numérico e `RegistryFriendlyByteBuf` durante o jogo. |
| Texturas, modelos e blockstates | Precisa de adaptação | 253 texturas, 218 modelos e 36 blockstates. Os itens ganharam definições independentes em `assets/residenciasaldeoes/items`. As variações de arco e vara passaram para modelos condicionais. Composição do baú e dos pratos, texturas dos braços e armaduras aguardam validação gráfica. |
| Renderizadores, skins, shaders e prévias | Requer nova implementação | O cliente usa estados de renderização e submissão em fila. É necessário conservar as camadas do aldeão e Steve, opacidade e carregamento de skins, equipamento, poses de trabalho, aquarista e projeções do Construtor. |
| Mixins | Precisa de adaptação | 78 classes. Conferir alvo, descritor, fase de injeção e acesso em cada uma. A configuração continua obrigatória. |
| SavedData | API substituída | 11 implementações. `SavedDataType` associa um codec a uma chave com namespace. Os arquivos passam a usar subdiretórios por namespace. A migração precisa preservar a precedência de dados novos e evitar carregamento como tabela vazia ao encontrar dados antigos inválidos. |
| NBT, inventários e dados de entidades | API substituída | Leituras de NBT usam `Optional` ou valores padrão explícitos. `ItemStack` usa componentes e codec com registros. Os papéis, baldes, itens de postos, recibos e equipamentos existentes precisam de migração própria. |
| Receitas, advancements, tags, loot e fixtures | Precisa de adaptação | 51 receitas, 14 advancements, seis tags e 28 tabelas de saque. Os diretórios são singulares. Receitas, predicados de loot e definições de item foram ajustados ao esquema da 26.4.1. A fixture `empty.nbt` foi movida para `structure`. |
| GameTests | API removida | O framework da 26.4.1 inscreve funções explícitas do Forge com arquivos de instância e ambiente. Os 778 testes existentes seguem na árvore de fontes, com cinco testes adicionais de proteção e persistência. A compilação da suíte completa e a execução no servidor têm verificações próprias. |
| Suíte gráfica | Precisa de adaptação | O cliente chegou à tela inicial com os recursos do mod. As cenas automatizadas ainda precisam de adaptação para captura, entrada e renderização. |
| Baús Arcanos, Quark, EMF, ETF, Fresh Animations, Oculus, Iris e importação de Create | Não validado | Verificar versões para Forge 68 e run com integração ausente e presente. A importação de esquemas NBT precisa funcionar independentemente de Create. |

## Situação dos sistemas

| Sistema | Status | Evidência necessária |
|---|---|---|
| Infraestrutura e recursos | Parcial | MDK compilado. Verificar build integral e carregamento dos dados e recursos no Forge. |
| Residencial, alimentação, sono e navegação | Pendente | Validar contratação e vínculos, leitos, fome, alimentação e retorno com portas, portões, escadas e tempestades. |
| Fazendeiro, Lenhador, Apicultor, Coletor, Minerador, Pescador e Aquarista | Pendente | Confirmar ciclos de trabalho completos, materiais, XP, estoque e segurança. |
| Açougueiro, Pastoreiro, Criador e Adestrador | Pendente | Confirmar posse de animais, cercados, reprodução, separação, lã, destinos e rotina dos lobos. |
| Padeiro, Confeiteiro e Churrasqueiro | Pendente | Verificar insumos, cotas, fabricação, devoluções, drops e abastecimento residencial. |
| Soldado | Pendente | Validar equipamento, arcos, guarnição, reação a Creepers, autodefesa, sono e retomada do posto. |
| Construtor | Pendente | Validar estoque, abastecimento, esquemas, filas, hologramas, quatro trabalhadores e retomada após reabertura. |
| Interfaces, skins e modelos | Pendente | Abrir as telas em cliente Forge, checar renderização, transparência e prévias. |
| Migração de mundos e persistência | Parcial | Há validação isolada de NBT e de um SavedData legado. A cópia integral do mundo Teste depende dos registros de geração do modpack original. |
| Desempenho e simulação prolongada | Não validado | Repetir os cenários com a mesma configuração e registrar ciclos completos, MSPT médio, p95 e p99. |

## Mudanças no código

- `build.gradle`, `gradle.properties`, wrapper e workflows adotam a cadeia 26.4.1 e separam o nome e a tag do artefato.
- `src/main/resources` contém as definições de itens, as receitas, os predicados, as tabelas de saque e os metadados adaptados.
- `*/network/*`, `BuilderNetwork`, `WorkNetwork` e `MilitaryNetwork` usam os canais do Forge 68 em seus pontos portados.
- `KraftSavedData`, `ItemStackNbt`, `ItemMetadata`, `EmploymentData`, `WorkforceData`, `ButcherDeferredDrops`, `BuilderData` e `ResidenceData` contêm as adaptações de persistência e inventários.
- `WorkerActor`, `BlockInteraction` e `PlacementStateAccessor` adaptam a identidade dos trabalhadores e os eventos de proteção.
- `ArcaneDiscard` integra a API de canal e animação da versão 2.0.0 do Baús Arcanos.
- `src/gametest`, `src/visualTest` e `tools/run_*_ci.py` contêm o progresso da migração da infraestrutura e dos cenários.

## Verificações no ambiente de destino

| Verificação | Status | Evidência |
|---|---|---|
| Ambiente e processamento de recursos | Concluído | O MDK compilou e iniciou com Temurin 25.0.5.1+2 e Forge 68.0.1. O Gradle do mod processou os recursos e passou a gerar definições para 783 GameTests. Foram aprovados os 12 verificadores estáticos definidos na CI. A execução foi local. |
| Proteção de ações dos trabalhadores | Parcial | Em servidor Forge isolado, o agente reutilizou a identidade e respeitou o cancelamento de uma interação. Falta exercitar todas as ações dos trabalhadores com o mod completo. |
| SavedData e itens antigos | Parcial | Quatro GameTests direcionados passaram no Forge com o KraftCity completo. Verificaram a migração de um registro 1.19.2 para o caminho com namespace, a espada com dano, nome e UUID personalizado, o vínculo de baú em `ForgeData` e o respeito ao cancelamento de interações pelo Forge. A migração integral das profissões segue pendente. |
| Mundo Teste | Parcial | O Forge 68.0.1 interrompeu a abertura da cópia integral em `Overworld settings missing`. O save referencia `skyisland:floating`, `skyisland:sky_island`, `javd:void` e `blueprint:modded`, sem os registros correspondentes no ambiente. Uma cópia descartável recebeu declarações de geração vanilla e preservou três itens indisponíveis em um NBT separado, incluindo `passiveshield:emerald_shield` e `crittersandcompanions:koi_fish`. Após salvar e reabrir, o servidor carregou 19 aldeões na área testada e mantinha os IDs dos 21 postos e os vínculos das quatro residências. O mod `geradordeitensuniversal` também estava indisponível no ensaio. A operação completa das profissões e a equivalência com o modpack original permanecem sem validação. |
| Baús Arcanos 2.0.0 | Parcial | O JAR oficial iniciou no Forge 68.0.1. Um teste isolado confirmou separação de inventários por canal, inserção e abertura e fechamento do baú. Os vínculos e o abastecimento pelo KraftCity aguardam teste integrado. |
| Create, Quark, EMF, ETF, Oculus e Iris | Não validado | O catálogo consultado no Modrinth não retornou versões marcadas simultaneamente para 26.4.1 e Forge. Foi localizado o pacote Fresh Animations. O funcionamento com as extensões de modelo e textura dessa versão permanece indefinido. |
| Compilação do mod, cliente e publicação | Parcial | O Gradle gerou o JAR local de produção. O cliente carregou os modelos até a tela inicial. As suítes completas, a validação de desempenho e a publicação permanecem pendentes. |

O port mantém a 1.2.24 e sua release para Minecraft 1.19.2 em uma linha independente. A versão 1.0.0 é reservada para a primeira entrega da 26.4.1, condicionada à validação integral. [Release estável 1.2.24](https://github.com/PetrickFaria/KraftCity/releases/tag/v1.2.24) · [Baús Arcanos 2.0.0](https://github.com/PetrickFaria/Baus-Arcanos/releases/tag/v2.0.0-mc26.4.1)

## Continuação a partir de c043c25

O Gradle local reproduziu 1.640 diagnósticos em `compileJava` no commit de partida. A adaptação dos componentes de itens, menus, rede, navegação e renderização levou a uma compilação de produção bem-sucedida e à geração de um JAR candidato. As rodadas no Forge corrigiram descritores e pontos de injeção incompatíveis, além de adequar o registro de listeners e a configuração de permissões dos comandos. Os mixins continuam obrigatórios.

O Gradle monta o mod com os dados dos testes em um diretório isolado de execução e mantém o JAR de produção separado. A compilação das suítes completas ainda registrou 396 diagnósticos de GameTests e 321 da suíte gráfica na última rodada medida. Uma execução parcial de 51 GameTests aprovou 35 e reprovou 16. Três dessas falhas envolviam a reabertura de esquemas e o teste de pagamento manual com uma conexão de teste ainda na fase de login. Uma rodada direcionada posterior aprovou 17 testes, incluindo esses três casos, a nova cobertura de paleta legada e as verificações de proteção e persistência.

O cliente Forge chegou à tela inicial em Linux com Vulkan via llvmpipe. Durante a carga dos recursos, foram identificados caminhos de texturas movidos na 26.4.1, a retirada do carregador `forge:composite` e um erro de índice no carregador OBJ do Forge 68.0.1. A nova carga chegou à tela inicial sem repetir os erros de modelo e textura identificados. As composições do bloco residencial e do baú preservam os componentes e as rotações aprovadas. A inspeção de renderização em jogo e a execução da suíte gráfica seguem pendentes.

Os hologramas usam a fila de renderização da 26.4.1 com opacidade de 50%, a preparação limitada por quadro e reaproveitamento de geometria por seção. A equivalência de desempenho com os VBOs anteriores precisa de medição em cliente.

O arquivo `Teste.rar` permanece intacto. SHA-256 do arquivo original `9278e3fc2e2f107ec13757b5fce2497aaa23ac6dce5d305efeec4199b8015458`. Os ensaios usam cópias graváveis. Para isolar a persistência do KraftCity, uma segunda cópia recebeu substituições vanilla nas declarações de geração. A compatibilidade integral depende do modpack original e a distribuição continua condicionada à validação.

Fontes oficiais do ambiente [Arquivos do Forge](https://files.minecraftforge.net/net/minecraftforge/forge/index_26.4.1.html), [MDK do Forge](https://maven.minecraftforge.net/net/minecraftforge/forge/26.4.1-68.0.1/forge-26.4.1-68.0.1-mdk.zip), [Manifesto do Minecraft](https://piston-meta.mojang.com/v1/packages/2e78ccd27d8b41f8450ba452a9d47689ee544578/26.4.1.json) e [exemplos do ForgeGradle](https://github.com/MinecraftForge/MDKExamples).

## Continuação a partir de `30ca0026`

As tarefas `compileGametestJava` e `compileVisualTestJava` passaram no Gradle com Forge 68.0.1 e Java 25. A migração manteve os 783 GameTests. Os 12 verificadores estáticos da CI passaram localmente.

A primeira execução completa no Forge terminou com 585 aprovações e 198 falhas. Em 65 casos, a simulação avançava o prazo do teste antes de os chunks isolados carregarem suas entidades. O preparo passou a aguardar o carregamento pela API nativa antes do cenário. Na rodada seguinte, os 783 GameTests terminaram com 661 aprovações, 122 falhas e nenhuma espera por chunks esgotada. Os testes direcionados de entrada no aquário, retorno do Soldado à cama e fabricação dos cinco blocos principais passaram. Uma rodada direcionada posterior aprovou os testes de transferência de animais do Aquarista e emissão e empilhamento dos itens de recuperação dos postos.

A suíte gráfica agora cria um mundo plano com o preset padrão do cliente. O terreno gerado pelo servidor de GameTests ficava acima do aquário e das demais cenas, que foram definidas em torno da camada de grama em Y=-61. No cliente Forge, passaram a animação aquática, os cliques da fila de reprodução, a retirada e a reinserção do animal e as partículas de regeneração. O cliente encerrou com erro antes da captura `visual-short-stumps-and-cake.png`. A reabertura do save da suíte gráfica segue pendente.

O ensaio com uma nova cópia integral de `Teste` usou as versões oficiais do Sky Island e dos Baús Arcanos para Forge 68.0.1. O Forge bloqueou a abertura pelos registros ausentes `blueprint:modded` e `javd:void`. O RAR original conservou o SHA-256 `9278e3fc2e2f107ec13757b5fce2497aaa23ac6dce5d305efeec4199b8015458`. [Sky Island para Minecraft 26.4.1](https://github.com/PetrickFaria/Sky-Island/releases/tag/forge-26.4.1-v1.0.0)

## Continuação a partir de `123efe40`

O servidor GameTest da 26.4.1 cerca os modelos de teste e gera um deserto. As definições da suíte legada passaram a usar acesso ao céu e a retirar o cercamento nativo antes de montar as cenas. As paredes, portões, obstáculos e coberturas que constituem as próprias cenas continuam presentes. As rotas que atravessam chunks exigem que esses chunks estejam preparados para ticks de entidades. Os casos que verificam consumo foram configurados em Sobrevivência, e as cenas de chuva usam biomas com precipitação.

| Evidência | Resultado |
|---|---|
| Suíte completa de partida | 661 de 783 aprovados. |
| Rodada direcionada das 122 falhas | 78 aprovados e 44 reprovados. |
| Rodada posterior de 14 cenários de execução | 9 aprovados e 5 reprovados. Confirmou desgaste de escudos em combate, ciclo de trabalho no distrito, pagamento de evolução, restauração da cor da regeneração, estoques antigos e visitas das abelhas. |
| Rodada direcionada das 44 falhas | 20 aprovados e 24 reprovados. |
| Rodada direcionada das 24 falhas | 9 aprovados e 15 reprovados. Usou horário e clima iniciais definidos pela API nativa para cada grupo e recuperou os 1.800 ticks já previstos para o cenário de conservação de colheita. |
| Rodada de cultivo, crescimento, reprodução e combate | 8 de 9 aprovados, incluindo a enxada em terra infértil, a bétula previamente marcada como construção, o carvalho ramificado, cinco nascimentos no aquário, o intervalo entre golpes e a persistência da armadura. A retomada do abeto gigante ainda falhou. |
| Rodada de tempestade, escadas, lobos e coleta militar | 3 de 5 aprovados, incluindo os três Fazendeiros sob tempestade e os dois cenários do Pescador na escada. |
| Reassociação e posto seguro | A releitura e a reassociação dos lobos legados passaram em dois testes direcionados. A realocação segura do Construtor passou na rodada que preparou toda a área de construção. |
| Solos do Lenhador | 4 de 4 aprovados. A categoria nativa de terra deixou de incluir grama, podzol e micélio. Reconhecer a nova tag desses blocos restaurou a detecção das raízes e confirmou o corte do abeto gigante após a tempestade. |
| Chegada ao último ponto de rota | 7 de 7 aprovados. Nas rotas de trabalho selecionadas, o ponto final passou a usar o mesmo centro da célula usado para conduzir o aldeão. Passaram a entrega de cinco pães, o replantio com sementes recuperadas, a coleta da patrulha e da guarda na mesma cidade e a reorganização dos construtores ociosos. Os 122 casos originais tiveram ao menos uma aprovação nas rodadas direcionadas. |
| Suíte integrada em `b4432269` | 757 de 783 aprovados. Entre as 26 falhas, 14 também apareceram entre as 122 originais e 12 passaram na suíte inicial. A distribuição ficou em 9 de Construtor, 5 industriais, 5 de alimentação, 4 militares, 1 residencial, 1 de Aquarista e 1 comercial. |
| Reprodução das 26 falhas integradas | 24 de 26 aprovadas em rodada direcionada. Os dois casos reproduzidos passaram na rodada seguinte, de 11 testes, depois de preparar os chunks da escadaria da torre e disponibilizar os insumos básicos para verificar a ocupação das posições do Construtor. |
| Isolamento da grade | 3 de 3 aprovados no ensaio que ativou o espaçamento adicional em um mixin exclusivo do servidor de testes. A grade nativa deixa 5 ou 6 blocos entre modelos e algumas rotas e estaleiros ultrapassam esse intervalo. |
| Suíte integrada com a grade espaçada | 774 de 783 aprovados em 12,15 minutos. O ensaio usou o código de produção de `b4432269`, com a grade e as melhorias de preparo. Restaram cinco cenários militares, dois industriais, um residencial e um do Construtor. Três já tinham falhado na rodada integrada anterior. |
| Salto do Fazendeiro junto a um bloco inteiro | O novo cenário reproduziu a falha com a lógica antiga. A centralização dos pés antes do salto aprovou o caso novo e o caso existente. |
| Reprodução das nove falhas integradas | Os nove casos passaram em rodadas direcionadas. No corredor da refeição do Soldado, passou a existir uma espera pela ativação de todos os chunks e uma limpeza explícita da altura livre. Na coleta de equipamento hostil, a patrulha começou armada para validar a entrada do item no inventário sem acionar a equipagem automática. Na residência pequena, a seleção do passeio noturno passou a aceitar um destino interior próximo quando nenhum caminho mais longo é seguro. Os três cenários direcionados de porta, passeio e retorno à cama passaram. |
| Suíte integrada em `92c6c904` | 775 de 784 aprovados. Passaram o novo GameTest do Fazendeiro e os casos de passeio noturno e coleta da patrulha. Houve três falhas do Construtor, três industriais, duas militares e uma do Aquarista. Três já tinham falhado na rodada de 783 testes com a grade espaçada. |
| Reprodução das falhas de `92c6c904` | Sete de nove passaram juntos. A recuperação do rebanho e a evacuação da área rotacionada passaram na rodada direcionada seguinte, com os chunks da obra preparados. A aprovação continua distribuída entre rodadas. |
| Verificadores estáticos | 12 aprovados. |
| Forge 68.0.1 instalado e mundo novo | Criação, gravação e reabertura em dois processos. O segundo processo verificou o Bloco Residencial, o prato de carne com crédito fracionário e sete pães no barril. |
| Distrito instrumentado | 16 profissões contratadas, 16 moradores comeram, 15 retornaram ao posto e 16 dormiram. O Coletor recolheu o item previsto. O cenário de 3.050 ticks mediu principalmente o ciclo residencial. |

Dos 3.049 ticks instrumentados no distrito, a média de processamento foi 1,80 ms, com p95 de 2,90 ms, p99 de 14,77 ms e pico de 318,86 ms. O servidor de GameTests avança sem o limite normal de 20 TPS. No mundo novo com o servidor dedicado, o perfil de 202 ticks registrou 20,17 TPS. A consulta de ticks após o perfil mostrou média de 1,8 ms, p95 de 6,8 ms e p99 de 30,8 ms em 100 amostras. A inicialização de chunks na reabertura teve p99 de 851,4 ms. O JFR do servidor integrado coletou 1.101 amostras de CPU da thread do servidor durante as cenas gráficas. Entre as folhas mais frequentes estavam a consulta à paleta de blocos dos chunks (36 amostras), a verificação de fluidos sujeitos a ticks aleatórios (21) e a iteração de chunks (16). A carga difere do distrito e a amostragem ainda precisa ser correlacionada com o pico de 318,86 ms.

Os JARs dos commits locais `f78fcf6f` e `b4432269` também criaram e reabriram mundos dedicados, preservando a âncora, o prato e os sete pães. A medição mais recente em `b4432269` registrou 20,16 TPS, média de 1,4 ms, p95 de 3,9 ms e p99 de 32,8 ms. A consulta de MSPT usou 100 ticks.

O JAR com a correção do salto compilou com as duas suítes e passou na inspeção ZIP. O mixin da grade está presente apenas no servidor de GameTests. O JAR instalado no Forge voltou a criar, salvar e reabrir um mundo plano com a âncora, o prato e sete pães. A reabertura passou novamente com o JAR de `92c6c904`. No ensaio de criação, com outros testes no mesmo computador, foram medidos 20,34 TPS no perfil de 204 ticks e, em uma consulta de 100 ticks, média de 8,8 ms, p95 de 51,0 ms e p99 de 104,9 ms. As duas medições de servidor dedicado ocorreram sob cargas diferentes.

O primeiro bloqueio gráfico reproduzido foi a ordem da aba criativa. O cliente só carrega a lista da aba depois que a API vanilla a prepara. A suíte avançou pelas verificações de natação, fila, variantes de animais, regeneração, arcos, ferramentas e renderização aninhada dos modelos Steve e Villager. O código passou a atribuir um ID à entidade de pré-visualização da interface, que existe fora do mundo. A captura `visual-short-stumps-and-cake.png` foi gerada. As rodadas posteriores aprovaram a vinculação, confirmação e desvinculação de baús, a seleção e entrega do Coletor, a posição e a rotação dos lobos em repouso e a comparação da sua postura com a animação vanilla. Um ensaio isolado do Construtor aprovou as escalas de GUI e parou na seleção de um bloco atrás de um animal com o Papel do Engenheiro. A suíte completa e a reabertura do mundo gráfico permanecem pendentes.

O ensaio gráfico direcionado do registro residencial passou após preparar o chunk para os aldeões, monitorar o alcance dos cliques e registrar o estado de cada etapa. Foram capturados os controles em 15×15×25, os cliques consecutivos de associação e o bloqueio da redução de uma residência já ocupada. O cliente também confirmou o zigue-zague do Fazendeiro em solos mistos, a saída do visitante e a retomada da colheita após retirar o obstáculo. A primeira rodada do Fazendeiro travou no salto. Com a centralização dos pés, passaram o salto, a saída do canal, o descarte, o uso de três camas e a fuga noturna de volta para casa. O teste completo ainda precisa reabrir o save gráfico em um segundo processo.

A rodada gráfica seguinte atravessou a evolução paga do Aquarista, o registro residencial e o ciclo do Fazendeiro. Parou ao verificar o vínculo do baú do Pescador. O ensaio direcionado passou nas dez profissões, incluindo a substituição do vínculo e a abertura e o fechamento das duas tampas do baú duplo. Ele passou a usar o clique real, atingir o contorno do baú e aguardar o vínculo confirmado pelo servidor. O Construtor avançou por seleção e gravação do esquema, escalas de GUI, prévia de conflitos, quantidade de obras, ativação e quatro posições estacionárias. O Shift-click da terceira fileira passou ao aguardar os inventários do cliente e do servidor. As cinco receitas principais foram desbloqueadas no servidor e exibidas no livro do cliente em ensaio direcionado. A captura do livro foi alinhada ao evento de quadro usado nas demais cenas. O workflow local mantém a suíte gráfica completa como condição de publicação.

A rodada integrada de `92c6c904` confirmou as cadeias comerciais cronometradas e os limites exibidos de Padeiro, Confeiteiro e Churrasqueiro. Parou na reabertura do menu de uma obra. O ensaio direcionado avançou por essa reabertura após confirmar o fechamento do menu anterior no servidor, mas o fluxo longo ainda parou no livro de receitas. A captura separada do livro passou.

A reabertura direcionada do Construtor passou em um segundo cliente. A cópia reteve as quatro posições estacionárias e o estado das obras arquivadas. O cliente exibiu o aviso de falta de baú e a barra verde, recebeu o reabastecimento, retomou a construção uma única vez, reciclou o papel e removeu o progresso da obra concluída. A verificação passou a ouvir o evento de mensagens de sistema do Forge 68 e a aguardar confirmação do quadro renderizado. A reabertura integral da suíte gráfica continua pendente.

### Grupos das falhas originais

| Grupo | Falhas originais | Causas verificadas e estado |
|---|---:|---|
| Industrial | 34 | O cercamento nativo, os chunks adjacentes, a mudança da enxada e a separação das tags de solo afetavam cenários físicos. A colheita também perdia o prazo declarado por usar uma constante que o gerador tratava como 100 ticks. O replantio com sementes recuperadas passou com a correção do último ponto de rota. |
| Construtor | 23 | Chunks de estaleiro fora do modelo, organização ociosa e uso de opacidade como critério de ordenação de estados. A importação de paleta, a realocação da posição insegura, a reorganização ociosa e cenários cooperativos passaram em rodadas direcionadas. |
| Alimentação residencial | 22 | Cercamento, chunks na rota, jogador de teste em Criativo e estados de saque antigos. Transferências e persistência fracionária passaram em cenários direcionados. A bateria integral segue pendente. |
| Militar | 13 | A API nativa deixou de cobrar desgaste de escudos de aldeões e separou o intervalo de dano da invulnerabilidade genérica. Restam cenários de combate e coleta para reverificar. |
| Residencial | 9 | Camas precisam das duas metades, alguns retornos precisavam de espaço livre abaixo do terreno nativo e as cenas de chuva precisavam de um bioma com precipitação. |
| Aquarista | 7 | Os baldes usam componentes, incluindo dados da variante. Lulas passaram a ter idade e intervalo nativo de reprodução. Captura, variantes e transferência passaram em rodadas direcionadas. |
| Conversão de residentes | 4 | O evento do Forge podia ocorrer antes de a entidade convertida entrar no índice do mundo. Houve aprovações direcionadas de infecção e cura. |
| Comercial | 3 | Rotas do cenário saíam da estrutura de teste. O fluxo com dois portões e três fontes passou após a correção do ponto final de aproximação. |
| Vínculos e inventários profissionais | 3 | Abertura do menu exige conexão de jogo e restituição deve respeitar a capacidade por item. A restituição de 89 itens e a recuperação do posto passaram em testes direcionados. |
| Equipamentos e materiais | 2 | Tags de armadura e encantamento migraram para o formato atual e o dano de Poder passou a ser aplicado no impacto. |
| Defesa residencial e tempestade de Fazendeiros | 2 | A chuva nativa exige bioma e acesso ao céu. O caso de três Fazendeiros passou depois de preparar os chunks de todo o cenário e de aplicar o bioma chuvoso à área completa. |

`blueprint:modded` é o codec de fonte de biomas registrado pelo Blueprint 6.2.0 do perfil 1.19.2. `javd:void` é registrado pelo JAVD 4.0.1 build 2 como bioma e tipo de dimensão. O JAR do JAVD também fornece a dimensão `javd:void` por datapack e requer Architectury 6.2.43 ou superior na linha 1.19.2. O perfil usado no teste antigo tinha Architectury 6.6.92. As versões públicas consultadas do Blueprint e do JAVD ainda não fornecem esses registros para 26.4.1 com Forge 68. A abertura de uma nova cópia integral com `b4432269`, Sky Island 1.0.0 e Baús Arcanos 2.0.0 reproduziu a ausência dos dois registros e o erro `Overworld settings missing`. A autoria dos dados é do modpack. A versão histórica exata em que o save gravou os identificadores pela primeira vez não aparece nas declarações de geração. [Blueprint](https://modrinth.com/mod/blueprint) · [JAVD](https://github.com/UnRealModding/JAVD)

Os relatórios XML, logs gráficos, perfil do distrito, consulta de ticks e registros de reabertura estão em `/workspace/scratch/port2641`. O workflow da branch aponta para Java 25 e Forge 68.0.1. A publicação depende de uma execução verde da suíte completa e da validação gráfica.
