#!/usr/bin/env bash
set -euo pipefail
repo="$1"
folder="$2"
seed="$3"
layout="$4"
cohorts="$5"
ticks="$6"
mode="$7"
port="$8"
phases="$9"
mkdir -p "$folder"
cd "$repo"
if [ ! -d "$folder/world" ]; then
    test -f "$seed/world/level.dat"
    test -f "$seed/audit-initialized"
    cp -a "$seed/world" "$seed/audit-initialized" "$seed/eula.txt" "$folder/"
fi
saved=0
if [ -f "$folder/completed-phase" ]; then
    saved="$(cat "$folder/completed-phase")"
fi
for (( run=saved+1; run <= phases; run++ )); do
    bash tools/comparative_audit/run_final.sh "$folder" "$layout" "$cohorts" "$ticks" "$mode" "$port" > "$folder/phase-$run.log" 2>&1
    test "$(cat "$folder/completed-phase")" = "$run"
    grep -F "COMPARATIVE_CITY_END phase=$run realTicks=$ticks " "$folder/phase-$run.log"
done
