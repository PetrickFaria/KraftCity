"""Count application stack samples in recordings from the city server thread."""
from collections import Counter
import json
from pathlib import Path
import subprocess
import sys

summaries = []
for filename in map(Path, sys.argv[1:]):
    result = subprocess.run(["jfr", "print", "--json", "--events", "jdk.ExecutionSample",
                             "--stack-depth", "72", str(filename)], text=True, capture_output=True, check=True)
    all_events = json.loads(result.stdout)["recording"]["events"]
    categories = Counter()
    leaves = Counter()
    server_samples = 0
    for event in all_events:
        values = event["values"]
        if values.get("sampledThread", {}).get("javaName") != "Server thread":
            continue
        server_samples += 1
        frames = (values.get("stackTrace") or {}).get("frames", [])
        methods = [frame.get("method", {}) for frame in frames]
        functions = []
        for method in methods:
            class_name = (method.get("type") or {}).get("name", "").replace("/", ".")
            method_name = method.get("name", "")
            if class_name.startswith(("br.com.kraftcity.", "br.com.residenciasaldeoes.")):
                functions.append(f"{class_name}.{method_name}")
        categories.update(set(functions))
        if functions:
            leaves[functions[0]] += 1
    summaries.append({"recording": filename.name, "server_samples": server_samples,
                      "mod_frames": categories.most_common(20), "nearest_mod_frames": leaves.most_common(15)})
print(json.dumps(summaries, indent=2))
