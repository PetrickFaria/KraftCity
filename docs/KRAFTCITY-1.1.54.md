# KraftCity 1.1.54

Minecraft Java 1.19.2, Forge 43.5.0 e Java 17. Base 1.1.53.

- Açougueiros, Pastoreiros, Fazendeiros e Apicultores descarregam seu estoque durante o expediente quando falta espaço útil nos slots comuns. O trajeto usa o baú vinculado. Ferramentas e reservas continuam no posto. O Lenhador mantém a sua interrupção por estoque cheio e usa o destino vinculado para essa descarga.
- Residentes empregados e desempregados podem utilizar portas de madeira e portões de cerca pelo caminho físico. A interação usa as permissões do Forge e o fechamento aguarda a passagem. Portas de ferro continuam dependendo da ativação do mundo.
- O sistema de abastecimento aceita baús vinculados que expõem inventário Forge para fornecedores além do Fazendeiro. A autorização dos inventários compartilhados do End continua separada. Na versão 1.1.54, a descoberta usava a estação do solicitante e a posição do baú dentro do alcance de 250 blocos.
- A busca dos consumidores industriais reutiliza a descoberta e a ordenação de fornecedores, com um intervalo antes de repetir buscas sem resultado. A retirada continua condicionada à presença física, à identidade do baú e à transferência confirmada.
