#!/usr/bin/env python3
"""Generate the launcher icons and the 320x180 dp TV banner from upstream/assets/icon.png.

    python3 tools/make-launcher-assets.py [--font /path/to/Bold.ttf]

Needs Pillow. The output PNGs are committed, so building the app doesn't need this.
"""
import argparse
import os
from PIL import Image, ImageDraw, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ICON = os.path.join(ROOT, "upstream", "assets", "icon.png")
RES = os.path.join(ROOT, "app", "src", "main", "res")

# legacy launcher icon sizes (TV launchers mostly show the banner instead)
MIPMAPS = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}

# banner: 320x180 dp; TVs are xhdpi (2x), so 640x360 px
BANNER = (640, 360)
TOP_LEFT = (0xC8, 0x5A, 0x5A)      # the icon's gradient ends
BOTTOM_RIGHT = (0x5C, 0x1A, 0x1C)

FONT_CANDIDATES = [
    "/usr/share/fonts/TTF/OpenSans-Bold.ttf",
    "/usr/share/fonts/truetype/open-sans/OpenSans-Bold.ttf",
    "/usr/share/fonts/TTF/DejaVuSans-Bold.ttf",
    "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf",
]


def gradient(size):
    w, h = size
    img = Image.new("RGB", size)
    px = img.load()
    for y in range(h):
        for x in range(w):
            t = (x / (w - 1) + y / (h - 1)) / 2
            px[x, y] = tuple(round(a + (b - a) * t) for a, b in zip(TOP_LEFT, BOTTOM_RIGHT))
    return img


def make_banner(icon, font_path):
    banner = gradient(BANNER).convert("RGBA")
    w, h = BANNER

    # the icon's white glyph only: its rounded square would look like a box on the gradient
    glyph_size = 220
    glyph = icon.resize((glyph_size, glyph_size), Image.LANCZOS)
    r, g, b, a = glyph.split()
    white = Image.eval(Image.merge("RGB", (r, g, b)).convert("L"), lambda v: 255 if v > 200 else round(v * 255 / 200) if v > 160 else 0)
    glyph_mask = Image.composite(white, Image.new("L", glyph.size, 0), a)
    banner.paste(Image.new("RGBA", glyph.size, (255, 255, 255, 255)), (36, (h - glyph_size) // 2), glyph_mask)

    draw = ImageDraw.Draw(banner)
    font = ImageFont.truetype(font_path, 62)
    text = "VacuumTube"
    left, top, right, bottom = draw.textbbox((0, 0), text, font=font)
    x = 36 + glyph_size + 8
    y = (h - (bottom - top)) // 2 - top
    max_width = w - x - 24
    if right - left > max_width:  # fit the text if the font runs wide
        font = ImageFont.truetype(font_path, int(62 * max_width / (right - left)))
        left, top, right, bottom = draw.textbbox((0, 0), text, font=font)
        y = (h - (bottom - top)) // 2 - top
    draw.text((x, y), text, font=font, fill=(255, 255, 255, 255))

    out = os.path.join(RES, "drawable-xhdpi", "banner.png")
    os.makedirs(os.path.dirname(out), exist_ok=True)
    banner.convert("RGB").save(out, optimize=True)
    print("wrote", os.path.relpath(out, ROOT))


def make_icons(icon):
    for density, size in MIPMAPS.items():
        out = os.path.join(RES, f"mipmap-{density}", "ic_launcher.png")
        os.makedirs(os.path.dirname(out), exist_ok=True)
        icon.resize((size, size), Image.LANCZOS).save(out, optimize=True)
        print("wrote", os.path.relpath(out, ROOT))


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--font", help="bold TTF for the banner text")
    args = parser.parse_args()

    font = args.font or next((f for f in FONT_CANDIDATES if os.path.exists(f)), None)
    if not font:
        raise SystemExit("no bold font found; pass --font /path/to/Bold.ttf")

    icon = Image.open(ICON).convert("RGBA")
    make_icons(icon)
    make_banner(icon, font)


if __name__ == "__main__":
    main()
