"""Cuts the tree and the word out of the banner, without its sky, for the end of the film: python tools/film_logo.py banner.png"""
import sys
from collections import deque
from PIL import Image

image = Image.open(sys.argv[1]).convert("RGB")
image = image.resize((image.width // 8, image.height // 8), Image.NEAREST)
w, h = image.size
px = image.load()
dark = lambda x, y: sum(px[x, y]) < 105
# The trunk stands in the ground without a line below it.
closed = lambda x, y: dark(x, y) or (y == 39 and 20 <= x <= 25)
queue = deque((x, y) for x in range(w) for y in range(h) if x in (0, w - 1) or y in (0, h - 1))
outside = set(queue)
while queue:
    x, y = queue.popleft()
    for a, b in ((x + 1, y), (x - 1, y), (x, y + 1), (x, y - 1)):
        if 0 <= a < w and 0 <= b < h and (a, b) not in outside and not closed(a, b):
            outside.add((a, b))
            queue.append((a, b))
cut = Image.new("RGBA", image.size)
for y in range(h):
    for x in range(w):
        if (x, y) not in outside:
            cut.putpixel((x, y), px[x, y] + (255,))
cut = cut.crop(cut.getbbox())
cut.save("src/gametest/film/logo.png")
print(cut.size, sorted(image.getcolors(), reverse=True)[:3])
