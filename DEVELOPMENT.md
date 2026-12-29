# Minicraft - Development Guide

For what the mod is and how it plays, see [README.md](README.md).

## Building and testing

The plan, the design and what is built so far are in [PLAN.md](PLAN.md). Textures are drawn by `generate_textures.py` from vanilla's own, the debris models, blockstates and shapes are written by `generate_debris.py`, and the gametests run with:

```
xvfb-run -a -s "-screen 0 1280x720x24" ./gradlew runClientGameTest
```

## Miniatures from another mod

Another mod can add miniatures for the dream (and for structures that draw from everything) without code: save structure templates, 16 blocks a side or less, under `data/<namespace>/structure/dream/`, a folder each for several families. Each is named from its file, so `pirate_sloop.nbt` turns up as "The Hushed Pirate Sloop". Without Minicraft installed the files do nothing.

With code, `justfatlard.minicraft.dream.DreamMiniatures.register(id, weight, maker)` adds a maker at init, drawn as often as `weight` of Minicraft's own designs. A maker returns a `Made` (a `Miniature`, its name after the mood, and optional tooltip lines) or null to pass; it may draw in the same eight-cell sketch Minicraft's pieces use with `DreamMiniatures.sketch`. Guard the call with `FabricLoader.getInstance().isModLoaded("minicraft-justfatlard")` when Minicraft is optional.

A mod that generates structures of its own can stand a miniature at a chosen spot in one with `DreamMiniatures.standAt`, called from its structure piece as it generates; the miniature is placed once that chunk is loaded, if the spot is still empty:

- `standAt(level, pos, model, name, style)`: a model of the structure itself, as a `BlockState[x][y][z]` array, scaled down to fit a block if it is bigger. `style` is `"bottle"` (in a glass bottle on a stand), `"plinth"` (on a stone base) or anything else (as it is). It is named "The &lt;mood&gt; &lt;name&gt;".
- `standAt(level, pos, what)`: one of the mod's templates (`"template:a-mod:structure/dream/a_piece.nbt"`), a kind of Minicraft's own pieces (`"FURNITURE"`, `"CREATURE"`, `"HOARD"`, `"BONES"`, ...), or a theme a structure's finds lean to (`"VILLAGE"`, `"WRECK"`, `"TEMPLE"`, `"SKY"`, ...).

Both take only vanilla types, so they can be found and called by reflection with no build dependency on Minicraft: [Pillager Pirates](https://github.com/fatlard1993/pillager-pirates) puts a ship in a bottle in a captain's cabin this way, [Village Castles](https://github.com/fatlard1993/village-castles) a model of the castle in its great hall, [Cloud Kingdoms](https://github.com/fatlard1993/cloud-kingdoms) keepsakes in its ruins, and [Village Mail](https://github.com/fatlard1993/village-mail) a mailbox in its post offices.

## Reading and changing a placed miniature

`justfatlard.minicraft.api.MinicraftApi` is what another mod may do with a miniature standing in the world, server side only. [Conductive Copper](https://github.com/fatlard1993/conductive-copper) uses all of it to carry signals through the copper built inside one; its `integration/MinicraftCells` is the worked example, compiled against Minicraft and only loaded behind `isModLoaded("minicraft-justfatlard")`.

- `cells(level, pos)`: the build as it stands, a `Cells` record of `size`, `height`, `lift` (where a top slab's rows start), `slab`, `chip`, `version` and the block states, every turn already applied, read with `at(x, y, z)`. A chip's cells are only its look. Read again only when `version` changes.
- `removeCells(level, pos, which)` and `removeCell(level, pos, x, y, z, which)`: clear the cells a predicate picks out, in every look the miniature has, and draw it again (a fuse's chain blown, a chain eaten by a galvanic cell). A chip is left alone.
- `readComparator(reader)`: a comparator against a miniature with no function of its own reads the strongest of the registered readers (0 to 15, or -1 for nothing here), as a capacitor part gives its charge; call `comparatorChanged(level, pos)` when a reading moves.

Going the other way, a chip whose circuit has copper in it calls Conductive Copper's `ConductiveCopperApi.invalidate` (by reflection, behind `isModLoaded("conductive_copper")`) after it writes its box without neighbour updates.

## Pictures

`-Ppictures` copies into `screenshots/` only what the readme and docs show; every other frame stays in `build/run/clientGameTest/screenshots/`.

- `bench-and-miniatures.jpg` (README): `BenchLoop`.
- The rest are the docs site's and the docs' (`MiniaturesPictured`, `WorkshopPictured`, `DreamPictured`): `site/shots/take` retakes them all, or the groups it is given, already cropped. The builds in them are the text files in `src/gametest/resources/builds/`.
- `other-mods-miniatures.jpg` (docs/other-mods.md): `OtherModsShowcase`, which runs only with `-Ppictures` and with Cloud Kingdoms, Village Castles, Pillager Pirates and Village Mail built beside Minicraft (build.gradle loads them only in a pictures run). A pictures run rewrites `screenshots/bench-and-miniatures.png` too; delete it unless that picture is being retaken. Cropped with `mc-shots screenshots/other-mods-miniatures.png --crop 620,320,1320,730`.
