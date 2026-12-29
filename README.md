# Minicraft

<a href="https://fatlard1993.github.io/ender-index/mod/github/fatlard1993/minicraft"><img src="https://fatlard1993.github.io/ender-index/badge.svg" alt="Get it on ender index"></a>

Build at full size, keep it as one block.

A Miniature Bench cuts a block into 2 to 16 pieces a side. Load it with blocks, step into a box of your own in the workshop, and build there at full size with exactly what you loaded. Finish, and the build comes out as one block: a miniature, the whole build at a fraction of the size, solid where it is solid, ready to place.

![A Miniature Bench, a short worktable with a spyglass on an iron arm over its cutting mat, beside two miniature cottages, one block each, with a fenced flower garden between them made as a slab, half a block high](screenshots/bench-and-miniatures.jpg)

## What this mod does

A build you would otherwise leave standing somewhere becomes a block you carry: a tiny door that opens, a tiny lever that runs a real circuit, a miniature lamp that lights the room. Built together or alone, and built full size again whenever you like.

## The few things worth knowing

- **The bench** is crafted from four planks, two by two, with an iron nugget and a spyglass side by side on top.
- **Load it a block at a click.** A solid miniature of one material costs exactly one block, and nothing built ever costs more than went in.
- **In the box** you fly, blocks come away at a touch, and your pack is put aside and given back exactly. Any number of people can step in at the same bench and build in its one box at once.
- **A miniature can do more than stand there.** It can respond to redstone, have a handle, work as a crafting table, a furnace or a chest, be a seat, be worn as a helmet or held as a sword or a spear.
- **Sneak and right-click a placed miniature with an empty hand** to build it full size, from blocks you carry.
- **Sometimes a night's sleep goes somewhere**, once dreams are turned on, to floating islands hiding miniatures nobody built.

## Learn more

- [The bench](docs/bench.md): choosing a size, loading, stepping in, finishing, building together, the functional slot, working on one again, copying and breaking one down.
- [What a miniature can do](docs/miniatures.md): redstone, textures, handles, every block it can work as, being worn or held as a weapon, placing, clicking and sharing a block with a slab.
- [Building one full size](docs/full-size.md): where it goes, turning it first, the preview, and what stops it.
- [What stays out, and known limits](docs/limits.md): what cannot be loaded or worked as, and where a miniature falls short.
- [Dreams, miniatures in structures, and debris](docs/dreams.md): what the dream is, what you might find there, waking, miniatures in the world's own structures, and pebbles, twigs and boulders on the ground.
- [With other mods](docs/other-mods.md): the miniatures Cloud Kingdoms, Village Castles, Pillager Pirates and Village Mail make, circuits in Conductive Copper, Mixed Slabs, Knick Knacks, Better Glass, a miniature's card in Block Tip, and the demo with PvP Dimensions.

## For server owners

### Players without Pandorical

[Fabric API](https://modrinth.com/mod/fabric-api) goes on the server with it. **[Pandorical](https://github.com/fatlard1993/pandorical) is required on the server, and on every player's own game**, at least the version this mod's `fabric.mod.json` names. A server running it turns away a Java game without it. A player without it cannot use a bench, which tells them so. A Pandorical client draws a miniature at its true scale as part of the land around it, so a town of them costs no more to look at than a town of blocks; one from before 15.63 draws each as an object of its own, which a crowd of them slows down. It stands on its exact shape, and a slab miniature at its half; carried, its item shows its own build. A Pandorical client too old to draw an item from its cells shows every miniature item as the same little cottage. A client without Pandorical sees a placed miniature drawn with block displays and collides with a full block. Whatever texture was chosen on the bench, it sees tiny blocks.

### Dream settings

The dream is one of Pandorical's: its chance and whether anyone dreams at all are set under Dreams in Pandorical's own server settings (`/pandorical settings`), off until an op turns them on, beside any other mod's dreams and how often each comes. Under Minicraft on the same screen, or by name (`/pandorical settings minicraft-justfatlard dreamMinutes 20`):

- `dreamChestPrizeChance` (35): per cent of the structures' loot chests and barrels that hold a miniature; the rest are gone.
- `dreamMinutes` (10): how many minutes a dream lasts before the dreamer wakes by themselves; 0 for no end.
- `dreamMiniatureRarity` (24): one chunk of the dream in this many holds a loose miniature, where there is land for it. Higher is rarer.

The chest and rarity settings apply to the dream as it is first explored; what is already there stays. A player is rolled for once a night, however often they get up and lie down again. The very first dream on a server can take a moment while its landing islands are found.

### What newly generated land holds

Three switches, under Minicraft in Pandorical's server settings, each with its amount beside it:

- `structureMiniatures` (on): miniatures standing on floors inside structures.
  - `structureMiniatureChance` (6): per cent of a structure's rooms and pieces with one standing somewhere in them.
- `villageChestMiniatures` (on): village loot chests that are a miniature instead.
  - `villageChestMiniatureChance` (7): per cent of a village's loot chests that are.
- `debris` (on): pebbles, twigs and the like lying about the overworld, and now and then a boulder or a leafy branch.
  - `debrisAmount` (4): roughly how many pieces to a chunk where things gather. A chunk at the foot of a cliff can hold up to four times this, and open ground next to none.

These apply to land as it is first generated; land already explored keeps what it has, so an old world has debris only beyond where anyone has been. `structureMiniatures` used to govern the village chests too: a server that had it off starts with both off.

### Demo

The demo needs PvP Dimensions 1.13 or later.

### For mod makers

Another mod can add miniatures to the dream with structure templates and no code, or stand one in a structure of its own: see [DEVELOPMENT.md](DEVELOPMENT.md).

### Development

Building, the tests and adding miniatures from another mod are in [DEVELOPMENT.md](DEVELOPMENT.md); the plan and the design are in [PLAN.md](PLAN.md).

### License

MIT, see [LICENSE](LICENSE).
