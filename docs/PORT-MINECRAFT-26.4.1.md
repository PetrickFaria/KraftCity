# Portabilidade do KraftCity para Minecraft 26.4.1

A branch `port/minecraft-26.4.1` parte da versão estável `v1.2.24`, no commit `4b0a5e50d342c40551b956c1e93b6f399b7edb81`. O destino usa Minecraft Java 26.4.1, Forge 68.0.1, JDK 25 e Gradle 9.7.1. O identificador `residenciasaldeoes` é mantido. O nome reservado para a primeira entrega é `kraftcity-26.4.1-1.0.0.jar`.

A auditoria usou o MDK exato do Forge, o manifesto da Mojang, o binário vanilla e as fontes geradas pelo ForgeGradle 7.0.42. O MDK compilou com Temurin 25.0.5.1. O código da 1.2.24 tem 293 arquivos Java de produção, 30 arquivos de GameTests com 778 casos, e 20 arquivos da suíte gráfica. A aprovação desses testes na 1.19.2 é evidência da linha original.

## Inventário de compatibilidade

| Componente | Classificação inicial | Caminho de adaptação e verificação |
|---|---|---|
| Build, dependências e metadados | API substituída | ForgeGradle 7 e Mavenizer no Gradle 9.7.1. As classes da 26.4.1 já usam nomes oficiais. O manifesto informa a configuração do Mixin. O empacotamento instala JARs com nome e tag próprios. |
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
| GameTests | API removida | O framework da 26.4.1 não oferece a anotação vanilla `@GameTest` usada pela suíte antiga. É necessário portar a inscrição, os ambientes, o carregamento de fixtures e o coletor de evidências. Os 778 comportamentos permanecem na árvore de fontes. |
| Suíte gráfica | Precisa de adaptação | A captura, a abertura de telas e a reabertura do mundo dependem do cliente novo. Nenhuma cena foi aprovada no novo cliente. |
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
| Migração de mundos e persistência | Não validado | Usar primeiro um mundo novo, depois somente cópias isoladas do mundo Teste. |
| Desempenho e simulação prolongada | Não validado | Repetir os cenários com a mesma configuração e registrar ciclos completos, MSPT médio, p95 e p99. |

Fontes oficiais do ambiente [Arquivos do Forge](https://files.minecraftforge.net/net/minecraftforge/forge/index_26.4.1.html), [MDK do Forge](https://maven.minecraftforge.net/net/minecraftforge/forge/26.4.1-68.0.1/forge-26.4.1-68.0.1-mdk.zip), [Manifesto do Minecraft](https://piston-meta.mojang.com/v1/packages/2e78ccd27d8b41f8450ba452a9d47689ee544578/26.4.1.json) e [exemplos do ForgeGradle](https://github.com/MinecraftForge/MDKExamples).
