"""Run the resident district in a disposable Forge GameTest world."""
import argparse
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile

from run_gametest_shards import ANNOTATION, SOURCES


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--days", type=int, choices=range(1, 11), help="Run this many complete 24,000-tick days")
    parser.add_argument("--scenario", choices=("few", "professions", "towers", "dense"), default="professions")
    parser.add_argument("gradle_args", nargs=argparse.REMAINDER, help="Additional Gradle arguments after --")
    args = parser.parse_args()
    if not args.days and args.scenario != "professions":
        parser.error("--scenario requires --days")

    root = Path(__file__).resolve().parent.parent
    output = args.output.resolve()
    output.mkdir(parents=True, exist_ok=True)
    env = os.environ.copy()
    env["KRAFTCITY_AUDIT_OUTPUT"] = str(output)
    env.pop("KRAFTCITY_AUDIT_DAYS", None)
    if args.days:
        env["KRAFTCITY_AUDIT_DAYS"] = str(args.days)
        env["KRAFTCITY_AUDIT_SCENARIO"] = args.scenario.upper()

    gradle_args = args.gradle_args[1:] if args.gradle_args[:1] == ["--"] else args.gradle_args
    with tempfile.TemporaryDirectory(prefix="kraftcity-district-") as folder:
        scratch = Path(folder)
        for name in ("build.gradle", "gradle.properties", "settings.gradle", "gradlew"):
            shutil.copy2(root / name, scratch / name)
        for name in ("gradle", "src"):
            shutil.copytree(root / name, scratch / name)
        for source in (scratch / SOURCES).rglob("*.java"):
            source.write_text(ANNOTATION.sub(
                lambda match: match[0] if not args.days and match[3] == "mixed_district_observes_real_work_and_meal_handoffs"
                else match[0][len(match[1]):], source.read_text()
            ))
        if args.days:
            source = scratch / SOURCES / "br/com/kraftcity/test/ResidentDistrictGameTests.java"
            method = "    public static void prolongedDistrictObservation(GameTestHelper helper)"
            limits = args.days * 24_000 + 200
            source.write_text(source.read_text().replace(method,
                f'    @GameTest(structure="residenciasaldeoes:empty", maxTicks={limits}, '
                'environment="residenciasaldeoes:batch/resident_prolonged_district")\n' + method))
        server = scratch / "run-gametest"
        server.mkdir()
        (server / "server.properties").write_text(
            "level-type=minecraft:flat\ngenerator-settings={}\ngenerate-structures=false\nview-distance=5\nsimulation-distance=5\n"
        )
        log = output / "district-forge.log"
        print(f"Forge log: {log}", flush=True)
        with log.open("w") as details:
            result = subprocess.run(["bash", "gradlew", "--no-daemon", *gradle_args, "runGameTestServer"],
                                    cwd=scratch, env=env, stdout=details, stderr=subprocess.STDOUT)
        text = log.read_text(errors="replace")
        completed = re.search(r"1 GAME TESTS COMPLETE", text) and "All 1 required tests passed" in text
        if not completed:
            raise SystemExit(f"Forge did not confirm that the district passed. See {log}")
        if result.returncode and "Gradle build daemon disappeared unexpectedly" not in text:
            raise SystemExit(result.returncode)


if __name__ == "__main__":
    main()
