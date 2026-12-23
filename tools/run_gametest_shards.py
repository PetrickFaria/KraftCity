"""Run every annotated GameTest once, with vanilla batches kept together."""
import argparse
from collections import defaultdict
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys


SOURCES = Path('src/gametest/java')
ANNOTATION = re.compile(r'(@GameTest\s*\(([^)]*)\))\s*public\s+static\s+void\s+(\w+)')
TOTAL_PARTS = 8


def discover():
    documents = {}
    batches = defaultdict(list)
    costs = {}
    for path in sorted(SOURCES.rglob('*.java')):
        relative = path.relative_to(SOURCES)
        source = path.read_text()
        documents[relative] = source
        methods = list(ANNOTATION.finditer(source))
        if len(methods) != len(re.findall(r'@GameTest\s*\(', source)):
            raise ValueError(f'Could not identify each annotated GameTest in {path}')
        for method in methods:
            options = method[2]
            batch = re.search(r'\benvironment\s*=\s*"residenciasaldeoes:batch/([^"]+)"', options)
            batch_name = batch[1] if batch else 'defaultBatch'
            maximum = re.search(r'\bmaxTicks\s*=\s*(\d+)', options)
            cost = int(maximum[1]) if maximum else 100
            item = test_id(relative, method)
            batches[batch_name].append(item)
            costs[batch_name] = max(cost, costs.get(batch_name, 0))
    expected = {name for entries in batches.values() for name in entries}
    if not expected or len(expected) != sum(map(len, batches.values())):
        raise ValueError('GameTest inventory is empty or contains duplicated methods')
    return documents, batches, costs


def test_id(file, annotation):
    return f'{file.as_posix()}::{annotation[3]}'


def assignments():
    documents, batches, costs = discover()
    parts = [[] for _ in range(TOTAL_PARTS)]
    workloads = [0] * TOTAL_PARTS
    for batch in sorted(batches, key=lambda name: (-costs[name], name)):
        part = min(range(TOTAL_PARTS), key=lambda index: workloads[index])
        parts[part].extend(batches[batch])
        workloads[part] += costs[batch] + 25
    if any(not part for part in parts):
        raise ValueError('Every NeoForge server must have at least one GameTest')
    return documents, [sorted(part) for part in parts]


def run_part(index):
    documents, parts = assignments()
    selected = set(parts[index])
    projection = Path('build/gametest-projection')
    evidence = Path('build/gametest-part')
    if projection.is_dir():
        shutil.rmtree(projection)
    if evidence.is_dir():
        shutil.rmtree(evidence)
    for relative, source in documents.items():
        path = projection / relative
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(ANNOTATION.sub(
            lambda match: match[0] if test_id(relative, match) in selected else match[0][len(match[1]):],
            source,
        ))
    environment = dict(os.environ, KRAFTCITY_GAMETEST_JAVA_DIRECTORY=str(projection.resolve()))
    result = subprocess.run([sys.executable, 'tools/run_gametest_ci.py'], env=environment)
    evidence.mkdir(parents=True)
    for original, name in ((Path('gametest-console.log'), 'console.log'),
                           (Path('run-gametest/logs/latest.log'), 'server.log'),
                           (Path('run-gametest/gametestserver/gametestworld/level.dat'), 'level.dat')):
        if original.is_file():
            shutil.copy2(original, evidence / name)
    if result.returncode:
        raise SystemExit(result.returncode)
    (evidence / 'tests.json').write_text(json.dumps(parts[index], indent=2) + '\n')


def collect(folder):
    _, parts = assignments()
    consoles = []
    for index, names in enumerate(parts):
        part = folder / f'kraftcity-gametest-part-{index}'
        if json.loads((part / 'tests.json').read_text()) != names:
            raise ValueError(f'Unexpected GameTest selection in part {index}')
        for filename in ('server.log', 'console.log'):
            raw = (part / filename).read_text(errors='replace')
            for marker in (f'{len(names)} GAME TESTS COMPLETE', f'All {len(names)} required tests passed'):
                if not re.search(r'\b' + re.escape(marker) + r'\b', raw):
                    raise ValueError(f'Missing NeoForge success evidence in part {index} ({filename}): {marker}')
            if filename == 'console.log':
                consoles.append(f'--- NeoForge GameTest part {index + 1} ---\n{raw}')
    flat = Path('run-gametest/gametestserver/gametestworld/level.dat')
    flat.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy2(folder / 'kraftcity-gametest-part-0' / 'level.dat', flat)
    Path('gametest-console.log').write_text('\n'.join(consoles))
    result = {'completed': sum(map(len, parts)), 'passed': sum(map(len, parts)), 'failed': 0,
              'parts': [len(part) for part in parts]}
    Path('gametest-summary.json').write_text(json.dumps(result, indent=2) + '\n')
    print(f"NeoForge confirmed {result['passed']} required GameTests in {len(parts)} isolated parts.")


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    command = parser.add_subparsers(dest='operation', required=True)
    command.add_parser('plan')
    command.add_parser('run').add_argument('index', type=int, choices=range(TOTAL_PARTS))
    command.add_parser('collect').add_argument('artifacts', type=Path)
    args = parser.parse_args()
    if args.operation == 'plan':
        _, selected = assignments()
        print(json.dumps([len(part) for part in selected]))
    elif args.operation == 'run':
        run_part(args.index)
    else:
        collect(args.artifacts)
