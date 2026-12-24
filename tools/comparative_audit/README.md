# Cidade comparativa do KraftCity

A cidade é criada no primeiro arranque. São 57 residentes, 51 empregados e seis desempregados, com os mesmos postos, níveis iniciais, casas, vias e eventos nas duas versões. Cada fase executa 120.000 ticks reais de mundo. O primeiro encerramento grava o mundo e a segunda fase reabre seu save. O limite de espera entre os ticks é reduzido em ambientes de teste. A execução de cada tick e o trabalho da IA continuam normais.

Na casa coletiva que acompanha a porta, a montagem das seis camas substitui o suporte do prato pela cabeceira de uma cama. Essa condição foi mantida nas três execuções comparadas. Os registros dessa casa mostram o comportamento com falta de comida. Para verificar a fila abastecida, use os GameTests residenciais em conjunto com os registros das casas individuais.

## Preparação

Use dois diretórios independentes de servidor, instalados com os instaladores oficiais. A referência usa Minecraft 1.19.2, Forge 43.5.0 e Java 17. O alvo usa Minecraft 1.21.11, NeoForge 21.11.48 e Java 21. Os servidores locais ficam vinculados ao endereço 127.0.0.1.

1. Use um checkout descartável para compilar os diagnósticos. No Forge, parta do commit `4b0a5e50d342c40551b956c1e93b6f399b7edb81`. Para reproduzir o NeoForge de referência, use `578fd53847eafec9570bcf0df2795f757fcd7a1e`. Para testar uma atualização, use o commit que gerou seu JAR.
2. Copie a versão do arquivo `ComparativeCityAudit.java` da pasta do loader para `src/main/java/br/com/kraftcity/employment/`.
3. No Forge, também copie `ComparativeTickClock.java` para `src/main/java/br/com/residenciasaldeoes/mixin/` e inclua `"ComparativeTickClock"` no vetor `mixins` de `src/main/resources/residencias.mixins.json`. Compile pelo Gradle para incluir o mapeamento de produção do mixin.
4. Execute `bash gradlew build` com a versão do Java do checkout. Use `inject.py` para incorporar apenas as classes de diagnóstico ao JAR publicado. O primeiro argumento é o JAR publicado, o segundo é o JAR compilado no checkout temporário e o terceiro é o novo JAR de diagnóstico. Coloque apenas o JAR resultante em `mods/` no servidor de teste.
5. Ao aceitar a EULA do Minecraft, registre `eula=true` em cada servidor. Execute `python3 run.py forge /caminho/forge /caminho/jdk17/bin/java --port 25601` e `python3 run.py neoforge /caminho/neoforge /caminho/jdk21/bin/java --port 25602`.

O servidor usa o mundo `KraftCity-Comparativo`. Os arquivos `comparative-phase-1.log` e `comparative-phase-2.log` documentam as duas fases e o arquivo `completed-phase` registra o último encerramento concluído. O script `summarize.py` recebe os dois logs na ordem em que foram gerados. As linhas de parada são observações de navegação para investigação. Sono, alimentação e experiência são reportados separadamente. Diferenças de experiência devem ser verificadas contra a tarefa da profissão, por exemplo, cuidado por tick no Aquarista.

Para abrir o mundo no cliente, com o servidor desligado, copie a pasta `KraftCity-Comparativo` para `saves/` de um cliente com a mesma combinação de Minecraft, loader e KraftCity, usando o JAR normal. A compilação de diagnóstico existe para repetir o ensaio em um servidor isolado.
