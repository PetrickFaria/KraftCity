"""Check and summarize actual completed NeoForge city-audit phases."""
import argparse
import json
import re
import statistics
import struct
from pathlib import Path

PATTERN = re.compile(r"FINAL_AUDIT_METRICS (.*)")
COMPLETE = re.compile(r"COMPARATIVE_CITY_END phase=(\d+) realTicks=(\d+)\b")
WORKER = re.compile(r"COMPARATIVE_CITY_WORKER (\S+) ([a-z0-9-]+) home=(.+) post=(.+) layout=(\S+)")
STATE = re.compile(r"COMPARATIVE_CITY_STATE phase=(\d+) time=(\d+) role=(\S+) id=(\S+) "
                   r"pos=(.+?) target=(.+?) home=(\w+) state=(\w+) sleep=(\w+) eat=(\w+) hunger=(\d+) xp=(\d+) hp=(\S+) hand=(.+)")

def read_audit(root, wanted_ticks):
    values = []
    phases = []
    workers = {}
    metadata = {}
    seed_log = root / "seed.log"
    if seed_log.is_file():
        for role, worker_id, home, post, layout in WORKER.findall(seed_log.read_text(errors="replace")):
            metadata[worker_id] = {"role": role, "home_position": home, "post_position": post, "layout": layout}
    log_files = sorted(root.glob("phase-*.log"), key=lambda file: int(file.stem.removeprefix("phase-")))
    for filename in log_files:
        text = filename.read_text(errors="replace")
        metrics = PATTERN.findall(text)
        completions = COMPLETE.findall(text)
        for phase, ticks in completions:
            phase, ticks = int(phase), int(ticks)
            record = next((dict(field.split("=", 1) for field in line.split()) for line in metrics
                           if f"phase={phase} " in line), None)
            raw = root / f"ticks-{phase}.bin"
            if not raw.is_file() or record is None or raw.stat().st_size != 8 * ticks:
                continue
            ticks_ns = [value for (value,) in struct.iter_unpack(">q", raw.read_bytes())]
            if min(ticks_ns) <= 0:
                raise ValueError(f"Nonpositive tick time in {raw}")
            values.extend(ticks_ns)
            phases.append(record)
        for match in STATE.finditer(text):
            phase, tick, role, worker_id, pos, target, home, state, sleep, eat, hunger, xp, hp, hand = match.groups()
            worker = workers.setdefault(worker_id, {"role": role, "slept": False, "ate": False,
                                                     "first": None, "last": None})
            worker.update(metadata.get(worker_id, {}))
            observed = {"phase": int(phase), "time": int(tick), "pos": pos, "target": target, "state": state,
                        "home": home == "true", "hunger": int(hunger), "xp": int(xp), "hp": float(hp), "hand": hand}
            if worker["first"] is None:
                worker["first"] = observed
            worker["last"] = observed
            worker["slept"] |= sleep == "true"
            worker["ate"] |= eat == "true"
    if not values:
        return {"ticks": 0, "complete": False, "workers": workers}
    values.sort()
    percentiles = statistics.quantiles(values, n=100, method="inclusive")
    return {"complete": len(values) >= wanted_ticks, "ticks": len(values), "complete_days": len(values) // 24000,
            "mspt_mean": statistics.mean(values) / 1e6, "mspt_p95": percentiles[94] / 1e6,
            "mspt_p99": percentiles[98] / 1e6, "phases": phases, "workers": workers,
            "workers_observed_sleeping": sum(w["slept"] for w in workers.values()),
            "workers_observed_eating": sum(w["ate"] for w in workers.values()),
            "workers_observed_gaining_xp": sum(w["last"]["xp"] > w["first"]["xp"] for w in workers.values())}

if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory", type=Path)
    parser.add_argument("--required-ticks", type=int, default=480000)
    args = parser.parse_args()
    print(json.dumps(read_audit(args.directory, args.required_ticks), indent=2))
