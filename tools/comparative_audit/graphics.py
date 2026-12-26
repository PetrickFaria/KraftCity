"""Prepare the exact optional packs for the NeoForge audit client."""
from concurrent.futures import ThreadPoolExecutor
from hashlib import sha512
from pathlib import Path
import json
import sys
import urllib.request

PACKS = {
    "F0YAC5tk": "mods",
    "6zJsI0eO": "mods",
    "DB1jJD8b": "mods",
    "6h0nj1mb": "mods",
    "Mhvuk1Hn": "resourcepacks",
    "6R8q1g3h": "shaderpacks",
}

def request(url):
    return urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": "KraftCity/FinalAudit"}), timeout=60)

def download(pair):
    release, folder = pair
    with request(f"https://api.modrinth.com/v2/version/{release}") as response:
        version = json.load(response)
    entry = next(file for file in version["files"] if file["primary"])
    target = root / folder / entry["filename"]
    target.parent.mkdir(parents=True, exist_ok=True)
    with request(entry["url"]) as response:
        payload = response.read()
    if sha512(payload).hexdigest() != entry["hashes"]["sha512"]:
        raise ValueError(f"Checksum mismatch for {target.name}")
    target.write_bytes(payload)
    return str(target.relative_to(root)), entry["hashes"]["sha512"]

root = Path(sys.argv[1])
with ThreadPoolExecutor(max_workers=4) as pool:
    results = dict(pool.map(download, PACKS.items()))
(root / "audit-optional-mods.json").write_text(json.dumps(results, indent=2) + "\n")
(root / "options.txt").write_text(
    'lang:pt_br\nguiScale:3\nrenderDistance:5\nsimulationDistance:5\npauseOnLostFocus:false\n'
    'tutorialStep:none\nresourcePacks:["vanilla","mod_resources","file/FreshAnimations_v1.11.3_1.20+.zip"]\n'
)
(root / "config").mkdir(exist_ok=True)
(root / "config" / "iris.properties").write_text(
    "enableShaders=true\nshaderPack=ComplementaryUnbound_r5.10.1.zip\n"
)
