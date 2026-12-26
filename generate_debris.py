#!/usr/bin/env python3
"""Writes the models, blockstates and shapes of the debris.

Every piece is a build on one grid, GRID cells to a side, as a miniature cut that fine would be:
whole cells, nothing turned but by quarters, textured as a miniature is (see CARVED). Baked into
plain block models, only the faces that show. The solid ones' shapes are written from the same
cells, to debris_shapes.json, which the mod reads. Textures are vanilla's own.
"""
import json
import pathlib
import random

NAMESPACE = "minicraft-justfatlard"
RESOURCES = pathlib.Path(__file__).parent / "src/main/resources"
ASSETS = RESOURCES / "assets" / NAMESPACE
GRID = 8
CELL = 16 // GRID

ROCKS = ["stone", "granite", "diorite", "andesite", "sandstone", "red_sandstone"]
WOODS = ["oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry", "pale_oak", "poplar"]
# Each kind of leaves a branch can carry: the wood it grows on, and whether the game colours it.
LEAVES = {
	"oak": ("oak", True), "spruce": ("spruce", True), "birch": ("birch", True), "jungle": ("jungle", True),
	"acacia": ("acacia", True), "dark_oak": ("dark_oak", True), "mangrove": ("mangrove", True),
	"cherry": ("cherry", False), "pale_oak": ("pale_oak", False), "azalea": ("oak", False),
	"flowering_azalea": ("oak", False), "red_poplar": ("poplar", False), "orange_poplar": ("poplar", False),
	"yellow_poplar": ("poplar", False),
}
SIDES = {"up": (0, 1, 0), "down": (0, -1, 0), "north": (0, 0, -1), "south": (0, 0, 1), "west": (-1, 0, 0), "east": (1, 0, 0)}
FACINGS = {"north": 0, "east": 90, "south": 180, "west": 270}


# --- Building: a build is {(x, y, z): material}, a log's material with its axis after a colon ---

def box(build, x, y, z, w, h, d, material):
	for i in range(w):
		for j in range(h):
			for k in range(d):
				at = (x + i, y + j, z + k)
				if all(0 <= c < GRID for c in at):
					build[at] = material


def lump(build, cx, cz, rx, height, rz, material):
	"""A blunt mass standing on the ground: steep sides, its corners and top edge worn off."""
	for x in range(GRID):
		for y in range(height):
			for z in range(GRID):
				if abs((x + .5 - cx) / rx) ** 3 + ((y + .5) / (height + .1)) ** 4 + abs((z + .5 - cz) / rz) ** 3 < 1:
					build[(x, y, z)] = material


def dig(build, *cells):
	for cell in cells:
		build.pop(cell, None)


def weather(build, seed, share, of, to):
	"""Some of one material's cells turned to another."""
	pick = random.Random(seed)
	for at in sorted(build):
		if build[at] == of and pick.random() < share:
			build[at] = to


def moss(build, seed, share=.7):
	pick = random.Random(seed)
	out = dict(build)
	for (x, y, z) in sorted(build):
		if (x, y + 1, z) not in build and pick.random() < share:
			out[(x, y, z)] = "moss"
	return out


def stones(*lumps):
	"""Loose stones, each (x, z, width, depth) one cell high, or with a height."""
	build = {}
	for x, z, w, d, *h in lumps:
		box(build, x, 0, z, w, h[0] if h else 1, d, "rock")
	return build


def sticks(*runs):
	"""Sticks one cell thick, each (axis, x, y, z, length)."""
	build = {}
	for axis, x, y, z, length in runs:
		size = {"x": (length, 1, 1), "y": (1, length, 1), "z": (1, 1, length)}[axis]
		box(build, x, y, z, *size, f"bark:{axis}")
	return build


# A miniature wears its textures either way, and so do these. Cut once across the whole build, as a
# slab's is from a block's: what is a mass, and turns to static shrunk to a cell. Whole on every cell:
# what is a picture, a cut end's rings or a cap's spots. Leaves shrunk go dark a few steps off, their
# holes averaged in as black.
CARVED = {"rock", "rough", "moss", "bark", "leaf"}

# --- Small: walked through, picked by the game from a block's position ---

PEBBLES = [
	stones((2, 3, 2, 2), (5, 5, 1, 1), (4, 1, 1, 1)),
	stones((4, 4, 2, 2, 2), (2, 2, 1, 1), (6, 3, 1, 1)),
	stones((1, 5, 1, 1), (3, 2, 1, 1), (5, 4, 2, 1), (6, 6, 1, 1)),
	stones((2, 2, 3, 2), (3, 4, 1, 1), (6, 5, 1, 1)),
	stones((3, 3, 1, 1)),
	stones((2, 4, 1, 2), (4, 2, 1, 1, 2), (5, 2, 1, 1), (5, 6, 1, 1)),
	stones((1, 1, 1, 1), (3, 4, 2, 1), (6, 2, 1, 1), (4, 6, 1, 1), (1, 6, 1, 1)),
	stones((3, 3, 3, 2), (3, 3, 2, 1, 2), (1, 6, 1, 1)),
	stones((5, 3, 1, 2), (2, 5, 2, 1)),
	stones((2, 2, 1, 1), (3, 3, 1, 1), (5, 5, 2, 2)),
]
TWIGS = [
	sticks(("x", 1, 0, 3, 6)),
	sticks(("x", 1, 0, 3, 6), ("z", 4, 0, 4, 2)),
	sticks(("z", 2, 0, 1, 5), ("x", 4, 0, 5, 3)),
	sticks(("x", 1, 0, 2, 4), ("x", 3, 0, 5, 4)),
	sticks(("z", 3, 0, 1, 6), ("x", 4, 0, 2, 2), ("x", 1, 0, 5, 2)),
	sticks(("x", 1, 0, 4, 6), ("z", 3, 1, 2, 5)),
	sticks(("x", 2, 0, 2, 3), ("z", 5, 0, 2, 4)),
	sticks(("z", 2, 0, 2, 3), ("x", 4, 0, 1, 2), ("z", 5, 0, 4, 3)),
	sticks(("x", 2, 0, 3, 3), ("x", 5, 0, 4, 2), ("z", 2, 0, 4, 2)),
	sticks(("x", 3, 0, 4, 2), ("z", 1, 0, 1, 2)),
]


def toadstool(build, x, z, stem, wide, cap):
	box(build, x, 0, z, 1, stem, 1, "stem")
	if wide:
		box(build, x - 1, stem, z, 3, 1, 1, cap)
		box(build, x, stem, z - 1, 1, 1, 3, cap)
		build[(x, stem + 1, z)] = cap
	else:
		build[(x, stem, z)] = cap


def toadstools(*each):
	build = {}
	for one in each:
		toadstool(build, *one)
	return build


TOADSTOOLS = [toadstools(*[(*one, cap) for one in patch]) for cap in ("brown_cap", "red_cap") for patch in (
	[(3, 3, 2, True), (6, 5, 1, False)],
	[(2, 5, 1, False), (4, 3, 1, False), (5, 6, 2, False)],
	[(5, 2, 1, True), (2, 5, 2, True)],
	[(2, 2, 1, False), (3, 4, 2, False), (6, 4, 1, False), (4, 6, 1, False)],
)]


def ribs():
	build = {}
	box(build, 0, 0, 3, 8, 1, 1, "bone:x")
	for x in (1, 3, 5):
		for z in (1, 5):
			box(build, x, 0, z, 1, 1, 2, "bone:z")
			build[(x, 1, 1 if z == 1 else 6)] = "bone:y"
	return build


def bone(*runs):
	return {at: value.replace("bark", "bone") for at, value in sticks(*runs).items()}


BONES = [
	ribs(),
	bone(("x", 2, 0, 3, 4), ("z", 1, 0, 2, 1), ("z", 1, 0, 4, 1), ("z", 6, 0, 2, 1), ("z", 6, 0, 4, 1)),
	bone(("x", 1, 0, 2, 3), ("z", 5, 0, 3, 4), ("x", 2, 0, 6, 1)),
]


# --- Large: solid, but for the branch; each form a state, so the shape can follow it ---

def boulders():
	low, round_, crag, pair, split = {}, {}, {}, {}, {}
	lump(low, 4, 4, 4, 3, 3.2, "rock")
	dig(low, (1, 2, 3), (1, 2, 4), (2, 2, 2), (6, 1, 2), (6, 2, 5))
	lump(round_, 4, 4, 3.9, 6, 3.8, "rock")
	dig(round_, (6, 4, 2), (6, 4, 3), (5, 5, 2), (1, 4, 5), (1, 3, 5), (1, 4, 4), (2, 5, 5), (6, 3, 6), (5, 4, 6))
	# A leaning block of it, a shoulder on one side.
	box(crag, 1, 0, 1, 6, 3, 6, "rock")
	box(crag, 2, 3, 2, 4, 3, 5, "rock")
	box(crag, 2, 6, 3, 3, 2, 3, "rock")
	box(crag, 0, 0, 3, 1, 2, 3, "rock")
	box(crag, 6, 3, 4, 1, 1, 2, "rock")
	dig(crag, *[(x, y, z) for y in range(3) for x, z in ((1, 1), (6, 6))], (6, 2, 1), (1, 2, 6), (5, 5, 6), (2, 5, 2), (4, 7, 5))
	lump(pair, 2.7, 3, 2.8, 5, 3.1, "rock")
	dig(pair, (1, 4, 1), (3, 4, 4), (4, 3, 2), (4, 3, 1))
	box(pair, 5, 0, 5, 3, 2, 2, "rock")
	dig(pair, (7, 1, 6))
	# Cracked through, one half a little lower.
	lump(split, 4, 4, 4, 6, 3.6, "rock")
	for z in range(GRID):
		for y in range(GRID):
			dig(split, (4 if z < 4 else 3, y, z))
			if y > 3:
				dig(split, *[(x, y, z) for x in range(5, GRID)])
	forms = [low, round_, crag, pair, split]
	for i, form in enumerate(forms):
		weather(form, i, .22, "rock", "rough")
	return forms


def rubble():
	forms = [
		stones((1, 1, 2, 2, 2), (4, 2, 3, 2), (2, 4, 2, 2, 2), (5, 5, 2, 2, 2), (4, 4, 1, 1), (0, 6, 1, 1), (7, 0, 1, 1), (1, 3, 1, 1), (3, 7, 1, 1)),
		stones((2, 2, 4, 4), (3, 3, 2, 2, 3), (1, 1, 1, 2, 2), (6, 5, 1, 2), (5, 1, 2, 1), (0, 5, 1, 1), (3, 7, 2, 1)),
		stones((0, 3, 3, 2), (1, 3, 2, 2, 2), (4, 4, 2, 3, 3), (5, 1, 2, 2), (2, 6, 1, 1), (3, 1, 1, 1, 2), (7, 5, 1, 1), (3, 5, 1, 2)),
	]
	for i, form in enumerate(forms):
		weather(form, 10 + i, .5, "rock", "rough")
	return forms


def branches():
	forms = []
	for wood, leaf in (
		([("x", 0, 0, 3, 7), ("z", 3, 0, 4, 2), ("z", 5, 0, 1, 2)],
			[(5, 0, 2, 3, 2, 3), (2, 0, 5, 3, 2, 2), (4, 0, 0, 2, 1, 2), (6, 2, 3, 1, 1, 1)]),
		([("z", 4, 0, 0, 7), ("x", 2, 0, 3, 2), ("x", 5, 0, 5, 2), ("y", 4, 1, 4, 2)],
			[(0, 0, 2, 2, 2, 3), (3, 0, 6, 3, 2, 2), (6, 0, 4, 2, 1, 3), (3, 2, 3, 3, 2, 3)]),
		([("x", 1, 0, 5, 6), ("z", 4, 0, 2, 3)],
			[(6, 0, 4, 2, 1, 3), (3, 0, 1, 3, 2, 2), (5, 1, 5, 2, 1, 2)]),
	):
		build = {}
		for one in leaf:
			box(build, *one, "leaf")
		# Ragged, as a clump is: some of the outer cells gone.
		pick = random.Random(len(forms) + 20)
		for at in sorted(build):
			if at[1] > 0 and pick.random() < .3 or pick.random() < .12:
				del build[at]
		# Nothing left hanging in the air by that.
		for x, y, z in sorted(build, key=lambda at: at[1]):
			if y and not any(((x + dx, y + dy, z + dz) in build) for dx, dy, dz in SIDES.values()):
				del build[(x, y, z)]
		build.update(sticks(*wood))
		forms.append(build)
	return forms


# --- Writing ---

def write(path, value):
	path.parent.mkdir(parents=True, exist_ok=True)
	path.write_text(json.dumps(value, separators=(",", ":")) + "\n")


def carved(side, at):
	"""The part of a face's texture this cell would have if the build were one block carved to its shape."""
	x, y, z = at
	last = GRID - 1
	u, v = {"up": (x, z), "down": (x, last - z), "north": (last - x, last - y), "south": (x, last - y),
		"west": (z, last - y), "east": (last - z, last - y)}[side]
	return [c * CELL for c in (u, v, u + 1, v + 1)]


def faces(material, at, build):
	"""The faces of a cell that show, each with the whole of its block's texture."""
	kind, _, axis = material.partition(":")
	out = {}
	for side, (dx, dy, dz) in SIDES.items():
		beside = build.get((at[0] + dx, at[1] + dy, at[2] + dz))
		# Leaves are seen through to the leaves behind, as on a tree.
		if beside is not None and not beside.startswith("leaf") or side == "down" and at[1] == 0:
			continue
		face = {"uv": carved(side, at) if kind in CARVED else [0, 0, 16, 16]}
		if kind in ("bark", "bone"):
			across = "x" if dx else "y" if dy else "z"
			face["texture"] = f"#{kind}_end" if across == axis else f"#{kind}"
			if across == axis:
				face["uv"] = [0, 0, 16, 16]
			# The grain runs along the log: up its texture, so on its side for one lying across the face.
			if across != axis and (axis == "x" or axis == "z" and across == "x"):
				face["rotation"] = 90
				if kind in CARVED:
					along, over = at[0] if axis == "x" else at[2], at[1] if not dy else at[2] if axis == "x" else at[0]
					face["uv"] = [c * CELL for c in (over, along, over + 1, along + 1)]
		elif kind == "rock":
			face["texture"] = "#rock_top" if side == "up" else "#rock_bottom" if side == "down" else "#rock"
		else:
			face["texture"] = f"#{kind}"
		if material == "leaf:tinted":
			face["tintindex"] = 0
		out[side] = face
	return out


def model(name, build, particle):
	"""Without ambient occlusion, which takes a low face for one in a corner and all but blackens it."""
	assert all(0 <= c < GRID for at in build for c in at), name
	elements = []
	for at in sorted(build):
		shown = faces(build[at], at, build)
		if shown:
			elements.append({"from": [c * CELL for c in at], "to": [(c + 1) * CELL for c in at], "faces": shown})
	write(ASSETS / f"models/block/debris/{name}.json", {"parent": "minecraft:block/block", "ambientocclusion": False, "textures": {"particle": particle, **FIXED}, "elements": elements})


def dressed(name, parent, textures):
	write(ASSETS / f"models/block/debris/{name}.json", {"parent": f"{NAMESPACE}:block/debris/{parent}", "textures": textures})


def of(name, y=0):
	return {"model": f"{NAMESPACE}:block/debris/{name}", **({"y": y} if y else {})}


def vanilla(name):
	return f"minecraft:block/{name}"


FIXED = {"moss": vanilla("moss_block"), "stem": vanilla("mushroom_stem"), "brown_cap": vanilla("brown_mushroom_block"),
	"red_cap": vanilla("red_mushroom_block"), "bone": vanilla("bone_block_side"), "bone_end": vanilla("bone_block_top")}


def rock_textures(rock, mossy=False):
	banded = rock.endswith("sandstone")
	rough = {"stone": "mossy_cobblestone" if mossy else "cobblestone", "sandstone": "cut_sandstone", "red_sandstone": "cut_red_sandstone"}
	return {"rock": vanilla(rock), "rock_top": vanilla(f"{rock}_top" if banded else rock), "rock_bottom": vanilla(f"{rock}_bottom" if banded else rock),
		"rough": vanilla(rough.get(rock, rock))}


def wood_textures(wood):
	return {"bark": vanilla(f"{wood}_log"), "bark_end": vanilla(f"{wood}_log_top")}


ROCK_WEAR = {rock: rock_textures(rock) for rock in ROCKS}
WOOD_WEAR = {wood: wood_textures(wood) for wood in WOODS}


def small(name, prop, builds, wear, particle):
	"""Any of the builds, any way round, by position."""
	for i, build in enumerate(builds):
		model(f"{name}_{i}", build, particle)
	variants = {}
	for value, textures in wear.items():
		for i in range(len(builds)):
			dressed(f"{value}_{name}_{i}", f"{name}_{i}", textures)
		variants[f"{prop}={value}"] = [of(f"{value}_{name}_{i}", y) for i in range(len(builds)) for y in FACINGS.values()]
	if not wear:
		variants[""] = [of(f"{name}_{i}", y) for i in range(len(builds)) for y in FACINGS.values()]
	write(ASSETS / f"blockstates/{name}.json", {"variants": variants})


def large(name, prop, builds, wear, particle, extra=""):
	variants = {}
	for i, build in enumerate(builds):
		model(f"{name}_{i}", build, particle)
	for value, textures in wear.items():
		for i in range(len(builds)):
			dressed(f"{value}_{name}_{i}", f"{name}_{i}", textures)
			for facing, y in FACINGS.items():
				variants[f"facing={facing},form={i}{extra},{prop}={value}"] = of(f"{value}_{name}_{i}", y)
	return variants


def boxes(build):
	"""The build's cells as few boxes, in sixteenths of a block."""
	left, out = set(build), []
	while left:
		x, y, z = min(left, key=lambda at: (at[1], at[2], at[0]))
		w = d = h = 1
		while (x + w, y, z) in left:
			w += 1
		while all((x + i, y, z + d) in left for i in range(w)):
			d += 1
		while all((x + i, y + h, z + k) in left for i in range(w) for k in range(d)):
			h += 1
		left -= {(x + i, y + j, z + k) for i in range(w) for j in range(h) for k in range(d)}
		out.append([c * CELL for c in (x, y, z, x + w, y + h, z + d)])
	return out


if __name__ == "__main__":
	for old in [*(ASSETS / "models/block/debris").glob("*.json")]:
		old.unlink()
	small("pebbles", "rock", PEBBLES, ROCK_WEAR, "#rock")
	small("twigs", "wood", TWIGS, WOOD_WEAR, "#bark")
	small("toadstools", "", TOADSTOOLS, {}, "#stem")
	small("bones", "", BONES, {}, "#bone")

	plain, mossy = boulders(), [moss(form, 30 + i) for i, form in enumerate(boulders())]
	variants = large("boulder", "rock", plain, ROCK_WEAR, "#rock", ",mossy=false")
	variants |= large("mossy_boulder", "rock", mossy, {rock: rock_textures(rock, True) for rock in ROCKS}, "#rock", ",mossy=true")
	write(ASSETS / "blockstates/boulder.json", {"variants": variants})
	write(ASSETS / "blockstates/rubble.json", {"variants": large("rubble", "rock", rubble(), ROCK_WEAR, "#rock")})

	# Leaves the game leaves uncoloured must not ask for a colour: theirs would be the stand-in's, a dead brown.
	for i, form in enumerate(branches()):
		model(f"branch_{i}", form, "#leaf")
		model(f"tinted_branch_{i}", {at: "leaf:tinted" if value == "leaf" else value for at, value in form.items()}, "#leaf")
	for leaf, (wood, tinted) in LEAVES.items():
		for i in range(len(branches())):
			dressed(f"{leaf}_branch_{i}", f"{'tinted_' if tinted else ''}branch_{i}", {**wood_textures(wood), "leaf": vanilla(f"{leaf}_leaves")})
		write(ASSETS / f"blockstates/{leaf}_branch.json",
			{"variants": {"": [of(f"{leaf}_branch_{i}", y) for i in range(len(branches())) for y in FACINGS.values()]}})

	write(RESOURCES / "debris_shapes.json", {"boulder": [boxes(form) for form in plain], "rubble": [boxes(form) for form in rubble()]})
