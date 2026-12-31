#!/usr/bin/env bash
set -euo pipefail
loader="$1"
diagnostic="$2"
run="$3"
layout="$4"
cohorts="$5"
ticks="$6"
mode="$7"
port="$8"
mkdir -p "$run/mods"
if [ ! -f "$run/eula.txt" ]; then
    grep -qx 'eula=true' "${KRAFTCITY_AUDIT_EULA:?Provide the existing Minecraft server EULA acceptance file}"
    cp "$KRAFTCITY_AUDIT_EULA" "$run/eula.txt"
fi
if [ ! -e "$run/libraries" ]; then ln -s "$loader/libraries" "$run/libraries"; fi
cp "$diagnostic" "$run/mods/kraftcity-diagnostic.jar"
cat > "$run/server.properties" <<PROPERTIES
level-name=world
level-type=minecraft:flat
generator-settings={"layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:stone","height":124},{"block":"minecraft:dirt","height":3},{"block":"minecraft:grass_block","height":1}],"biome":"minecraft:plains"}
level-seed=2451
generate-structures=false
online-mode=false
server-ip=127.0.0.1
server-port=$port
spawn-protection=0
view-distance=4
simulation-distance=4
spawn-monsters=false
spawn-animals=false
spawn-npcs=true
max-tick-time=-1
pause-when-empty-seconds=0
enable-rcon=false
PROPERTIES
flags=()
case "$mode" in
    seed) flags+=(-Dkraftcity.audit.prepare=true) ;;
    profile) flags+=(-Dkraftcity.audit.profile=true) ;;
    jfr) flags+=(-Dkraftcity.audit.profile=true
      "-XX:StartFlightRecording=filename=$run/profile.jfr,settings=profile,dumponexit=true,maxsize=96m") ;;
    long) ;;
    *) exit 2 ;;
esac
cd "$run"
exec java -Xms768m -Xmx"${KRAFTCITY_AUDIT_HEAP:-3g}" -XX:ActiveProcessorCount=3 -Dkraftcity.comparative.sprint=true \
    -Dkraftcity.audit.layout="$layout" -Dkraftcity.audit.cohorts="$cohorts" -Dkraftcity.audit.ticks="$ticks" \
    "${flags[@]}" @libraries/net/neoforged/neoforge/21.11.48/unix_args.txt nogui
