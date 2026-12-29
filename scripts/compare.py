#!/usr/bin/env python3
"""Places reference panels next to device captures at the same width.
Usage: compare.py <directory with device captures> <output directory>   (needs Pillow)
"""
import pathlib
import sys

from PIL import Image, ImageDraw

root = pathlib.Path(__file__).resolve().parent.parent / "docs/design"
W, H = 756, 1344
PANELS = {
    "1-orbit": ("concept/1-orbit.jpg", (0, 0, W, H), "02-ring"),
    "2-drag-bridge": ("concept/2-drag-bridge.jpg", (0, 0, W, H), "03-up-48"),
    "3-snap": ("concept/3-snap.jpg", (0, 0, W, H), "03-up-100"),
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
    sheet = Image.new("RGB", (WIDTH * 2 + 60, max(p.height for p in pair) + 60), "#d9dbd8")
    pen = ImageDraw.Draw(sheet)
    for i, (label, picture) in enumerate(zip(("reference", "app on emulator"), pair)):
        x = 20 + i * (WIDTH + 20)
        pen.text((x, 14), label, fill="black", font_size=22)
        sheet.paste(picture, (x, 45))
    sheet.save(out / f"{name}.jpg", quality=88)
    print("wrote", name)
