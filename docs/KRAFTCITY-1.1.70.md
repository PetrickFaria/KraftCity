# KraftCity 1.1.70

Minecraft Java 1.19.2, Forge 43.5.0 e Java 17.

## Pescador

Construa três camadas contínuas de água-fonte, com 5×5 blocos em cada camada, centradas sob o posto. Contêineres maiores funcionam quando incluem esse volume. Deixe o caminho do anzol desobstruído na frente do posto. O aviso do Pescador mostra o primeiro obstáculo ou fluido inadequado encontrado e a coordenada.

Na cópia de `Teste.rar`, o posto em `(-36, -44, 0)` tinha água em queda nas duas camadas inferiores e suportes no volume de pesca. Após converter as três camadas em fontes, o deque ainda bloqueava o lançamento. Com uma abertura somente na cópia, o Pescador concluiu o ciclo, ganhou 1 XP, gastou 1 ponto da vara e entregou 1 bacalhau no baú Quark.

## Lobos e empregos

Os lobos do Adestrador caminham para seus pontos individuais de descanso ao entardecer. Podem contornar obstáculos quando retornam de fora do perímetro de patrulha e, ao chegar, alinham o corpo com o posto. A pose de repouso usa o corpo horizontal e as pernas recolhidas. Uma camada localizada fecha os olhos e conserva a textura do lobo.

O registro persistente do posto é a fonte do vínculo profissional. Um posto especializado pode recuperar a identidade quando ela falta ou aponta para uma entrada inexistente, desde que exista um único registro compatível na posição. A ficha de trabalho volta a acompanhar o vínculo, preservando inventário e progresso. Demissões, mortes e remoções reais seguem as regras existentes.

## Pratos, equipamento e residência

- O Prato de Ferro tem borda octogonal contínua. Os pães mantêm posições fixas e se organizam simetricamente no prato cheio. A carne perde fatias pela lateral. Os ossos permanecem até a última porção.
- Capacete, peitoral, calças e botas de esmeralda são fabricáveis e reparáveis com esmeraldas. O conjunto oferece 17 pontos de proteção, resistência de armadura 1 e encantabilidade 18. A durabilidade fica entre a do ferro e a do diamante.
- **Mostrar Limites (Detecção)** desenha a mesma área usada na busca de baús, com ±100 em X/Z e ±15 em Y. A referência é o bloco profissional ou residencial.
- Os oito ícones de fartura ficam à direita do indicador de comida. Uma refeição que completa a fartura ativa Regeneração I por 100 ticks. Permanecer com fartura máxima deixa o efeito expirar normalmente.

## Teclado

Os handlers encontrados são locais às telas do Construtor, do Soldado e da Residência. A auditoria do código não encontrou atalhos globais, hooks nativos de teclado ou captura fora da janela do jogo. O ambiente Linux com entrada virtual não representa o teclado físico ou os drivers do jogador.
