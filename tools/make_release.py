"""
Puts together the files of a release in build/release: the mod under a name that never changes, so that the download buttons
of the README keep working, and a pack for launchers (.mrpack) with the mod inside and Fabric API as a link.

Run from the project folder: python tools/make_release.py [jar]. Without an argument it takes build/libs/yearwheel-<version>.jar.
"""
import hashlib
import json
import shutil
import sys
import urllib.parse
import urllib.request
import zipfile
from pathlib import Path

OUT = Path("build/release")
FABRIC_API = "https://api.modrinth.com/v2/project/fabric-api/version/"


def properties():
    lines = Path("gradle.properties").read_text(encoding="utf-8").splitlines()
    return dict(line.split("=", 1) for line in lines if "=" in line and not line.startswith("#"))


def fabric_api(version):
    request = urllib.request.Request(FABRIC_API + urllib.parse.quote(version), headers={"User-Agent": "release-script"})
    with urllib.request.urlopen(request, timeout=30) as answer:
        files = json.load(answer)["files"]
    file = next((f for f in files if f["primary"]), files[0])
    return {
        "path": "mods/" + file["filename"],
        "hashes": {"sha1": file["hashes"]["sha1"], "sha512": file["hashes"]["sha512"]},
        "env": {"client": "required", "server": "required"},
        "downloads": [file["url"]],
        "fileSize": file["size"],
    }


def main():
    props = properties()
    version = props["version"]
    jar = Path(sys.argv[1]) if len(sys.argv) > 1 else Path(f"build/libs/yearwheel-{version}.jar")

    with zipfile.ZipFile(jar) as mod:
        inside = json.loads(mod.read("fabric.mod.json"))["version"]
    if inside != version:
        raise SystemExit(f"{jar} is version {inside}, gradle.properties says {version}")

    OUT.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(jar, OUT / "yearwheel.jar")
    index = {
        "formatVersion": 1,
        "game": "minecraft",
        "versionId": version,
        "name": "Yearwheel",
        "summary": "Seasons for Minecraft, driven by temperature.",
        "files": [fabric_api(props["fabric_api_version"])],
        "dependencies": {"minecraft": props["minecraft_version"], "fabric-loader": props["loader_version"]},
    }
    with zipfile.ZipFile(OUT / "yearwheel.mrpack", "w", zipfile.ZIP_DEFLATED) as pack:
        pack.writestr("modrinth.index.json", json.dumps(index, indent=2))
        pack.write(jar, f"overrides/mods/{jar.name}")

    for file in (OUT / "yearwheel.jar", OUT / "yearwheel.mrpack"):
        print(file, file.stat().st_size, hashlib.sha256(file.read_bytes()).hexdigest())


main()
