# KraftCity 1.1.86 — Construtor

Minecraft Java 1.19.2, Forge 43.5.0, Java 17. Esta versão parte da 1.1.85, commit `039af83c716d89d9cd68f6aad10e248241728d19`.

## Posicionar e confirmar

O Papel de Esquema acompanha a mira até o primeiro clique de fixação. Depois de fixar, Alt + rolagem percorre os modos abaixo. Ctrl + rolagem aplica o modo escolhido.

| Ordem | Modo | Ação |
|---|---|---|
| 1 | Alterar para cima ou baixo | Um bloco na vertical por incremento |
| 2 | Frente ou trás | Um bloco no eixo frontal definido na fixação |
| 3 | Direita ou esquerda | Um bloco lateral no mesmo referencial |
| 4 | Girar para os lados | 90° no sentido horário por incremento |
| 5 | Inverter | Espelhar a esquerda e a direita da construção |

Shift + rolagem mantém o deslocamento rápido. Alt + clique direito reposiciona um papel já fixado. O holograma usa 55% de opacidade e mantém os modelos e o alfa das texturas. O nome e a porcentagem ficam em duas linhas, acima do centro da estrutura transformada.

Ao confirmar um plano sobre blocos comuns incompatíveis, o jogo informa quantas posições poderão ser substituídas. O botão **Cancelar** volta à edição. **Sim, confirmar** salva o plano e o estado autorizado de cada posição. A obra começa pelo botão **Construir**. Cada substituição revalida o bloco e as permissões e libera os drops conforme as regras do bloco após efetivar a colocação. O Construtor usa a regra de coleta com a mão vazia. A obra protege contêineres e outras entidades de bloco. Autorizações antigas sem registro de posições mantêm a proteção do terreno.

## Executar a obra

O primeiro Construtor busca o centro da frente transformada, com um bloco livre de separação. Quando necessário, busca uma posição segura na mesma frente. Até quatro trabalhadores ocupam posições distintas e recebem tarefas compatíveis com seus materiais e apoios. A ordem preferencial percorre cada camada em zigue-zague a partir da fachada e sobe da base ao topo.

| Nível | Ticks ativos por bloco independente | Segundos a 20 TPS |
|---|---:|---:|
| Lv1 | 100 | 5 |
| Lv2 | 80 | 4 |
| Lv3 | 60 | 3 |
| Lv4 | 40 | 2 |
| Lv5 | 20 | 1 |

Uma estrutura indivisível, como uma porta, usa o tempo correspondente a todas as partes ainda por colocar. Quando falta material, o trabalhador exibe **Precisa de …** e o jogador recebe uma mensagem por episódio de falta daquele item na obra. A reposição no estoque encerra o episódio e permite retomar a obra.
