# KraftCity 1.1.64 — Administração de animais e rotinas profissionais

Minecraft Java 1.19.2, Forge 43.5.0 e Java 17. Base funcional 1.1.63 no commit `b01bf65c10ecd7fb738a441b5937ff99350534a6`.

## Produção comercial

| Nível | Bolos e retirada de cada ingrediente | Carnes e retirada total de carne crua |
|---|---:|---:|
| 1 | 3 | 5 |
| 2 | 4 | 7 |
| 3 | 5 | 9 |
| 4 | 6 | 11 |
| 5 | 7 | 13 |

O Churrasqueiro mantém um contador de retirada compartilhado entre todos os tipos de carne. O total de unidades prontas também é persistido para aplicar a cota de produção a insumos já existentes no inventário. O Confeiteiro mantém a devolução do balde vazio ao fornecedor original. O ciclo de produção continua em 1.200 ticks.

## Açougueiro e Cuidador

O Açougueiro oferece controles de Vaca, Porco e Galinha. O Cuidador oferece Vaca e Galinha. O clique esquerdo reserva uma vaga e o direito libera uma vaga. As profissões mostram o total configurado e a população administrada nas respectivas páginas.

Os vínculos registram o UUID, a espécie e o contrato. Postos novos começam com zero vagas configuradas. Registros de versões anteriores podem preencher as vagas iniciais dentro da capacidade, inclusive quando o vínculo antigo está gravado no próprio animal. A configuração manual tem prioridade. Quando a área diminui, o sistema retém as vagas de vacas primeiro, depois as de porcos e por fim as de galinhas. O trabalhador conduz o excedente por uma saída física.

A margem adicional de coleta é de um bloco na horizontal. Ela usa o mesmo piso da coleta profissional e mantém a prioridade sobre o Coletor. O Açougueiro mantém um único ciclo com filhote temporário. O Cuidador reserva a vaga efetiva do filhote antes de reproduzir.

## Lobos e residência

O registro dos lobos inclui os animais descarregados e os que patrulham fora do cercado. A patrulha continua limitada a 50 blocos do posto. O descanso ocupa as posições do diagrama, rotacionadas conforme a frente do posto. O lobo que tem ordem de sentar conserva essa ordem.

Ao carregar um lobo profissional sem dono jogador, o vínculo persistido com o Adestrador restaura o estado domesticado. O Minecraft normalmente restaura esse estado pelo UUID de dono. A recuperação preserva saúde, vínculo profissional e ordem de sentar.

No cliente, o modelo mantém os lobos profissionais deitados no chão durante o repouso. Essa postura usa o ângulo da frente do posto e mantém a rotação usual para as outras entidades. Com Entity Model Features, o renderizador usa a geometria vanilla nessa postura para evitar que uma animação do pacote substitua os ângulos de repouso. As texturas e camadas do renderizador continuam em uso.

A coleta residencial percorre a lista persistida e dá preferência aos desempregados elegíveis. Se necessário, ela usa o primeiro trabalhador elegível, preservando a profissão, o posto e o estoque. A entrega e o retorno usam os caminhos físicos existentes.

O retorno à guarnição procura uma saída real da residência, aproxima-se pelo lado de dentro, atravessa a passagem e então retoma a corrida para o posto. Nos testes da cerca com a saída do lado oposto ao posto, o primeiro cálculo de rota após acordar podia falhar. A tentativa é refeita com o Soldado acordado e apoiado no chão, sem deslocamento instantâneo.

Na aproximação de um animal, Açougueiro e Cuidador procuram um ponto lateral acessível. A rota considera animais que bloqueiam os próximos passos, como uma vaca já vinculada parada no corredor.

Ao conduzir um excedente por um portão em piso plano, o trabalhador orienta o animal pelo centro da passagem e até a saída. Isso evita que um animal largo fique encostado lateralmente no cercado. O portão permanece exclusivo durante a travessia e fecha quando a abertura está livre.
