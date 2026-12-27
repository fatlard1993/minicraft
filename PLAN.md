# Minicraft - Plan

A bench that turns a full-size build into one placeable block: choose how finely a
block is cut, load materials, step into a bubble and build at full scale with exactly what you
loaded, then come out holding a block that is that build at a fraction of the size, solid where
it is solid.

## Decisions

- **Canvas size N** is the number of pieces along each edge of a block: 2, 3, 4 ... 16. Chosen at
  the bench, locked once the first material goes in.
- **Materials multiply by N³.** One block loaded is N³ cells of it, so a solid miniature of one
  material costs exactly one block. A finished miniature can never hold more material than went
  in.
- **Re-editable.** A finished miniature loaded back into a bench is rebuilt in the bubble, its
  cells already paid for.
- **A real collision shape**, from the cells: you stand on the seat of a miniature chair and walk
  under the arch of a miniature bridge.
- **Pandorical is required on clients**, as for Kragle and Amethyst Door: the miniature is drawn
  and given its shape by Pandorical. A client without it sees a coarse stand-in (below).

## The Loop

1. **Bench.** Place it, open it, pick N.
2. **Load.** Put blocks in. Each adds N³ cells to that material's budget. Blocks with a block
   entity (chests, signs, banners, heads, shulker boxes) are refused in the first version: a
   shulker box full of diamonds is the obvious way to smuggle anything through.
3. **Enter.** The player is taken to their own box: N x N x N of real blocks at full scale, in a
   frame they cannot break, in a workshop dimension. They fly, blocks break instantly, and the
   hotbar holds their materials.
4. **Build.** Placing spends a cell, breaking refunds one. That is all there is to it.
5. **Leave.** Back to the exact spot they stood on. The box stays as it was, so leaving is not
   finishing: they can come and go.
6. **Finalize.** At the bench. The box is read into a miniature item and cleared. Whatever budget
   is left stays in the bench.
7. **Withdraw.** Leftover budget comes out as whole blocks only, rounded down (cells / N³). The
   remainder stays in the bench for the next build. Rounding down is what makes the bench unable to
   create material.

## What Is Borrowed

| From | Piece | For |
|------|-------|-----|
| amethyst-door `Pocket.java` | One dimension cut into plots 512 apart, not a dimension each (dimensions cannot be added without a restart) | The workshop dimension and a box per player |
| amethyst-door `PocketVault.java` | Whose plot is whose, and the doorstep each player last stepped off | Coming back to where they stood, even if the bench was broken meanwhile |
| amethyst-door geode rules | A shell nothing breaks but creative | The box's frame |
| pvp-dimensions `arena/Visit.java` | The pack stashed in a persistent attachment on the player, beside the inventory, written together | Crash-safe enter and exit: nothing lost, nothing doubled |
| pvp-dimensions `arena/Borders.java` | A world border sent to one player, checked again on the server | Walls round the box |
| pvp-dimensions `arena/ModeChanges.java` | Changing mode and emptying the pack on the way in and out | Entering and leaving |
| pvp-dimensions `ui/BlockPicker.java` | A searchable grid of blocks | Picking among loaded materials past the hotbar's nine |
| bonsai-saplings `BonsaiTree.java` | Block displays scaled to a cell, displays as the record, a solid backing inside leaves | The stand-in for clients without Pandorical, and the first renderer while the Pandorical one is built |
| Pandorical `StructureApi` (big-boats' ships) | One anchor entity, a list of blocks, drawn by the client as one object | The real renderer, once it can scale |
| knick-knacks `Performance.java` | The tick-time bench | Keeping miniatures cheap |

## The Bubble

**Not creative mode.** Its inventory is infinite. The player is in survival with:

- flight allowed and on;
- instant breaking, by mixin, in the workshop dimension only;
- the hotbar holding one stack per material, each a window on that material's budget: it shows
  up to a stack's worth and is topped up from the budget as it is spent, so a budget of thousands
  of cells never needs thousands of items;
- dropping, throwing and opening containers refused;
- the pack stashed on the way in (Visit's attachment) and emptied and restored on the way out.

**The budget is the record, not the hotbar.** Placing a block in the box takes a cell off the
server's count; a player breaking one puts it back. Nothing picked up, dropped or exploded counts.

**The workshop dimension is held still**, so nothing makes or moves material on its own:

- no item entities are ever spawned there, so an explosion or a broken block drops nothing;
- no random ticks: a sapling cannot grow into a tree of free logs, ice does not melt, copper does
  not weather mid-build;
- the frame is immovable, so a piston cannot push a block out of the box;
- fire does not spread, and flint and steel is never in the pack to start one.

Scheduled ticks stay on: falling sand lands on the box's floor, and redstone works, which is half
the fun of a working miniature (it is captured as it stands).

## The Item

`minecraft:custom_data` holding N, a palette of block states, and the cells packed as indices into
it. 16³ is 4096 cells; packed, a few kilobytes at most, well inside what an item can carry. Plain
custom data rather than a component of our own, so the item travels through any container, trade
or hopper without a client needing to know a new component type.

Kept with it, so the bench and the block never need to work it out again: the cells that show
(interior cells dropped), and the shape as merged boxes.

## The Placed Block

A Pandorical-registered block with a block entity holding the item's data, facing whichever way
it was placed (four turns). Being a real block is what gives it a collision shape, a place on the
grid, Kragle's glue, block-tip's card, pick-block and pistons for free.

**Breaking it gives the item back**, data and all. That is also how a miniature goes back into a
bench to be edited.

**Drawn** as part of the land: Pandorical bakes the cells into the chunk's own mesh
(`BlockCellsApi`), so one standing still has no entity, no draw of its own and nothing done for it
from tick to tick, however many there are. It was first drawn as a structure on an anchor entity,
one draw each, and 400 of them in view took most of a frame. That is still how it is drawn for two
cases: for everybody while it keeps changing (a chip that blinks), since each change to the land
builds that part of the chunk again; and for a Pandorical from before 15.63, while one is near.

**Light**: a miniature with glowstone or a lantern in it gives off light, scaled down by how much
of it glows, through the block's own light level.

## The Collision Shape

The cells merged greedily into as few boxes as will cover them, built once into a `VoxelShape`
and kept on the block entity, turned to the block's facing. The same shape is the outline, so what
you target is the model, not a cube round it.

**Client and server must agree** or a player rubber-bands off a seat that is solid on one side and
not the other. A Pandorical client builds its stand-in from a base vanilla block's class, so it has
no way to know a shape that differs from placement to placement. That needs a small Pandorical
capability, **`block_shapes`**:

- the server sends, for each placed miniature a client can see, its position and its boxes, as it
  comes into view and whenever it changes;
- the client's stand-in answers collision and outline from that map for those positions, and
  from a full block until the data arrives;
- the server answers from the same shape for players with the capability, and a full block for
  any without it, so nobody's prediction is ever wrong.

Collision is asked for constantly, so both sides keep the built shape and never rebuild it per
query.

## The Pandorical Extensions

Each behind a capability so an older client is simply sent nothing, each a Pandorical
version bump that this mod then requires:

1. **Scaled structures.** `StructurePose` gains a scale. In the client's `StructureRenderer` it is
   one `poseStack.scale` after the rotation, plus taking light from the anchor's block rather than
   each block's scaled-down position (which would sample the wrong cells entirely). Capability
   `scaled_structures`.
2. **Block shapes**, as above.

3. **Block cells** (`block_cells`), added once towns of miniatures were common: the builds themselves
   sent once each by a name made from their contents, then which stand in each block of a chunk.

## Clients Without Pandorical

They see block displays, one per showing cell, the bonsai way, capped (say 256 per miniature, the
smallest cells dropped first if over), and collide with a full block. Good enough to tell what it
is; not the intended look.

## Behaviours: Redstone, A Handle, Storage

A miniature is more than a look when its project is given **behaviours**, chosen on the bench as a
short set of options before finishing. Each is off unless chosen, and each is captured from the
build itself, so what a miniature does is what its full-size build did.

### Responds to redstone

For lamps, doors, pistons, anything that changes when powered. At finish the bench powers the
box from underneath (the floor under its footprint briefly becomes redstone blocks), lets the
circuit settle for a few ticks, and captures a **powered look**; then takes the power away, lets it
settle again, and captures the **unpowered look**. A placed miniature with both looks swaps
between them when any neighbour powers it, exactly as a block reacts to a neighbour's signal.

Its light follows its look: the brightest block in the current look sets the block's light level,
so a miniature redstone lamp lights the room when the main world's lever is thrown, the way a
full-size one would.

### A handle

For a lever, a button, a door to open by hand. The builder marks one cell in the box as the handle
(right-click it in the workshop with the way out, or pick it on the bench). At finish the bench
flips that cell and captures a look for each of its positions. Right-clicking the placed miniature
works the handle: the look changes, and while the handle is on, **the miniature gives off a
redstone signal**, so a miniature lever really is a lever, wired into the world around it.

Combined with responding to redstone, a miniature has up to four looks: powered or not, handle on
or off. That is the limit, and it keeps the capture a fixed amount of work.

### Storage

For a cupboard, a chest of drawers, a crate. The builder may load one container (a chest, a barrel)
as material, empty, and its cell becomes the storage. The placed miniature holds that container's
slots, opened by right-clicking it, and keeps its contents when broken, the way a shulker box does:
a miniature with storage, or a shulker box, cannot be put inside one.

With the handle as well, the handle is worked with a sneaking right-click and the storage opens on
a plain one. Once the collision shape is exact, a click lands on a cell, and the handle and the
storage are each worked by clicking their own part of the miniature.

### Chips: a circuit run once, at the bench

A miniature cannot run its circuit live: every copy placed would need a full-size box of its own
somewhere, ticking. It does not need to. The bench runs the box once, through everything that can
happen to it, and the miniature carries the answers: a placed copy looks up what its build did
rather than doing it. Responding to redstone and the handle are already this, with two inputs and
four looks. A **chip** is the same with more of both.

**Faces.** Each face of the box is set on the bench as an input, an output or neither. An input is
powered as the floor is now: the frame wall outside that face becomes redstone blocks. An output is
the strength the circuit gives into the frame wall on that face, 0 to 15. Inputs are on or off (any
signal is on): sixteen strengths on k inputs is 16^k cases. Outputs keep their strength. A circuit
has to reach the walls it names, as it has to reach the floor today.

**Every chip is stepped, one game tick at a time.** Settling each combination of inputs in turn
was the first way, and it reads a latch wrong without a word: whatever the row before left behind
is taken for what this row does. So the bench runs the box through its states instead (`Chips`).
At the start of a tick it puts back a state found earlier and sets the inputs to one combination;
the world ticks; at the end of the tick it reads what the box became. A state not seen before is
kept and tried in its turn with every combination, until no new state turns up: a table of state
and inputs to next state, with each state's look and output strengths (`Circuit`). A gate is the
case where every state comes to rest; a clock is one where none does. The placed chip keeps the
number of its state, steps the table in its own block ticks while it is moving, and sleeps until a
neighbour changes once it is at rest. It never answers inside the neighbour update, or a chip
wired back into itself would answer itself forever within it. Stepped per tick, a one-tick pulse
does to the miniature what it does to the build, delays and all. Its outputs power through a
block, as a repeater's do.

What a state is, and how it is put back, is where this goes wrong quietly:

- **A pulse in flight.** Two boxes with the same blocks can differ by a repeater's tick still
  scheduled. A state is the box's blocks, its scheduled ticks (how far off, how urgent, in
  order) and the inputs on, or a circuit with a delay in it compiles wrong and nothing says so.
  Comparators would add their kept output, but a comparator is a block-entity block and refused
  as material already.
- **Putting a state back** is a change observers see. Its blocks are written with every side
  effect skipped, and its ticks scheduled again after the box's own are cleared.
- **Torch burnout** is kept outside the world, by position. Running one torch through its states
  toggles it far faster than any circuit would, so in a box being run no torch is ever toggled
  too often (`RedstoneTorchMixin`). A placed chip has no torches to burn out, so a torch clock
  too fast for its full-size build runs as a chip.
- **A build stood up quietly**, put back on a bench or pasted in, has torches that have not
  noticed their block is powered and clocks that never started. Every block in the box is told
  once that its neighbour changed before the first state is read.
- **Blocks that sense the world** are almost all block-entity blocks (daylight detectors, sculk
  sensors), refused as material. Pressure plates, tripwire and targets sit inert, nobody being
  in the box while it runs. A moving piston is a block entity mid-step that a state cannot
  hold: a chip that moves one is refused.
- **State another mod keeps.** Conductive Copper works its strengths out from block states, so a
  chip built around copper compiles as it stands. Its capacitors and galvanic cells, when they
  come, keep charge in its own saved data; it will publish a snapshot and restore for a bounding
  box, to be called around each step behind `isModLoaded`. Its per-tick cache is keyed by game
  time, which a step crosses with two states (read at the end of one tick, the next put back at
  the start of the following tick, the same game time), and a quiet restore never reaches
  what clears it, so `ConductiveCopperApi.invalidate` is called by reflection after each one.
- **Too many states.** A compile costs a tick per state per combination of inputs. Past 256
  states, or 2400 steps (two minutes), the bench says the circuit is too complicated to shrink,
  and it stays full size. Spare plots running copies of the box would divide the time.

**A look per state**, each look kept once and the states pointing into it, since a pulse inside a
repeater looks like the tick before it: a miniature counter's lamps count. Put back on a bench, a chip is rebuilt full size as any miniature is, so
every chip can be opened up and read.

**Chips in chips.** A placed chip is one block whose state is a number, so it fits in a state of
the box around it: an adder built from XOR chips made earlier compiles like any circuit, and the
cap on states is where nesting stops. A miniature as material needs an exception to the refusal of
block-entity blocks, charged by what it was built from, as the Copy tab charges a copy.

**One system.** Responding to redstone is a chip with the floor as its input; the handle is an
input a click works. Miniatures made with up to four looks read back as a two-input table.

## Exploits Closed By Design

- **Material from nothing**: N³ in, cells out, whole blocks only when withdrawn, rounded down.
- **Smuggling**: block-entity blocks refused as materials; the pack emptied on exit; no item
  entities in the dimension.
- **Doubling on a crash**: the stash and the inventory saved together on the player (Visit).
- **Growth and decay**: no random ticks in the workshop.
- **Escaping the box**: border sent and enforced, frame unbreakable and immovable.
- **Stranding**: back to the doorstep, not the bench, which someone else may have broken.

## Build Order

Each step ends playable and tested.

1. **Scaffold**: gradle and Pandorical setup from amethyst-door, gametest setup from knick-knacks.
2. **Workshop and box**: the dimension, plots (from Pocket and PocketVault), entering and leaving
   with the stash (from Visit), the border, flight, instant breaking, no drops, no random ticks,
   the immovable frame. A command to enter stands in for the bench.
3. **Bench and budget**: the block, its screen, choosing N, loading, the hotbar windows, the budget
   counting places and breaks, withdrawing rounded down.
4. **Capture, the item and the placed block**, drawn with displays for now, with a full-block
   shape. The whole loop works end to end from here.
5. **Re-editing**: a miniature into a bench, rebuilt in the box, finalized again.
6. **Pandorical scaled structures**: the API change, the client renderer, the capability; switch
   the miniature to it and keep the displays for clients without.
7. **Pandorical block shapes**, and the real collision and outline.
8. **Behaviours**: the options on the bench, responding to redstone (two looks, light from the
   look), the handle (looks per position, a signal while on), storage (one empty container loaded,
   slots on the placed miniature, kept when broken).
9. **Finishing**: block-tip's card (what it is, its N, who made it), pictures, the README.
10. **Gates**: faces set on the bench, the placed chip reading its inputs and giving its outputs'
    strengths. Tested on an inverter, placed between a lamp and a redstone block, and dust with
    three inputs, one touching nothing.
11. **Circuits that remember**: tick stepping, states with their scheduled ticks, putting a state
    back without side effects, torches kept from burning out, the cap, a look per state. Tested
    on a repeater-lock latch, where the same inputs give different outputs by what came before,
    and a torch and repeater clock, run at the bench and flashing a lamp once placed. The usual T
    flip-flops and counters are built with comparators, droppers or pistons, all refused; one of
    torches and repeaters alone is still to be tested.
12. **Chips in chips**: a placed chip as material, its state in the box's, priced as a copy.

## Status

Steps 10 and 11 are built: chips, gates and circuits that remember alike, run through their states at
the bench and stepped once placed. `Behaviours` covers them with an inverter (its states at the bench,
then placed between a lamp and a redstone block, lighting, going dark and lighting again), either of two
inputs through dust into a repeater with a third input touching nothing (every combination, the faces'
order, and states differing only by the idle face sharing a look), a repeater-lock latch (the same
inputs giving 15 or nothing by what came before) and a torch and repeater clock (never at rest at the
bench, flashing a lamp once placed). Not covered: a chip turned by the construct dialog, nesting, the
cap, a refused piston, and the bench's face buttons clicked on a client. Step 12 is not started.

All nine steps before them are built. Steps 1 to 7 pass the loop gametest (`BenchLoop`): sizing, loading, entering and
leaving with the pack untouched, placing and breaking against the budget, the box held to its
edges, no drops, no random ticks, finishing, placing, breaking back to the item, withdrawing whole
blocks, editing a miniature again, a broken bench giving up its build; drawn by Pandorical as a
scaled structure with no figures sent to that client; and a quarter-block floor that is a quarter
of a block on the server and the client, and stood on at that height.

Step 8, the behaviours, passes its own gametest (`Behaviours`): a lamp captured lit and dark that
follows the world's redstone and gives off light only while lit; a repeater relay captured right
with nobody in the workshop (the box's chunk is kept ticking while it is tried, and the test fails
without that); a lever marked with the stick, thrown by a right-click on the miniature, lighting a
lamp beside it and going dark when thrown back. The handle is marked in the workshop with a stick
kept in the builder's pack beside the way out (since moved, with the way out, onto the bench that
stands beside the box, so the pack keeps no slots for either).

Storage from a chest built into the box is gone; the bench has a **functional slot** instead, and
the finished miniature works as the block put in it (`Functions`, one small kind per sort of
block, each making the `Function` a placed miniature holds). Menus that keep nothing (crafting
table, stonecutter, loom, smithing table, grindstone, cartography table, enchanting table counting
real bookshelves, ender chest, the anvils, which wear through as an anvil does); 27-slot storage
(any chest, barrel, shulker box; a trapped one signals while open); and the furnaces, brewing stand
and jukebox, each a real vanilla block entity the miniature holds, ticks and saves, opened with
vanilla's own menu. Its things and progress ride on the item in custom data beside the build
(`function_state`), so they survive breaking and placing. Five small mixins let vanilla menus stay
open at a spot that holds a miniature rather than the block, keep a held furnace from setting a
furnace into the world as it lights, and hold every plain slot over something a miniature keeps
to "no box in a box". Hoppers and comparators reach what a miniature keeps. A miniature from
before the slot, with storage counted as slots and its things in a container component, is read
back as a chest (or barrel) function holding them.

**A seat**: a cushion in the functional slot. A cushion is an item that puts down an entity, not a
block, so the kinds are asked of the item. Sitting makes a `Seat`, an empty block display gone
as its rider gets up, rather than a vanilla cushion, which would be drawn over the build and could be
hit for a free cushion. Leaving while seated saves it with the player, as any vehicle is; it is
cleared as they come back, once they have been stood up.

**Slab format**, chosen with the size: an even N, a box N/2 high, a miniature half a block high on
the half clicked. (Since then not chosen: a build standing wholly in the bottom half of the box, or
wholly in the top, finishes as a slab of that half, and anything else as a block.) The cells are stored as before with an optional `height` beside `n` (absent for
a block). **Majority material**: a placed miniature breaks, is quicker with the tool of, and sounds
like the block filling most of its build as built; with the wrong tool it is as slow as that block
is, and still drops whole, data, name and contents kept. The breaker's client is kept in step by
setting their own break speed attribute while they break one (`Breaking`), and told the majority
block as the position's material (`PandoricalApi.blockMaterials()`), so its own steps, landings,
hits, cracks and break sound and crumble as the build; the server plays the build's sounds and
dust to everyone else. **Names**: typed on the bench, carried
as the item's custom name, kept through placing and re-editing, used for menu titles. **Facing**:
a miniature is placed with its front, the box's south side, to its placer; the block state keeps
the facing, and another miniature sharing the block keeps its own. Built full size, it stands as
the miniature does: its facing is one more turn after the dialog's (`MiniatureBlockEntity.standing`).

`Behaviours` covers these too: the slot's refusals (a beacon, a lectern, stone, a chest with
something in it) and giving a block back; a crafting-table miniature opening a crafting menu that
stays open; a furnace miniature smelting while placed, staying a miniature while lit, keeping its
things and progress through being broken and placed and finishing where it left off, refused by
the bench while full and handing its furnace back to the slot once empty; a named chest miniature
keeping three diamonds and its name through three rounds of breaking and placing with none spilled,
its slots refusing a shulker box; a mostly-stone miniature breaking as stone does, slower by hand
than with a pickaxe, and by hand still dropping whole with its build, name and diamonds, none
spilled; a mostly-wool one sounding and breaking like wool; and a slab: half a block of
material for a solid slab, nothing whole withdrawn from the half left, nothing placed above its
box, bottom and top placement with the right shape, and the slab taken apart again giving back
its one block exactly.

**Copying** (`Copying`, and the Copy tab in `BenchScreen`): the bench screen has two tabs, Build
and Copy, swapped in place with Pandorical's `visible` prop rather than reopened. Pandorical has no
tab component, and a hidden `inventory_grid` still leaves its vanilla slots where it put them, so
each grid not on the tab shown is also moved far off the screen, slots and all (one grid per slot
set, moved, never two grids for one slot). The menu has three server slots: the functional slot (a
window on the ledger, as before), the copy's input (the viewer's own, given back in
`Container.stopOpen` as vanilla gives back a crafting grid, dropped if they have gone), and the
output. The output is worked out every time it is asked for: it shows only while the Copy tab is up,
the bench still stands with its viewer in reach, nobody is in its box or trying a build out, every
material is held and any block needed is in the functional slot. The cost is the original's look as
built, counted by the same state to material mapping as building and breaking in the box
(`Visits.materialOf` and `blocksIn`, a door's or tall plant's upper half and a bed's head counted
with their other half), converted to the bench's size per material as `ceil(cells * Nbench^3 /
Nmini^3)`. Taking it charges in one step, checked again at that moment: through `removeItem` for a
click, a drop or a double click, and through `setItem(EMPTY)` for a shift-click or number key,
which move the shown stack first and empty the slot after (should that ever find the bench unable
to pay, the copy is taken back off the viewer). One copy a tick, so a shift-click takes one. The
copy is made fresh from the looks, function and name, so nothing the original holds comes with
it; an anvil function needs any anvil and takes the spent one's wear. A screen whose bench is gone
or whose viewer has walked off is closed four times a second, which gives the input back. Making
the mapping one function for building and copying also gave a potted plant back its pot, and a
candle cake its cake, when broken in the box: both were charged as placed and refunded nothing.

`Behaviours` covers copying through the bench's own menu, opened by a right-click and clicked with
`AbstractContainerMenu.clicked` as a click packet arrives: a shed of two planks and a door built
from the pack costs exactly that, and its copy charges the same (two planks, one door) with the
shed left in the slot and its name and maker carried; a shift-click takes one copy and charges
once; no door, no copy, and a click takes and spends nothing; a copy shown, then the door drained
before it is taken, gives nothing and charges nothing by click, shift-click, number key or a direct
take; a bench with somebody in its box shows no copy; closing the screen gives the shed back; a
build cut 3 to a side copied at a bench cutting 4 costs 3 stone for 1 cell and 12 cobblestone for
5; a chest-working miniature holding three diamonds needs a chest, and its copy works as a chest,
holds nothing and keeps its name while the original keeps its diamonds and the chest is spent; a
chipped anvil serves for an anvil and the copy is chipped; and breaking the bench with the screen
open closes it and gives the original back. Not clicked through: the tab buttons are pressed by
calling `BenchScreen.showTab` (what their action handler calls) rather than sending the button's
packet, and two players at one bench is not tested, as the test has one client; it rests on the
take being checked against the shared ledger and functional slot at the moment of taking.

**Building full size** (`Constructing`, `ConstructScreen`, `Preview`, `Transform`): a sneaking, empty-handed right-click on a
placed miniature opens a Pandorical dialog listing its cost at full size (`Copying.cells` with no conversion: one block a
cell, a door once, a double slab two) against the player's pack, hotbar and off hand, with Construct, Preview, and the
turn, mirror, upside-down and reset buttons. The anchor never turns: the miniature's block is cell (0, 0, N-1), so the build
runs east, north and up; a transform turns the content inside the same N by N box. Upside down is done by property (halves,
slab type, vertical facings, attach face, hanging, vertical direction, up and down sides); a block with none whose shape is not
the same either way up is kept as it is and counted, two-high blocks are kept upright, and if a kept block could not survive
where it lands (asked of the world as it would be, through `Overlay`) the construct is refused. The transform is kept on the
block entity only. Construct surveys again on the server at that moment: every non-air target air or replaceable and free
of entities that block building, inside the build height and world border, not under spawn protection, `mayBuild`, not in
the workshop, Pandorical trust for fire, lava and TNT, every chunk loaded; then the materials are taken all or none (none in
creative), the miniature's own loot is given back (inventory, else at the feet), the blocks are set with
`UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE` as `Miniature.build` does, and the build is settled once as vanilla settles a placed
structure: the world beside each edge face updated against the build, each block's shape against its neighbours (through
`updateOrDestroy`, so anything unsupported drops as an item rather than vanishing), and `updateNeighborsAt` for every block.
One place sound. The preview is particles to that player alone twice a second: white dust along the box's edges, green dust on the
footprint's outline at the base, red dust on every spot in the way; it stops on a toggle, past 32 blocks, another dimension,
the miniature gone, or two minutes.

**A handle or a function, never both.** `Looks.hasHandle` is false whenever a function is present, so an older miniature with
both keeps its function and contents and ignores its handle. The bench refuses a block in the functional slot while a handle is
marked, the stick refuses to mark one while the slot holds a block, finishing refuses both, and re-editing brings back only the
function. Clicks: sneak with an empty hand opens the dialog; otherwise a handle miniature works its handle on any click (a
sneaking click with a non-block item through Fabric's use event, the item's use in the air that tick refused), a function
miniature opens its function, and a sneaking click with a block places it as vanilla does. On entering the box the first three
times (until a handle is marked), three chat lines explain the handle; the stick carries a name and lore saying the same.

`Behaviours` covers it (`oneOrTheOther`, `fullSize`, `transforms`, `handles`), driven through `useItemOn` with the player
sneaking and the dialog's buttons pressed through `ScreenRegistry.handleAction`, the server's handler for a button's packet:
the cost equals the copy's; short, refused with nothing taken or placed; dirt in the way refused and found, grass not; the door
drained after the dialog showed ready, refused; everything carried, built at the anchor with the corner, the far north-east top,
the door's halves, the stair and the slabs checked by position, charged exactly, the miniature back with its name, build and
diamonds; creative charged nothing; a slab built two high; a quarter turn, a mirror and upside down each placed where expected
with stairs and slabs turned, the turn kept through closing and reopening; an upside-down torch refused until reset; a handle
worked by a plain click and a sneaking stick, not by a sneaking empty hand (which opens the dialog), and a sneaking cobblestone
placed on top; an old handle-and-chest opening as a chest and keeping its diamonds; the bench refusing a handle and a function
together each way round and at finish. Not clicked through: the buttons' packets are not sent from the client (the handler is
called with the packet the button would send), and the Construct button's disabled look is not checked on the client.

**Worn as something** (`Worn`): what is made to be worn on the head goes in the functional slot
too, and the miniature, worn, is that thing: what the game reads off it (armour, durability and
repair, enchantments, a mob's head's halved sight, a netherite helmet's keeping out of fire) is
copied onto the miniature as components, and the thing itself is kept whole beside the looks, given
back as it is now when the miniature is broken down or edited again. Worn through, the thing goes and
the miniature stays, worn as nothing. Not its drawing: worn, the build is what is drawn. What the
game asks by item or tag (a carved pumpkin to an enderman, a golden helmet to a piglin, a turtle
shell's breath, an anvil's enchantments) is answered by Pandorical's `wornAs`, and gold built into
the miniature is gold to a piglin whatever it is worn as (`wornAsGold`). The build decides none of
the numbers: a helmet's armour comes from the helmet.

**Beside the box** (`Stations`, `ConsoleScreen`, `WorkshopModel`): along the box's west side, facing
it, stand the bench's console and chests of what the bench holds; off its front right corner, the
model on its stand. The console, right-clicked, is where a builder names the miniature, chooses its
redstone response and texture, shows it worn, marks the handle and steps out, so the pack keeps no
reserved slots. The chests are windows on the bench, as a builder's pack is, one slot to a material,
so builders share one stock and no pack size limits the palette. While the build is to be shown worn
(asked for on the console, or something worn on the head in the functional slot), a figure in the
skin of whoever stepped in first wears it beside the stand; figures and models a stopped server left
standing are swept as builders come back.

**Sharing a block** (`Sharing`, `OtherHalf`, `Toppers`): a miniature slab shares its block as two
slabs do in Mixed Slabs, with another miniature slab, any plain slab, or, with Mixed Slabs loaded,
any of its toppers (a torch, a carpet, a lever, a pressure plate, a button, a candle), worked through
Mixed Slabs' `MixedSlabsApi`, reached by reflection so Minicraft runs without it. The other half is
kept on the miniature's block entity and drawn by display entities; a placed slab's tool and drops
are its own, a topper's signal, light and press are Mixed Slabs' own, and hitting the top knocks a
topper off and leaves the miniature. Placing refuses where an entity stands in the half, as vanilla
does. `SharingHalves` covers each pairing, every topper and signal in Mixed Slabs' palette, the
drawing, the drops and the knock-off.

**View through** (`HatView`): for a miniature meant to be worn, the console chooses what its wearer
sees through it: as worn (a carved pumpkin's view for a carved pumpkin, none otherwise), clear, a
carved pumpkin's, frost, or a tint in any dye's colour. Only the camera overlay changes: what it
counts as stays keyed to the functional slot, so a miniature worn as a carved pumpkin and seen
through clear still keeps endermen calm, and one worn as a helmet with a pumpkin's view does not.
The view rides on the item, back onto the bench, onto copies, and stays when the helmet is worn
through.

**Held as a weapon** (`Wielded`, `Outlines`, `MiniatureItem`): a sword or a spear in the functional
slot makes the miniature, held, that weapon, kept and given back as a helmet is. The weapon decides
how it fights (damage and speed, a spear's charge and reach, durability, repair, enchantments) and
the build only how it looks: a bigger or diamond-filled build is no better a sword. A sword's sweep
and an enchanting table's offers, asked by tag, come through Pandorical's `wornAs`. Only swords and
spears, by their tags: a bow, crossbow, trident or mace works by its item class, and is refused.
Its box shows the weapon's own sprite as stained-glass panes in its middle slice (outlines written
from the vanilla jar by `generate_outlines.py`, as a server has no textures; another mod's weapon
shows an iron one's), and the held model takes the sword's or the spear's own hand transforms by the
weapon component it carries, so a build over the outline is held as the weapon is. The figure holds
the build rather than wearing it, and the hat settings are off. Held as a weapon it is set down only
when sneaking, so a spear's charge never plants it.

Known limits of the behaviours as built:

- A miniature is powered from underneath while it is tried: the floor under the box becomes
  redstone blocks. A circuit has to reach the floor to respond.
- A miniature with both a handle and a response to redstone powers whatever is beside it while
  its handle is on, and that can power it back, so it shows its powered look whenever the handle
  is on.
- Some blocks cannot be worked as and are refused in the slot: beacon, lectern, campfire, crafter,
  dispenser, dropper, hopper, bell, note block, composter, cauldron, bed, respawn anchor, decorated
  pot, chiseled bookshelf, shelf. Each either draws its work on the block itself or works through
  its own block state, which a miniature does not have.
- A working miniature does not show it: no lit furnace face, no opening lid.
- Two miniature slabs share a block, but are not one double miniature: each keeps its own
  build, and each drops as itself.

Pandorical 15.27.0 carries the two extensions, each a new channel behind a capability, each with
its frozen byte sample, and its full suite passes: `scaled_structures` (`StructureApi.setScale`)
and `block_shapes` (`PandoricalApi.blockShapes()`, answered on the client by one mixin on a block
state's shape and collision, which costs one flag check while no shapes are set).

Pandorical 15.30.0 adds a third, `block_materials` (`PandoricalApi.blockMaterials()`): the block
state a position sounds and crumbles as, set from the miniature's majority block beside its shape
and cleared with it, and answered on the client by small mixins on the step, landing, mining and
break lookups, each one flag check while no material is set.

Step 9: block-tip's card for a miniature (its N, who made it, what it does) and for a bench (its
size, its materials, whether it is in use); the maker recorded on the item as it is finished;
the bench's look (a spruce worktable three quarters of a block high, a ruled cutting mat on top
and a drawer in each side, with an iron arm from a back corner holding vanilla's spyglass over the
mat like a loupe; its shape is the 12-pixel body, which Pandorical sends to clients with the
content sync) and the miniature item (a cottage on a plinth), drawn by `generate_textures.py` from vanilla's own; the mod icon;
and a README covering the loop, the behaviours and the limits. The card is untested in a run:
block-tip is not on the gametest classpath.

The miniature item draws its own build on a Pandorical 15.30 client: `pandorical/items/miniature.json`
is a `pandorical:cells` model reading the `miniature` key, which such a client loads in place of
`items/miniature.json`; the cottage stays the plain model, for older clients and for a stack with
no build. Pandorical's `CellsItems` gametest pictures it.

A miniature moved by something that neither places nor breaks it keeps its drawing with it. Big
Boats takes the block entity first and clears the block with no neighbour update, so neither removal
hook runs, and docking sets the block and loads the block entity back without placing it. Each tick,
a miniature block entity removed since the last one has its drawing cleared if the block there is no
longer a miniature (a chunk unloading never changes it), and one that arrived is drawn once its
chunk's entities are in and nothing of its drawing is there. `Behaviours.shipped` makes both moves.

**Building together**: a bench's box takes any number of builders at once. The project keeps who is inside as
an ordered map of id to name (`occupants`, saved; the old single `occupant` is still read), and each builder's
visit stays on their own player as before, so every pack is put aside and given back on its own, crash-safe as
one was. Stepping in now first closes any open menu and runs the inventory menu's own close, so a stack on the
cursor or in the little crafting grid goes aside with the pack; stepping out closes any menu (a crafting table,
stonecutter or anvil built in the box would hand its grid back on closing), and clears the cursor and the grid
before the pack is emptied, so no window rides out on either. One budget: the windows are views and nothing
more. Placing is checked against the ledger at the head of `BlockItem.place` and spent at its return, breaking
refunds from the broken state (air gives nothing), all on the server thread, so two places at the last cell are
served one after the other and the second refused, and one block broken twice gives back once. After every
change to the budget (a place, a break, loading, withdrawing) every builder of that plot who is on the server
has their windows laid out again. Withdrawing takes only whole blocks the ledger holds; a window is never
material (nothing counts it, it cannot be dropped, thrown or put away, and it is cleared on the way out), so
withdrawing under builders' windows cannot make any. Finishing and trying out, re-editing, copying and
resizing wait for an empty box, and the refusal names who is in (`Bench.busyMessage`); nobody is pulled out.
Loading, the name, the functional slot and the redstone choice are fine while people build, not during a
capture. The bench screen has a line naming who is building, kept current four times a second; block-tip's
card says how many. Once a second the ledger is set straight against the visits: a builder on the server
whose visit is not this box is no longer counted, and one in the box who is not counted is added. One who has
logged out in the box is still counted, as their visit is still on them. No cap on builders: nothing per
builder grows past a list of names.

`SharedBox` covers it, with the client's player and a stand-in (a Fabric `FakePlayer` put on the player list,
as Learning Blocks' `Together` does) both stepping in: both packs put aside and given back slot for slot;
both windows showing the stone; finishing, trying out and resizing refused with two in and the refusal naming
both; the bench unbreakable by a third player; one cell of stone left, placed by one, the other's window empty
and her stale stack refused, given back by a break and placed by her; the last cell placed by both in one task
(one gets it, one block stands, nothing below zero) and one block broken by both in one task (one cell back);
two stone loaded from outside reaching both windows and withdrawn again, a second withdraw from one cell giving
nothing; one leaving with stone on the cursor and in the crafting grid and coming out with exactly his pack,
and the inventory screen's close afterwards bringing nothing; the ledger keeping the other through three
seconds of watching and through a save, by name; the first stepping back in beside her, then both out, and the
build finishing. What the stand-in cannot show: she has no client, so her windows are read from the server's
copy of her pack and never drawn, her places and breaks are the handler's calls rather than packets, "the same
tick" is two calls in one server task (which is how two packets in one tick are handled, but no network race
is staged), and a second client's screen, motes and handle hint are not seen.

**Changing the size with material in** (`Ledger.resize`, `Bench.changeSize`; `Bench.changeFormat` until the format was read from the build): lossless. Each
material keeps, beside its cells, a sliver: an exact fraction of a block (two `BigInteger`s, saved as "num/den" under
`slivers`) that the current size could not cut. A change works from the exact amount held, cells over the old N³
plus the sliver: the new cells are that times the new N³, rounded down, and the rest, less than one new cell,
is the new sliver. Whole blocks come through exactly; nothing is ever rounded up, so no material is made, and
nothing is rounded away, so 4 to 5 and back to 4 gives back the very cells. A sliver is never spent or withdrawn,
and stays on a broken bench's item as crumbs do (`Leftovers`), to be there when it is placed again. Choosing a size for a bench with none folds in slivers kept from
before. The size and the format change only with nobody in the box, no try-out running and nothing built in it
(cells placed at one size mean nothing at another); the refusal says which. The format, once chosen
here, is no longer chosen at all: it is read from the build at finish. A change
clears the handle, as the box is empty. "Choose another size" is always on the bench's screen and opens the size
screen with the current size greyed out and a Keep button; there is no confirmation, since nothing can be lost,
and the overlay names any material with a sliver set aside. Material held as crumbs is cut again too, rather than
thrown away as choosing another size used to.

`SharedBox.reslice` covers it: three stone at 4 to 8 is exactly 3 x 512 cells and withdraws as three stone; 101
stone and 5 planks at 4 to 5 round down to 197 and 9 (never above the exact amount, never a cell below), with the
stone's sliver kept; back to 4 gives 101 and 5 exactly with no sliver left; round trips 4, 8, 4 and 4, 7, 13, 16,
3, 4 come home exact; the slivers survive a save and fold back in when read; refused with a block built in the
box (size and format, nothing touched), with somebody inside, and during a try-out; a slab made with material in,
refused an odd size, made a block again without re-slicing; and stepping in afterwards shows the budget as cut.

Where the build differs from the plan so far:

- No world border yet: a builder who strays past the bounds is brought back to the arrival spot,
  which works on any client. The per-player border from pvp-dimensions is still the nicer edge.
- No block picker yet: the pack shows up to 35 materials, which is plenty for most builds.
- The box's edges are drawn with motes once a second, for the builder alone.

## Tests

Client gametests, as knick-knacks does, through the server's own click and packet paths:

- the budget arithmetic: N³ per block loaded, one per place and break, withdrawal rounded down,
  and never more out than in;
- entering and leaving: the pack the same before and after, flight off again, and the stash
  surviving a save and reload mid-visit;
- the box held still: nothing drops, a sapling does not grow, a piston does not push past the frame;
- capture round trip: a build captured, placed, broken and re-entered comes back cell for cell;
- refusal: a shulker box will not load; an item thrown inside does not leave the dimension;
- the collision shape: a player stands on a miniature slab at its height, and walks through where
  it is empty;
- pictures of a few miniatures in a room, to look at by eye;
- the knick-knacks tick bench, pointed at a room of miniatures.

## Open For Later

- Block-entity blocks as materials, with their contents dropped and only their look kept.
- Fluids: water and lava in a miniature, captured as waterlogging and fluid blocks.
- Ceilings and walls: miniatures placed hanging, as knick-knacks does.
- Sharing: a miniature's data as a file, the way pvp-dimensions presets travel between servers.
