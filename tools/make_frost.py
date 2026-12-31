"""Draws the frost on windows: python tools/make_frost.py (needs Pillow). The result is committed, the build does not call this."""
import math
import random
from pathlib import Path

from PIL import Image

SIDE = 16
rng = random.Random(26)
alpha = [[0.0] * SIDE for _ in range(SIDE)]

# A thin veil that is denser towards the edges and above all at the bottom.
for y in range(SIDE):
    for x in range(SIDE):
        edge = min(x, SIDE - 1 - x, y, (SIDE - 1 - y) * 0.6)
        alpha[y][x] = max(0.08, 0.55 - edge * 0.13) + rng.uniform(-0.06, 0.06)


def fern(x, y, angle, length, strength):
    for step in range(length):
        if not (0 <= x < SIDE and 0 <= y < SIDE):
            return
        alpha[int(y)][int(x)] = max(alpha[int(y)][int(x)], strength * (1 - 0.4 * step / length))
        if length > 4 and step % 2 == 1:
            for side in (-1, 1):
                fern(x, y, angle + side * 1.0, length // 3, strength * 0.8)
        angle += rng.uniform(-0.12, 0.12)
        x += math.cos(angle)
        y -= math.sin(angle)


# Crystals grow from the corners and the bottom edge.
fern(0, 15, 0.8, 11, 0.95)
fern(15, 15, 2.2, 10, 0.95)
fern(0, 0, -0.7, 7, 0.85)
fern(15, 0, -2.5, 6, 0.85)
fern(8, 15, 1.7, 6, 0.8)

image = Image.new("RGBA", (SIDE, SIDE))
for y in range(SIDE):
    for x in range(SIDE):
        value = max(0.0, min(1.0, alpha[y][x]))
        image.putpixel((x, y), (int(214 + 34 * value), int(232 + 20 * value), 255, max(28, int(235 * value))))
image.save(Path(__file__).parent.parent / "src/client/resources/assets/yearwheel/textures/effect/frost.png")
