#!/usr/bin/env python3
"""Places reference panels next to device captures at the same width.
Usage: compare.py <directory with device captures> <output directory>   (needs Pillow)
"""
import pathlib
import sys

from PIL import Image, ImageDraw

root = pathlib.Path(__file__).resolve().parent.parent / "docs/design"
PANELS = {
    "favorites": ("DialFlow_REFERENCE.png", (518, 24, 1020, 993), "01-favorites"),
    "contacts": ("DialFlow_REFERENCE.png", (30, 38, 491, 978), "11-contacts"),
    "lifted": ("DialFlow_REFERENCE.png", (1045, 40, 1505, 975), "02-up-16"),
    "touch": ("GESTURE_REFERENCE.png", (27, 30, 491, 895), "01-favorites"),
    "dragging": ("GESTURE_REFERENCE.png", (535, 30, 1003, 895), "02-up-48"),
    "armed": ("GESTURE_REFERENCE.png", (1047, 30, 1511, 895), "02-up-62"),
}
WIDTH = 540


def scaled(image):
    return image.convert("RGB").resize((WIDTH, round(image.height * WIDTH / image.width)), Image.LANCZOS)


shots, out = pathlib.Path(sys.argv[1]), pathlib.Path(sys.argv[2])
out.mkdir(parents=True, exist_ok=True)
for name, (source, box, shot) in PANELS.items():
    path = next(iter(sorted(shots.rglob(f"{shot}.webp"))), None)
    if path is None:
        print("missing", shot)
        continue
    pair = [scaled(Image.open(root / source).crop(box)), scaled(Image.open(path))]
    sheet = Image.new("RGB", (WIDTH * 2 + 60, max(p.height for p in pair) + 60), "#d8cfc4")
    pen = ImageDraw.Draw(sheet)
    for i, (label, picture) in enumerate(zip(("reference", "app on emulator"), pair)):
        x = 20 + i * (WIDTH + 20)
        pen.text((x, 14), label, fill="black", font_size=22)
        sheet.paste(picture, (x, 45))
    sheet.save(out / f"{name}.jpg", quality=88)
    print("wrote", name)
