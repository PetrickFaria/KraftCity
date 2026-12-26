#!/usr/bin/env bash
set -euo pipefail
run="$1"
layout="$2"
cohorts="$3"
ticks="$4"
mode="$5"
port="$6"
mkdir -p "$run"
if [ ! -f "$run/eula.txt" ]; then
    grep -qx 'eula=true' "${KRAFTCITY_AUDIT_EULA:?Provide the existing Minecraft server EULA acceptance file}"
    cp "$KRAFTCITY_AUDIT_EULA" "$run/eula.txt"
fi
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
args=(
    --no-daemon -Paudit_directory="$run" -Paudit_layout="$layout"
    -Paudit_cohorts="$cohorts" -Paudit_ticks="$ticks"
)
case "$mode" in
    seed) args+=(-Paudit_prepare=true) ;;
    profile) args+=(-Paudit_profile=true) ;;
    jfr) args+=(-Paudit_profile=true -Paudit_flight="$run/profile.jfr") ;;
    long) ;;
    *) exit 2 ;;
esac
bash gradlew "${args[@]}" runServer
