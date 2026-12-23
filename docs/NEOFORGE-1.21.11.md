# KraftCity para Minecraft 1.21.11

A branch `neoforge-1.21.11` usa Java 21 e NeoForge 21.11.48. O identificador do mod continua sendo `residenciasaldeoes`. A instalação usa o arquivo `kraftcity-neoforge-1.21.11-<versão>.jar` nas pastas `mods` do cliente e do servidor. Sodium, Iris, EMF, ETF, Fresh Animations e Complementary Unbound são opcionais.

## Mundos existentes

Teste a migração em uma cópia do mundo e mantenha a instalação antiga disponível para abrir o original. A migração preserva o namespace dos registros e lê os caminhos antigos dos dados persistentes do KraftCity. O carregador usa o DataFixer do Minecraft para atualizar o formato dos itens salvos pelo KraftCity em Minecraft 1.19.2, incluindo componentes como durabilidade.

A migração do KraftCity depende dos dados e registros do restante do mundo. A cópia analisada de `Teste.rar` usa Minecraft 1.19.2 e contém o identificador de geração `blueprint:modded`. A instalação NeoForge testada interrompeu o carregamento antes da inicialização do mundo porque esse gerador estava ausente. É preciso preservar os registros e geradores de cada dependência em uma instalação compatível para validar a migração desse mundo completo. A linha de Minecraft 26.4.1 usa um formato de mundo mais novo. Abra os mundos dessa linha na instalação correspondente.

## Validação

Com Java 21, execute `bash gradlew build` para compilar o mod. A suíte de servidor é executada por `python3 tools/run_gametest_ci.py`. Para repetir um teste específico, use `bash gradlew -Pgametest_filter=residenciasaldeoes:<teste> runGameTestServer`. A suíte de cliente `python3 tools/run_visual_ci.py` usa Xvfb, um mundo próprio e uma segunda sessão do Minecraft para verificar os dados após reabertura. A validação automatizada da branch percorre a lista de GameTests em oito servidores independentes.

A [matriz de regressão](NEOFORGE-REGRESSION-MATRIX.md) relaciona as versões de referência, os testes automáticos e os cenários manuais.
