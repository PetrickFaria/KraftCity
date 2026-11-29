# KraftCity 1.1.42

## A. Pedidos

- Coleta militar por categoria, prioridade em áreas profissionais sobrepostas e descarte por capacidade ou no início do descanso.
- Permissões individuais de coleta cadastradas pelo item na mão.
- Aparência automática do Lenhador nos níveis 1 a 5, com prioridade para escolhas manuais.
- Galeria residencial acessível pelo posto profissional do trabalhador.
- Cor dos botões de limites de acordo com o sistema e o estado de visualização.
- Continuidade do corte de pinheiros e compras sucessivas na tela Aumentar Nível.
- Ajuste do encaixe das calças e botas durante a caminhada.

## B. Alterações

- `MilitaryLoot`, `MilitaryDropOrigin` e `MilitaryDiscard` reconhecem o conjunto de drops comuns, drops de origem hostil confirmada e itens cadastrados para o Soldado. O Soldado mantém as restrições do próprio modo, a proteção residencial e a prioridade de combate. Um contêiner vinculado recebe o estoque quando os nove espaços estão saturados ou no início da rotina de descanso. O equipamento em uso e a munição da arma à distância permanecem reservados.
- `WorkerPickup` usa uma mira limitada a cinco blocos e interrompida por blocos sólidos. Somente operadores podem alterar a lista. O servidor valida o posto e a autorização de interação. O cadastro guarda o ID de registro no NBT do trabalhador e usa o item como referência, inclusive quando há dano ou dados personalizados. A lista permanece com a entidade na demissão e na recontratação e desaparece com a entidade quando a morte é definitiva. O comando atende às profissões com coleta de itens no chão nos setores Industrial, Comercial e Militar.
- `LumberjackAppearance`, `ResidenceData` e `ModNetwork` distinguem aparência automática, aparência inicial e preferência manual, inclusive Skin Original explícita. Arquivos anteriores sem origem registrada são tratados como escolha manual. A aparência automática usa `A-Lenhador-1.png` a `A-Lenhador-5.png` instalados em `config/residenciasaldeoes/skins` no ambiente do servidor, inclusive no jogo solo. Se um arquivo faltar ou for inválido, a aparência atual permanece e o servidor registra o problema. A distribuição do mod mantém esses PNGs fora do JAR.
- `AnchorMenu`, `AnchorScreen` e `WorkNetwork` reutilizam a galeria para o único trabalhador vinculado ao posto aberto. A galeria oferece PNG e ZIP, Skin Original, aplicação completa e parcial, prévia, modelo e opacidade. O menu profissional de aparência fica sem áreas de inventário ou controles da residência.
- `LimitsButton` usa azul para Industrial e Comercial, vermelho para Militar e verde para Residencial. `LevelPaymentMenu` sincroniza o nível sem substituir o menu de pagamento até Lv5. Cada parcela custa dez esmeraldas e mantém o XP. O cancelamento devolve o saldo.
- `LumberjackWork` conserva os troncos remanescentes quando um tronco pendente já foi removido e permite procurar um ponto de corte abaixo de troncos altos da tarefa ativa. Ao passar a tempestade, o Lenhador já dentro da área pode retomar o corte salvo diretamente. Um trabalhador fora da área ainda deve voltar fisicamente. A nova tentativa de rota usa o tempo do servidor para que a frequência de atualização do posto não bloqueie o retorno do Coletor e dos demais trabalhadores. O corte mantém a verificação da geometria salva, as proteções, a ordem e a espera entre árvores.
- `SoldierArmorLayer` aplica a compensação de encaixe da perna no eixo da própria articulação. `FreshVillagerParts` identifica a peça animada pelo nome exato em vez de aceitar correspondências parciais.

## Uso do comando

Mire no trabalhador contratado a até cinco blocos, com o item de referência na mão principal.

- `/kraftcity coleta adicionar`
- `/kraftcity coleta remover`
- `/kraftcity coleta listar`
- `/kraftcity coleta limpar confirmar`
- `/kraftcity coleta ajuda`

## C. Pendente

As cinco associações automáticas foram testadas com PNGs de teste. A apresentação das cinco skins originais do usuário depende dos PNGs instalados na galeria. A inspeção gráfica e os GameTests cobrem cenários selecionados de contratação, evolução, coleta e renderização. A galeria comercial persistiu um PNG em Skin Parcial e com 76% de opacidade. Continuam pendentes a matriz completa de profissões, skins, escalas e combinações de mods, a comparação da armadura em corrida e em degraus, outros packs e movimentos e a reprodução dos mesmos pinheiros que o usuário observou no seu mundo.

## D. Correções adicionais

A leitura do salvamento agora preserva o modo Skin Parcial. O protocolo da galeria foi atualizado para a abertura pelo posto. O teste de regressão de cobrança verifica a permanência após a compra e o retorno à interface profissional por cancelamento. Os testes de estoque parcial verificam que o baú sem vínculo permanece intocado. A Guarnição mantém a verificação de caminhada a 10 e 25 blocos, exclusão do item fora de alcance e retorno ao posto. O cenário de pinheiro 2×2 usa folhagem natural em contato com as colunas e conserva a exigência de cortar todos os troncos remanescentes. No Coletor, a frequência de atualização do posto podia nunca coincidir com a fase do contador do aldeão. O retorno passou a usar um prazo pelo relógio do servidor e conservou o caminho e a velocidade. A comparação isolada confirmou que, depois da tempestade, a rota obrigatória ao posto mantinha o Lenhador parado apesar de ele já estar na área e ter um corte em andamento. A retomada passou a usar a tarefa salva nessas condições. Um teste na cópia do mundo revelou sobreposição entre Aparência e as coordenadas do baú vinculado. As coordenadas passaram para abaixo dos controles. A reabertura gráfica também passou a verificar o estoque retido e a limpar a tempestade de teste antes do retorno do Padeiro.

## E. Testes

- 369 GameTests aprovados e zero reprovados na execução oficial. Nove testes direcionados passaram em Forge local. O Coletor reprovou em uma das oito repetições instrumentadas antes do ajuste do relógio. Após o ajuste, as oito repetições passaram. Na rodada local completa da revisão de entrega, o caso de procedência de drop parou na contratação do Soldado. Outro caso local marcou uma fuga que ultrapassou a residência durante a transformação. A reexecução isolada aprovou os dois casos, além da coleta de equipamento de mob hostil. Estes resultados locais são registrados à parte da execução oficial. A rodada militar final confirmou mais dois casos direcionados, com coleta e retorno da Guarnição a 10 e 25 blocos e caminhada de descarte noturno até o baú vinculado. Três ensaios separados cortaram e recolheram todos os troncos de árvores vanilla de 6, 9 e 49 troncos. No ensaio de tempestade com a árvore 2×2 de 49 troncos, reproduzi a parada e confirmei a retomada integral após corrigir a volta ao posto.
- Os 12 verificadores estáticos passaram.
- O cliente gráfico confirmou o alvo correto da galeria do posto, a cobrança de dez esmeraldas e a permanência na janela de evolução após a compra. A suíte também exercitou os modelos e a opacidade já suportados.
- A segunda JVM do GitHub reabriu o mesmo mundo de teste e verificou dados profissionais, estoque, vínculos e os cenários de persistência já existentes. Uma rodada local anterior excedeu o limite de encerramento. A suíte gráfica local da revisão de entrega terminou e confirmou a reabertura.
- Uma cópia descartável do mundo Teste com 183 mods foi reaberta com Fresh Animations 1.8, EMF 2.0.2 e ETF 6.0.1. O Soldado manteve o cadastro de `quark:rope` e recolheu sete cordas no chão. Fiz quatro compras de dez esmeraldas do Lv1 ao Lv5, com retorno ao posto somente no fim. O contador salvo de XP permaneceu em 204000 nas unidades internas. A galeria militar gravou a escolha manual de Skin Original e o modelo Steve. Registrei os dois modelos caminhando na mesma plataforma.

## F. Entrega

KraftCity 1.1.42. Minecraft Java 1.19.2, Forge 43.5.0, Java 17. Use a mesma versão do KraftCity no cliente e no servidor.

Branch `fix/worker-collection-appearance`. Commit `ade84b5ef421c959cfe2538280e30f7f9fe45152`. [GitHub Actions](https://github.com/PetrickFaria/KraftCity/actions/runs/46201734442)

SHA-256 `62f9008c55c234fa878dbf79820d85a5c10f793b71e8b9831f9f5d971635421f`. [Download direto de kraftcity-1.1.42.jar](https://raw.githubusercontent.com/PetrickFaria/KraftCity/refs/heads/downloads/kraftcity-1.1.42/kraftcity-1.1.42.jar)

## G. Acompanhamento

| Requisito | Status | Evidência |
| --- | --- | --- |
| Coleta militar independentemente da origem | Concluído | Coleta de ossos jogados por jogador e de drops hostis observada no servidor. Proteção explícita de itens com dono foi preservada. |
| Coleta em áreas sobrepostas | Concluído | Patrulha alcançou recurso militar em área agrícola e preservou a área residencial. |
| Descarte por capacidade ou na rotina noturna | Concluído | Estoque parcial diurno permaneceu no posto. Estoque cheio e viagem de descanso usaram um vínculo válido. Armamento e munição foram preservados. |
| Comando por trabalhador | Concluído | Adição, remoção, listagem, limpeza confirmada, verificação de permissões e preservação do item na mão. |
| Permissões persistentes | Concluído | Teste de salvar e carregar a entidade e reabertura real com o cadastro de corda do Quark. |
| Skins automáticas | Parcial | Cinco níveis aprovados com PNGs de teste. Faltam os PNGs originais de todas as variantes na matriz gráfica. |
| Prioridade manual | Concluído | Skin manual e Skin Original explícita vencem a regra automática. A origem manual e o modelo sobrevivem à serialização. |
| Personalização pelo posto | Parcial | O cliente abriu a galeria do Fazendeiro correto. Na cópia do mundo, abri a galeria de Apicultor, Padeiro e Soldado. A escolha militar e o PNG parcial com 76% de opacidade do Padeiro foram gravados. A matriz completa por profissão está pendente. |
| Cor dos botões de limites | Parcial | Capturei os estados ligado e desligado no Industrial, Comercial, Militar e Residencial no cliente real. A matriz visual por escala permanece aberta. |
| Pinheiros cortados integralmente | Parcial | Cenário 2×2 terminou as quatro colunas após quebra do machado e remoção externa de um tronco. O pinheiro vanilla 2×2 de 49 troncos e 13 blocos de altura também terminou após noite e tempestade. O pinheiro original do relato permanece sem reprodução. |
| Botão Aumentar Nível proporcional | Concluído | Dimensões ajustadas nos menus de pagamento e do Fazendeiro. |
| Permanência na evolução | Concluído | Compras Lv1 a Lv5 na cópia do mundo, uma parcela por compra, XP preservado e retorno ao posto em Lv5. O teste gráfico separado conferiu cancelamento após compra. |
| Sincronização da armadura das pernas | Parcial | Vídeos reais dos modelos Villager e Steve andando na mesma plataforma com Fresh Animations, EMF e ETF. Matriz completa de movimentos e perfis segue pendente. |
| Persistência e regressões | Concluído | Suíte integral, segunda JVM e testes específicos documentados. |
