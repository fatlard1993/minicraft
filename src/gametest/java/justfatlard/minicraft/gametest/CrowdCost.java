package justfatlard.minicraft.gametest;

import justfatlard.minicraft.Main;
import justfatlard.minicraft.MiniatureBlock;
import justfatlard.minicraft.MiniatureBlockEntity;
import justfatlard.minicraft.dream.Reveries;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;
import java.util.Random;
import java.util.Set;

/**
 * What a town's worth of miniatures costs: the server's tick, the time to draw a frame, and the
 * entities they stand up, against the same spots empty and filled with plain blocks. Prints, and
 * checks nothing: a measurement, run only with {@code MINICRAFT_CROWD} set.
 */
public final class CrowdCost implements FabricClientGameTest {
	private static final int SIDE = 20, SPACED = 2, SAMPLES = 100;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (System.getenv("MINICRAFT_CROWD") == null) return;
		Smoke.run(context, Main.MOD_ID, session -> {
			BlockPos[] corner = new BlockPos[1];
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				corner[0] = session.player().blockPosition().offset(-SIDE, 20, 4);
				for (int x = -2; x < SIDE * SPACED + 2; x++) for (int z = -2; z < SIDE * SPACED + 2; z++) {
					level.setBlock(corner[0].offset(x, -1, z), Blocks.SMOOTH_STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
				}
				session.player().setGameMode(net.minecraft.world.level.GameType.SPECTATOR);
				Vec3 eye = Vec3.atCenterOf(corner[0].offset(SIDE, 10, -6));
				session.player().teleportTo(level, eye.x, eye.y, eye.z, Set.of(), 0, 32, true);
			});
			session.waitTicks(100);
			measure(context, session, corner[0], "empty", null);
			measure(context, session, corner[0], "plain blocks", i -> null);
			ItemStack[] made = new ItemStack[SIDE * SIDE];
			session.onServer(server -> {
				Random random = new Random(7);
				for (int i = 0; i < made.length; i++) made[i] = Reveries.dream(random, server);
			});
			for (int round = 0; round < 2; round++) for (boolean older : new boolean[] {true, false}) {
				AsVanilla[] old = new AsVanilla[1];
				// Before the client is taken for an older one, which is not told of builds in the land, nor that they are gone.
				clear(session, corner[0]);
				if (older) session.onServer(server -> old[0] = AsVanilla.older(session.player()));
				String how = older ? "older " : "land ";
				measure(context, session, corner[0], how + "different", i -> made[i]);
				measure(context, session, corner[0], how + "same", i -> made[0]);
				if (older) session.onServer(server -> old[0].close());
			}
			measure(context, session, corner[0], "empty again", null);
		});
	}

	private static final java.util.concurrent.atomic.AtomicLong NANOS = new java.util.concurrent.atomic.AtomicLong(), LONGEST = new java.util.concurrent.atomic.AtomicLong();
	private static final java.util.concurrent.atomic.AtomicInteger SECTIONS = new java.util.concurrent.atomic.AtomicInteger();

	/** A section of a chunk was built in this long. */
	public static void built(long nanos) {
		NANOS.addAndGet(nanos);
		LONGEST.accumulateAndGet(nanos, Math::max);
		SECTIONS.incrementAndGet();
	}

	/** Pandorical's client classes are not on this source set's compile path. */
	private static long landQuads() {
		try {
			return (long) Class.forName("justfatlard.pandorical.client.cells.LandCells").getMethod("quads").invoke(null);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("Pandorical counts the quads of cells in the land somewhere else now", e);
		}
	}

	private interface Fill {
		ItemStack at(int i);
	}

	private static void clear(Smoke.Session session, BlockPos corner) {
		session.onServer(server -> {
			ServerLevel level = server.overworld();
			for (int i = 0; i < SIDE * SIDE; i++) level.setBlockAndUpdate(at(corner, i), Blocks.AIR.defaultBlockState());
		});
		session.waitTicks(20);
	}

	private static void measure(ClientGameTestContext context, Smoke.Session session, BlockPos corner, String what, Fill fill) {
		long[] standing = new long[1];
		clear(session, corner);
		NANOS.set(0);
		LONGEST.set(0);
		SECTIONS.set(0);
		session.onServer(server -> {
			ServerLevel level = server.overworld();
			long from = System.nanoTime();
			if (fill != null) for (int i = 0; i < SIDE * SIDE; i++) {
				ItemStack mini = fill.at(i);
				if (mini == null) level.setBlockAndUpdate(at(corner, i), Blocks.OAK_PLANKS.defaultBlockState());
				else MiniatureBlock.stand(level, at(corner, i), mini.copy());
			}
			standing[0] = System.nanoTime() - from;
		});
		session.waitTicks(120);
		double built = NANOS.get() / 1e6, longest = LONGEST.get() / 1e6;
		int sections = SECTIONS.get();
		// The same sections built once more, now that everything is warm and standing still.
		NANOS.set(0);
		LONGEST.set(0);
		SECTIONS.set(0);
		context.runOnClient(client -> {
			BlockPos to = at(corner, SIDE * SIDE - 1);
			client.level.setSectionRangeDirty(corner.getX() >> 4, corner.getY() >> 4, corner.getZ() >> 4, to.getX() >> 4, corner.getY() >> 4, to.getZ() >> 4);
		});
		session.waitTicks(40);
		double again = NANOS.get() / 1e6, againLongest = LONGEST.get() / 1e6;
		int againSections = SECTIONS.get();
		long quads = context.computeOnClient(client -> landQuads());
		if (what.startsWith("older") && quads > 0) throw new AssertionError(quads + " quads are still drawn in the land for a client taken for an older one");
		long[] frames = new long[SAMPLES];
		for (int i = 0; i < SAMPLES; i++) {
			int go = i;
			context.waitTick();
			context.runOnClient(client -> frames[go] = client.getFrameTimeNs());
		}
		Arrays.sort(frames);
		session.onServer(server -> {
			ServerLevel level = server.overworld();
			int entities = level.getEntitiesOfClass(Entity.class, new AABB(corner).inflate(SIDE * SPACED + 4)).size(), cells = 0;
			for (int i = 0; i < SIDE * SIDE; i++) {
				if (level.getBlockEntity(at(corner, i)) instanceof MiniatureBlockEntity miniature) cells += miniature.miniature().showing().size();
			}
			System.out.printf("[crowd] %-14s frame %6.2f ms (worst tenth %6.2f)  server tick %5.2f ms  stood up in %7.1f ms  entities %4d  pieces %7d  |  chunk build: placing %7.1f ms over %3d (longest %6.1f), again %7.1f ms over %3d (longest %6.1f), quads %7d%n", what,
				frames[SAMPLES / 2] / 1e6, frames[SAMPLES * 9 / 10] / 1e6, server.getAverageTickTimeNanos() / 1e6, standing[0] / 1e6, entities, cells, built, sections, longest, again, againSections, againLongest, quads);
		});
		context.takeScreenshot("crowd-" + what.replace(' ', '-'));
		if (System.getenv("MINICRAFT_CROWD").contains("torch")) torch(session, corner, what);
	}

	/** Down a lane through the middle with a torch in hand, a block every four ticks: its light builds the chunk round it again at each. */
	private static void torch(Smoke.Session session, BlockPos corner, String what) {
		Vec3[] eye = new Vec3[1];
		session.onServer(server -> {
			eye[0] = session.player().position();
			session.player().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.TORCH));
			session.player().teleportTo(corner.getX() + SIDE + 0.5 + 1, corner.getY(), corner.getZ() + 0.5);
		});
		session.waitTicks(60);
		NANOS.set(0);
		LONGEST.set(0);
		SECTIONS.set(0);
		int steps = 24;
		for (int i = 1; i <= steps; i++) {
			int go = i;
			session.onServer(server -> session.player().teleportTo(corner.getX() + SIDE + 0.5 + 1, corner.getY(), corner.getZ() + 0.5 + go));
			session.waitTicks(4);
		}
		session.waitTicks(30);
		System.out.printf("[crowd] %-14s torch: %7.1f ms of chunk building a step, over %4.1f sections (longest %6.1f)%n", what,
			NANOS.get() / 1e6 / steps, SECTIONS.get() / (double) steps, LONGEST.get() / 1e6);
		session.onServer(server -> {
			session.player().setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			session.player().teleportTo(session.player().level(), eye[0].x, eye[0].y, eye[0].z, Set.of(), 0, 32, true);
		});
		session.waitTicks(60);
	}

	private static BlockPos at(BlockPos corner, int i) {
		return corner.offset(i % SIDE * SPACED, 0, i / SIDE * SPACED);
	}
}
