# KraftCity 1.1.53

Minecraft Java 1.19.2, Forge 43.5.0 e Java 17, a partir da 1.1.52.

- Açougueiro e Pastoreiro usam caminhada nas rotas profissionais. O descarte ocorre no encerramento do turno e requer o baú vinculado. Itens rejeitados continuam no posto e o trabalhador pode retomar a rotina residencial.
- O Açougueiro usa a menor capacidade entre o nível profissional e a largura selecionada. O portão também leva em conta adultos entrando que ainda aguardam registro. A reprodução mantém um ciclo pendente por espécie e o vínculo entre o par alimentado e o filhote.
- Portões novos usam a frente do bloco. A realocação troca duas peças automáticas, com permissão e passagem segura. O portão antigo fica preservado se a troca exigiria remover construção manual.
- O Coletor passa a oferecer 25×25, 55×55, 75×75, 100×100 e 125×125. A altura permanece em 15 blocos. Na opção par, X e Z vão de −50 a +49 em relação ao posto. Seleções antigas com largura válida são mantidas. Larguras intermediárias migram para a opção disponível inferior, com mínimo de 25.
- O corte usa 40 ticks por tronco, o tempo profissional existente da netherita na versão 1.1.52. A colheita usa a quantidade-base da enxada de madeira. Dano máximo, desgaste, requisitos de ferramenta e comportamento vanilla dos itens continuam independentes desses valores.
- A interface do Pastoreiro mostra Tesoura e Trigo. O estoque recebe os conteúdos antigos de Insumo e Equipamento assim que há espaço. Até lá, os dados continuam no posto e podem ser recuperados pela quebra normal do bloco.

O GitHub Actions anexa os resultados de validação da compilação, as capturas, o JAR e seu SHA-256.
