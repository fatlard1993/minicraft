#!/usr/bin/env python3
"""Generate Minicraft's mod menu icon: one block holding a whole build.

A cottage with a garden and a tree, built of cells twelve to a side, stands inside the edges of one
block, drawn the way the workshop marks its box: what the mod does, a full-size build in a single
block, at a glance. Every cell is its block's vanilla texture shrunk to the cell, as a placed
miniature draws it, so the build reads as made of cells rather than as a model.

Seen three-quarter from above like a Minecraft inventory block, with a depth buffer; faces lit top,
left and right like the game's own block icons, and a dark rim keeps the silhouette when the mod
menu draws it at 32px. The renderer follows Better Trees' icon.

Pure stdlib (generate_textures' PNG reader and writer), deterministic: re-running produces
identical bytes. Source pixels come straight out of the vanilla jar.

Usage: python3 generate_icon.py [path/to/minecraft.jar]
"""

import os

from generate_textures import HERE, shade, vanilla, write_png

OUT = os.path.join(HERE, "src/main/resources/assets/minicraft-justfatlard/icon.png")

SIZE = 128
CLEAR = (0, 0, 0, 0)
RIM = (0x16, 0x17, 0x1C, 0xFF)
EDGE_LINE = (0xF4, 0xF1, 0xE6, 0xFF)   # the box's edges, as the workshop marks them
TOP, LEFT, RIGHT = 1.0, 0.8, 0.58
N = 12                                 # cells to a side
C = 5                                  # one cell, in icon pixels
BLOCK = N * C
GRASS = (0x91, 0xBD, 0x59)
FOLIAGE = (0x59, 0xC8, 0x22)


def shrunk(pixels):
    """A 16px texture shrunk to a cell, C pixels to a side, each the mean of the patch it covers:
    a block cut into cells shows its whole texture in each."""
    k = len(pixels) // C
    out = []
    for v in range(C):
        row = []
        for u in range(C):
            patch = [pixels[v * k + j][u * k + i] for j in range(k) for i in range(k)]
            solid = [p for p in patch if p[3]] or patch
            row.append(tuple(sum(p[c] for p in solid) // len(solid) for c in range(3)) + (255,))
        out.append(row)
    return out


def tinted(pixels, rgb):
    return [[(p[0] * rgb[0] // 255, p[1] * rgb[1] // 255, p[2] * rgb[2] // 255, p[3]) for p in row] for row in pixels]


def textures():
    def same(name):
        t = shrunk(vanilla(name))
        return {"top": t, "left": t, "right": t}
    t = {}
    grass_side = shrunk(vanilla("block/grass_block_side.png"))
    t["grass"] = {"top": shrunk(tinted(vanilla("block/grass_block_top.png"), GRASS)), "left": grass_side, "right": grass_side}
    t["path"] = {"top": shrunk(vanilla("block/dirt_path_top.png")), "left": shrunk(vanilla("block/dirt.png")), "right": shrunk(vanilla("block/dirt.png"))}
    t["planks"] = same("block/oak_planks.png")
    t["log"] = {"top": shrunk(vanilla("block/oak_log_top.png")), "left": shrunk(vanilla("block/oak_log.png")), "right": shrunk(vanilla("block/oak_log.png"))}
    t["cobble"] = same("block/cobblestone.png")
    t["bricks"] = same("block/bricks.png")
    t["roof"] = same("block/bricks.png")
    t["door"] = same("block/spruce_planks.png")
    glass = shrunk(vanilla("block/light_blue_stained_glass.png"))
    t["glass"] = {"top": glass, "left": glass, "right": glass}
    t["leaves"] = {k: tinted(v, FOLIAGE) for k, v in same("block/oak_leaves.png").items()}
    t["flower"] = same("block/red_wool.png")
    t["yellow"] = same("block/yellow_wool.png")
    return t


def build():
    """Every cell of the build, (x, y, z) -> its material; x runs down to the right, z down to the
    left, y up, so the faces seen are +x (right), +z (left) and the tops."""
    cells = {}
    for x in range(N):
        for z in range(N):
            cells[(x, 0, z)] = "grass"
    # The house: walls 7 by 6 on a cobble footing, logs at the corners, a gable roof along x.
    x0, x1, z0, z1 = 1, 8, 2, 8
    for x in range(x0, x1):
        for z in range(z0, z1):
            cells[(x, 1, z)] = "cobble"
            if x in (x0, x1 - 1) or z in (z0, z1 - 1):
                for y in range(2, 6):
                    corner = x in (x0, x1 - 1) and z in (z0, z1 - 1)
                    cells[(x, y, z)] = "log" if corner else "planks"
    for z in (z1 - 1,):                       # the front: a door and two windows
        cells[(4, 2, z)] = cells[(4, 3, z)] = "door"
        cells[(2, 3, z)] = cells[(6, 3, z)] = cells[(2, 4, z)] = cells[(6, 4, z)] = "glass"
    for z in (4, 5):                          # a side window
        cells[(x1 - 1, 3, z)] = cells[(x1 - 1, 4, z)] = "glass"
    for layer, (za, zb) in enumerate(((z0 - 1, z1 + 1), (z0, z1), (z0 + 1, z1 - 1))):
        y = 6 + layer
        for x in range(x0 - 1, x1 + 1):
            for z in range(za, zb):
                if z in (za, zb - 1) or layer == 2:
                    cells[(x, y, z)] = "roof"
                elif x in (x0, x1 - 1):
                    cells[(x, y, z)] = "planks"   # the gable ends
    for y in range(6, 10):
        cells[(2, y, 3)] = "cobble"             # the chimney
    # A path from the door, and flowers either side of it.
    for z in range(z1, N):
        cells[(4, 0, z)] = "path"
    cells[(2, 1, 10)] = "flower"
    cells[(6, 1, 9)] = "yellow"
    cells[(6, 1, 11)] = "flower"
    # A tree in the back right corner.
    for y in range(1, 5):
        cells[(10, y, 2)] = "log"
    for y, r in ((4, 1), (5, 1), (6, 0)):
        for x in range(10 - r - (y < 6), 10 + r + 1 + (y < 6)):
            for z in range(2 - r - (y < 6), 2 + r + 1 + (y < 6)):
                if 0 <= x < N and 0 <= z < N and (x, y, z) not in cells:
                    if abs(x - 10) + abs(z - 2) <= r + 1 + (y < 6) - (y == 5):
                        cells[(x, y, z)] = "leaves"
    return cells


class Canvas:
    """A 128px square in the isometric view of an inventory block: one world unit to a screen
    pixel, a depth buffer sorting what hides what (after Better Trees' icon)."""

    def __init__(self, ox, oy):
        self.ox, self.oy = ox, oy
        self.px = [[CLEAR] * SIZE for _ in range(SIZE)]
        self.depth = [[None] * SIZE for _ in range(SIZE)]

    def put(self, sx, sy, d, colour):
        if 0 <= sx < SIZE and 0 <= sy < SIZE and colour[3]:
            if self.depth[sy][sx] is None or d >= self.depth[sy][sx]:
                self.depth[sy][sx] = d
                self.px[sy][sx] = colour

    def box(self, x0, y0, z0, w, h, d, tex, faces=("top", "left", "right")):
        x1, y1, z1 = x0 + w, y0 + h, z0 + d
        xs = [x - z for x in (x0, x1) for z in (z0, z1)]
        ys = [(x + z) / 2 - y for x in (x0, x1) for z in (z0, z1) for y in (y0, y1)]
        for sy in range(int(min(ys)) + self.oy - 1, int(max(ys)) + self.oy + 2):
            for sx in range(int(min(xs)) + self.ox - 1, int(max(xs)) + self.ox + 1):
                X = sx - self.ox + 0.5
                Y = sy - self.oy + 0.5
                s = 2 * (Y + y1)
                x, z = (s + X) / 2, (s - X) / 2
                if "top" in faces and x0 <= x < x1 and z0 <= z < z1:
                    self.face(sx, sy, x + y1 + z, tex["top"], int(x), int(z), TOP)
                    continue
                z = x1 - X
                y = (x1 + z) / 2 - Y
                if "right" in faces and z0 <= z < z1 and y0 <= y < y1:
                    self.face(sx, sy, x1 + y + z, tex["right"], -int(z) - 1, -int(y) - 1, RIGHT)
                    continue
                x = X + z1
                y = (x + z1) / 2 - Y
                if "left" in faces and x0 <= x < x1 and y0 <= y < y1:
                    self.face(sx, sy, x + y + z1, tex["left"], int(x), -int(y) - 1, LEFT)

    def face(self, sx, sy, d, tex, u, v, light):
        self.put(sx, sy, d, shade(tex[v % len(tex)][u % len(tex[0])], light))

    def line(self, a, b, colour):
        """An edge of the block, from world point a to b, kept behind what stands in front of it."""
        steps = int(max(abs(b[i] - a[i]) for i in range(3))) * 2
        for i in range(steps + 1):
            t = i / steps
            x, y, z = (a[k] + (b[k] - a[k]) * t for k in range(3))
            sx = int(round(x - z)) + self.ox
            sy = int(round((x + z) / 2 - y)) + self.oy
            for dx in (0, -1):
                self.put(sx + dx, sy, x + y + z + 0.5, colour)

    def rimmed(self):
        out = [row[:] for row in self.px]
        for y in range(SIZE):
            for x in range(SIZE):
                if self.depth[y][x] is not None:
                    continue
                if any(0 <= y + dy < SIZE and 0 <= x + dx < SIZE and self.depth[y + dy][x + dx] is not None
                       for dy, dx in ((-1, 0), (1, 0), (0, -1), (0, 1))):
                    out[y][x] = RIM
        return out


def main():
    tex = textures()
    cells = build()
    canvas = Canvas(SIZE // 2, SIZE // 2)
    for (x, y, z), name in sorted(cells.items()):
        faces = tuple(f for f, n in (("top", (x, y + 1, z)), ("right", (x + 1, y, z)), ("left", (x, y, z + 1))) if n not in cells)
        if faces:
            canvas.box(x * C, y * C, z * C, C, C, C, tex[name], faces)
    B = BLOCK
    corners = [(x, y, z) for x in (0, B) for y in (0, B) for z in (0, B)]
    for a in corners:
        for b in corners:
            if a < b and sum(a[i] != b[i] for i in range(3)) == 1:
                canvas.line(a, b, EDGE_LINE)
    write_png(OUT, canvas.rimmed())


if __name__ == "__main__":
    main()
