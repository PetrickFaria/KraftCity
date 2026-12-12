# KraftCity 1.1.90

Minecraft Java 1.19.2 · Forge 43.5.0 · Java 17

Os cinco blocos principais são fabricados na bancada 3×3. A borda usa oito tábuas aceitas por `minecraft:planks`, inclusive espécies misturadas. Cada receita produz um bloco.

| Bloco | Ingrediente central |
|---|---|
| Residencial | Cama de qualquer cor |
| Industrial | Baú |
| Comercial | Bancada de trabalho |
| Militar | Espada de madeira |
| Construtor | Placa de madeira |

O livro de receitas desbloqueia cada receita quando seu ingrediente central entra no inventário. Os IDs dos itens e blocos existentes foram preservados.

O indicador flutuante de uma obra permanece durante a execução e durante a pausa. Depois da verificação de todos os blocos, o servidor retira a obra da lista de indicadores enviados ao mundo. O registro continua disponível na interface do Construtor com o progresso completo. Obras canceladas também saem da lista de indicadores.

O zigue-zague ainda ordena as células por camada. Quando a primeira célula depende de outra posição, o Construtor testa a posição prevista pelas regras de sustentação em uma leitura simulada do mundo. Ele coloca uma dependência válida antes de voltar à ordem normal. Uma lanterna pode, por exemplo, exigir seu teto antes da posição diretamente abaixo dele. Falta de material para o apoio usa os avisos e o abastecimento da obra. Ciclos e apoios inválidos indicam o impedimento sem consumir materiais ou criar blocos fora do esquema.
