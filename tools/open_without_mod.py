"""Opens a copy of the world of tools/run_year.py again with the mod, which has to find all it has written down, and then
without it, once with Fabric API and once in the plain game.

    python tools/open_without_mod.py

Loads the places the players have been to and reports what the logs say about them.
"""
import math
import os
import re
import shutil
import subprocess
import time
from pathlib import Path

import run_year as year

WITHOUT = year.ROOT / "build/year/without"


def visit(name, command):
    server = subprocess.Popen(command, cwd=WITHOUT, stdin=subprocess.DEVNULL, stdout=open(year.YEAR / f"without-{name}.log", "w"), stderr=subprocess.STDOUT)
    rcon = year.wait("the server", year.Rcon, server)
    print(f"== {name}: the world opens. {rcon('time query gametime')}; clock: {rcon('time query day')}")
    at = re.findall(r"(-?[\d.]+)d", rcon("data get entity @e[type=minecraft:marker,tag=home,limit=1] Pos"))
    loaded = 0
    if at:
        x, y, z = (math.floor(float(value)) for value in at)
        for dx in range(-160, 160, 80):
            for dz in range(-160, 160, 80):
                loaded += "Marked" in rcon(f"forceload add {x + dx} {z + dz} {x + dx + 79} {z + dz + 79}")
        time.sleep(15)
        print("areas loaded:", loaded, "| chest:", rcon(f"data get block {x - 3} {y} {z + 4} Items"))
    # run_year.py has switched this rule off: the rules of the player must outlive that of the mod.
    print(rcon("gamerule send_command_feedback"))
    print("entities:", rcon("execute if entity @e"), "|", rcon("list"))
    rcon("save-all flush")
    rcon("stop")
    server.wait(120)
    text = (WITHOUT / "logs/latest.log").read_text(encoding="utf-8", errors="replace")
    seen = {}
    for line in re.findall(r"^(?!\s).*(?:/ERROR\]|/FATAL\]|/WARN\]|Exception|Error:).*$", text, re.M):
        if not year.NOISE.search(line):
            seen.setdefault(re.sub(r"[-\d.]+", "#", line), [0, line])[0] += 1
    # The data of the mod in chunks and entities is skipped with a warning each.
    skipped = [key for key in seen if "Skipping invalid attachments" in key]
    lost = sum(seen.pop(key)[0] for key in skipped)
    print(lost, "x data of the mod skipped")
    for count, line in seen.values():
        print(f"{count:6d} x {line[:400]}")
    if name == "mod" and lost:
        raise SystemExit("the mod does not read its own data after a restart")


def main():
    java = str(Path(os.environ["JAVA_HOME"]) / "bin/java")
    for name in ["mod", "fabric", "vanilla"]:
        shutil.rmtree(WITHOUT, ignore_errors=True)
        shutil.copytree(year.SERVER, WITHOUT, ignore=shutil.ignore_patterns("logs", "session.lock", *([] if name == "mod" else ["yearwheel-*.jar"])))
        if name == "mod":
            # The jar of today with the world as it is.
            for old in (WITHOUT / "mods").glob("yearwheel-*.jar"):
                old.unlink()
            version = re.search(r"^version=(.+)$", (year.ROOT / "gradle.properties").read_text(), re.M).group(1).strip()
            shutil.copy(year.ROOT / f"build/libs/yearwheel-{version}.jar", WITHOUT / "mods")
        if name != "vanilla":
            visit(name, [java, "-Xmx2G", "-cp", os.pathsep.join([str(year.installer()), str(year.ROOT / "build/server_properties.jar")]),
                         "net.fabricmc.installer.ServerLauncher", "nogui"])
        else:
            visit(name, [java, "-Xmx2G", "-jar", str(next((year.SERVER / ".fabric/server").glob("*-server.jar"))), "nogui"])


if __name__ == "__main__":
    main()
