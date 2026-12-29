#!/usr/bin/env python3
"""Places reference panels next to device captures at the same width.
Usage: compare.py <directory with device captures> <output directory>   (needs Pillow)
"""
import pathlib
import sys

from PIL import Image, ImageDraw, ImageFont, features

root = pathlib.Path(__file__).resolve().parent.parent / "docs/design"
W, H = 756, 1344
# Always the same moment on both sides, with the same person in the same place.
PANELS = {
    "ring": ("concept/1-orbit.jpg", (0, 0, W, H), "20-concept-ring"),
    "bridge": ("concept/2-drag-bridge.jpg", (0, 0, W, H), "20-concept-up-46"),
    "snap": ("concept/3-snap.jpg", (0, 0, W, H), "20-concept-up-90"),
}
WIDTH = 810


def scaled(image):
    return image.convert("RGB").resize((WIDTH, round(image.height * WIDTH / image.width)), Image.LANCZOS)


shots, out = pathlib.Path(sys.argv[1]), pathlib.Path(sys.argv[2])
out.mkdir(parents=True, exist_ok=True)
font = ImageFont.truetype(str(root.parent.parent / "app/src/main/res/font/noto_hebrew_500.ttf"), 40)
for name, (source, box, shot) in PANELS.items():
    path = next(iter(sorted(shots.rglob(f"{shot}.webp"))), None)
    if path is None:
        print("missing", shot)
        continue
    pair = [scaled(Image.open(root / source).crop(box)), scaled(Image.open(path))]
    sheet = Image.new("RGB", (WIDTH * 2 + 90, max(p.height for p in pair) + 120), "#d9dbd8")
    pen = ImageDraw.Draw(sheet)
    for i, (label, picture) in enumerate(zip(("הציור שלך", "האפליקציה"), pair)):
        x = 30 + i * (WIDTH + 30)
        # Without a shaping engine Pillow writes left to right, so plain Hebrew is reversed by hand.
        pen.text((x + WIDTH / 2, 45), label if features.check("raqm") else label[::-1], fill="black", font=font, anchor="mm")
        sheet.paste(picture, (x, 90))
    sheet.save(out / f"{name}.jpg", quality=88)
    print("wrote", name)
