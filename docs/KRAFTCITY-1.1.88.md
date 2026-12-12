# KraftCity 1.1.88

Minecraft Java 1.19.2 · Forge 43.5.0 · Java 17

## Posição do Construtor

A fixação do esquema registra como fachada o lado em que o jogador está. Depois, rotação e espelhamento acompanham essa fachada. O primeiro Construtor procura o centro frontal, com um bloco livre entre ele e a estrutura. Se o centro estiver ocupado ou inacessível, procura outro ponto da mesma face. Os demais usam pontos frontais ou laterais distintos.

Obras existentes revalidam a posição salva na próxima abertura. O Construtor caminha até o novo ponto antes de colocar blocos. Em arquivos sem fachada, o sistema usa a referência original da colocação quando disponível. Os blocos concluídos, o estoque, a carga e o histórico profissional são preservados.

## Sequência de construção

Cada camada segue fileiras alternadas da esquerda para a direita e da direita para a esquerda, vistas da fachada. Vários Construtores podem preparar operações consecutivas, com temporizadores individuais. A obra confirma as colocações na ordem da fila. Uma falta de material bloqueia as posições posteriores e o trabalho continua a partir da primeira pendência após a reposição.

Blocos de suporte podem anteceder os que dependem deles. Portas e camas continuam sendo operações indivisíveis. Células já satisfeitas não geram custo nem experiência. Células reconstruídas na mesma obra geram experiência apenas na primeira construção confirmada.

| Nível | Tempo por bloco | Meta acumulada para evoluir |
|---|---:|---:|
| Lv1 | 50 ticks · 2,5 s | 100 blocos |
| Lv2 | 40 ticks · 2 s | 150 blocos |
| Lv3 | 30 ticks · 1,5 s | 200 blocos |
| Lv4 | 20 ticks · 1 s | 250 blocos |
| Lv5 | 10 ticks · 0,5 s | Nível máximo |

**Aumentar Nível** abre a consulta mesmo abaixo da meta. Cada promoção exige dez esmeraldas e uma confirmação própria. O histórico de blocos e os níveis já obtidos são preservados.
