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
