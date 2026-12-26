"""Add audit classes to the existing release for isolated installed-server trials."""
from pathlib import Path
import sys
from zipfile import ZIP_DEFLATED, ZipFile

original, compiled, destination = map(Path, sys.argv[1:])
classes = {
    str(file.relative_to(compiled)): file
    for file in compiled.rglob("*.class")
}
if not classes or not any(name.endswith("/ComparativeCityAudit.class") for name in classes):
    raise SystemExit("ComparativeCityAudit classes missing.")
with ZipFile(original) as base, ZipFile(destination, "w", ZIP_DEFLATED) as out:
    for name in base.namelist():
        if name not in classes:
            out.writestr(name, base.read(name))
    for name, file in sorted(classes.items()):
        out.write(file, name)
