# KraftCity 1.1.63 · Refinamento das interfaces

Minecraft Java 1.19.2, Forge 43.5.0 e Java 17. Base 1.1.62 em `a1e6eafe07e2ce00d4a68538dab98a2e901eff3f`.

## Auditoria e dimensões

| Família de telas | Dimensões lógicas | Elementos revisados |
|---|---:|---|
| Residencial | 272×232 | Lista de moradores, estados de cama, trabalho, baú e comida, áreas, botões e dez slots de produção |
| Personalização | 180×112 ou 196×82 | Ações do morador e campo de renomeação |
| Galeria e modelos | 220×190 | Lista de skins, área da prévia 3D, seleção de modelo, centralização e controle de opacidade |
| Contratação | 350×280 | Paginação dos moradores e lista das profissões em colunas independentes |
| Pagamento | 176×198 | Depósito, custo, nível resultante, confirmação e cancelamento |
| Industrial | 306×235 ou 350×280 | Ferramentas e insumos, estoque, área, XP, capacidade e progresso de pesca |
| Comercial | 306×217 | Insumos, conversão, cotas, produção, estoque 1×9, excedente legado e página administrativa |
| Militar | 246×225 | Armamento, armadura, estoque 1×9, modos, turnos e controles do soldado |
| Blacklists | 246×225 | Busca, seleção, paginação e aplicação no Soldado e no Adestrador |
| Lobos | 240 px de largura | Ações e indicadores do Adestrador |
| Construtor | 440×296 | Estoque, biblioteca, obras, materiais, consumo e configurações profissionais |
| Editor de projetos | 290 px de largura | Captura, prévia holográfica, ajuste de posição e transformação |
| Confirmações | largura adaptada | Avisos de demissão e de desvinculação |

## Implementação

- Molduras, botões, fundos de slots e barras reutilizam a mesma estrutura em pixel art. Cada sistema mantém sua paleta. Os controles destacam seleção, foco e estado desativado.
- No posto industrial, a lista completa de profissões usa uma coluna independente do botão de contratação. As dimensões das áreas e as contagens de animais e abelhas usam os dados do próprio posto.
- O Construtor ajusta o painel ao espaço disponível. Renderização, slots e ponteiro usam a mesma transformação. A segunda página reúne os controles profissionais. A biblioteca e a lista de materiais preservam a paginação.
- As páginas comerciais e industriais preservam as posições dos slots, suas regras de transferência e os tempos de produção. O texto e a barra apresentam os valores sincronizados do servidor.
- A galeria conserva os modelos Villager e Steve, o slider, o fluxo de seleção, o canal alfa e as animações. O ajuste visual limita o tamanho da prévia à sua área.
- As regras de trabalho, inventários, combate, construção e persistência permanecem sob as implementações da 1.1.62.

## Evidências previstas pelo pipeline

A suíte gráfica abre os menus no cliente Forge e verifica contratação, pagamento, transferência, produção, vinculação, Blacklists e o Construtor. Os testes de interface desta versão registram as telas de personalização, renomeação, skin e modelo. O Construtor é exercitado em resoluções lógicas reduzidas e nas configurações reais 1, 2, 3 e automática do cliente. Após o encerramento, uma segunda JVM abre o mesmo save para verificar sua persistência.
