package justfatlard.minicraft.gametest;

import justfatlard.minicraft.Bench;
import justfatlard.minicraft.Looks;
import justfatlard.minicraft.Main;
import justfatlard.minicraft.Miniature;
import justfatlard.minicraft.MiniatureBlock;
import justfatlard.minicraft.MiniatureBlockEntity;
import justfatlard.minicraft.OtherHalf;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Display;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A miniature slab sharing its block, as two slabs do in Mixed Slabs: a slab placed onto it, it
 * placed onto a slab, another miniature slab onto it (the one that works keeps the block, and two
 * that both work refuse), a block that is no slab placed above as ever. Broken, both halves come
 * back; saved and loaded, the other half is still there. With Mixed Slabs loaded, a lever standing
 * on one is flipped by a click on the top half and powers what is beside it, a torch lights it, and
 * a plate goes down under a pig and back up when it is gone, a button lets go by itself, and every
 * topper in its palette stands on one and comes back with it. A half is not placed into a pig.
 * Drawn for a client without Pandorical, the other half shows once, in its own half, and goes
 * with the block.
 */
public final class SharingHalves implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.runCommand("gamemode survival @a");
			List<String> wrong = new ArrayList<>();
			BlockPos start = server.computeOnServer(s -> connection.getServerPlayer().blockPosition()).east(2);
			// Old enough that its handshake counts as over; see Onlookers.
			context.waitTicks(110);
			wrong.addAll(server.computeOnServer(s -> {
				try (AsVanilla vanilla = new AsVanilla(connection.getServerPlayer())) {
					return halves(s, connection.getServerPlayer(), start);
				}
			}));
			if (FabricLoader.getInstance().isModLoaded("mixed-slabs-justfatlard")) {
				wrong.addAll(server.computeOnServer(s -> {
					try (AsVanilla vanilla = new AsVanilla(connection.getServerPlayer())) {
						return toppers(s, connection.getServerPlayer(), start.south(3));
					}
				}));
				wrong.addAll(server.computeOnServer(s -> everyTopper(s, connection.getServerPlayer(), start.south(9))));
				wrong.addAll(server.computeOnServer(s -> knockedOff(s, connection.getServerPlayer(), start.north(2))));
				// A button on a miniature is pressed by a click on the top half and lets go by itself.
				BlockPos button = start.south(12);
				server.runOnServer(s -> {
					placeOnFloor(s.overworld(), connection.getServerPlayer(), button, slab(Blocks.STONE.defaultBlockState()));
					use(s.overworld(), connection.getServerPlayer(), new ItemStack(Items.STONE_BUTTON), button, Direction.UP, 1.0);
					use(s.overworld(), connection.getServerPlayer(), ItemStack.EMPTY, button, Direction.SOUTH, 0.75);
				});
				context.waitTicks(5);
				if (server.computeOnServer(s -> s.overworld().getBestNeighborSignal(button.east())) == 0) wrong.add("a click on the top half did not press the button on the miniature, or it let go within five ticks");
				context.waitTicks(30);
				if (server.computeOnServer(s -> s.overworld().getBestNeighborSignal(button.east())) != 0) wrong.add("the button on the miniature stayed pressed");
				// A plate on a miniature goes down under a pig and comes back up once the pig is gone.
				BlockPos plate = start.south(6);
				server.runOnServer(s -> {
					placeOnFloor(s.overworld(), connection.getServerPlayer(), plate, slab(Blocks.STONE.defaultBlockState()));
					use(s.overworld(), connection.getServerPlayer(), new ItemStack(Items.OAK_PRESSURE_PLATE), plate, Direction.UP, 1.0);
					Pig pig = EntityTypes.PIG.create(s.overworld(), EntitySpawnReason.COMMAND);
					pig.setPos(plate.getX() + 0.5, plate.getY() + 0.5625, plate.getZ() + 0.5);
					pig.addTag("minicraft_plate_pig");
					s.overworld().addFreshEntity(pig);
				});
				context.waitTicks(5);
				if (server.computeOnServer(s -> s.overworld().getBestNeighborSignal(plate.east())) == 0) wrong.add("a pig on a plate on a miniature did not press it");
				server.runOnServer(s -> s.overworld().getEntities(EntityTypes.PIG, pig -> pig.entityTags().contains("minicraft_plate_pig")).forEach(Entity::discard));
				context.waitTicks(25);
				if (server.computeOnServer(s -> s.overworld().getBestNeighborSignal(plate.east())) != 0) wrong.add("a plate on a miniature stayed down after the pig was gone");
			} else {
				System.out.println("[minicraft-test] sharing halves: Mixed Slabs is not loaded, so no toppers were tried");
			}
			if (!wrong.isEmpty()) throw new AssertionError(String.join("; ", wrong));
		}
		System.out.println("[minicraft-test] sharing halves passed");
	}

	private static List<String> halves(MinecraftServer server, ServerPlayer player, BlockPos start) {
		ServerLevel level = server.overworld();
		List<String> wrong = new ArrayList<>();
		ItemStack stone = slab(Blocks.STONE.defaultBlockState()), planks = slab(Blocks.OAK_PLANKS.defaultBlockState());
		ItemStack works = Bench.made(Looks.plain(miniature(Blocks.BRICKS.defaultBlockState())).withFunction(Optional.of(Items.CRAFTING_TABLE)),
			new ItemStack(Items.CRAFTING_TABLE), server.registryAccess());

		// A slab onto a miniature slab: one block, the miniature below and the slab above.
		BlockPos a = start;
		placeOnFloor(level, player, a, stone);
		if (level.getBlockState(a).getValue(MiniatureBlock.TYPE) != SlabType.BOTTOM) wrong.add("the miniature slab was not placed as a bottom slab");
		use(level, player, new ItemStack(Items.OAK_SLAB), a, Direction.UP, 1.0);
		MiniatureBlockEntity first = entity(level, a);
		if (level.getBlockState(a).getValue(MiniatureBlock.TYPE) != SlabType.DOUBLE || first == null
				|| !(first.carried() instanceof BlockState slab && slab.is(Blocks.OAK_SLAB) && slab.getValue(SlabBlock.TYPE) == SlabType.TOP)) {
			wrong.add("an oak slab placed onto a miniature slab did not go in its top half");
		}
		if (!level.getBlockState(a.above()).isAir()) wrong.add("the oak slab went in the space above as well");
		if (first != null && first.half() != SlabType.BOTTOM) wrong.add("sharing, the miniature no longer fills the bottom half");
		if (first != null && Math.abs(first.shape().max(Direction.Axis.Y) - 1.0) > 1.0E-6) wrong.add("sharing, the block is not solid to its top: " + first.shape().max(Direction.Axis.Y));
		List<ItemStack> drops = Block.getDrops(level.getBlockState(a), level, a, level.getBlockEntity(a), player, ItemStack.EMPTY);
		if (drops.stream().noneMatch(drop -> drop.is(Main.MINIATURE_ITEM)) || drops.stream().noneMatch(drop -> drop.is(Items.OAK_SLAB))) {
			wrong.add("broken, the shared block did not give back both: " + drops);
		}
		List<CompoundTag> slabDrawn = drawn(level, a, OTHER_PIECE);
		if (slabDrawn.size() != 1 || !blockName(slabDrawn.get(0)).equals("minecraft:oak_slab") || Math.abs(lift(slabDrawn.get(0))) > 1.0E-4) {
			wrong.add("the oak slab sharing a miniature's block is not drawn once, as itself, in place: " + slabDrawn);
		}
		if (first == null) return wrong;
		BlockEntity loaded = BlockEntity.loadStatic(a, level.getBlockState(a), first.saveWithFullMetadata(server.registryAccess()), server.registryAccess());
		if (!(loaded instanceof MiniatureBlockEntity again) || !(again.carried() instanceof BlockState kept && kept.is(Blocks.OAK_SLAB)) || again.half() != SlabType.BOTTOM) {
			wrong.add("saved and loaded, the shared block lost its other half");
		}

		// A miniature slab onto a slab: the miniature takes the block and keeps the slab below it.
		BlockPos b = start.east(2);
		level.setBlockAndUpdate(b, Blocks.STONE_SLAB.defaultBlockState());
		use(level, player, planks.copy(), b, Direction.UP, 1.0);
		MiniatureBlockEntity onto = entity(level, b);
		if (onto == null || onto.half() != SlabType.TOP || !(onto.carried() instanceof BlockState under && under.is(Blocks.STONE_SLAB))) {
			wrong.add("a miniature slab placed onto a stone slab did not take its top half and keep the slab");
		}
		// The stone half asks a player for a pickaxe, as a stone slab does; an explosion, or building the miniature full size, asks no one.
		List<ItemStack> byHand = Block.getDrops(level.getBlockState(b), level, b, level.getBlockEntity(b), player, ItemStack.EMPTY);
		List<ItemStack> byNobody = Block.getDrops(level.getBlockState(b), level, b, level.getBlockEntity(b), null, ItemStack.EMPTY);
		if (byHand.stream().anyMatch(drop -> drop.is(Items.STONE_SLAB))) wrong.add("broken by an empty hand, the shared block gave its stone slab");
		if (byNobody.stream().noneMatch(drop -> drop.is(Items.STONE_SLAB))) wrong.add("taken by no player, the shared block kept its stone slab back");

		// Two plain miniature slabs: the one there keeps the block and carries the other.
		BlockPos c = start.east(4);
		placeOnFloor(level, player, c, stone);
		use(level, player, planks.copy(), c, Direction.UP, 1.0);
		MiniatureBlockEntity pair = entity(level, c);
		if (pair == null || !(pair.other().orElse(null) instanceof OtherHalf.Mini) || pair.half() != SlabType.BOTTOM) {
			wrong.add("a miniature slab placed onto another did not share its block");
		}
		// Its figures, without the anchor its structure hangs on for a Pandorical client, which is drawn as nothing.
		List<CompoundTag> otherFigures = drawn(level, c, OTHER_HALF).stream().filter(piece -> !hasTag(piece, "minicraft_anchor")).toList();
		if (otherFigures.isEmpty() || otherFigures.stream().anyMatch(figure -> lift(figure) < 0.5 - 1.0E-4)) {
			wrong.add("the second miniature sharing a block is not drawn, or not all in the top half: " + otherFigures.size() + " pieces");
		}
		if (drawn(level, c, "minicraft_figure").stream().filter(figure -> !otherFigures.contains(figure)).anyMatch(figure -> lift(figure) > 0.5 + 1.0E-4)) {
			wrong.add("the miniature keeping the block is drawn reaching into the top half");
		}
		level.destroyBlock(c, false);
		if (!drawn(level, c, OTHER_HALF).isEmpty() || !drawn(level, c, "minicraft_figure").isEmpty()) wrong.add("broken, two miniatures sharing a block left their drawing behind");
		placeOnFloor(level, player, c, stone);
		use(level, player, planks.copy(), c, Direction.UP, 1.0);
		pair = entity(level, c);
		long minis = Block.getDrops(level.getBlockState(c), level, c, level.getBlockEntity(c), player, ItemStack.EMPTY).stream().filter(drop -> drop.is(Main.MINIATURE_ITEM)).count();
		if (minis != 2) wrong.add("broken, two miniatures sharing a block gave back " + minis + " miniatures, not both");

		// One that works onto one that does not: it keeps the block, in the half it went into, and carries the plain one.
		BlockPos d = start.east(6);
		placeOnFloor(level, player, d, stone);
		use(level, player, works.copy(), d, Direction.UP, 1.0);
		MiniatureBlockEntity keeper = entity(level, d);
		if (keeper == null || keeper.function() == null || keeper.half() != SlabType.TOP || !(keeper.other().orElse(null) instanceof OtherHalf.Mini carried)
				|| carried.looks().off().at(0, 0, 0).getBlock() != Blocks.STONE) {
			wrong.add("a miniature that works, placed onto a plain one, did not keep the block above it");
		}

		// Two that both work: refused, and nothing changes.
		BlockPos e = start.east(8);
		placeOnFloor(level, player, e, works.copy());
		InteractionResult both = use(level, player, works.copy(), e, Direction.UP, 1.0);
		if (both.consumesAction() || level.getBlockState(e).getValue(MiniatureBlock.TYPE) != SlabType.BOTTOM) wrong.add("two miniatures that both work shared a block");

		// Not into the half a pig stands in, as vanilla places no block into a mob.
		BlockPos g = start.east(12);
		placeOnFloor(level, player, g, stone);
		Pig pig = EntityTypes.PIG.create(level, EntitySpawnReason.COMMAND);
		pig.setNoAi(true);
		pig.setPos(g.getX() + 0.5, g.getY() + 0.5, g.getZ() + 0.5);
		level.addFreshEntity(pig);
		use(level, player, new ItemStack(Items.OAK_SLAB), g, Direction.UP, 1.0);
		if (level.getBlockState(g).getValue(MiniatureBlock.TYPE) != SlabType.BOTTOM) wrong.add("a slab went into a miniature's top half with a pig standing in it");
		pig.discard();

		// A block that is no slab goes above, as ever.
		BlockPos f = start.east(10);
		placeOnFloor(level, player, f, stone);
		use(level, player, new ItemStack(Items.COBBLESTONE), f, Direction.UP, 1.0);
		if (level.getBlockState(f).getValue(MiniatureBlock.TYPE) != SlabType.BOTTOM || !level.getBlockState(f.above()).is(Blocks.COBBLESTONE)) {
			wrong.add("a block that is no slab went into the miniature's empty half");
		}
		return wrong;
	}

	private static List<String> toppers(MinecraftServer server, ServerPlayer player, BlockPos start) {
		ServerLevel level = server.overworld();
		List<String> wrong = new ArrayList<>();
		ItemStack stone = slab(Blocks.STONE.defaultBlockState());

		BlockPos lever = start;
		placeOnFloor(level, player, lever, stone);
		use(level, player, new ItemStack(Items.LEVER), lever, Direction.UP, 1.0);
		if (!(entity(level, lever) != null && entity(level, lever).carried() instanceof BlockState carried && carried.is(Blocks.LEVER))
				|| !level.getBlockState(lever).getValue(MiniatureBlock.CARRIES_SIGNAL)) {
			wrong.add("a lever did not stand on a miniature slab");
			return wrong;
		}
		if (level.getBestNeighborSignal(lever.east()) != 0) wrong.add("a lever just set on a miniature already gives a signal");
		List<CompoundTag> leverDrawn = drawn(level, lever, OTHER_PIECE);
		if (leverDrawn.size() != 1 || !blockName(leverDrawn.get(0)).equals("minecraft:lever") || Math.abs(lift(leverDrawn.get(0)) - 0.5) > 1.0E-4) {
			wrong.add("the lever on a miniature slab is not drawn once, standing on its top: " + leverDrawn);
		}
		use(level, player, ItemStack.EMPTY, lever, Direction.SOUTH, 0.75);
		if (!entity(level, lever).carried().getValue(BlockStateProperties.POWERED)) wrong.add("a click on the top half did not flip the lever");
		if (level.getBestNeighborSignal(lever.east()) != 15) wrong.add("the lever on the miniature does not power what is beside it: " + level.getBestNeighborSignal(lever.east()));

		BlockPos torch = start.east(2);
		placeOnFloor(level, player, torch, stone);
		use(level, player, new ItemStack(Items.TORCH), torch, Direction.UP, 1.0);
		int light = level.getBlockState(torch).getValue(MiniatureBlock.LIGHT);
		if (light != 14) wrong.add("a torch on a miniature slab does not light it as a torch: " + light);
		level.destroyBlock(torch, false);
		if (!drawn(level, torch, OTHER_PIECE).isEmpty()) wrong.add("broken, a miniature left the torch on it drawn where it stood");
		return wrong;
	}

	/**
	 * Hitting the top half, as a player looking at it breaks a block: a torch standing on a miniature
	 * slab comes off by itself and the miniature stays; a slab sharing the block is no topper, and
	 * the whole block breaks, both halves given back, as a mixed slab of two slabs does.
	 */
	private static List<String> knockedOff(MinecraftServer server, ServerPlayer player, BlockPos at) {
		ServerLevel level = server.overworld();
		List<String> wrong = new ArrayList<>();
		ItemStack stone = slab(Blocks.STONE.defaultBlockState());
		placeOnFloor(level, player, at, stone.copy());
		use(level, player, new ItemStack(Items.TORCH), at, Direction.UP, 1.0);
		if (!(entity(level, at) != null && entity(level, at).carried() instanceof BlockState torch && torch.is(Blocks.TORCH))) return List.of("no torch stood on the miniature to knock off");
		hitTop(level, player, at);
		MiniatureBlockEntity left = entity(level, at);
		if (left == null) wrong.add("hitting the torch on a miniature slab broke the miniature too");
		else if (left.carried() != null || level.getBlockState(at).getValue(MiniatureBlock.TYPE) != SlabType.BOTTOM) wrong.add("hit, the torch is still on the miniature slab");
		if (level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(1), item -> item.getItem().is(Items.TORCH)).isEmpty()) wrong.add("the torch knocked off was not dropped");
		if (!level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(1), item -> item.getItem().is(Main.MINIATURE_ITEM)).isEmpty()) wrong.add("knocking the torch off dropped the miniature");

		placeOnFloor(level, player, at, stone.copy());
		use(level, player, new ItemStack(Items.OAK_SLAB), at, Direction.UP, 1.0);
		hitTop(level, player, at);
		if (!level.getBlockState(at).isAir()) wrong.add("hitting the top of a miniature sharing with a slab left " + level.getBlockState(at));
		for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(1))) item.discard();
		return wrong;
	}

	/** Look at the top half of this block from where the player stands, and break it as the player. */
	private static void hitTop(ServerLevel level, ServerPlayer player, BlockPos at) {
		player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, new Vec3(at.getX() + 0.5, at.getY() + 0.8, at.getZ() + 0.5));
		player.gameMode.destroyBlock(at);
	}

	/**
	 * Every topper in Mixed Slabs' palette, one after another onto a bottom miniature slab: carried,
	 * and both back when the block is broken. A floor board, when Wood Floor is loaded, also under
	 * a top miniature slab, and a miniature slab onto a board.
	 */
	private static List<String> everyTopper(MinecraftServer server, ServerPlayer player, BlockPos at) {
		ServerLevel level = server.overworld();
		List<String> wrong = new ArrayList<>();
		ItemStack stone = slab(Blocks.STONE.defaultBlockState());
		JsonObject palette;
		try (InputStream in = SharingHalves.class.getClassLoader().getResourceAsStream("mixed_slabs/slab_palette.json")) {
			palette = JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
		} catch (IOException | RuntimeException e) {
			wrong.add("Mixed Slabs' palette could not be read: " + e);
			return wrong;
		}
		List<Block> toppers = new ArrayList<>();
		for (String list : List.of("toppers", "signals")) {
			for (JsonElement id : palette.getAsJsonArray(list)) {
				BuiltInRegistries.BLOCK.getOptional(Identifier.parse(id.getAsString())).ifPresent(toppers::add);
			}
		}
		Block floor = null;
		for (Block block : toppers) {
			placeOnFloor(level, player, at, stone.copy());
			use(level, player, new ItemStack(block.asItem()), at, Direction.UP, 1.0);
			MiniatureBlockEntity miniature = entity(level, at);
			if (miniature == null || !(miniature.carried() instanceof BlockState carried) || carried.getBlock() != block) {
				wrong.add(block + " did not stand on a miniature slab");
				continue;
			}
			if (palette.getAsJsonArray("floors").contains(new com.google.gson.JsonPrimitive(BuiltInRegistries.BLOCK.getKey(block).toString()))) floor = block;
			List<ItemStack> drops = Block.getDrops(level.getBlockState(at), level, at, miniature, player, new ItemStack(Items.DIAMOND_PICKAXE));
			if (drops.stream().noneMatch(drop -> drop.is(Main.MINIATURE_ITEM)) || drops.stream().noneMatch(drop -> drop.is(block.asItem()))) {
				wrong.add("broken, a miniature carrying " + block + " did not give back both: " + drops);
			}
		}
		if (floor != null) {
			// Under a top miniature slab: placed from below into the bottom half.
			level.setBlockAndUpdate(at.below(), Blocks.AIR.defaultBlockState());
			level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
			level.setBlockAndUpdate(at.above(), Blocks.STONE.defaultBlockState());
			use(level, player, stone.copy(), at.above(), Direction.DOWN, 0.0);
			if (level.getBlockState(at).is(Main.MINIATURE) && level.getBlockState(at).getValue(MiniatureBlock.TYPE) == SlabType.TOP) {
				use(level, player, new ItemStack(floor.asItem()), at, Direction.DOWN, 0.0);
				if (!(entity(level, at).carried() instanceof BlockState under && under.is(floor))) wrong.add("a floor board did not lie under a top miniature slab");
			} else {
				wrong.add("a miniature slab placed under a block was not a top slab");
			}
			// A miniature slab onto a board takes the top half.
			level.setBlockAndUpdate(at.above(), Blocks.AIR.defaultBlockState());
			level.setBlockAndUpdate(at.below(), Blocks.STONE.defaultBlockState());
			level.setBlockAndUpdate(at, floor.defaultBlockState());
			use(level, player, stone.copy(), at, Direction.UP, 0.0625);
			MiniatureBlockEntity onBoard = entity(level, at);
			if (onBoard == null || onBoard.half() != SlabType.TOP || !(onBoard.carried() instanceof BlockState board && board.is(floor))) {
				wrong.add("a miniature slab placed onto a floor board did not share its block");
			}
		} else {
			System.out.println("[minicraft-test] sharing halves: Wood Floor is not loaded, so no floor board was tried");
		}
		level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
		return wrong;
	}

	private static final String OTHER_PIECE = "minicraft_other_piece";
	private static final String OTHER_HALF = "minicraft_other_half";

	/** The saved data of each block display drawn at this block with this tag: what a client without Pandorical is sent. */
	private static List<CompoundTag> drawn(ServerLevel level, BlockPos at, String tag) {
		List<CompoundTag> out = new ArrayList<>();
		for (Display.BlockDisplay piece : level.getEntitiesOfClass(Display.BlockDisplay.class, new AABB(at).inflate(0.01), piece -> piece.entityTags().contains(tag))) {
			TagValueOutput saved = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
			piece.saveWithoutId(saved);
			out.add(saved.buildResult());
		}
		return out;
	}

	private static boolean hasTag(CompoundTag display, String tag) {
		return display.getListOrEmpty("Tags").stream().anyMatch(saved -> saved.asString().orElse("").equals(tag));
	}

	private static String blockName(CompoundTag display) {
		// Saved as a block state is in an entity: under id, where a block state alone has Name.
		CompoundTag state = display.getCompoundOrEmpty("block_state");
		return state.getString("id").or(() -> state.getString("Name")).orElse("");
	}

	/**
	 * How far up its block a display is drawn: its translation's height, read from either form a
	 * transformation is saved in, and below the block when it cannot be read, so no check passes on it.
	 */
	private static double lift(CompoundTag display) {
		Tag transformation = display.get("transformation");
		float y = Float.NaN;
		if (transformation instanceof CompoundTag parts) y = parts.getListOrEmpty("translation").getFloatOr(1, Float.NaN);
		if (transformation instanceof ListTag matrix && matrix.size() == 16) y = matrix.getFloatOr(7, Float.NaN);
		return Float.isNaN(y) ? -1 : y;
	}

	/** A miniature slab cut 2 to a side, its one layer all of this block. */
	private static ItemStack slab(BlockState state) {
		return Looks.plain(miniature(state)).toItem();
	}

	private static Miniature miniature(BlockState state) {
		return new Miniature(2, 1, List.of(state), new byte[] {1, 1, 1, 1});
	}

	/** Placed as a player places it, on the top of a stone floor laid under it: a copy, as placing spends the stack. */
	private static void placeOnFloor(ServerLevel level, ServerPlayer player, BlockPos at, ItemStack stack) {
		level.setBlockAndUpdate(at.below(), Blocks.STONE.defaultBlockState());
		level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
		level.setBlockAndUpdate(at.above(), Blocks.AIR.defaultBlockState());
		use(level, player, stack.copy(), at.below(), Direction.UP, 1.0);
		if (!level.getBlockState(at).is(Main.MINIATURE)) throw new AssertionError("could not place a miniature at " + at + " to test with: " + level.getBlockState(at));
	}

	/** A right-click with this in hand on that face of a block, this high up it. */
	private static InteractionResult use(ServerLevel level, ServerPlayer player, ItemStack stack, BlockPos on, Direction face, double high) {
		player.setItemInHand(InteractionHand.MAIN_HAND, stack);
		Vec3 at = new Vec3(on.getX() + 0.5 + face.getStepX() * 0.5, on.getY() + high, on.getZ() + 0.5 + face.getStepZ() * 0.5);
		return player.gameMode.useItemOn(player, level, stack, InteractionHand.MAIN_HAND, new BlockHitResult(at, face, on, false));
	}

	private static MiniatureBlockEntity entity(ServerLevel level, BlockPos at) {
		return level.getBlockEntity(at) instanceof MiniatureBlockEntity miniature ? miniature : null;
	}
}
