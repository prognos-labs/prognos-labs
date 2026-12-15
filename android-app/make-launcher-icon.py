#!/usr/bin/env python3
"""Prognos Labs launcher icon, v1.1.54 gate fix.

Uses the exact pixels of the existing app drawable
prognos_logo.png: the black question P mark with its short lower
stem and the dot to the right of the stem. Nothing is redrawn. The
white ground of the logo file becomes transparency through a
luminance mask, and the mark is composited on the lime field
#C8F542 for launcher and round icons. Adaptive foregrounds are the
same mark on transparency over the lime adaptive background.
"""
from PIL import Image, ImageDraw
import os

LIME = (200, 245, 66, 255)  # C8F542

# v1.1.55 icon size fix: exact logo smaller, safe-zone padding on the
# lime field. Mark height is 42% of every canvas (legacy launcher, round
# and adaptive foreground, all densities), centred, so neither a circular
# nor a squircle launcher mask can crop the mark.
MARK_HEIGHT_FRACTION = 0.42
BLACK = (17, 17, 17, 255)  # the mark colour in prognos_logo.png
HERE = os.path.dirname(os.path.abspath(__file__))
RES = os.path.join(HERE, "app/src/main/res")
LOGO = os.path.join(RES, "drawable/prognos_logo.png")


def logo_mark():
    """Exact logo mark as RGBA, cropped to the dark pixels."""
    logo = Image.open(LOGO).convert("L")
    # White ground to transparent, black mark to opaque, keeping the
    # original antialiased edges.
    mask = logo.point(lambda v: max(0, min(255, round((255 - v) * 255 / (255 - 17)))))
    bbox = mask.point(lambda v: 255 if v > 128 else 0).getbbox()
    mark = Image.new("RGBA", logo.size, BLACK)
    mark.putalpha(mask)
    return mark.crop(bbox)


MARK = logo_mark()


def render(size, kind):
    if kind == "foreground":
        img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
        target_h = round(size * MARK_HEIGHT_FRACTION)
    elif kind == "round":
        img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
        ImageDraw.Draw(img).ellipse([0, 0, size - 1, size - 1], fill=LIME)
        target_h = round(size * MARK_HEIGHT_FRACTION)
    else:
        img = Image.new("RGBA", (size, size), LIME)
        target_h = round(size * MARK_HEIGHT_FRACTION)
    scale = target_h / MARK.height
    target_w = round(MARK.width * scale)
    resized = MARK.resize((target_w, target_h), Image.LANCZOS)
    img.alpha_composite(resized, ((size - target_w) // 2, (size - target_h) // 2))
    return img


DENSITIES = {
    "mdpi": (48, 108),
    "hdpi": (72, 162),
    "xhdpi": (96, 216),
    "xxhdpi": (144, 324),
    "xxxhdpi": (192, 432),
}


def main():
    print("logo mark crop", MARK.size)
    for density, (legacy, foreground) in DENSITIES.items():
        folder = os.path.join(RES, "mipmap-" + density)
        os.makedirs(folder, exist_ok=True)
        render(legacy, "square").save(os.path.join(folder, "ic_launcher.png"))
        render(legacy, "round").save(os.path.join(folder, "ic_launcher_round.png"))
        render(foreground, "foreground").save(
            os.path.join(folder, "ic_launcher_foreground.png")
        )
        print(density, legacy, foreground)
    render(512, "square").convert("RGB").save("/tmp/prognos-icon-preview.png")
    print("preview: /tmp/prognos-icon-preview.png")


if __name__ == "__main__":
    main()
