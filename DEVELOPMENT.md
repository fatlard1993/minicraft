# Minicraft - Development Guide

For what the mod is and how it plays, see [README.md](README.md).

## Building and testing

The plan, the design and what is built so far are in [PLAN.md](PLAN.md). Textures are drawn by `generate_textures.py` from vanilla's own, and the gametests run with:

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
