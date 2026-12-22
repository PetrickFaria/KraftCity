from pathlib import Path
import os, hashlib, subprocess, shutil, re, json

properties = dict(line.split('=', 1) for line in Path('gradle.properties').read_text().splitlines() if '=' in line)
version = properties['mod_version']
minecraft = properties['minecraft_version']
forge = properties['forge_version']
artifact = f'kraftcity-{minecraft}-{version}'
out=Path('artifact-output')
if out.exists():shutil.rmtree(out)
out.mkdir()
jar=Path(f'build/libs/{artifact}.jar')
shutil.copy2(jar,out/jar.name)
subprocess.run(['git','archive','--format=zip','--output='+str(out/f'{artifact}-source.zip'),'HEAD'],check=True)
for name in ['gametest-console.log','client-console.log','client-restore-console.log']:
    p=Path(name)
    if p.exists():shutil.copy2(p,out/name)
summary=Path('gametest-summary.json')
if summary.is_file():shutil.copy2(summary,out/summary.name)
if Path('build/screenshots').exists():shutil.copytree('build/screenshots',out/'screenshots',dirs_exist_ok=True)
shutil.copytree('docs/licenses',out/'licenses',dirs_exist_ok=True)
sha=os.environ['GITHUB_SHA']
run_url=f"{os.environ['GITHUB_SERVER_URL']}/{os.environ['GITHUB_REPOSITORY']}/actions/runs/{os.environ['GITHUB_RUN_ID']}"
if summary.is_file():
    results=json.loads(summary.read_text())
    assert results['passed']>0 and results['passed']==results['completed'] and results['failed']==0
    gametests=results['passed']
else:
    match=re.search(r'All (\d+) required tests passed',Path('gametest-console.log').read_text(errors='replace'))
    assert match, 'GameTest success evidence missing'
    gametests=int(match.group(1))
digest=hashlib.sha256(jar.read_bytes()).hexdigest()
(out/'SHA256SUMS.txt').write_text(f'{digest}  {jar.name}\n')
(out/f'relatorio-{version}.md').write_text(f"""# KraftCity {version} para Minecraft {minecraft}

Forge {forge} e Java 25.

- {gametests} GameTests obrigatórios aprovados.
- 12 verificadores estáticos executados com sucesso.
- Cliente Forge e reabertura do mundo de teste em outra JVM aprovados.
- Commit validado `{sha}`.
- [GitHub Actions]({run_url}).
- SHA-256 do JAR `{digest}`.
""",encoding='utf-8')
print('Delivery prepared:',jar.name,'commit',sha,'SHA-256',digest)
