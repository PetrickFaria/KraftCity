#!/usr/bin/env bash
set -euo pipefail
layout="$1"
root="$2"
limit_seconds="$3"
repo="$PWD"
mkdir -p "$root"
cd "$root"
run="$PWD/run"
seed="$PWD/seed"
if [[ ! -f "$run/completed-phase" ]]; then
    cd "$repo"
    bash tools/comparative_audit/run_final.sh "$seed" "$layout" 3 24000 seed 25621 > "$root/seed.log" 2>&1
fi
cd "$repo"
last=0
if [[ -f "$run/completed-phase" ]]; then last="$(cat "$run/completed-phase")"; fi
[[ "$last" =~ ^([0-9]|1[0-9]|20)$ ]]
deadline=$((SECONDS + limit_seconds))
for (( day=last+1; day<=20; day++ )); do
    remaining=$((deadline - SECONDS))
    if (( remaining < 600 )); then break; fi
    if (( day > 1 )); then cp -a "$run/world" "$root/world-checkpoint"; fi
    if timeout --kill-after=60s "${remaining}s" bash tools/comparative_audit/run-cities.sh \
            "$repo" "$run" "$seed" "$layout" 3 24000 long 25622 "$day"; then
        rm -rf "$root/world-checkpoint"
    else
        result=$?
        if (( result != 124 )); then exit "$result"; fi
        mv "$run/phase-$day.log" "$root/uncompleted-phase-$day.log"
        mv "$run/world" "$root/uncompleted-world"
        if (( day > 1 )); then
            mv "$root/world-checkpoint" "$run/world"
            printf '%s\n' "$((day - 1))" > "$run/completed-phase"
        else
            rm -f "$run/completed-phase"
        fi
        break
    fi
done
cp "$root/seed.log" "$run/seed.log"
python3 tools/comparative_audit/city-output.py "$run" > "$root/result.json"
python3 - "$root/result.json" <<'PY'
import json
import sys

with open(sys.argv[1]) as report:
    result = json.load(report)
print(f"{result['ticks']}/480000 verified simulation ticks")
if not result['complete']:
    print('::warning::The audit stopped at the most recent saved day and can be resumed.')
PY
