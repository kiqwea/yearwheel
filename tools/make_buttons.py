"""Draws the download buttons of the README pages into docs/images. Run from the project folder: python tools/make_buttons.py"""
from pathlib import Path

OUT = Path("docs/images")
SEASONS = ("#7cc05a", "#3f9b3f", "#e08a2c", "#a9d4f2")
FONT = "-apple-system, 'Segoe UI', 'Noto Sans', Helvetica, Arial, sans-serif"
ARROW = "M-3 -12h6v10h7l-10 11l-10 -11h7z M-12 11h24v4h-24z"


def button(name, width, height, title, note, size, fill, edge, ink):
    strip = "".join(f'<rect x="{width * i / 4:g}" y="{height - 8}" width="{width / 4:g}" height="8" fill="{color}"/>' for i, color in enumerate(SEASONS))
    middle = (height - 8) / 2
    icon = size * 1.7
    center = (width + icon) / 2 + 4
    (OUT / f"{name}.svg").write_text(f'''<svg xmlns="http://www.w3.org/2000/svg" width="{width}" height="{height}" viewBox="0 0 {width} {height}" role="img" aria-label="{title}. {note}">
<clipPath id="c"><rect width="{width}" height="{height}" rx="12"/></clipPath>
<g clip-path="url(#c)"><rect width="{width}" height="{height}" fill="{fill}"/>{strip}</g>
<rect x="1" y="1" width="{width - 2}" height="{height - 2}" rx="11" fill="none" stroke="{edge}" stroke-width="2"/>
<path transform="translate({icon:g} {middle:g}) scale({size / 22:g})" d="{ARROW}" fill="{ink}"/>
<g font-family="{FONT}" fill="{ink}" text-anchor="middle">
<text x="{center:g}" y="{middle + size * 0.08:g}" font-size="{size}" font-weight="700">{title}</text>
<text x="{center:g}" y="{middle + size * 0.95:g}" font-size="{size * 0.54:g}">{note}</text>
</g>
</svg>
''', encoding="utf-8", newline="\n")


for lang, mod, mod_note, pack, pack_note in (
    ("en", "Download the mod", "latest version, one .jar file", "Download the pack", "mod + Fabric API, .mrpack"),
    ("ru", "Скачать мод", "последняя версия, один файл .jar", "Скачать сборку", "мод + Fabric API, .mrpack"),
):
    button(f"download-{lang}", 380, 92, mod, mod_note, 28, "#2f6b34", "#1f4a24", "#ffffff")
    button(f"pack-{lang}", 270, 66, pack, pack_note, 20, "#33404d", "#5b6b7a", "#ffffff")
