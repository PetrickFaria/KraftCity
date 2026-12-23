"""Require actual GameTest completion; tolerate only Gradle's post-success daemon shutdown."""
from pathlib import Path
import subprocess
import shutil
import re
import sys
import time
import os

def fail(message, logs=''):
    if 'GITHUB_ACTIONS' in os.environ:
        lines=[line.strip() for line in logs.splitlines() if re.search(
            r'(test.*failed|required.*fail|game tests complete|GameTestAssertException|Daemon.*disappear|Caused by:|OutOfMemory|error:)',
            line,re.I
        )]
        for line in dict.fromkeys([message,*lines[-12:]]):
            print('::error title=NeoForge GameTest::'+line.replace('%','%25')[:450])
    raise SystemExit(message)

run=Path('run-gametest');run.mkdir(exist_ok=True)
# Dedicated generated fixture only: do not inherit queued residents/items from a previous run.
world = run / 'gametestserver' / 'gametestworld'
if world.exists():
    shutil.rmtree(world)
(run/'server.properties').write_text('level-type=minecraft:flat\ngenerator-settings={}\ngenerate-structures=false\nview-distance=5\nsimulation-distance=5\n')
log_path=Path('gametest-console.log')
sources=Path(os.environ.get('KRAFTCITY_GAMETEST_JAVA_DIRECTORY','src/gametest/java'))
command=['bash','gradlew','--no-daemon','runGameTestServer']
if 'KRAFTCITY_GAMETEST_JAVA_DIRECTORY' in os.environ:
    command.insert(3,f'-Pgametest_java_directory={sources.resolve()}')
server_log=Path('run-gametest/logs/latest.log')
for attempt in range(2):
    started=time.time()
    with log_path.open('w') as out:
        result=subprocess.run(command,stdout=out,stderr=subprocess.STDOUT)
    text=log_path.read_text(errors='replace')
    print('\n'.join(text.splitlines()[-110:]))
    server_started=server_log.exists() and server_log.stat().st_mtime>=started
    if not (attempt==0 and result.returncode and not server_started
            and '> Task :downloadAssets FAILED' in text and 'SocketTimeoutException' in text):
        break
    print('Minecraft asset download timed out before NeoForge started. Retrying setup once.')
if not server_log.exists() or server_log.stat().st_mtime < started:
    fail('NeoForge did not write a fresh server log for this run.',text)
evidence=server_log.read_text(errors='replace') if server_log.exists() else ''
completed=re.search(r'\b(\d+) GAME TESTS COMPLETE\b',evidence)
passed=re.search(r'All (\d+) required tests passed',evidence)
if not completed or not passed or completed.group(1)!=passed.group(1):
    fail('NeoForge server did not confirm that all completed GameTests passed.',evidence+'\n'+text)
expected=sum(len(re.findall(r'@GameTest\s*\(',p.read_text())) for p in sources.rglob('*.java'))
if int(passed.group(1)) != expected or expected == 0:
    sys.exit(f'NeoForge ran {passed.group(1)} tests; the selected source set contains {expected}.')
print(f"NeoForge confirmed all {passed.group(1)} required GameTests passed.")
if result.returncode and 'Gradle build daemon disappeared unexpectedly' not in text:
    sys.exit(result.returncode)
if result.returncode:
    print(f"NeoForge confirmed all {passed.group(1)} GameTests passed; Gradle reported daemon shutdown afterward.")
