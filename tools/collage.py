#!/usr/bin/env python3
"""Assemble des captures pour le README : coins arrondis, ombre, fond transparent. Usage : collage.py <sortie.webp> <largeur> <image…>"""
import sys
from PIL import Image, ImageDraw, ImageFilter
out, wide, files = sys.argv[1], int(sys.argv[2]), sys.argv[3:]
shots = [Image.open(f).convert("RGB") for f in files]
shots = [s.resize((wide, round(s.height * wide / s.width)), Image.LANCZOS) for s in shots]
gap, edge, r = wide // 12, wide // 12, 30 if wide > 600 else wide // 13
tall = max(s.height for s in shots)
page = Image.new("RGBA", (len(shots) * (wide + gap) - gap + 2 * edge, tall + 2 * edge), (0, 0, 0, 0))
for i, s in enumerate(shots):
    x = edge + i * (wide + gap)
    mask = Image.new("L", s.size, 0); ImageDraw.Draw(mask).rounded_rectangle((0, 0, s.width - 1, s.height - 1), r, fill=255)
    shade = Image.new("RGBA", page.size, (0, 0, 0, 0)); shade.paste((60, 10, 10, 90), (x, edge + edge // 4), mask); page = Image.alpha_composite(page, shade.filter(ImageFilter.GaussianBlur(edge // 3)))
    page.paste(s, (x, edge), mask)
page.save(out, quality=86, method=6)
