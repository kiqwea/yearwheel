"""What is drawn over the frames of the film: a thermometer, the warmth of the air in the house, arrows for smoke and snow.

Every number and color comes from track.txt, which the shoot writes from the temperatures of the mod.
"""
import math

from PIL import Image, ImageDraw

FOV = 70
DARK, LIGHT, PANEL = (20, 26, 53), (238, 243, 255), (45, 68, 120)
# The same points as HeatColors in the mod.
HEAT = [(-20, 0x6FA8FF), (-5, 0x8FD0FF), (5, 0xC4ECFF), (14, 0xFFF6C8), (22, 0xFFDC6E), (32, 0xFFA63C), (50, 0xFF6A2C), (120, 0xFF4A32)]
DIGITS = {"0": "01110 10001 10011 10101 11001 10001 01110", "1": "00100 01100 00100 00100 00100 00100 01110", "2": "01110 10001 00001 00110 01000 10000 11111",
          "3": "01110 10001 00001 00110 00001 10001 01110", "4": "00010 00110 01010 10010 11111 00010 00010", "5": "11111 10000 11110 00001 00001 10001 01110",
          "6": "00110 01000 10000 11110 10001 10001 01110", "7": "11111 00001 00010 00100 01000 01000 01000", "8": "01110 10001 10001 01110 10001 10001 01110",
          "9": "01110 10001 10001 01111 00001 00010 01100", "-": "000 000 000 111 000 000 000", "°": "111 101 111 000 000 000 000", "+": "000 000 010 111 010 000 000"}
GLASS = ["..###..", ".#...#.", ".#...#.", ".#...#.", ".#...#.", ".#...#.", ".#...#.", ".#...#.", ".#...#.", "#.....#", "#.....#", "#.....#", ".#####."]
ARROW = ["...#...", "..###..", ".##.##.", "##...##"]


def color(degrees):
    before = HEAT[0]
    for point in HEAT:
        if degrees <= point[0]:
            share = 0 if point is before else (degrees - before[0]) / (point[0] - before[0])
            return tuple(round((before[1] >> s & 255) + ((point[1] >> s & 255) - (before[1] >> s & 255)) * share) for s in (16, 8, 0))
        before = point
    return tuple(before[1] >> s & 255 for s in (16, 8, 0))


class Track:
    def __init__(self, path):
        lines = path.read_text(encoding="utf8").splitlines()
        self.origin = tuple(int(v) for v in lines[0].split())
        self.rows = []
        for line in lines[1:]:
            parts = line.split()
            cells = {tuple(int(v) for v in cell.split(":")[:2]): float(cell.split(":")[2]) for cell in parts[6:]}
            self.rows.append(([float(v) for v in parts[:6]], cells))

    def degrees(self, i):
        """Evened out over half a second: the thermometer has some weight."""
        near = [row[0][5] for row in self.rows[max(0, i - 12):i + 1]]
        return sum(near) / len(near)

    def on_screen(self, i, place, size):
        """Where a place of the homestead (east, up, north) is in the picture, and how large a block is there."""
        x, y, z, yaw, pitch, _ = self.rows[i][0]
        dx, dy, dz = self.origin[0] + place[0] - x, self.origin[1] + place[1] - y, self.origin[2] + 1 - place[2] - z
        a, b = math.radians(yaw), math.radians(pitch)
        ahead = -math.sin(a) * dx + math.cos(a) * dz
        right = -math.cos(a) * dx - math.sin(a) * dz
        depth = ahead * math.cos(b) - dy * math.sin(b)
        up = ahead * math.sin(b) + dy * math.cos(b)
        if depth < 0.1:
            return None
        scale = size[1] / 2 / math.tan(math.radians(FOV / 2)) / depth
        return size[0] / 2 + right * scale, size[1] / 2 - up * scale, scale


def bitmap(rows, ink, outline=None):
    """A small drawing, one pixel of it one pixel here, with a line around it."""
    image = Image.new("RGBA", (len(rows[0]) + 2, len(rows) + 2))
    spots = [(x + 1, y + 1) for y, row in enumerate(rows) for x, bit in enumerate(row) if bit in "#1"]
    if outline:
        for x, y in spots:
            for dx in (-1, 0, 1):
                for dy in (-1, 0, 1):
                    image.putpixel((x + dx, y + dy), outline + (255,))
    for spot in spots:
        image.putpixel(spot, ink + (255,))
    return image


def paste(image, drawing, x, y, scale, alpha=1.0):
    drawing = drawing.resize((drawing.width * scale, drawing.height * scale), Image.NEAREST)
    if alpha < 1:
        drawing.putalpha(drawing.getchannel("A").point(lambda a: round(a * max(0, alpha))))
    layer = Image.new("RGBA", image.size)
    layer.paste(drawing, (round(x), round(y)))
    image.alpha_composite(layer)


def thermometer(image, degrees, alpha=1.0):
    value = f"{round(degrees)}°".replace("-0°", "0°")
    ink = color(degrees)
    panel = Image.new("RGBA", (47, 21))
    draw = ImageDraw.Draw(panel)
    draw.rectangle((1, 0, 45, 20), fill=DARK + (235,))
    draw.rectangle((0, 1, 46, 19), fill=DARK + (235,))
    draw.rectangle((2, 2, 44, 18), fill=PANEL + (235,))
    draw.rectangle((2, 16, 44, 18), fill=(35, 48, 92, 235))
    glass = bitmap(GLASS, LIGHT)
    panel.alpha_composite(glass, (4, 3))
    draw.rectangle((7, 5, 9, 12), fill=DARK)
    draw.rectangle((6, 13, 10, 15), fill=ink)
    height = round(8 * min(1, max(0, (degrees + 20) / 60)))
    if height:
        draw.rectangle((7, 13 - height, 9, 13), fill=ink)
    x = 17
    for sign in value:
        glyph = bitmap(DIGITS[sign].split(), ink, DARK)
        panel.alpha_composite(glyph, (x, 6 if sign != "°" else 5))
        x += glyph.width - 1
    scale = max(1, image.width // 240)
    paste(image, panel, 5 * scale, 5 * scale, scale, alpha)


def warmth(image, track, i, alpha):
    """The air of the room in the colors of its warmth, in quarters of blocks. The camera looks straight at it."""
    cells = track.rows[i][1]
    if not cells or alpha <= 0:
        return
    west, east = min(c[0] for c in cells), max(c[0] for c in cells)
    top = max(c[1] for c in cells)
    small = Image.new("F", (east - west + 1, top + 1))
    for y in range(small.height):
        for x in range(small.width):
            # Furniture has no air of its own: it takes the color of the air next to it.
            near = min(cells, key=lambda c: (c[0] - west - x) ** 2 + (top - c[1] - y) ** 2)
            small.putpixel((x, y), cells[near])
    fine = small.resize((small.width * 4, small.height * 4), Image.BICUBIC)
    drawing = Image.new("RGBA", fine.size)
    for y in range(fine.height):
        for x in range(fine.width):
            degrees = fine.getpixel((x, y))
            # Cold air is only tinted, warm air shines.
            strength = 0.2 + 0.24 * min(1, max(0, (degrees - 2) / 22))
            drawing.putpixel((x, y), color(degrees) + (round(255 * strength * alpha),))
    left = track.on_screen(i, (west, top + 1, 0.5), image.size)
    right = track.on_screen(i, (east + 1, 0, 0.5), image.size)
    box = [round(v) for v in (left[0], left[1], right[0], right[1])]
    layer = Image.new("RGBA", image.size)
    layer.paste(drawing.resize((box[2] - box[0], box[3] - box[1]), Image.NEAREST), box[:2])
    image.alpha_composite(layer)


def arrows(image, track, i, places, way, alpha=1.0):
    """Arrows that run up (1) or down (-1) along columns: places are (east, from, to, north)."""
    drawing = bitmap(ARROW if way > 0 else ARROW[::-1], LIGHT, DARK)
    for column, (east, low, high, north) in enumerate(places):
        length = high - low
        for step in range(max(1, round(length / 1.6))):
            part = (i / 30 * 1.3 / length + step / max(1, round(length / 1.6)) + column * 0.37) % 1
            spot = track.on_screen(i, (east + 0.5, low + length * (part if way > 0 else 1 - part), north + 0.5), image.size)
            if spot:
                scale = max(1, round(spot[2] * 0.9 / drawing.width))
                paste(image, drawing, spot[0] - drawing.width * scale / 2, spot[1] - drawing.height * scale / 2, scale, alpha * min(1, 5 * part, 5 * (1 - part)))
