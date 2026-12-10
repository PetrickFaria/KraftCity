# KraftCity 1.1.82 — execução de obras do Construtor

Minecraft Java 1.19.2, Forge 43.5.0 e Java 17. A versão parte da Etapa 01 aprovada no commit `f2a217fc97e6ae175e1566337de0ccae03df8941`. Mantém a importação e a captura de esquemas, a projeção, a análise de conflitos e a confirmação do projeto pelo jogador.

## Construção e abastecimento

- Cada tarefa exige alcance, linha de visão, apoio e passagem segura. Os trabalhadores aproveitam pisos, escadas e acessos da obra e compartilham o espaço sem duplicar tarefas.
- A obra pode convocar seis trabalhadores. Até quatro colocam blocos ao mesmo tempo. Os demais podem buscar recursos.
- O limite de abastecimento é de 100 blocos em X e Z e 15 em Y, medido do posto ao baú fornecedor. O estoque continua compartilhado. Trabalhadores só retiram os recursos de que a obra precisa.
- A energia usa esmeraldas. Materiais e energia são debitados quando o servidor aceita a colocação. Portas e camas têm tratamento conjunto das duas partes. Uma laje dupla consome duas lajes.
- Os marcos de experiência permanecem em 50, 150, 300 e 500 blocos. A mudança de nível usa o menu de pagamento. Os tempos de trabalho ativo são de 5, 4, 3, 2 e 1 segundo por bloco, do nível 1 ao 5.
- A interface informa os blocos concluídos, as tarefas em andamento e a razão da espera. Pausa e cancelamento preservam o que foi construído. Na reabertura, o servidor compara o progresso registrado com os blocos do mundo.

## Limites

- A obra aguarda acesso quando não encontra um caminho seguro. O jogador pode disponibilizar um piso, uma escada ou uma passagem que o aldeão consiga percorrer. A criação e a remoção automática de andaimes ficam pendentes.
- Baús de mods podem fornecer itens por meio da interface de inventários do Forge quando permitem interação. Blocos com funções próprias dependem de estados e procedimentos reconhecidos pelo mod.
- Os ensaios de construção e reabertura usam mundos de teste. Os resultados se aplicam aos esquemas, às rotas e aos inventários exercitados nesses cenários.
