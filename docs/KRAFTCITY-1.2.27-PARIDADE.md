# Auditoria de paridade do KraftCity 1.2.27

A revisão usa a release Forge 1.2.24, no commit `4b0a5e50d342c40551b956c1e93b6f399b7edb81`, como referência funcional. A comparação inclui o Forge 26.4.1 em `611b24a2547ac84ef84faa4bd58418b1af7c4178` e o NeoForge 1.2.26 em `78e68a237ec903e052ce40f7545ebf49072fdec5`. A [matriz de regressão](NEOFORGE-REGRESSION-MATRIX.md) cobre as profissões e os contratos de inventário, persistência, navegação e renderização.

## Cenários reproduzíveis

| Cenário | NeoForge 1.2.26 | Correção e evidência |
| --- | --- | --- |
| Profissão sob o nome | O port deixou de enviar o subtítulo ao renderizador. | As capturas do mesmo cenário mostram a ausência do subtítulo na 1.2.26. O subtítulo voltou com a posição e a visibilidade do nome original. O teste de cliente verifica atualização de profissão e remoção após demissão. |
| Degrau e mudança de rota no entardecer | O cenário de degrau e bloqueio acrescentado durante o trajeto passou. | A navegação mantém os nós de salto e pode recalcular um caminho residencial que parou de avançar. O teste exige desvio físico e sono na cama vinculada. |
| Slime junto da fazenda | O cenário recusou o slime a 8,75 blocos da margem da fazenda. | O soldado autorizou o alvo dentro de nove blocos, recusou a posição a 9,05 e avançou para golpear. O teste verifica perda de vida e desgaste de espada. |
| Espada fora do expediente | O código de pose podia guardar a arma durante a autodefesa fora do turno. | A defesa durante o trajeto mantém o equipamento da mão. O teste de combate existente mede dano, desgaste e chegada à cama. |
| Escada curta | A rota rejeitou três degraus que terminavam abaixo da plataforma. | A mesma rota permite subir, sair para a plataforma, descer e voltar ao chão sem queda nem teleporte. |
| Indicador da obra | A barra usava quads coplanares sobrepostos e a placa reaproveitava uma transformação antiga de câmera. | O teste verifica o título e o percentual, a orientação da transformação e a área de cada cor. Capturas no cliente com shaders mostram o título e a barra em quadros separados. |
| Limites padrão | Uma residência sem configuração começou com a visualização desligada. | Os cinco sistemas começam em modo Área. O teste mantém preferências salvas, incluindo a chave booleana antiga dos postos. A interface recebe o mesmo modo usado no mundo. |
| Alimentação e retomada | O cenário que bloqueia o assento reservado passou na referência. | A chegada permite centralização física a partir da borda livre do assento. O teste acompanha cinco mordidas, liberação da reserva e recolhimento real de um item após a refeição. |
| Duas vacas e portão | Uma vaca ultrapassou o portão mantido aberto pela passagem profissional. | O teste de colisão cobre três passagens com duas vacas. O portão fecha depois de cada passagem. A seleção explícita de quais animais passam continua valendo para manejo e devolução. |

## Saída do aquário ao entardecer

A cidade reproduziu um percurso circular entre a água e a borda oposta à escada. O Aquarista ficava fora da residência mesmo com uma saída transitável. O resgate aquático agora prioriza, para o Aquarista, a margem na direção da residência quando as saídas têm a mesma distância. A busca continua aceitando as outras margens quando a primeira está bloqueada.

O GameTest inicia o trabalhador na residência, verifica o cuidado submerso e só então avança para o fim do expediente. Na 1.2.26, ele chegou à borda, mas a sequência não alcançou a cama. Na candidata, passou pelos degraus e dormiu na cama vinculada. A execução dirigida também aprovou os 17 cenários relacionados.

A primeira montagem da cidade deixou a cota do Açougueiro em zero. A 1.2.24 e a 1.2.26 conduzem animais de espécies com cota zero para fora. O cenário de criação de duas matrizes precisa definir a cota de vacas em dois. As rodadas distinguem esse comportamento deliberado da fuga por um portão aberto por um trabalhador.

## Clientes

Rode `python3 tools/run_visual_ci.py` para validar as interações no cliente padrão com reabertura do mundo. O cenário gráfico focado usa `bash gradlew -Pvisual_check=true -Pprogress_hud_visual_only=true runClient`. Acrescente `-Pgraphics_compatibility=true` para usar o diretório `run-graphics`, com os mods e pacotes desejados. O cenário gera três imagens com a obra e o profissional no mundo. Asserções sobre as submissões de texto e a geometria rodam na suíte padrão.

A combinação de compatibilidade avaliada usa Sodium 0.8.15, Iris 1.10.8, EMF 3.3.17, ETF 7.2.11, Fresh Animations 1.11.2 e Complementary Unbound r5.7.1. O Iris precisava de um programa para o preenchimento dos limites do Minecraft. O registro via API do Iris mantém os limites e o indicador de obra visíveis nessa combinação.

## Cidade de teste

O servidor dedicado rodou 72.000 ticks, salvou e encerrou. Uma segunda JVM reabriu a cidade e executou mais 96.000 ticks. A contagem de 168.000 ticks veio do relógio do servidor. O monitor encontrou os mesmos 16 trabalhadores no fim, com sono observado nas sete noites para cada um. Registrou refeições de 15 profissões. A amostragem não capturou uma refeição do Construtor nesse cenário.

O Construtor colocou 32 blocos usando 32 unidades de energia. O Minerador produziu 36 pedregulhos antes de alcançar a barreira de proteção do cenário. O Pescador entregou 14 peixes, o Criador entregou 18 ovos e o Apicultor entregou 15 favos. O Açougueiro manteve as mesmas duas matrizes registradas após o salvamento e reabertura. Houve reprodução, com até três bezerros observados. O Aquarista comeu e dormiu nas sete noites. O JAR de produção foi usado em uma terceira JVM para reabrir uma cópia da cidade e verificar os blocos dos cinco sistemas, os residentes e a obra concluída.

A coleta de estados da cidade é amostral. Ela complementa os GameTests de dano, colisão, navegação física e retomada do trabalho. Os dois cenários residenciais de desvio ao entardecer e assento bloqueado passaram também na 1.2.26. A auditoria não reproduziu todos os relatos da partida original. As comparações do código de referência Forge são estáticas.

## Execuções nas coordenadas do CI

A execução 51446748389 encontrou dois cenários que haviam passado localmente. No teste de retorno do Açougueiro pelo portão oposto, o ponto de partida ficava dois chunks ao norte do posto quando este coincidia com a borda de um chunk. Nas mesmas coordenadas do CI, o trabalhador permaneceu no ponto inicial sem receber ticks. Com toda a rota ativada na preparação, o teste registrou a travessia do portão e a entrega das quatro cenouras, sem mudar o prazo nem as asserções.

O teste de alimentação do Aquarista na torre passou duas vezes nas coordenadas da falha. As duas execuções observaram fila, escada, três mordidas e retomada submersa. O código e as asserções desse teste foram mantidos. A execução oficial é o requisito de aprovação para a publicação.
