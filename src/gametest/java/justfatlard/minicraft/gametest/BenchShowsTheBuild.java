package justfatlard.minicraft.gametest;

import java.util.UUID;
import justfatlard.minicraft.Bench;
import justfatlard.minicraft.BenchBlockEntity;
import justfatlard.minicraft.BenchScreen;
import justfatlard.minicraft.Ledger;
import justfatlard.minicraft.Main;
import justfatlard.minicraft.Miniature;
import justfatlard.minicraft.Workshop;
import justfatlard.pandorical.api.ItemIcons;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * The bench's screen shows the build standing in its box without anybody stepping in: nothing while
 * there is none, the build as it would be finished, and each change to it while the screen is open.
 */
public final class BenchShowsTheBuild implements FabricClientGameTest {
	private static final int N = 8;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		Smoke.run(context, "minicraft-justfatlard", session -> {
			BlockPos[] bench = new BlockPos[1];
			int[] plot = new int[1];
			session.onServer(server -> {
				bench[0] = session.player().blockPosition().east(2);
				server.overworld().setBlockAndUpdate(bench[0], Main.BENCH.defaultBlockState());
				plot[0] = ((BenchBlockEntity) server.overworld().getBlockEntity(bench[0])).plot();
				Ledger.get(server).setSize(plot[0], N);
				Workshop.prepare(Workshop.level(server), plot[0], N);
				BenchScreen.open(session.player(), server.overworld(), bench[0]);
				check(BenchScreen.previewShown(session.player()).equals(Bench.NOTHING_BUILT), "an empty box shows as a build");
			});
			session.waitTicks(10);
			context.takeScreenshot("bench-nothing-built");
			session.onServer(server -> {
				ServerLevel box = Workshop.level(server);
				for (int x = 0; x < N; x++) for (int z = 0; z < N; z++) {
					set(box, plot[0], x, 0, z, Blocks.GRASS_BLOCK);
					if (x > 0 && x < 7 && z > 0 && z < 7) {
						boolean wall = x == 1 || x == 6 || z == 1 || z == 6;
						for (int y = 1; y < 4; y++) if (wall) set(box, plot[0], x, y, z, y == 2 && (x == 3 || z == 4) ? Blocks.GLASS : Blocks.OAK_PLANKS);
						set(box, plot[0], x, 4, z, Blocks.BRICKS);
						if (x > 1 && x < 6) set(box, plot[0], x, 5, z, Blocks.BRICKS);
					}
				}
				BenchScreen.open(session.player(), server.overworld(), bench[0]);
				check(shown(session.player()).at(1, 1, 1).is(Blocks.OAK_PLANKS), "the bench does not show the build in its box");
			});
			session.waitTicks(10);
			context.takeScreenshot("bench-shows-the-build");
			// Another player building while this one looks on: changes come as they are made, and the last as they leave.
			UUID builder = new UUID(7, 7);
			session.onServer(server -> {
				Ledger.get(server).arrive(plot[0], builder, "Builder");
				set(Workshop.level(server), plot[0], 7, 7, 7, Blocks.DIAMOND_BLOCK);
			});
			session.waitTicks(30);
			session.onServer(server -> {
				check(shown(session.player()).at(7, 7, 7).is(Blocks.DIAMOND_BLOCK), "a block added with the screen open is not shown on it");
				set(Workshop.level(server), plot[0], 7, 6, 7, Blocks.GOLD_BLOCK);
				check(!BenchScreen.givesLight(BenchScreen.previewShown(session.player()), server.registryAccess()), "a build with no light in it is said to give some");
				set(Workshop.level(server), plot[0], 7, 5, 7, Blocks.GLOWSTONE);
				Ledger.get(server).depart(plot[0], builder);
			});
			session.waitTicks(10);
			session.onServer(server -> {
				check(shown(session.player()).at(7, 6, 7).is(Blocks.GOLD_BLOCK), "the last block added before the builder left is not shown");
				check(BenchScreen.givesLight(BenchScreen.previewShown(session.player()), server.registryAccess()), "a build with a light in it does not say so");
			});
			context.takeScreenshot("bench-says-it-gives-light");
			session.onServer(server -> {
				session.player().closeContainer();
			});
			System.out.println("[minicraft test] PASSED BenchShowsTheBuild");
		});
	}

	/** The build the player's open bench last sent them, unpacked as their client unpacks it. */
	private static Miniature shown(ServerPlayer player) {
		String packed = BenchScreen.previewShown(player);
		ItemStack stack = new ItemStack(Main.MINIATURE_ITEM);
		stack.applyComponents(ItemIcons.read(packed, player.registryAccess()).orElseThrow(() -> new AssertionError("the bench shows no build: " + packed)));
		return Miniature.of(stack).orElseThrow();
	}

	private static void set(ServerLevel box, int plot, int x, int y, int z, Block block) {
		box.setBlockAndUpdate(Workshop.origin(plot).offset(x, y, z), block.defaultBlockState());
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
