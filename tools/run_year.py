"""Lives through a whole year on a server with two players and reports every error of the logs.

    python tools/run_year.py [days per season, 12 by default]
    python tools/run_year.py resume      goes on from the last save of a year that was cut short

JAVA_HOME has to point to Java 25. Everything happens in build/year; the games are hidden and silent.
"""
import json
import os
import re
import shutil
import socket
import struct
import subprocess
import sys
import time
from pathlib import Path

ROOT = Path(__file__).parent.parent
YEAR = ROOT / "build/year"
SERVER = YEAR / "server"
RESUME = sys.argv[0].endswith("run_year.py") and "resume" in sys.argv[1:]
DAYS = int(sys.argv[1]) if sys.argv[0].endswith("run_year.py") and len(sys.argv) > 1 and not RESUME else 12
PROGRESS = YEAR / "progress.json"
GRADLE = [str(ROOT / "gradlew.bat")] if os.name == "nt" else ["./gradlew"]
PASSWORD = "year"
CACHE = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle")) / "caches/modules-2"


def installer():
    """Starts a server with Fabric Loader."""
    return next(CACHE.rglob("fabric-installer-*-server.jar"))


class Rcon:
    def __init__(self):
        self.socket = socket.create_connection(("127.0.0.1", 25598), 10)
        self.socket.settimeout(120)
        self.send(3, PASSWORD)

    def send(self, kind, text):
        body = struct.pack("<ii", 1, kind) + text.encode() + b"\0\0"
        self.socket.sendall(struct.pack("<i", len(body)) + body)
        size = struct.unpack("<i", self.read(4))[0]
        return self.read(size)[8:-2].decode(errors="replace")

    def read(self, size):
        data = b""
        while len(data) < size:
            part = self.socket.recv(size - len(data))
            if not part:
                raise ConnectionError("the server has closed the connection")
            data += part
        return data

    def __call__(self, command):
        try:
            return self.send(2, command)
        except ConnectionError:
            return "0"


def start(name, *tasks):
    log = open(YEAR / f"{name}.log", "w", encoding="utf-8")
    return subprocess.Popen(GRADLE + list(tasks), cwd=ROOT, stdout=log, stderr=subprocess.STDOUT)


def wait(what, check, game, seconds=150):
    end = time.time() + seconds
    while time.time() < end and game.poll() is None:
        try:
            result = check()
            if result:
                return result
        except OSError:
            pass
        time.sleep(1)
    raise SystemExit(f"{what} did not come, see the logs in build/year")


# Said by every game in offline mode on this computer, with and without the mod.
NOISE = re.compile(r"OFFLINE/INSECURE|authenticate usernames|without internet access|online-mode|Perflib|instances for Process|oshi|Realms|authlib|"
                   r"user properties|SignedJWT|Signaling|Overwolf|end_of_frame|handleDisconnection|HTTP_ERROR")


def problems():
    found = {}
    for log in [SERVER / "logs/latest.log", YEAR / "Ann/logs/latest.log", YEAR / "Ben/logs/latest.log"]:
        text = log.read_text(encoding="utf-8", errors="replace") if log.exists() else ""
        for line in re.findall(r"^(?!\s).*(?:/ERROR\]|/FATAL\]|/WARN\]|Exception|Error:|Can't keep up).*$", text, re.M):
            if not NOISE.search(line):
                key = log.parts[-3], re.sub(r"[-\d.]+", "#", line)
                found.setdefault(key, [0, line])[0] += 1
    return found


def prepare():
    """A new server with an empty world."""
    if YEAR.exists():
        shutil.rmtree(YEAR)
    YEAR.mkdir(parents=True)
    # Installs the server and ends, because nobody has agreed to the EULA yet; it clears the folder first.
    if start("install", "runYearServer").wait() != 0:
        raise SystemExit("the server was not installed, see build/year/install.log")
    shutil.rmtree(SERVER / "world", ignore_errors=True)
    (SERVER / "eula.txt").write_text("eula=true\n")
    (SERVER / "server.properties").write_text("\n".join([
        "server-ip=127.0.0.1", "server-port=25599", "online-mode=false", "white-list=false", "enforce-whitelist=false", "enable-rcon=true", "rcon.port=25598", f"rcon.password={PASSWORD}",
        "broadcast-rcon-to-ops=false", "level-seed=yearwheel", "view-distance=6", "simulation-distance=6", "spawn-protection=0",
        "difficulty=normal", "pause-when-empty-seconds=-1", "max-tick-time=-1", "allow-flight=true"]) + "\n")
    version = re.search(r"^version=(.+)$", (ROOT / "gradle.properties").read_text(), re.M).group(1).strip()
    api = re.search(r"^fabric_api_version=(.+)$", (ROOT / "gradle.properties").read_text(), re.M).group(1).strip()
    (SERVER / "mods").mkdir(exist_ok=True)
    for mod in [ROOT / f"build/libs/yearwheel-{version}.jar", next(CACHE.rglob(f"fabric-api-{api}.jar"))]:
        shutil.copy(mod, SERVER / "mods")
    # Everything else keeps its defaults.
    (SERVER / "config/yearwheel.json").write_text(json.dumps({"calendar": {"seasonLengthDays": DAYS, "randomStart": False, "startSeason": 0, "startDay": 1}}))


def settle(rcon):
    """Ann gets a home, and both what keeps them alive."""
    for command in ["effect give @a minecraft:resistance infinite 4 true", "effect give @a minecraft:saturation infinite 0 true",
                    "gamerule send_command_feedback false"]:
        rcon(command)

    # Ann stays at a home with a stove, a barn and a field; Ben sees the world.
    home = ["fill ~-6 ~-1 ~-6 ~6 ~4 ~6 minecraft:oak_planks hollow", "setblock ~ ~ ~4 minecraft:campfire",
            "fill ~2 ~4 ~4 ~2 ~4 ~4 minecraft:air", "setblock ~-4 ~ ~-4 minecraft:furnace[lit=true]", "fill ~3 ~-1 ~-4 ~5 ~-1 ~-2 minecraft:lava",
            "fill ~10 ~-1 ~-4 ~18 ~-1 ~4 minecraft:farmland", "fill ~10 ~ ~-4 ~18 ~ ~4 minecraft:wheat[age=3]", "setblock ~14 ~-1 ~ minecraft:water",
            "fill ~-20 ~-1 ~-6 ~-10 ~4 ~4 minecraft:oak_planks hollow"]
    rcon("execute at Ann run forceload add ~-32 ~-32 ~32 ~32")
    for command in home:
        rcon(f"execute at Ann run {command}")
    for animal in ["cow", "sheep", "pig", "chicken", "horse", "wolf"]:
        for _ in range(3):
            rcon(f"execute at Ann run summon minecraft:{animal} ~-15 ~ ~-1")
            rcon(f"execute at Ann run summon minecraft:{animal} ~ ~8 ~25")
    rcon("execute at Ann run summon minecraft:marker ~ ~ ~ {Tags:[home]}")

    # What the mod leaves in a world, for tools/open_without_mod.py.
    rcon('item replace entity Ann armor.chest with minecraft:iron_chestplate[yearwheel:lining={id:"minecraft:leather_chestplate"}]')
    rcon("execute at Ann run setblock ~-3 ~ ~4 minecraft:chest")
    rcon("execute at Ann run item replace block ~-3 ~ ~4 container.0 with yearwheel:thermometer")
    rcon('execute at Ann run item replace block ~-3 ~ ~4 container.1 with minecraft:diamond_boots[yearwheel:lining={id:"minecraft:leather_boots"}]')
    rcon("execute at Ann run item replace block ~-3 ~ ~4 container.2 with minecraft:diamond 5")


def main():
    if RESUME:
        # The logs of the first part stay, the server and the games put them away by day and number.
        (YEAR / "server.log").replace(YEAR / "server-before.log")
    else:
        prepare()
    began = time.time()
    java = Path(os.environ["JAVA_HOME"]) / "bin/java"
    server = subprocess.Popen([str(java), "-Xmx2G", "-cp", os.pathsep.join([str(installer()), str(ROOT / "build/server_properties.jar")]),
                               "net.fabricmc.installer.ServerLauncher", "nogui"], cwd=SERVER,
                              stdin=subprocess.DEVNULL, stdout=open(YEAR / "server.log", "w"), stderr=subprocess.STDOUT)
    rcon = wait("the server", Rcon, server)
    guests = start("guests", "runGuestAnn", "runGuestBen")
    wait("two players", lambda: "There are 2 of" in rcon("list"), guests)
    print(f"both players joined after {time.time() - began:.0f} s", flush=True)

    if not RESUME:
        settle(rcon)
    total = DAYS * 4 * 24000
    clock = lambda: int(re.search(r"(-?\d+)\D*$", rcon("time query gametime")).group(1))
    first = clock()
    if RESUME:
        saved = json.loads(PROGRESS.read_text())
        first, total = saved["first"], saved["total"]
        print(f"goes on at {100 * (clock() - first) // total}%", flush=True)
    else:
        PROGRESS.write_text(json.dumps({"first": first, "total": total}))
    rcon(f"tick sprint {total + 2000}")
    sprinting, ahead = time.time(), clock() - first
    said = travelled = clock() - first

    while server.poll() is None and (now := clock() - first) < total:
        if now - travelled > 6000:
            # A new place every few hours of the game, so chunks load, unload and catch up.
            travelled = now
            if now // 6000 % 4 == 3:
                # The village in the desert of this seed: dunes, sandstorms, water that dries.
                rcon("spreadplayers 672 -528 0 60 false Ben")
            else:
                rcon("execute at @e[type=minecraft:marker,tag=home] run spreadplayers ~ ~ 0 %d false Ben" % (150 + now // 6000 % 8 * 250))
            rcon("execute at @e[type=minecraft:marker,tag=home] run tp Ann ~ ~ ~")
        if now - said > min(total / 16, 24000):
            said = now
            speed = (now - ahead) / 20 / max(1, time.time() - sprinting)
            print(f"{time.time() - began:5.0f} s  {100 * now // total:3d}%  {speed:.1f} times as fast as the game  {rcon('season get')} | {rcon('list')} | {rcon('season perf')} | {len(problems())} kinds of problems", flush=True)
        if server.poll() is not None or guests.poll() is not None:
            print("a game has ended too early")
            break
        time.sleep(1)

    for crash in (SERVER / "crash-reports").glob("*.txt"):
        print(crash, *crash.read_text(encoding="utf-8").splitlines()[4:14], sep="\n")
        raise SystemExit("the server has crashed")
    print(rcon("season get"), "|", rcon("list"), "|", rcon("season perf"))
    rcon("save-all flush")
    rcon("kick Ann")
    rcon("kick Ben")
    rcon("stop")
    server.wait(120)
    guests.wait(120)
    for (log, _), (count, line) in sorted(problems().items()):
        print(f"{count:6d} x [{log}] {line}")
    print(f"done after {time.time() - began:.0f} s")


if __name__ == "__main__":
    main()
