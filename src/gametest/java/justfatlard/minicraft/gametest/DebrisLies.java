package justfatlard.minicraft.gametest;

import justfatlard.minicraft.Main;
import justfatlard.minicraft.dream.Dreaming;
import justfatlard.pandorical.gametest.Pictures;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Debris in newly generated land: there with nothing set, none once switched off, never more
 * to a chunk than the amount allows, thick at the foot of a cliff and thin in the open, larger against
 * the cliff than further out, toadstools by the trunks, what falls from trees only under leaves, the
 * local rock and old bones on a desert, large pieces rarer than small, all of it on open natural ground and
 * none in a village's houses or streets or in the dream, the large ones a step further off. It is
 * built over, gone with its ground, and worth nothing; the small is walked through, and the large is
 * solid exactly where it is drawn.
 */
public final class DebrisLies implements FabricClientGameTest {
	private static final int GATHERS = 4, USUAL = 4 * GATHERS, MOST = 40 * GATHERS;
	private static final int REACH = 3;
	private static final Set<String> LARGE = Set.of("boulder", "rubble");

	private record Piece(BlockPos pos, BlockState state) {}

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = Pictures.world(context, 4242)) {
			TestServerContext server = world.getServer();
			world.getConnection().waitForChunksRender();
			server.runOnServer(s -> s.getPlayerList().op(world.getConnection().getServerPlayer().nameAndId()));

			drawnAsSolid(context);
			colouredAsTheirTrees(context);
			server.runOnServer(s -> inNobodysWay(s.overworld()));

			check(!server.computeOnServer(s -> generated(s.overworld(), new BlockPos(3300, 64, 3000), USUAL)).isEmpty(), "no debris with nothing set");

			// Looked for in land none of the rest goes near: what generated before the switch keeps its debris.
			set(server, "debris false");
			context.waitTicks(2);
			check(server.computeOnServer(s -> generated(s.overworld(), new BlockPos(-9000, 64, 9000), MOST)).isEmpty(), "debris lies about with its switch off");

			set(server, "debris true");
			set(server, "debrisAmount " + MOST / GATHERS);
			context.waitTicks(2);

			String woods = server.computeOnServer(s -> {
				ServerLevel level = s.overworld();
				List<Piece> found = generated(level, biome(level, Biomes.FOREST), MOST);
				int woody = 0;
				Set<String> kinds = new TreeSet<>();
				for (Piece piece : found) {
					String name = path(piece.state());
					kinds.add(name.endsWith("_branch") ? "branch" : name);
					if (!name.endsWith("_branch") && !Set.of("twigs", "toadstools").contains(name)) continue;
					woody++;
					boolean leaves = false;
					for (int y = 1; y < 40 && !leaves; y++) leaves = level.getBlockState(piece.pos().above(y)).getBlock() instanceof LeavesBlock;
					check(leaves, name + " with no tree over it at " + piece.pos());
				}
				check(kinds.equals(new TreeSet<>(Set.of("pebbles", "twigs", "toadstools", "boulder", "rubble", "branch"))), "a forest has only " + kinds);
				check(woody < found.size(), "a forest has nothing but what fell from its trees");
				rarer(found);
				// Among the small litter, by whether a trunk is within two blocks: toadstools, all of it.
				int[] byTrunk = new int[2], further = new int[2];
				for (Piece piece : found) {
					String name = path(piece.state());
					if (!Set.of("twigs", "toadstools").contains(name)) continue;
					int[] here = BlockPos.betweenClosedStream(piece.pos().offset(-2, 0, -2), piece.pos().offset(2, 1, 2))
						.anyMatch(near -> level.getBlockState(near).is(BlockTags.LOGS)) ? byTrunk : further;
					if (name.equals("toadstools")) here[0]++;
					here[1]++;
				}
				String told = "toadstools by trunks " + Arrays.toString(byTrunk) + " further out " + Arrays.toString(further);
				check(byTrunk[1] > 50 && rate(byTrunk, 0, 1) > 0.12, "too few " + told);
				check(rate(further, 0, 1) < 0.12 || further[0] < 3, "too many " + told);
				return found.size() + " pieces, " + woody + " off trees, " + told;
			});
			String sands = server.computeOnServer(s -> {
				ServerLevel level = s.overworld();
				List<Piece> found = generated(level, biome(level, Biomes.DESERT), MOST);
				check(!found.isEmpty(), "a desert has no debris");
				rarer(found);
				check(found.stream().anyMatch(piece -> path(piece.state()).equals("bones")), "a desert has no old bones");
				List<Piece> onSand = found.stream().filter(piece -> Set.of("pebbles", "boulder", "rubble").contains(path(piece.state()))
					&& level.getBlockState(piece.pos().below()).is(Blocks.SAND)).toList();
				// A patch of sand from the next chunk can come in under a piece already lying there.
				List<Piece> strange = onSand.stream().filter(piece -> !piece.state().toString().contains("rock=sandstone")).toList();
				check(onSand.size() > 50 && strange.size() * 50 <= onSand.size(), "not the local rock on desert sand, of " + onSand.size() + ": " + strange);
				return found.size() + " pieces, " + strange.size() + " strange to it";
			});

			set(server, "debrisAmount 10");
			context.waitTicks(2);
			String hills = server.computeOnServer(s -> gathered(s.overworld(), biome(s.overworld(), Biomes.WINDSWEPT_HILLS)));
			set(server, "debrisAmount " + MOST / GATHERS);
			context.waitTicks(2);

			String village = server.computeOnServer(s -> {
				ServerLevel level = s.overworld();
				var structures = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
				var wanted = HolderSet.direct(List.of("village_plains", "village_desert", "village_savanna", "village_taiga").stream()
					.map(name -> structures.getOrThrow(ResourceKey.create(Registries.STRUCTURE, Identifier.withDefaultNamespace(name)))).toList());
				var at = level.getChunkSource().getGenerator().findNearestMapStructure(level, wanted, new BlockPos(-4000, 64, -4000), 100, true);
				check(at != null, "no village to find");
				BlockPos middle = at.getFirst();
				List<Piece> found = generated(level, middle, MOST);
				check(!found.isEmpty(), "no debris in the land about a village");
				int pieces = 0;
				for (StructureStart start : level.structureManager().startsForStructure(middle.getX() >> 4, middle.getZ() >> 4, structure -> true)) {
					if (!structures.getKey(start.getStructure()).getPath().startsWith("village")) continue;
					for (var piece : start.getPieces()) {
						pieces++;
						var box = piece.getBoundingBox();
						for (Piece lying : found) {
							BlockPos pos = lying.pos();
							int off = LARGE.contains(path(lying.state())) ? 3 : 0;
							check(pos.getX() < box.minX() - off || pos.getX() > box.maxX() + off || pos.getZ() < box.minZ() - off || pos.getZ() > box.maxZ() + off,
								"debris in a village's house or street: " + lying);
						}
					}
				}
				check(pieces > 5, "the village has only " + pieces + " pieces to keep clear of");
				return found.size() + " pieces round " + pieces + " of the village's";
			});

			check(server.computeOnServer(s -> generated(s.getLevel(Dreaming.DIMENSION), new BlockPos(500, 64, 500), MOST)).isEmpty(), "debris in the dream");

			System.out.println("[minicraft-test] debris passed: forest " + woods + "; desert " + sands + "; hills " + hills + "; village " + village);
		}
	}

	/** Thick at the foot of cliffs and thin in the open, and larger against the cliff than a few steps out. */
	private static String gathered(ServerLevel level, BlockPos middle) {
		List<Piece> found = generated(level, middle, 10 * GATHERS);
		Set<BlockPos> lying = new HashSet<>();
		Set<BlockPos> large = new HashSet<>();
		for (Piece piece : found) {
			lying.add(piece.pos());
			if (LARGE.contains(path(piece.state()))) large.add(piece.pos());
		}
		// By how the land stands round each: spots, pieces, large pieces; against a cliff, a few steps out, in the open.
		int[][] counts = new int[3][3];
		for (int x = (middle.getX() >> 4) - REACH << 4; x < (middle.getX() >> 4) + REACH + 1 << 4; x++) {
			for (int z = (middle.getZ() >> 4) - REACH << 4; z < (middle.getZ() >> 4) + REACH + 1 << 4; z++) {
				BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z));
				if (!lying.contains(at) && !level.getBlockState(at).isAir() || !level.getFluidState(at.below()).isEmpty()) continue;
				if (level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) > at.getY() + 1) continue;
				int close = rise(level, at, 2), wide = rise(level, at, 6);
				int[] band = close >= 6 ? counts[0] : close <= 1 && wide >= 3 ? counts[1] : wide <= 1 ? counts[2] : null;
				if (band == null) continue;
				band[0]++;
				if (lying.contains(at)) band[1]++;
				if (large.contains(at)) band[2]++;
			}
		}
		String told = "cliff " + Arrays.toString(counts[0]) + " out " + Arrays.toString(counts[1]) + " open " + Arrays.toString(counts[2]);
		check(counts[0][0] > 100 && counts[1][0] > 100 && counts[2][0] > 100, "not land enough of each kind: " + told);
		check(rate(counts[0], 1, 0) > 4 * rate(counts[2], 1, 0), "no thicker at a cliff's foot than in the open: " + told);
		check(rate(counts[0], 2, 1) > 1.5 * rate(counts[1], 2, 1), "no larger against a cliff than further out: " + told);
		return told;
	}

	private static double rate(int[] counts, int of, int in) {
		return counts[in] == 0 ? 0 : counts[of] / (double) counts[in];
	}

	/** How far the ground within some blocks stands over this. */
	private static int rise(ServerLevel level, BlockPos at, int reach) {
		int most = 0;
		for (int dx = -reach; dx <= reach; dx++) for (int dz = -reach; dz <= reach; dz++) {
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.offset(dx, 0, dz));
			if (!level.getBlockState(top.below()).is(BlockTags.LOGS)) most = Math.max(most, top.getY() - at.getY());
		}
		return most;
	}

	/** Every face a solid piece draws has the piece's own shape behind it and none before it, whichever way it lies. */
	private static void drawnAsSolid(ClientGameTestContext context) {
		int faces = context.computeOnClient(client -> {
			int seen = 0;
			for (Block block : debris()) {
				if (!LARGE.contains(path(block.defaultBlockState()))) continue;
				for (BlockState state : block.getStateDefinition().getPossibleStates()) {
					var boxes = state.getCollisionShape(client.level, BlockPos.ZERO).toAabbs();
					List<BlockStateModelPart> parts = new ArrayList<>();
					client.getModelManager().getBlockStateModelSet().get(state).collectParts(RandomSource.create(1), parts);
					int here = 0;
					for (BlockStateModelPart part : parts) for (BakedQuad quad : part.getQuads(null)) {
						double x = 0, y = 0, z = 0;
						for (int i = 0; i < 4; i++) {
							x += quad.position(i).x() / 4;
							y += quad.position(i).y() / 4;
							z += quad.position(i).z() / 4;
						}
						var out = quad.direction().getUnitVec3().scale(0.03);
						Vec3 face = new Vec3(x, y, z);
						check(boxes.stream().anyMatch(box -> box.contains(face.subtract(out))), state + " draws a face at " + face + " with nothing solid behind it");
						check(boxes.stream().noneMatch(box -> box.contains(face.add(out))), state + " is solid beyond its face at " + face);
						here++;
					}
					check(here > 20, state + " draws only " + here + " faces");
					seen += here;
				}
			}
			return seen;
		});
		System.out.println("[minicraft-test] debris: " + faces + " faces drawn where solid");
	}

	/** A branch's leaves take a colour where the tree's do, and none where the tree's own texture has it. */
	private static void colouredAsTheirTrees(ClientGameTestContext context) {
		context.runOnClient(client -> {
			int branches = 0;
			for (Block block : debris()) {
				String name = path(block.defaultBlockState());
				if (!name.endsWith("_branch")) continue;
				branches++;
				Block leaves = BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(name.replace("_branch", "_leaves")));
				var colours = client.getBlockColors().getTintSources(leaves.defaultBlockState());
				boolean coloured = colours != null && !colours.isEmpty();
				if (coloured) {
					var own = client.getBlockColors().getTintSources(block.defaultBlockState());
					check(own.getFirst().color(block.defaultBlockState()) == colours.getFirst().color(leaves.defaultBlockState()), name + " is not the colour of its tree");
				}
				// A branch has several shapes, and which one a spot gets is chance: enough chances to meet them all.
				Set<List<?>> shapes = new HashSet<>();
				for (int seed = 0; seed < 200; seed++) {
					List<BlockStateModelPart> parts = new ArrayList<>();
					client.getModelManager().getBlockStateModelSet().get(block.defaultBlockState()).collectParts(RandomSource.create(seed), parts);
					if (!shapes.add(parts)) continue;
					boolean asks = parts.stream().flatMap(part -> part.getQuads(null).stream()).anyMatch(quad -> quad.materialInfo().tintIndex() >= 0);
					check(asks == coloured, name + (asks ? " is coloured where its tree is not" : " is grey where its tree is coloured"));
				}
				check(shapes.size() == 12, name + " met in only " + shapes.size() + " of its shapes and turns");
			}
			check(branches == 14, branches + " kinds of branch");
		});
	}

	private static void inNobodysWay(ServerLevel level) {
		BlockPos at = Pictures.dryGround(level, 3000, 3000, 24);
		check(debris().size() == 20, debris().size() + " kinds of debris block");
		for (Block block : debris()) {
			BlockState state = block.defaultBlockState();
			String name = path(state);
			level.setBlockAndUpdate(at.below(), Blocks.GRASS_BLOCK.defaultBlockState());
			level.setBlockAndUpdate(at, state);
			check(level.getBlockState(at).equals(state), name + " did not stay on grass");
			check(state.canBeReplaced(), name + " cannot be built over");
			check(state.getCollisionShape(level, at).isEmpty() != LARGE.contains(name), name + " is solid, or is not, against its size");
			check(state.getDestroySpeed(level, at) <= 0.5F, name + " takes work to clear");
			check(Block.getDrops(state, level, at, null, null, net.minecraft.world.item.ItemStack.EMPTY).isEmpty(), name + " is worth something");
			check(!state.hasBlockEntity(), name + " costs a block entity");
			check(level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ()) == at.getY(), name + " raises the ground others measure");
			level.setBlockAndUpdate(at.below(), Blocks.AIR.defaultBlockState());
			check(level.getBlockState(at).isAir(), name + " hangs where its ground was dug away");
		}
	}

	private static void rarer(List<Piece> found) {
		long large = found.stream().map(piece -> path(piece.state())).filter(name -> LARGE.contains(name) || name.endsWith("_branch")).count();
		check(large > 0 && large * 3 < found.size(), large + " large pieces among " + found.size());
	}

	private static List<Block> debris() {
		return BuiltInRegistries.BLOCK.stream().filter(block -> isDebris(block.defaultBlockState())).toList();
	}

	/** Generates the chunks round a spot, and gives every piece of debris in them, each checked for its ground. */
	private static List<Piece> generated(ServerLevel level, BlockPos middle, int most) {
		List<Piece> all = new ArrayList<>();
		for (int cx = (middle.getX() >> 4) - REACH; cx <= (middle.getX() >> 4) + REACH; cx++) {
			for (int cz = (middle.getZ() >> 4) - REACH; cz <= (middle.getZ() >> 4) + REACH; cz++) {
				var chunk = level.getChunk(cx, cz);
				int here = 0;
				for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
					int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
					for (int y = level.getMinY(); y <= top; y++) {
						BlockPos pos = new BlockPos((cx << 4) + x, y, (cz << 4) + z);
						BlockState state = chunk.getBlockState(pos);
						if (!isDebris(state)) continue;
						here++;
						BlockState ground = level.getBlockState(pos.below());
						check(ground.getFluidState().isEmpty() && !ground.is(Blocks.DIRT_PATH) && !ground.is(Blocks.FARMLAND)
							&& ground.isFaceSturdy(level, pos.below(), net.minecraft.core.Direction.UP), "debris on " + ground + " at " + pos);
						all.add(new Piece(pos, state));
					}
				}
				check(here <= most, here + " pieces in a chunk, over the " + most + " set");
			}
		}
		return all;
	}

	private static BlockPos biome(ServerLevel level, ResourceKey<Biome> wanted) {
		var found = level.findClosestBiome3d(biome -> biome.is(wanted), new BlockPos(1500, 80, 1500), 6400, 32, 64);
		check(found != null, "no " + wanted + " to find");
		return found.getFirst();
	}

	private static boolean isDebris(BlockState state) {
		return state.getBlock().getClass().getPackageName().equals(Main.class.getPackageName() + ".debris");
	}

	private static String path(BlockState state) {
		return BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
	}

	private static void set(TestServerContext server, String setting) {
		server.runCommand("execute as @p run pandorical settings " + Main.MOD_ID + " " + setting);
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
