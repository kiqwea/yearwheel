"""Turns the frames of the showcase scenes into the pictures of the README.

First run: gradlew runClientGameTest -Pscene=showcase (or showcase-mechanics, showcase-year; -Pdraft=true for small ones)
Then, from the project folder: python tools/make_showcase.py [parts] (needs Pillow). Without parts it makes all that have frames.
YEARWHEEL_FRAMES names another folder of frames.
"""
import os
import re
import sys
from pathlib import Path

from PIL import Image

SHOTS = Path(os.environ.get("YEARWHEEL_FRAMES", "build/clientGameTest"))
OUT = Path("docs/images")
LEAVES_YAW = 180
# Shown at 300 on the page, or 420 below.
SMALL = 480


def files(name):
    """The frames of the last run that has any."""
    runs = {}
    for path in SHOTS.rglob(f"*-{name}-*.png"):
        if re.search(rf"-{re.escape(name)}-\d{{2,3}}\.png$", path.name):
            runs.setdefault(path.parent, []).append(path)
    return sorted(max(runs.values(), key=lambda found: max(p.stat().st_mtime for p in found))) if runs else []


def frames(name, width):
    height = round(width * 9 / 16 / 2) * 2
    return [Image.open(path).convert("RGB").resize((width, height), Image.LANCZOS) for path in files(name)]


def animation(name, images, fps, quality=75, hold=1.5, holds=None):
    """WebP and not GIF: a GIF has 256 colors, which leaves stripes in the sky and the fog, and is larger."""
    durations = [round(1000 / fps)] * len(images)
    durations[-1] = round(hold * 1000)
    for index, seconds in (holds or {}).items():
        durations[index] = round(seconds * 1000)
    path = OUT / f"{name}.webp"
    images[0].save(path, save_all=True, append_images=images[1:], duration=durations, loop=0, quality=quality, method=4)
    print(path, len(images), "frames,", sum(durations) / 1000, "s,", path.stat().st_size // 1024, "KB")


def track(name):
    """For every picture the part of the year that has passed and the measured temperature of the air."""
    newest = max(SHOTS.rglob(f"dates-{name}.txt"), key=lambda path: path.stat().st_mtime)
    return [tuple(float(value) for value in line.split()) for line in newest.read_text().split("\n") if line.strip()]


def still(name, width=960, fps=9, quality=70, blend=3, skip=()):
    """One view that never moves; a new date fades in. Thermometer, wind sign and date are the mod's own: nothing is drawn here."""
    images = [image for i, image in enumerate(frames(name, width)) if i not in skip]
    rows = [row for i, row in enumerate(track(name)) if i not in skip]
    result = []
    for i, image in enumerate(images):
        following = (i + 1) % len(images)
        # Half a day or more has passed, or the start comes again.
        steps = blend if abs(rows[following][0] - rows[i][0]) > 0.004 else 0
        result.append(image)
        result += [Image.blend(image, images[following], (part + 1) / (steps + 1)) for part in range(steps)]
    animation(name, result, fps, quality, 0.8)


def year():
    # The dark middle of the night shows nothing.
    images = frames("year", 80)
    dark = [i for i, image in enumerate(images) if sum(image.convert("L").getdata()) / 80 / 44 < 34]
    still("year", width=880, quality=58, skip=dark[2:-2])


def film(name, shots, fps=10, quality=58, blend=4):
    """Several shots one after another, each fading into the next, and the last into the first."""
    result = []
    for index, shot in enumerate(shots):
        following = shots[(index + 1) % len(shots)][0]
        result += shot
        result += [Image.blend(shot[-1], following, (i + 1) / (blend + 1)) for i in range(blend)]
    animation(name, result, fps, quality, 1 / fps)


def home():
    """The numbers in it are the mod's own, as a player sees them: nothing is drawn over the pictures."""
    for name in ("home", "home-air"):
        if files(name):
            animation(name, frames(name, 960), 8, 80, 2, {0: 0.6})


def storm():
    still("storm", fps=10)


def fields():
    still("fields")


def hot():
    still("hot", fps=10)


def heat():
    images = frames("heat", SMALL)
    animation("heat", images, 6)


def smoke():
    animation("smoke", frames("smoke", SMALL), 6)


def copper():
    animation("copper", frames("copper", SMALL), 7)


def freeze():
    animation("freeze", frames("freeze", SMALL)[2::2], 6)


def drifts():
    images = frames("drifts", SMALL)
    animation("drifts", images, 8, 70, 2.5, {0: 1})


def roof():
    images = frames("roof", SMALL)
    animation("roof", images[::2], 8)


def village():
    animation("village", frames("village", SMALL)[::2], 5)


def water():
    animation("water", frames("water", SMALL), 6)


def drought():
    animation("drought", frames("drought", SMALL), 7)


def desert():
    animation("desert", frames("desert", SMALL), 7, 75, 2)


def lining():
    # Closer than the camera stood: the armor and not the snow.
    images = [Image.open(path).convert("RGB") for path in files("lining")]
    w, h = images[0].size
    images = [image.crop((round(w * 0.27), round(h * 0.17), round(w * 0.82), round(h * 0.72))).resize((1120, 630), Image.LANCZOS) for image in images]
    animation("lining", images, 1, 85, 1.5, {0: 1.5})


def nether():
    images = frames("nether", 640)
    animation("nether", images, 1, 80, 1.8, {i: 1.8 for i in range(len(images))})


def leaves():
    animation("leaves", frames(f"leaves-{LEAVES_YAW}", SMALL), 10)


def frost():
    animation("frost", frames("farm", SMALL)[:26], 6)


PARTS = {"frost": "farm", "leaves": f"leaves-{LEAVES_YAW}"}

if __name__ == "__main__":
    for part in sys.argv[1:] or ("year", "home", "storm", "fields", "hot", "heat", "smoke", "copper", "freeze", "drifts", "roof", "village", "water", "drought", "desert", "lining", "nether", "leaves", "frost"):
        if files(PARTS.get(part, part)):
            globals()[part]()
        else:
            print("no frames of", part)
