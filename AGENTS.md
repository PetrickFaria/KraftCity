# KraftCity

## Diretriz permanente de desenvolvimento — coerência funcional

Considere a finalidade de cada solicitação e suas consequências no Minecraft. Ao implementar ou alterar uma funcionalidade, investigue quais comportamentos complementares são naturalmente esperados e verifique como ela interage com as regras existentes.

- Soldados equipados com escudos devem usá-los para se defender. A validação deve observar o dano e a durabilidade, além da animação.
- Soldados armados devem saber usar suas armas em combate. Unidades montadas devem aproveitar as vantagens de suas montarias.
- Novas especializações militares devem herdar as funcionalidades gerais compatíveis do sistema militar.
- Residentes em perigo devem priorizar a sobrevivência. Trabalhadores devem conseguir usar os equipamentos necessários à profissão.

Identifique e corrija autonomamente as incoerências relacionadas ao trabalho em andamento, preservando as regras de funcionamento e balanceamento já aprovadas. Inclua os comportamentos complementares na implementação e cubra as interações relevantes com testes de regressão.

Antes de publicar uma atualização, valide no Minecraft o comportamento completo em condições representativas. Verifique que o resultado funciona de maneira lógica e satisfatória, incluindo as interações com sistemas existentes e os estados de falha ou recuperação. Registre as evidências e as limitações da validação.

## Investigação de mundos fornecidos

Trabalhe em uma cópia do mundo recebido. Além dos sintomas relatados, observe residentes e postos, rotas interrompidas, alimentação, descanso, exposição a inimigos, deslocamentos repetitivos e inconsistências visuais. Use o estado persistido e a observação durante o jogo para distinguir defeitos de comportamentos legítimos, como falta de suprimentos ou descanso fora do turno.

Reproduza os defeitos observados, corrija os que forem confirmados no escopo da investigação e registre o cenário, a causa e os resultados. Preserve as regras e o balanceamento aprovados. Informe quais verificações foram inconclusivas e quais condições foram efetivamente reproduzidas.
