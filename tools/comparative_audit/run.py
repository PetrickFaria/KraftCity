#!/usr/bin/env python3
"""Run the comparative audit in an isolated, preinstalled Minecraft server."""
import argparse
from pathlib import Path
import subprocess
import sys

VERSIONS = {
    "forge": "net/minecraftforge/forge/1.19.2-43.5.0",
    "neoforge": "net/neoforged/neoforge/21.11.48",
}
WORLD = "KraftCity-Comparativo"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("loader", choices=VERSIONS)
    parser.add_argument("server", type=Path)
    parser.add_argument("java", type=Path)
    parser.add_argument("--port", type=int, default=25601)
    options = parser.parse_args()
    server = options.server.resolve()
    java = options.java.resolve()
    checkpoint = server / "completed-phase"
    if not (server / "eula.txt").is_file() or "eula=true" not in (server / "eula.txt").read_text().splitlines():
        sys.exit("First review the Minecraft EULA and record your acceptance in this server's eula.txt.")
    if (server / WORLD).exists() and not checkpoint.exists():
        sys.exit("This directory already has an uncheckpointed world. Use a fresh server for a new audit.")
    arguments = Path("libraries") / VERSIONS[options.loader] / "unix_args.txt"
    if not (server / arguments).is_file():
        sys.exit(f"Missing {arguments}. Install the requested server loader first.")
    (server / "server.properties").write_text(
        f"level-name={WORLD}\nlevel-type=minecraft:flat\ngenerate-structures=false\n"
        "level-seed=2451\nonline-mode=false\nserver-ip=127.0.0.1\nspawn-protection=0\n"
        "view-distance=4\nsimulation-distance=4\nspawn-monsters=false\nspawn-animals=false\nspawn-npcs=true\n"
        f"enable-query=false\nenable-rcon=false\nmax-tick-time=-1\nserver-port={options.port}\n"
    )
    phase = int(checkpoint.read_text()) + 1 if checkpoint.exists() else 1
    for segment in range(phase, 3):
        log = server / f"comparative-phase-{segment}.log"
        with log.open("w") as out:
            result = subprocess.run(
                [str(java), "-Dkraftcity.comparative.sprint=true", "-Xms768m", "-Xmx3g",
                 "-XX:ActiveProcessorCount=3", f"@{arguments}", "nogui"],
                cwd=server, stdin=subprocess.DEVNULL, stdout=out, stderr=subprocess.STDOUT,
            )
        if result.returncode or not checkpoint.exists() or checkpoint.read_text() != str(segment):
            sys.exit(f"Phase {segment} did not complete. See {log}.")
        print(f"Phase {segment} saved and closed.", flush=True)


if __name__ == "__main__":
    main()
