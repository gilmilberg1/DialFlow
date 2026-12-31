"""How much of a round call button differs between two captures, in percent of its inside. Usage: check-liquid.py a.png b.png x y"""
import sys
from PIL import Image

a, b = (Image.open(p).convert("RGB") for p in sys.argv[1:3])
x, y = (int(v) for v in sys.argv[3:5])
r = 52
inside = [(x + i, y + j) for i in range(-r, r + 1) for j in range(-r, r + 1) if i * i + j * j <= r * r]
changed = sum(max(abs(p - q) for p, q in zip(a.getpixel(s), b.getpixel(s))) > 8 for s in inside)
print(f"{100 * changed / len(inside):.2f}")
