"""Draws the fur of linings, on icons and on worn armor: python tools/make_linings.py

Everything is grey: the game colors it like the leather piece inside. Worn armor is drawn over its lining, so only what
sticks out from under the armor (or shows through chainmail) is seen.
"""
import random
from pathlib import Path
from PIL import Image

TEXTURES = Path(__file__).parent.parent / "src/main/resources/assets/yearwheel/textures"
SHADES = {"d": 120, "m": 185, "l": 225, "w": 255}

# Icons, laid over the vanilla ones: the rim of the helmet, collar, cuffs and hem, waist, tops of the boots.
ICONS = {
    "helmet": {7: ".....lwllwl.....", 8: ".....wmddmw.....", 9: ".....l....l.....", 10: ".....wm..ml.....", 11: ".....d....d....."},
    "chestplate": {2: ".....w....l.....", 3: ".....lw..wm.....", 4: "....mwlwwlwm....", 5: ".....mlwlmm.....", 6: "......dmmd......",
                   7: ".wl..........lm.", 8: ".d.m........m.d.", 13: "....w.wl.wl.....", 14: ".....lmlmlm.....", 15: "......d..d......"},
    "leggings": {2: "...lwlwlwlwlm...", 3: "....dmdmmdmd....", 12: "...w.lw..l.wl...", 13: "...lwlm..wlwm...",
                 14: "...d.d....d.d..."},
    "boots": {2: "...w.lw..w.lw...", 3: "...lwlm..lwlm...", 4: "...mlwd..mlwd...", 5: "....d......d...."},
}


def icon(name, rows):
    image = Image.new("RGBA", (16, 16))
    for y, row in rows.items():
        assert len(row) == 16, (name, y)
        for x, key in enumerate(row):
            if key != ".":
                image.putpixel((x, y), (SHADES[key],) * 3 + (255,))
    path = TEXTURES / "item" / f"lining_{name}.png"
    image.save(path)


class Skin:
    """A texture of worn armor, 64 by 32."""

    def __init__(self):
        self.image = Image.new("RGBA", (64, 32))
        self.random = random.Random(26)

    def put(self, x, y, low, high):
        self.image.putpixel((x, y), (self.random.randint(low, high),) * 3 + (255,))

    def hide(self, x0, y0, x1, y1):
        """Leather under the armor."""
        for y in range(y0, y1):
            for x in range(x0, x1):
                self.put(x, y, 130, 165)

    def fringe(self, x, edge, way, long=True):
        """Fur past the edge of the armor: a full row, then every other tuft one pixel longer. The edge is the last row of armor."""
        self.put(x, edge + way, 215, 255)
        if long and x % 2 == 0:
            self.put(x, edge + 2 * way, 165, 205)


def outer():
    """Helmet, chestplate and boots."""
    skin = Skin()
    skin.hide(8, 0, 16, 8)
    # The last row of the helmet in every column: right side, face, left side, back.
    helmet = [12] * 4 + [11] * 4 + [11, 10, 10, 12, 12, 10, 10, 11] + [11] * 4 + [12] * 4 + [13, 13, 14, 14, 14, 14, 13, 13]
    for x, edge in enumerate(helmet):
        # Nothing on the nose: chainmail has none, and fur under it would be a mustache.
        nose = x in (11, 12)
        skin.hide(x, 8, x + 1, 11 if nose else edge + 1)
        if edge < 14 and not nose:
            skin.fringe(x, edge, 1, long=edge < 13 and not 8 <= x < 16)
    # Hem of the chestplate: right side, front, left side, back.
    hem = [28] * 4 + [28, 29, 30, 30, 30, 30, 29, 28] + [28] * 4 + [28, 29, 29, 29, 29, 29, 29, 28]
    for column, edge in enumerate(hem):
        x = 16 + column
        skin.hide(x, 20, x + 1, edge + 1)
        skin.fringe(x, edge, 1, long=edge < 30)
    # Collar. The two middle pixels of the throat stay bare.
    for x in range(22, 26):
        skin.put(x, 20 if x in (22, 25) else 21, 215, 255)
    for x in (23, 24):
        skin.image.putpixel((x, 20), (0, 0, 0, 0))
    for x in range(34, 38):
        skin.put(x, 20, 215, 255)
    # Sleeves.
    skin.hide(44, 16, 48, 20)
    skin.hide(40, 20, 56, 25)
    # Diamond sleeves are shorter here, so this is seen.
    for x in range(46, 54):
        skin.put(x, 23, 180, 215)
        skin.put(x, 24, 200, 235)
    for x in range(40, 56):
        skin.fringe(x, 24, 1)
    # Boots.
    skin.hide(8, 16, 12, 20)
    skin.hide(0, 26, 16, 32)
    for x in range(16):
        skin.fringe(x, 26, -1)
    return skin.image


def inner():
    """Leggings."""
    skin = Skin()
    skin.hide(4, 16, 8, 20)
    skin.hide(0, 20, 16, 29)
    skin.hide(16, 27, 40, 32)
    for x in range(16):
        skin.fringe(x, 28, 1)
    for x in range(16, 40):
        skin.fringe(x, 27, -1)
    return skin.image


for name, rows in ICONS.items():
    icon(name, rows)
worn = TEXTURES / "entity/lining"
worn.mkdir(parents=True, exist_ok=True)
outer().save(worn / "outer.png")
inner().save(worn / "inner.png")
