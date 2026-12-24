#!/usr/bin/env python3
"""Summarize ComparativeCityAudit reports without assuming that a stall is a defect."""

import argparse
from collections import Counter, defaultdict
from pathlib import Path
from statistics import mean
import re

STATE = re.compile(
    r"phase=(\d+) time=(\d+) role=(\S+) id=(\S+) pos=(.*?) target=(.*?)"
    r" home=(true|false) state=(\w+) sleep=(true|false) eat=(true|false)"
    r" hunger=(\d+) xp=(\d+) hp=([\d.]+) hand=(\S+)"
)
DOOR = re.compile(r"time=(\d+) open=(true|false)")
STALL = re.compile(r"time=(\d+) role=(\S+) pos=(.*?) target=(.*?) ticks=(\d+) near=(\d+)")
PLACE = re.compile(r"(\S+) (\S+) home=(.*?) post=(.*?) layout=(\S+)")


def summarize(paths):
    workers = {}
    states = {}
    groups = defaultdict(Counter)
    sleeps = defaultdict(set)
    meals = defaultdict(set)
    progress = Counter()
    stalled = defaultdict(Counter)
    event_times = set()
    doors_closed = set()
    post = defaultdict(lambda: defaultdict(list))
    builds = []
    missing = set()
    death_reports = []
    average_tick_time = []
    phase_done = {}
    for path in paths:
        with path.open() as lines:
            for line in lines:
                _, marker, payload = line.partition("COMPARATIVE_CITY_")
                if not marker:
                    if "Villager[" in line and " died, message: " in line:
                        death_reports.append(line.strip())
                    continue
                kind, _, fields = payload.strip().partition(" ")
                if kind == "WORKER":
                    role, uuid, home, workplace, layout = PLACE.fullmatch(fields).groups()
                    workers[role] = (uuid, home, workplace, layout)
                elif kind == "STATE":
                    _, time, role, uuid, pos, target, home, task, sleeping, eating, hunger, xp, hp, hand = STATE.fullmatch(fields).groups()
                    time, xp = int(time), int(xp)
                    day = time // 24000 + 1
                    if role in states and states[role][11] < xp:
                        progress[role] += xp - states[role][11]
                    states[role] = (time, role, uuid, pos, target, home, task, sleeping, eating, hunger, hp, xp, hand)
                    groups[role][task] += 1
                    if sleeping == "true":
                        sleeps[role].add(day)
                    if eating == "true":
                        meals[role].add(day)
                elif kind == "STALL":
                    time, role, _, _, _, near = STALL.fullmatch(fields).groups()
                    stalled[role]["near" if int(near) else "alone"] += 1
                elif kind == "EVENT" and "door=open" in fields:
                    event_times.add(int(fields.split()[0].split("=")[1]))
                elif kind == "DOOR":
                    time, opened = DOOR.fullmatch(fields).groups()
                    if opened == "false":
                        doors_closed.add(int(time))
                elif kind == "POST":
                    time, profession, details = fields.split(maxsplit=2)
                    post[profession][int(time.split("=")[1])].append(details)
                elif kind == "BUILD":
                    builds.append(fields)
                elif kind == "MISSING":
                    missing.add(fields.split()[1])
                elif kind == "PERFORMANCE":
                    average_tick_time.append(float(fields.split("meanMs=")[1]))
                elif kind == "END":
                    values = dict(field.split("=") for field in fields.split())
                    phase_done[int(values["phase"])] = int(values["realTicks"])
    ticks = sum(phase_done.values())
    print(f"Residents: {len(workers)} | completed real ticks: {ticks} | simulated days: {ticks / 24000:g}")
    print(f"Unique residents sampled: {len(states)} | registered UUIDs unavailable in a daily census: {len(missing)}")
    if ticks == 240000:
        retained = {role for role, frame in states.items() if frame[0] == ticks}
        print(f"Original residents in the final census: {len(retained & workers.keys())}/{len(workers)}")
        print("Absent from the final census:", ", ".join(sorted(workers.keys() - retained)) or "none")
    for report in death_reports:
        print("Engine death log:", report)
    print(f"Sleeping residents: {len(sleeps)} | eating residents: {len(meals)} | residents with observed XP gain: {len(progress)}")
    if average_tick_time:
        print(f"Daily samples of server rolling mean MSPT: min {min(average_tick_time):.2f}, mean {mean(average_tick_time):.2f}, max {max(average_tick_time):.2f}")
    for time in sorted(event_times):
        closed = min((t for t in doors_closed if time < t < time+12000), default=None)
        print(f"Door opened at {time}: {f'closed after {closed-time} ticks' if closed is not None else 'closure not observed yet'}")
    print("Resident | layout | UUID | first home | workplace | days with sleep | days with meal | XP gained | stalls near/alone | last sample")
    for role, (uuid, home, workplace, layout) in sorted(workers.items()):
        last = states.get(role)
        last_sample = f"{last[0]} {last[3]} {last[6]} hunger={last[9]} hp={last[10]} item={last[12]}" if last else "missing"
        print(f"{role} | {layout} | {uuid} | {home} | {workplace} | {','.join(map(str, sorted(sleeps[role])))} | "
              f"{','.join(map(str, sorted(meals[role])))} | {progress[role]} | {stalled[role]['near']}/{stalled[role]['alone']} | {last_sample}")
    print("Total flagged stalls near/alone:", sum(x["near"] for x in stalled.values()), sum(x["alone"] for x in stalled.values()))
    for profession, samples in sorted(post.items()):
        print(profession, samples[min(samples)], "->", samples[max(samples)])
    print("Builder jobs:", " -> ".join(dict.fromkeys(builds)))


if __name__ == "__main__":
    arguments = argparse.ArgumentParser(description=__doc__)
    arguments.add_argument("logs", nargs="+", type=Path)
    parsed = arguments.parse_args()
    summarize(parsed.logs)
