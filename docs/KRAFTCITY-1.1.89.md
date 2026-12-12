# KraftCity 1.1.89

Build para Minecraft Java 1.19.2, Forge 43.5.0 e Java 17.

- O Construtor reconhece terra sob uma cobertura opaca no lugar de grama e grama que se espalhou sobre a terra. A reconciliação preserva o bloco, o estoque, a energia e a experiência. Os demais conflitos continuam sujeitos à autorização de substituição.
- Uma folha persistente pode completar uma ponta da copa que toca pela diagonal uma folha correspondente já instalada do mesmo esquema. Blocos com exigências de apoio físico continuam usando suas próprias regras.
- A primeira falta de material da fila é sincronizada pelo servidor. O proprietário recebe um aviso por obra e por episódio. Os trabalhadores ativos que aguardam mostram o nome traduzido do item até o abastecimento.
- O nome da obra aparece acima da porcentagem e da barra verde, à frente da fachada e acima do topo. O indicador usa as dimensões transformadas da construção. A conclusão só chega a 100% após a verificação.
- A opção de JVM `-Dkraftcity.builderTrace=true` registra mudanças de impedimento, a posição e o estado esperado da próxima célula, o estoque e a energia, e a navegação dos trabalhadores atribuídos.

A sincronização do Construtor foi atualizada. Em multiplayer, instale esta versão no cliente e no servidor.
