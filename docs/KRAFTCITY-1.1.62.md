# KraftCity 1.1.62

Minecraft Java 1.19.2, Forge 43.5.0 e Java 17. Base validada `c84d615675c98a96530803f359a8ae81bb3df0d8` da versão 1.1.61.

## Revisão das profissões

- Baús vanilla usam o contador de abertura do próprio jogo durante transferências profissionais. O acesso do jogador e os acessos dos trabalhadores podem coexistir. Barris usam seu estado de abertura, e Baús Arcanos continuam com a integração compatível já existente.
- Soldados correm ao receber a ordem Guarnecer e ao reassumir o posto após o descanso. O combate continua prioritário. Industriais e comerciais iniciam o fechamento do expediente no entardecer.
- O Lenhador aproveita um machado disponível e fabrica um machado de madeira com um tronco quando precisa. A busca de troncos, de ossos para o Adestrador e de alimento para o Criador usa o abastecimento físico de baús vinculados a até 100 blocos do posto solicitante.
- O Açougueiro recolhe ovos legítimos dentro da área. Seus slots especiais são Machado, Semente, Trigo e Cenoura. O Adestrador tem apenas Osso. O Criador, que corresponde ao Cuidador nesta edição, tem Sementes e Trigo. Estoques legados são realocados conforme a disponibilidade de espaço.
- O planejamento de cercados calcula o material para o perímetro antes de colocar peças. A receita continua rendendo dez peças por tronco. A limpeza recupera peças internas registradas pelo próprio posto após a liberação do novo perímetro. Cercas manuais sem registro de propriedade são preservadas.
- O Adestrador deixa de construir cercados. A Blacklist usa a mesma tela do Soldado e é persistida por posto. Lobos vinculados patrulham até 50 blocos. A intimidação começa com meio coração, progride após 200 ticks até o dano normal e cede ao combate defensivo após agressão comprovada. A cura com ossos exige menos de 50% de vida e recuperação efetiva.

## Mundo de testes

A reprodução usa cópias do arquivo `Teste.rar` fornecido pelo jogador. SHA-256 do arquivo original `04f5229e554414744baffc1046c18723d40d94867337a94eca46df80f44710fa`.
