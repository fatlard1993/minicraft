package justfatlard.minicraft.gametest;

import justfatlard.minicraft.Looks;
import justfatlard.minicraft.Main;
import justfatlard.minicraft.Miniature;
import justfatlard.pandorical.api.BlockEntry;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.RelPos;
import justfatlard.pandorical.api.StructurePose;
import justfatlard.pandorical.gametest.Pictures;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * A full-scale miniature carried in a structure, as a Big Boats ship carries one at sea, is drawn
 * full scale: each texture cut once across the whole miniature, as it is drawn placed ashore and
 * held. A tiny-block miniature carried beside it is still drawn as tiny blocks, each cell its
 * texture whole.
 *
 * <p>Each miniature is placed from its item as a player places it, its block entity saved as a
 * ship saves what it carries, and handed to Pandorical's structure drawings on a deck of its own,
 * anchored to a boat, exactly as Big Boats hands over a ship's blocks; Big Boats itself is not on
 * this test's path. Both are made of stained glass, whose quads the client keeps on the heap to
 * sort every frame, so what the client baked can be measured: a whole texture's quads each cover
 * the sprite, a spanned one's a quarter of it each way.
 */
public final class FullScaleAtSea implements FabricClientGameTest {
	private static final int N = 4;
	private static final String FULL = "minicraft-test:full_scale_at_sea";
	private static final String TINY = "minicraft-test:tiny_blocks_at_sea";

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule advance_weather false");
			server.runCommand("time set 6000");
			server.runCommand("gamemode creative @a");
			BlockPos origin = server.computeOnServer(s -> connection.getServerPlayer().blockPosition());

			// Placed ashore from their items, as a player places them, and saved as a ship saves them.
			CompoundTag full = placeAndSave(server, connection, origin.west(4), true);
			CompoundTag tiny = placeAndSave(server, connection, origin.west(6), false);
			BlockState fullState = server.computeOnServer(s -> s.overworld().getBlockState(origin.west(4).above()));
			BlockState tinyState = server.computeOnServer(s -> s.overworld().getBlockState(origin.west(6).above()));

			// Each aboard a deck of its own in front of the player, anchored to a boat.
			Vec3 fullAt = Vec3.atLowerCornerOf(origin.north(5).east(1)).add(0, 1, 0);
			Vec3 tinyAt = Vec3.atLowerCornerOf(origin.north(5).west(2)).add(0, 1, 0);
			server.runOnServer(s -> {
				sail(s.overworld(), FULL, fullAt, fullState, full);
				sail(s.overworld(), TINY, tinyAt, tinyState, tiny);
			});
			Pictures.look(server, Vec3.atBottomCenterOf(origin.above()), fullAt.add(0, 1, 0));

			context.waitFor(client -> baked(FULL) && baked(TINY), 400);
			float[][] fullExtents = context.computeOnClient(client -> extents(FULL));
			float[][] tinyExtents = context.computeOnClient(client -> extents(TINY));
			// U and v apart: the atlas need not be square, so a sprite is not as wide in u as it is high in v.
			for (int axis = 0; axis < 2; axis++) {
				String name = axis == 0 ? "u" : "v";
				float tinyLeast = min(tinyExtents[axis]), tinyMost = max(tinyExtents[axis]), fullMost = max(fullExtents[axis]);
				String seen = "in " + name + ", a full-scale miniature's quads cover up to " + fullMost + " of the atlas, over "
					+ fullExtents[axis].length + " quads; a tiny-block one's " + tinyLeast + " to " + tinyMost + ", over " + tinyExtents[axis].length;
				System.out.println("[minicraft-test] at sea: " + seen);
				check(fullExtents[axis].length > 0, "the full-scale miniature at sea was baked with no glass: " + seen);
				check(tinyMost > 0, "the tiny-block miniature was drawn with no texture: " + seen);
				check(tinyLeast > tinyMost * 0.95F, "the tiny-block miniature at sea is not drawn with each cell's texture whole: " + seen);
				check(fullMost < tinyMost / N * 1.05F, "the full-scale miniature at sea is drawn as tiny blocks, each cell's texture whole,"
					+ " not cut once across the whole miniature: " + seen);
			}
		}
		System.out.println("[minicraft-test] full scale at sea passed");
	}

	/** A cube of glass N to a side, made on the bench as built, full scale or tiny blocks. */
	private static ItemStack miniature(boolean wholeTexture) {
		byte[] cells = new byte[N * N * N];
		Arrays.fill(cells, (byte) 1);
		Miniature glass = new Miniature(N, List.of(Blocks.STAINED_GLASS.lightBlue().defaultBlockState()), cells);
		return Looks.plain(glass).withWholeTexture(wholeTexture).toItem();
	}

	/** The miniature placed on a stone at {@code stand}, then its block entity saved as Big Boats saves a carried block's. */
	private static CompoundTag placeAndSave(TestServerContext server, TestServerConnection connection, BlockPos stand, boolean wholeTexture) {
		BlockPos at = stand.above();
		return server.computeOnServer(s -> {
			ServerLevel level = s.overworld();
			level.setBlockAndUpdate(stand, Blocks.STONE.defaultBlockState());
			level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
			ServerPlayer player = connection.getServerPlayer();
			player.setItemInHand(InteractionHand.MAIN_HAND, miniature(wholeTexture));
			player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND,
				new BlockHitResult(Vec3.atCenterOf(stand).add(0, 0.5, 0), Direction.UP, stand, false));
			player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			check(level.getBlockState(at).is(Main.MINIATURE), "the " + (wholeTexture ? "full-scale" : "tiny-block") + " miniature was not placed");
			BlockEntity entity = level.getBlockEntity(at);
			check(entity != null, "the placed miniature has no block entity");
			TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
			entity.saveWithId(output);
			return output.buildResult();
		});
	}

	/** A plank deck with the miniature on it, as a ship hands Pandorical its blocks. */
	private static void sail(ServerLevel level, String id, Vec3 at, BlockState miniature, CompoundTag saved) {
		Entity boat = EntityTypes.OAK_BOAT.create(level, EntitySpawnReason.COMMAND);
		boat.snapTo(at.x, at.y, at.z, 0, 0);
		boat.setNoGravity(true);
		level.addFreshEntity(boat);
		BlockEntry carried = PandoricalApi.structures().drawings().entry(new RelPos(0, 1, 0), miniature, saved);
		check(carried.drawing() != null, "Minicraft gave a carried miniature no drawing");
		List<BlockEntry> blocks = List.of(
			new BlockEntry(new RelPos(0, 0, 0), Blocks.OAK_PLANKS.defaultBlockState()),
			new BlockEntry(new RelPos(1, 0, 0), Blocks.OAK_PLANKS.defaultBlockState()),
			carried);
		PandoricalApi.structures().spawn(boat, id, blocks, new StructurePose(at.x, at.y, at.z, 0));
	}

	/** The client's structure by this id, out of Pandorical's client classes by reflection: they are not on this test's compile path. */
	private static Object structure(String id) {
		try {
			Class<?> manager = Class.forName("justfatlard.pandorical.client.structure.StructureManager");
			return ((Map<?, ?>) manager.getMethod("byId").invoke(null)).get(id);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("could not read the client's structures", e);
		}
	}

	private static Object mesh(Object structure) {
		try {
			Field mesh = structure.getClass().getDeclaredField("mesh");
			mesh.setAccessible(true);
			return mesh.get(structure);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("could not read a client structure's mesh", e);
		}
	}

	/** Whether the client has the structure, with its miniature drawn as a build, baked with its glass in it. */
	private static boolean baked(String id) {
		Object structure = structure(id);
		if (structure == null) return false;
		try {
			if (structure.getClass().getMethod("drawingAt", int.class, int.class, int.class).invoke(structure, 0, 1, 0) == null) return false;
			Object mesh = mesh(structure);
			if (mesh == null) return false;
			int revision = (int) call(structure, "revision");
			Field key = mesh.getClass().getDeclaredField("key");
			key.setAccessible(true);
			if ((int) call(key.get(mesh), "revision") != revision) return false;
			return (int) call(mesh, "translucentQuads") > 0;
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("could not read a client structure's mesh", e);
		}
	}

	/**
	 * How much of the atlas each translucent quad the client baked covers, in u and in v: the
	 * glass cells of the miniature, as they are drawn.
	 */
	private static float[][] extents(String id) {
		try {
			Object mesh = mesh(structure(id));
			Field placeField = mesh.getClass().getDeclaredField("translucentPlace");
			placeField.setAccessible(true);
			float[] place = (float[]) placeField.get(mesh);
			int quads = place.length / 20;
			float[][] out = new float[2][quads];
			for (int q = 0; q < quads; q++) {
				float u0 = Float.MAX_VALUE, u1 = -Float.MAX_VALUE, v0 = Float.MAX_VALUE, v1 = -Float.MAX_VALUE;
				for (int v = q * 4; v < q * 4 + 4; v++) {
					float u = place[v * 5 + 3], w = place[v * 5 + 4];
					u0 = Math.min(u0, u); u1 = Math.max(u1, u);
					v0 = Math.min(v0, w); v1 = Math.max(v1, w);
				}
				out[0][q] = u1 - u0;
				out[1][q] = v1 - v0;
			}
			return out;
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("could not read a client structure's mesh", e);
		}
	}

	private static Object call(Object target, String method) throws ReflectiveOperationException {
		java.lang.reflect.Method found = target.getClass().getDeclaredMethod(method);
		found.setAccessible(true);
		return found.invoke(target);
	}

	private static float min(float[] values) {
		float out = Float.MAX_VALUE;
		for (float value : values) out = Math.min(out, value);
		return out;
	}

	private static float max(float[] values) {
		float out = 0;
		for (float value : values) out = Math.max(out, value);
		return out;
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
