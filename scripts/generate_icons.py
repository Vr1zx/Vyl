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

TEAL = (0, 191, 166)
DEEP = (7, 152, 184)
VIOLET = (109, 93, 246)
WHITE = (255, 255, 255)


def lerp(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))


def gradient(size):
    img = Image.new("RGB", (size, size))
    px = img.load()
    for y in range(size):
        for x in range(size):
            t = (x + y) / (2 * size)
            if t < 0.5:
                px[x, y] = lerp(TEAL, DEEP, t * 2)
            else:
                px[x, y] = lerp(DEEP, VIOLET, (t - 0.5) * 2)
    return img


def draw_icon(size):
    img = gradient(size).convert("RGBA")
    d = ImageDraw.Draw(img)
    s = size
    # Bubble
    bubble = [s * 0.10, s * 0.12, s * 0.90, s * 0.72]
    d.rounded_rectangle(bubble, radius=s * 0.20, fill=WHITE)
    # Tail
    d.polygon(
        [(s * 0.24, s * 0.68), (s * 0.18, s * 0.92), (s * 0.44, s * 0.68)],
        fill=WHITE,
    )
    # V mark
    width = max(4, int(s * 0.085))
    d.line([(s * 0.30, s * 0.30), (s * 0.50, s * 0.56), (s * 0.70, s * 0.30)],
           fill=DEEP, width=width, joint="curve")
    # Voice dots
    r = s * 0.032
    for cx in (0.40, 0.50, 0.60):
        d.ellipse([s * cx - r, s * 0.82 - r, s * cx + r, s * 0.82 + r], fill=WHITE)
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
