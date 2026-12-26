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
import net.minecraft.world.item.ItemStack;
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
			measure(context, session, corner[0], "all different", i -> made[i]);
			measure(context, session, corner[0], "all the same", i -> made[0]);
		});
	}

	private interface Fill {
		ItemStack at(int i);
	}

	private static void measure(ClientGameTestContext context, Smoke.Session session, BlockPos corner, String what, Fill fill) {
		long[] standing = new long[1];
		session.onServer(server -> {
			ServerLevel level = server.overworld();
			for (int i = 0; i < SIDE * SIDE; i++) level.setBlockAndUpdate(at(corner, i), Blocks.AIR.defaultBlockState());
		});
		session.waitTicks(20);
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
			System.out.printf("[crowd] %-14s frame %6.2f ms (worst tenth %6.2f)  server tick %5.2f ms  stood up in %7.1f ms  entities %4d  pieces %7d%n", what,
				frames[SAMPLES / 2] / 1e6, frames[SAMPLES * 9 / 10] / 1e6, server.getAverageTickTimeNanos() / 1e6, standing[0] / 1e6, entities, cells);
		});
		context.takeScreenshot("crowd-" + what.replace(' ', '-'));
	}

	private static BlockPos at(BlockPos corner, int i) {
		return corner.offset(i % SIDE * SPACED, 0, i / SIDE * SPACED);
	}
}
