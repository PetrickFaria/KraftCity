# Auditoria prolongada do KraftCity

O cenário controlado e a cidade urbana começam com 57 moradores cada. Há três representantes de cada profissão, três arqueiros adicionais e seis moradores sem profissão. A cidade urbana acrescenta ruas, pontes, portões, interiores e obstáculos. O gerador instala as vias antes dos estabelecimentos e imprime o UUID, o posto e a residência de cada morador. Os saves iniciais são fechados e copiados antes de cada execução.

O ensaio prolongado executa dois trechos de 240.000 ticks por mapa. Cada trecho termina com salvamento e encerramento do processo. O segundo reabre o mesmo save. O sprint nativo do Minecraft remove a espera entre ticks e mantém a simulação. Chuvas, tempestades, bloqueios, mudanças de turnos, reposições, alteração de cama e prato e retirada de tickets de chunks seguem o relógio do mundo.

O perfil curto usa o mesmo conjunto de condições por par de execuções, sem os eventos do ensaio prolongado. Com 3, 6 e 11 grupos profissionais, as populações esperadas são 57, 108 e 193. O arquivo binário interno registra os nanossegundos de cada tick. As linhas `FINAL_AUDIT_METRICS` registram MSPT médio, p95, p99, taxa efetiva do sprint, CPU do processo e pico amostrado de heap. O cenário de 193 moradores preserva o limite padrão de oito obras ativas. Construtores além desse limite são contratados e começam ociosos. A taxa do sprint mede a vazão do ensaio. Em operação normal, a meta do jogo continua sendo 20 TPS.

## Preparação e execução

Com Java 21, prepare os mapas em diretórios novos. Informe em `KRAFTCITY_AUDIT_EULA` o caminho de um arquivo de aceitação do Minecraft que já contenha `eula=true`.

```sh
bash tools/comparative_audit/run_final.sh /caminho/seed-controlado controlled 3 240000 seed 25621
bash tools/comparative_audit/run_final.sh /caminho/seed-urbano urban 3 240000 seed 25622
bash tools/comparative_audit/run-cities.sh "$PWD" /caminho/rodada /caminho/seed-controlado controlled 3 240000 long 25623 2
python3 tools/comparative_audit/city-output.py /caminho/rodada
```

Execute o mesmo comando na referência e na candidata, com destinos separados e cópias do mesmo seed. Para amostragem JFR, use `jfr` no lugar de `long` e um trecho curto. Os arquivos `phase-N.log`, `ticks-N.bin` e `completed-phase` permitem conferir quantos ticks realmente terminaram. Os registros individuais documentam sono, refeições, fartura, posição, alvo, XP e ferramenta. Ganho de XP, chegada ao posto e conclusão de uma tarefa são observações distintas.

O instrumento também roda no servidor instalado com NeoForge 21.11.48. `package-diagnostic.py` recebe o JAR original, o diretório das classes de auditoria compiladas e o caminho do JAR de diagnóstico. `run-installed.sh` aponta para o diretório instalado, o JAR auxiliar e o diretório do mundo. Use o JAR normal para jogar ou distribuir.

## Verificação visual

`graphics.py` baixa as versões fixadas de Sodium, Iris, EMF, ETF, Fresh Animations e Complementary Unbound e confere o SHA-512 de cada arquivo. A suíte gráfica tradicional e a sequência de câmeras na cidade têm propósitos distintos. A primeira valida interações, modelos e estados. A segunda registra tempos entre quadros e salva capturas em posições repetíveis.

```sh
python3 tools/comparative_audit/graphics.py run-graphics
bash gradlew --no-daemon -Pvisual_check -Paudit_city_client=audit-city -Paudit_city_label=vanilla runClient
bash gradlew --no-daemon -Pvisual_check -Pgraphics_compatibility -Paudit_city_client=audit-city -Paudit_city_label=opcionais runClient
```

No perfil opcional, use `enableB3DValidationLayer = false` em `run-graphics/config/neoforge-client.toml`. Esse é o padrão de produção do NeoForge 21.11.48. O ambiente de desenvolvimento ativa a validação por padrão, e o Iris 1.10.8 espera o dispositivo OpenGL de produção.

Nas duas execuções, coloque uma cópia do mesmo save na pasta `saves/audit-city` do perfil correspondente. Os logs `FINAL_AUDIT_FRAME` registram FPS e p95 por vista. Os resultados se referem à máquina, ao renderizador e aos ajustes usados no ensaio.

## Comparação por população exata

No servidor instalado em Linux, o modo `profile` aceita `-Dkraftcity.audit.residents=N`. Ele usa o mesmo gerador da cidade controlada e completa o último grupo até atingir exatamente `N` residentes. O seed também deve ser preparado com essa propriedade. Use uma compilação das mesmas classes de auditoria nos dois JARs de diagnóstico.

```sh
export KRAFTCITY_AUDIT_EULA=/caminho/eula.txt
export KRAFTCITY_AUDIT_HEAP=5g
export JAVA_TOOL_OPTIONS="-Dkraftcity.audit.residents=200 -Dkraftcity.audit.warmup=300"
bash tools/comparative_audit/run-installed.sh /caminho/neoforge /caminho/referencia-diagnostico.jar /caminho/seed controlled 1 520 seed 25661
```

Copie `world`, `audit-initialized` e `eula.txt` desse seed para um diretório por amostra. Execute `run-installed.sh` com os mesmos argumentos, o JAR correspondente, o diretório da amostra e `profile` no lugar de `seed`. Rode uma versão por vez na mesma máquina e alterne a ordem das versões entre pares.

O perfil com população explícita roda à velocidade regular do jogo e exclui o aquecimento do cálculo. A janela inclui trabalho durante o dia e a transição habitual para o retorno ao entardecer. O relógio do mundo avança para o entardecer no meio da janela. O log `RESIDENT_BENCHMARK` registra TPS de parede, MSPT, CPU do processo e pico de RSS amostrado a cada 40 ticks. A CPU em porcentagem usa um núcleo lógico como referência. O arquivo binário contém uma duração por tick da janela medida. Os logs de abertura e encerramento identificam os residentes simulados.
