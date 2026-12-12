# KraftCity 1.1.87

Minecraft Java 1.19.2 · Forge 43.5.0 · Java 17

## Papel do Engenheiro

- **Salvar** valida o nome e a seleção, grava o arquivo `.nbt` em `config/kraftcity/schematics`, registra o esquema na biblioteca e limpa a seleção após a confirmação.
- **Voltar** e **Escape** fecham a tela e preservam os cantos e os ajustes das seis faces. **Cancelar** e **Shift + botão direito** descartam o rascunho. O rascunho termina ao trocar de dimensão ou sair do mundo.
- A mira seleciona blocos através de criaturas e continua permitindo a seleção no ar. Os esquemas armazenam os blocos e seus estados. A lista `entities` fica vazia.

## Segurança do Construtor

- A proteção usa as dimensões finais da obra. A circulação continua livre durante o planejamento. A proteção vale desde o início da obra, inclusive nas pausas, e é liberada após a conclusão verificada ou o cancelamento.
- Os residentes procuram rotas de saída por conta própria. A construção aguarda enquanto houver um residente dentro da área. Os construtores trabalham de posições fixas do lado de fora.
- Se uma criatura ou um jogador ocupar o espaço físico de um novo bloco, o Construtor adia aquela colocação e pode avançar nas posições livres.

## Fartura

Ao voltar a 100% de fartura pela alimentação, o residente recebe 300 ticks de Regeneração I, equivalentes a 15 segundos com o servidor a 20 ticks por segundo. Permanecer com fartura completa não renova o efeito.
