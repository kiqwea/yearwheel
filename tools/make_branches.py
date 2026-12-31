"""Draws the bare branches that replace leaves in winter and writes their models.

Run from the project folder: python tools/make_branches.py (needs Pillow). The result is committed, the build does not call this.
"""
import json
import math
import random
from pathlib import Path

from PIL import Image

ASSETS = Path("src/client/resources/assets/yearwheel")
VARIANTS = 4
# dark, middle and light tone of the bark; how many twigs grow
SPECIES = {
    "oak": (("#4a3a22", "#66502f", "#83693f"), 4),
    "dark_oak": (("#2b1d10", "#3f2b17", "#573d22"), 5),
    "birch": (("#6f6a62", "#a39d92", "#d2ccc0"), 4),
    "pale_oak": (("#5b524f", "#7d7370", "#a0958f"), 4),
    "cherry": (("#2e1a22", "#4a2a35", "#6b414c"), 4),
}


def grow(rng, twigs):
    """Pixels of one plant: thickness by position. It starts at the bottom edge and reaches the other edges."""
    pixels = {}

    def walk(x, y, angle, length, bend, thick):
        points = []
        for _ in range(length):
            points.append((x, y))
            pixels[(int(x) % 16, int(y))] = max(thick, pixels.get((int(x) % 16, int(y)), 0))
            angle += rng.uniform(-bend, bend)
            x += math.cos(angle)
            y -= math.sin(angle)
            if not 0 <= y < 16:
                break
        return points

    stem = walk(rng.uniform(6, 10), 15.5, math.pi / 2 + rng.uniform(-0.25, 0.25), 18, 0.22, 2)
    side = rng.choice((-1, 1))
    for i in range(twigs):
        x, y = stem[min(len(stem) - 1, 2 + i * (len(stem) - 3) // twigs)]
        angle = math.pi / 2 - side * rng.uniform(0.65, 1.15)
        side = -side
        twig = walk(x, y, angle, rng.randint(5, 9), 0.25, 1)
        if len(twig) > 3:
            x, y = twig[len(twig) // 2]
            walk(x, y, angle + rng.choice((-1, 1)) * rng.uniform(0.6, 0.9), rng.randint(2, 4), 0.2, 0)
    return pixels


def rgb(color):
    return tuple(int(color[i:i + 2], 16) for i in (1, 3, 5))


def plane(start, end, axis, angle, faces):
    return {
        "from": start, "to": end, "shade": False,
        "rotation": {"origin": [8, 8, 8], "axis": axis, "angle": angle, "rescale": True},
        "faces": {face: {"uv": [0, 0, 16, 16], "texture": "#all"} for face in faces},
    }


def main():
    textures = ASSETS / "textures/block/bare_leaves"
    models = ASSETS / "models/block/bare_leaves"
    for folder in (textures, models):
        folder.mkdir(parents=True, exist_ok=True)
        for old in folder.iterdir():
            old.unlink()

    template = {
        "parent": "block/block",
        "ambientocclusion": False,
        "textures": {"particle": "#all"},
        "elements": [
            plane([0, 0, 8], [16, 16, 8], "y", 45, ("north", "south")),
            plane([8, 0, 0], [8, 16, 16], "y", 45, ("west", "east")),
        ],
    }
    (models / "template.json").write_text(json.dumps(template, indent=2) + "\n", newline="\n")

    for name, (tones, twigs) in SPECIES.items():
        dark, middle, light = map(rgb, tones)
        for variant in range(VARIANTS):
            rng = random.Random(f"{name} {variant}")
            pixels = grow(rng, twigs)
            image = Image.new("RGBA", (16, 16), dark + (0,))
            for (x, y), thick in pixels.items():
                lit = (x - 1, y) not in pixels and thick > 0
                tone = light if lit and rng.random() < 0.6 else middle if thick > 0 else dark
                image.putpixel((x, y), tone + (255,))
            image.save(textures / f"{name}_{variant}.png")
            model = {"parent": "yearwheel:block/bare_leaves/template", "textures": {"all": f"yearwheel:block/bare_leaves/{name}_{variant}"}}
            (models / f"{name}_{variant}.json").write_text(json.dumps(model, indent=2) + "\n", newline="\n")


if __name__ == "__main__":
    main()
