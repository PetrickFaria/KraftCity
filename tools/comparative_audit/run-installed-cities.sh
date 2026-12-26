#!/usr/bin/env bash
set -euo pipefail
seed="$1"
run="$2"
layout="$3"
cohorts="$4"
ticks="$5"
mode="$6"
port="$7"
phases="$8"
jar="$9"
here="$(cd "$(dirname "$0")" && pwd)"
mkdir -p "$run"
if [ ! -d "$run/world" ]; then
    test -f "$seed/world/level.dat"
    test -f "$seed/audit-initialized"
    cp -a "$seed/world" "$seed/audit-initialized" "$seed/eula.txt" "$run/"
fi
checkpoint=0
if [ -f "$run/completed-phase" ]; then checkpoint="$(cat "$run/completed-phase")"; fi
for (( phase=checkpoint+1; phase<=phases; phase++ )); do
    "$here/run-installed.sh" "$KRAFTCITY_AUDIT_INSTALLATION" "$jar" "$run" "$layout" "$cohorts" "$ticks" "$mode" "$port" > "$run/phase-$phase.log" 2>&1
    test "$(cat "$run/completed-phase")" = "$phase"
    grep -F "COMPARATIVE_CITY_END phase=$phase realTicks=$ticks " "$run/phase-$phase.log"
done
