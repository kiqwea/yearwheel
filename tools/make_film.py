"""Puts the frames of the short film together (needs Pillow and ffmpeg).

First: tools/film.ps1 shoots the frames into build/film/draft or build/film/final.
Then, from the project folder: python tools/make_film.py draft|final [film] [clips] [sheet]
film: the whole film as mp4 and as an animated WebP for the README. clips: short loops of single mechanics.
sheet: a few frames of every take side by side, to look a shoot over.
"""
import subprocess
import sys
from pathlib import Path

from PIL import Image

import film_drawings as drawn

FPS = 30
# Pictures of a day in the thaw and how many of them two days share, as DAY_TICKS and DAY_BLEND in FilmScene.
DAY, BLEND, DAYS = 12, 9, 12
# Shots are cut hard, as in the story one thing follows from another; only time that has passed is faded.
FADE = 8
FADED = {"02", "09", "17", "12", "14"}
# Shot, first picture, last picture (None: to the end), every which one.
CUT = [("01", 0, None, 1), ("02", 6, 54, 1), ("03", 0, None, 1), ("04", 10, 70, 1), ("05", 26, None, 1), ("06", 0, 76, 1), ("18", 0, 62, 1),
       ("07", 0, 45, 1), ("19", 0, None, 2), ("09", 0, 42, 1), ("16", 0, 45, 1), ("17", 0, 78, 1), ("10", 0, None, 1), ("11", 0, 108, 1),
       ("12", 0, 36, 1), ("08", 0, None, 2), ("13", 0, None, 1), ("14", 0, 72, 1), ("15", 0, None, 1)]
# Shots without the thermometer: too short, or it would tell nothing.
BARE = {"02", "07", "12"}
CLIPS = {"film-home": [("04", 0, None, 1), ("05", 0, None, 1), ("06", 0, None, 1), ("07", 0, None, 1), ("19", 0, None, 1), ("08", 0, None, 1)],
         "film-storm": [("03", 0, None, 1), ("10", 0, None, 1), ("11", 0, None, 1), ("12", 0, None, 1), ("13", 0, None, 1), ("14", 0, None, 1)]}
# One pixel of the drawing is one here; tools/film_logo.py makes it.
LOGO = Path("src/gametest/film/logo.png")


class Take:
    """Frames of a take by number; the days of the thaw are faded into each other."""

    def __init__(self, folder, name):
        self.files = sorted((folder / name).glob("[0-9]*.png"))
        self.name = name
        self.thaw = name == "15"
        track = folder / name / "track.txt"
        self.track = drawn.Track(track) if track.exists() else None
        self.length = len(self.files) - (DAYS - 1) * BLEND if self.thaw else len(self.files)

    def number(self, i):
        """Which of the pictures on the disk this one is, for the thaw the later of two."""
        if not self.thaw:
            return i
        day = min(i // DAY, DAYS - 1)
        return day * (DAY + BLEND) + i - day * DAY

    def drawing(self, i, image):
        """What the drawings add to a picture."""
        if not self.track:
            return image
        image = image.convert("RGBA")
        n = self.number(i)
        if self.name == "19":
            drawn.warmth(image, self.track, n, min(1, i / 15))
            drawn.arrows(image, self.track, n, [(7, 3, 9.5, 5)], 1, min(1, (i - 50) / 15) if i > 50 else 0)
        if self.name == "10":
            drawn.arrows(image, self.track, n, [(u, 3, 4.6, v) for u in (-10, -8) for v in (5, 7)], -1, min(1, i / 8, max(0, (48 - i) / 10)))
        if self.name not in BARE:
            drawn.thermometer(image, self.track.degrees(n))
        return image.convert("RGB")

    def __getitem__(self, i):
        if not self.thaw:
            return Image.open(self.files[i]).convert("RGB")
        day = min(i // DAY, DAYS - 1)
        inside = i - day * DAY
        now = Image.open(self.files[day * (DAY + BLEND) + inside]).convert("RGB")
        if day and inside < BLEND:
            before = Image.open(self.files[(day - 1) * (DAY + BLEND) + DAY + inside]).convert("RGB")
            now = Image.blend(before, now, (inside + 1) / (BLEND + 1))
        return now


def pictures(folder, cut, size, fade=0, logo=False):
    """All frames of a cut in their order. Takes run into each other over `fade` frames."""
    tail = []
    for part, (name, first, last, step) in enumerate(cut):
        melt = fade if name in FADED else 0
        take = Take(folder, name)
        numbers = list(range(first, min(last or take.length, take.length), step))
        final = part == len(cut) - 1
        held = []
        for place, i in enumerate(numbers):
            image = take.drawing(i, take[i].resize(size, Image.LANCZOS))
            if place < len(tail):
                image = Image.blend(tail[place], image, (place + 1) / (len(tail) + 1))
            if logo and final:
                image = with_logo(image, (place - len(numbers) + 50) / 15)
            if not final and place >= len(numbers) - melt:
                held.append(image)
            else:
                yield image
        tail = held


def with_logo(image, shown):
    if shown <= 0 or not LOGO.exists():
        return image
    logo = Image.open(LOGO).convert("RGBA")
    scale = max(1, image.width * 3 // 5 // logo.width)
    logo = logo.resize((logo.width * scale, logo.height * scale), Image.NEAREST)
    logo.putalpha(logo.getchannel("A").point(lambda a: int(a * min(1, shown))))
    image = image.convert("RGBA")
    image.alpha_composite(logo, ((image.width - logo.width) // 2, image.height // 6))
    return image.convert("RGB")


def video(images, size, path, crf):
    run = subprocess.Popen(["ffmpeg", "-y", "-v", "error", "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", f"{size[0]}x{size[1]}", "-r", str(FPS), "-i", "-",
                            "-c:v", "libx264", "-preset", "slow", "-crf", str(crf), "-pix_fmt", "yuv420p", "-movflags", "+faststart", "-threads", "2", str(path)],
                           stdin=subprocess.PIPE)
    count = 0
    for image in images:
        run.stdin.write(image.tobytes())
        count += 1
    run.stdin.close()
    if run.wait():
        raise SystemExit("ffmpeg failed")
    print(path, f"{count / FPS:.1f} s,", path.stat().st_size // 1024, "KB")


def webp(source, path, width, fps, quality):
    subprocess.run(["ffmpeg", "-y", "-v", "error", "-i", str(source), "-vf", f"fps={fps},scale={width}:-2:flags=lanczos", "-c:v", "libwebp_anim",
                    "-quality", str(quality), "-compression_level", "4", "-loop", "0", "-threads", "2", str(path)], check=True)
    print(path, path.stat().st_size // 1024, "KB")


def sheet(folder, out):
    for take in sorted(p.name for p in folder.iterdir() if p.is_dir()):
        frames = Take(folder, take)
        if not frames.length:
            continue
        page = Image.new("RGB", (4 * 480, 3 * 270))
        for n in range(12):
            page.paste(frames.drawing(n * (frames.length - 1) // 11, frames[n * (frames.length - 1) // 11]).resize((480, 270)), (n % 4 * 480, n // 4 * 270))
        page.save(out / f"sheet-{take}.jpg", quality=88)
        print(take, frames.length, "pictures")


def main():
    kind = sys.argv[1] if len(sys.argv) > 1 else "draft"
    folder = Path("build/film") / kind
    out = Path("build/film") / f"{kind}-out"
    out.mkdir(parents=True, exist_ok=True)
    wanted = sys.argv[2:] or ["film", "clips"]
    size = (960, 540) if kind == "draft" else (1920, 1080)
    if "sheet" in wanted:
        sheet(folder, out)
    if "film" in wanted:
        video(pictures(folder, CUT, size, FADE, True), size, out / "film.mp4", 24)
        webp(out / "film.mp4", out / "film.webp", 640, 12, 50)
    if "clips" in wanted:
        for name, cut in CLIPS.items():
            video(pictures(folder, cut, size, FADE), size, out / f"{name}.mp4", 14)
            webp(out / f"{name}.mp4", out / f"{name}.webp", 640, 15, 70)


if __name__ == "__main__":
    main()
