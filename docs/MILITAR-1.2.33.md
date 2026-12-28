# Especializações militares

O Bloco Militar oferece três contratações. O Guerreiro e o Arqueiro custam 15 esmeraldas. O Cavaleiro custa 25. O Guerreiro usa espadas, o Arqueiro usa arcos e bestas, e o Cavaleiro usa lanças. Escudos e armaduras mantêm seus espaços. O alcance de guarnição com arco ou besta é de 15 blocos.

O Cavaleiro tem 150% da vida do Guerreiro do mesmo nível. Montaria e aldeão compartilham dano e cura. A contratação exige espaço firme e desobstruído perto do posto, inclusive quando o bloco está nivelado com o terreno. O cavalo conduz a patrulha por caminhos transitáveis para sua largura e altura. Se o Cavaleiro perder a lança, o cavalo ataca com as patas. O Cavaleiro pode desmontar para participar das rotinas residenciais e retomar a montaria depois.

Os soldados antigos conservam o vínculo e o histórico da profissão. Na primeira leitura dos dados, a arma equipada determina Guerreiro ou Arqueiro. Um registro anterior de arco também pode identificar um soldado temporariamente desarmado. Na ausência de indicação, é usado Guerreiro.

## Alvos e coleta

O posto reconhece entidades hostis pela categoria e pela interface de hostilidade do jogo, inclusive em outros namespaces. Mob neutro que passou a atacar um jogador ou aldeão pode ser tratado como ameaça. As escolhas explícitas gravadas na Blacklist continuam prevalecendo sobre a classificação automática. O Creeper vanilla conserva a regra especial de confronto à distância, inclusive quando carregado. Outras variantes de Creeper ficam fora da seleção automática.

Datapacks e mods podem complementar a classificação com tags de tipo de entidade. Em cada caso, coloque a lista de IDs em `values` no arquivo correspondente.

| Tag | Uso |
|---|---|
| `#kraftcity:military_hostile` | Entidades hostis que usam categoria ou implementação própria |
| `#kraftcity:military_neutral` | Entidades que exigem um alvo válido para serem consideradas hostis |
| `#kraftcity:military_creepers` | Variantes que devem seguir a política especial de Creepers |

A coleta usa o estoque militar e os baús vinculados. O soldado considera segurança e combate antes de caminhar para um item. A guarnição pode fazer uma saída curta dentro da área militar e voltar à posição de guarda. A patrulha retoma sua rota após o depósito ou a coleta.

## Retorno após interrupções

O retorno a um posto elevado distingue a escada da residência da escada que dá acesso ao posto. Ao sair de uma refeição abaixo da âncora da residência, o soldado procura uma saída até o piso inferior antes de tentar subir para outro prédio. Ao trocar de modo, a ordem anterior perde a rota e o destino de guarnição. Uma escada bloqueada recebe um intervalo de recuperação quando a entidade para de avançar na etapa corrente. Os horários e vínculos existentes são mantidos.
