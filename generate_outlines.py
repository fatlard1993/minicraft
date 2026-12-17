#!/usr/bin/env python3
"""Generate the outlines a sword or spear's box shows: vanilla's own art for it in the hand.

A held item is drawn from its sprite, lying in the middle of its block; a sword's from its 16x16
item sprite, a spear's from its 32x32 in-hand one. A miniature built over the outline, in the
middle slice of its box, is held where and as that sprite is. A dedicated server has no textures,
so the outlines ship with the mod: one file per item, a palette line of the colours in it, then
sixteen rows from the top, '.' for clear and a palette index otherwise. A 32x32 sprite is halved:
a cell is filled when any of its four pixels is, in the colour most of them have.

Deterministic, from the cached vanilla jar as generate_textures.py finds it.

Usage: python3 generate_outlines.py [path/to/minecraft.jar]
"""

import os
from collections import Counter

from generate_textures import vanilla

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "src/main/resources/minicraft-justfatlard/outlines")
MATERIALS = ("wooden", "stone", "copper", "iron", "golden", "diamond", "netherite")
DIGITS = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ"


def outline(pixels):
    factor = len(pixels) // 16
    cells = []
    for y in range(16):
        row = []
        for x in range(16):
            opaque = [pixels[y * factor + j][x * factor + i] for j in range(factor) for i in range(factor)
                      if pixels[y * factor + j][x * factor + i][3] > 0]
            row.append(Counter(px[:3] for px in opaque).most_common(1)[0][0] if opaque else None)
        cells.append(row)
    return cells


def write(name, cells):
    palette = sorted({c for row in cells for c in row if c is not None})
    if len(palette) > len(DIGITS):
        raise SystemExit(f"{name}: {len(palette)} colours, more than one character each can name")
    index = {c: DIGITS[i] for i, c in enumerate(palette)}
    lines = ["palette " + " ".join("%02x%02x%02x" % c for c in palette)]
    lines += ["".join("." if c is None else index[c] for c in row) for row in cells]
    with open(os.path.join(OUT, name + ".txt"), "w") as f:
        f.write("\n".join(lines) + "\n")


def main():
    os.makedirs(OUT, exist_ok=True)
    for material in MATERIALS:
        write(f"{material}_sword", outline(vanilla(f"item/{material}_sword.png")))
        write(f"{material}_spear", outline(vanilla(f"item/{material}_spear_in_hand.png")))


if __name__ == "__main__":
    main()
