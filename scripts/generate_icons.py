#!/usr/bin/env python3
"""Generates Vyl launcher/store icons with Pillow.

Run:  python scripts/generate_icons.py
Writes PNG icons into app/src/main/res/mipmap-*/ and assets/icon-512.png.
The adaptive-icon vector (res/drawable/ic_launcher_*.xml) remains the
primary launcher icon on Android 8+; these PNGs cover older launchers,
the round icon, and store listings.
"""

from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent.parent
SIZE = 1024

TEAL = (15, 118, 110)
WHITE = (255, 255, 255)


def draw_icon(size):
    img = Image.new("RGBA", (size, size), TEAL + (255,))
    d = ImageDraw.Draw(img)
    s = size

    # Speech bubble
    d.rounded_rectangle(
        [s * 0.24, s * 0.26, s * 0.76, s * 0.60],
        radius=s * 0.10,
        fill=WHITE,
    )
    # Tail
    d.polygon(
        [(s * 0.35, s * 0.57), (s * 0.29, s * 0.72), (s * 0.47, s * 0.60)],
        fill=WHITE,
    )
    # Check mark
    width = max(4, int(s * 0.065))
    pts = [(s * 0.33, s * 0.42), (s * 0.45, s * 0.52), (s * 0.68, s * 0.32)]
    d.line(pts, fill=TEAL, width=width, joint="curve")
    r = width / 2
    for x, y in (pts[0], pts[-1]):
        d.ellipse([x - r, y - r, x + r, y + r], fill=TEAL)
    return img


def save(img, path):
    path.parent.mkdir(parents=True, exist_ok=True)
    img.save(path)
    print("wrote", path)


def main():
    master = draw_icon(SIZE)
    save(master.resize((512, 512), Image.LANCZOS), ROOT / "assets" / "icon-512.png")

    densities = {
        "mipmap-mdpi": 48,
        "mipmap-hdpi": 72,
        "mipmap-xhdpi": 96,
        "mipmap-xxhdpi": 144,
        "mipmap-xxxhdpi": 192,
    }
    for folder, px in densities.items():
        icon = master.resize((px, px), Image.LANCZOS)
        save(icon, ROOT / "app/src/main/res" / folder / "ic_launcher.png")
        # Round icon: same artwork with a circular alpha mask.
        mask = Image.new("L", (px, px), 0)
        ImageDraw.Draw(mask).ellipse([0, 0, px, px], fill=255)
        round_icon = Image.new("RGBA", (px, px), (0, 0, 0, 0))
        round_icon.paste(icon, (0, 0), mask)
        save(round_icon, ROOT / "app/src/main/res" / folder / "ic_launcher_round.png")


if __name__ == "__main__":
    main()
