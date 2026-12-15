#!/usr/bin/env python3
"""Prognos Labs launcher icon, v1.1.54 sample approved by Daniel.

Black field, lime question P mark, cream dot, no words. The P stem
stops short and the cream dot sits under it, so the mark reads as a
P and as a question mark at once. Regenerates every density plus the
adaptive foreground PNGs. The adaptive vector foreground lives in
res/drawable/ic_launcher_foreground.xml and mirrors this geometry.
"""
from PIL import Image, ImageDraw
import math
import os

BLACK = (11, 11, 11, 255)
LIME = (200, 245, 66, 255)
CREAM = (247, 232, 195, 255)
RES = os.path.join(os.path.dirname(__file__), "app/src/main/res")
SS = 4  # supersampling


def draw_mark(draw, size, scale=1.0):
    """Draw the mark centred on a square canvas of the given size."""
    u = size / 108.0 * scale
    cx = size / 2.0
    cy = size / 2.0
    # Geometry in the 108 unit adaptive icon space, centred on 51,51.
    def x(v):
        return cx + (v - 51) * u

    def y(v):
        return cy + (v - 51) * u

    w = 12 * u
    # Stem of the P.
    draw.line([(x(34), y(24)), (x(34), y(68))], fill=LIME, width=int(w))
    draw.ellipse([x(34) - w / 2, y(24) - w / 2, x(34) + w / 2, y(24) + w / 2], fill=LIME)
    draw.ellipse([x(34) - w / 2, y(68) - w / 2, x(34) + w / 2, y(68) + w / 2], fill=LIME)
    # Bowl of the P: straight joins to the stem and a semicircular arc,
    # matching the vector foreground path. Pillow draws arc width
    # inwards from the bounding box, hence the outer box here.
    draw.line([(x(34), y(30)), (x(56), y(30))], fill=LIME, width=int(w))
    draw.line([(x(34), y(54)), (x(56), y(54))], fill=LIME, width=int(w))
    draw.arc([x(38), y(24), x(74), y(60)], start=-90, end=90, fill=LIME, width=int(w))
    # Cream question dot under the stem.
    r = 6 * u
    draw.ellipse([x(34) - r, y(80) - r, x(34) + r, y(80) + r], fill=CREAM)


def render(size, kind):
    big = size * SS
    if kind == "foreground":
        img = Image.new("RGBA", (big, big), (0, 0, 0, 0))
        draw_mark(ImageDraw.Draw(img), big, scale=1.0)
    elif kind == "round":
        img = Image.new("RGBA", (big, big), (0, 0, 0, 0))
        d = ImageDraw.Draw(img)
        d.ellipse([0, 0, big - 1, big - 1], fill=BLACK)
        draw_mark(d, big, scale=1.12)
    else:
        img = Image.new("RGBA", (big, big), BLACK)
        draw_mark(ImageDraw.Draw(img), big, scale=1.18)
    return img.resize((size, size), Image.LANCZOS)


DENSITIES = {
    "mdpi": (48, 108),
    "hdpi": (72, 162),
    "xhdpi": (96, 216),
    "xxhdpi": (144, 324),
    "xxxhdpi": (192, 432),
}


def main():
    for density, (legacy, foreground) in DENSITIES.items():
        folder = os.path.join(RES, "mipmap-" + density)
        os.makedirs(folder, exist_ok=True)
        render(legacy, "square").save(os.path.join(folder, "ic_launcher.png"))
        render(legacy, "round").save(os.path.join(folder, "ic_launcher_round.png"))
        render(foreground, "foreground").save(
            os.path.join(folder, "ic_launcher_foreground.png")
        )
        print(density, legacy, foreground)
    preview = render(512, "square")
    preview.convert("RGB").save("/tmp/prognos-icon-preview.png")
    print("preview: /tmp/prognos-icon-preview.png")


if __name__ == "__main__":
    main()
