"""Detect heads-up overlays on the call screen. Run without arguments to replay CI fixtures."""
from pathlib import Path
import sys
from PIL import Image


def covered(path):
    with Image.open(path) as source:
        image = source.convert("RGB")

    def sample(x, y):
        return image.getpixel((round(image.width * x / 1080), round(image.height * y / 2340)))

    ground = sample(60, 1500)
    return [(x, y) for x in (62, 1018) for y in (200, 260)
            if max(abs(a - b) for a, b in zip(sample(x, y), ground)) > 6]


if __name__ == "__main__":
    if len(sys.argv) == 2:
        bad = covered(sys.argv[1])
        if bad:
            sys.exit(f"Top edge differs from the call background at {bad}")
    else:
        root = Path(__file__).resolve().parents[1] / "docs/screenshots/device"
        clear = ["10-home-incoming", "10c-back", "11-active", "20-second",
                 "25-second-away", "15-over-an-app", "16-inside", "30-dark-incoming"]
        fixtures = {root / "calls" / f"{name}.webp": False for name in clear}
        fixtures[root / "calls-locked/50-locked-incoming.webp"] = False
        for name in ("10b-left", "17-refused"):
            fixtures[root / "calls" / f"{name}.webp"] = True
        for path, expected in fixtures.items():
            if bool(covered(path)) != expected:
                sys.exit(f"Unexpected overlay result for {path}")
        print(f"{len(fixtures)} overlay fixtures passed")
